/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer.vulkan;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.raytracing.RayTracingScene;
import com.jme3.renderer.RendererException;
import com.jme3.scene.VertexBuffer;
import com.jme3.shader.Shader.ShaderType;
import com.jme3.shader.Uniform;
import com.jme3.shader.VarType;
import com.jme3.texture.TextureTable;
import com.jme3.shader.bufferobject.BufferObject;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.spvc.SpvcReflectedResource;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.util.spvc.Spv.*;
import static org.lwjgl.util.spvc.Spvc.*;
import static org.lwjgl.vulkan.EXTMeshShader.VK_SHADER_STAGE_MESH_BIT_EXT;
import static org.lwjgl.vulkan.EXTMeshShader.VK_SHADER_STAGE_TASK_BIT_EXT;
import static org.lwjgl.vulkan.KHRAccelerationStructure.VK_DESCRIPTOR_TYPE_ACCELERATION_STRUCTURE_KHR;
import static org.lwjgl.vulkan.KHRRayTracingPipeline.*;
import static org.lwjgl.vulkan.VK13.*;

/**
 * The shader modules of one engine shader, the layout of their resources and
 * the current values of the shader's plain uniforms.
 * <p>
 * Descriptor set 0 holds the plain uniforms, one dynamic uniform buffer for each
 * block. Set 1 holds textures, storage images and buffers provided by the user.
 */
final class VulkanProgram {

    static final int UNIFORM_SET = 0;
    static final int RESOURCE_SET = 1;
    static final int TEXTURE_TABLE_SET = 2;

    /** One shader stage before and after linking. */
    static final class Stage {
        final ShaderType type;
        /** For ray tracing, the number of the hit group, miss shader or callable shader. */
        final int group;
        final int flag;
        final String entryPoint;
        final ByteBuffer code;
        /** True if the application compiled the stage, so the locations of its variables are final. */
        final boolean precompiled;
        long module;

        Stage(ShaderType type, int group, String entryPoint, ByteBuffer code, boolean precompiled) {
            this.group = group;
            this.precompiled = precompiled;
            this.type = type;
            this.flag = stageFlag(type);
            this.entryPoint = entryPoint;
            this.code = code;
            SpirvInterface.removeUnused(code, entryPoint);
        }
    }

    /** A plain uniform inside one of the uniform blocks. */
    private static final class Slot {
        final UniformBlock block;
        final int offset;
        final int baseType;
        final int vectorSize;
        final int columns;
        final int arrayLength;
        final int arrayStride;
        final int matrixStride;

        Slot(UniformBlock block, int offset, int baseType, int vectorSize, int columns, int arrayLength,
                int arrayStride, int matrixStride) {
            this.block = block;
            this.offset = offset;
            this.baseType = baseType;
            this.vectorSize = vectorSize;
            this.columns = columns;
            this.arrayLength = arrayLength;
            this.arrayStride = arrayStride;
            this.matrixStride = matrixStride;
        }
    }

    /** Values of the plain uniforms, kept in the layout the shader expects. */
    static final class UniformBlock {
        final int binding;
        final int size;
        /** The type name in shaders. */
        final String name;
        int stages;
        final long data;
        /** Where the renderer put the values last, in {@link VulkanProgram#uniformChunk}. */
        long uploadedOffset;
        boolean dirty = true;

        UniformBlock(String name, int binding, int size, int stages) {
            this.name = name;
            this.binding = binding;
            this.size = size;
            this.stages = stages;
            this.data = MemoryUtil.nmemCallocChecked(1, size);
        }
    }

    /** Where the value of a uniform goes, so that it is looked up by name only once. */
    private static final class Binding {
        final Uniform uniform;
        final Slot[] slots;
        final Resource resource;

        Binding(Uniform uniform, List<Slot> slots, Resource resource) {
            this.uniform = uniform;
            this.slots = slots == null ? null : slots.toArray(new Slot[0]);
            this.resource = resource;
        }
    }

    enum ResourceKind {
        Texture, StorageImage, UniformBuffer, StorageBuffer, AccelerationStructure, TextureTable
    }

    /** A texture, image or buffer that the shader reads. */
    static final class Resource {
        final String name;
        final ResourceKind kind;
        final int binding;
        final int count;
        int stages;
        /** VK_IMAGE_VIEW_TYPE_* expected by the shader. */
        final int viewType;
        final int baseType;
        final boolean shadow;
        final boolean multisampled;
        final boolean readOnly;
        /** The binding written in the shader, for buffers bound by number. */
        final int declaredBinding;
        /** For textures and images, the texture unit of each array element. */
        final int[] units;
        /** For buffers bound by name. */
        BufferObject buffer;
        /** For acceleration structures. */
        RayTracingScene scene;
        TextureTable table;

        Resource(String name, ResourceKind kind, int binding, int count, int viewType, int baseType,
                boolean shadow, boolean multisampled, boolean readOnly, int declaredBinding) {
            this.name = name;
            this.kind = kind;
            this.binding = binding;
            this.count = count;
            this.viewType = viewType;
            this.baseType = baseType;
            this.shadow = shadow;
            this.multisampled = multisampled;
            this.readOnly = readOnly;
            this.declaredBinding = declaredBinding;
            this.units = new int[count];
        }

        int descriptorType() {
            switch (kind) {
                case Texture:
                    return VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
                case StorageImage:
                    return VK_DESCRIPTOR_TYPE_STORAGE_IMAGE;
                case UniformBuffer:
                    return VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER;
                case AccelerationStructure:
                    return VK_DESCRIPTOR_TYPE_ACCELERATION_STRUCTURE_KHR;
                default:
                    return VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
            }
        }
    }

    /** A vertex shader input. */
    static final class Input {
        final String name;
        /** The matching mesh buffer, or null if the name is not a known one. */
        final VertexBuffer.Type bufferType;
        final int location;
        final int baseType;
        final int vectorSize;
        final int columns;

        Input(String name, int location, int baseType, int vectorSize, int columns) {
            this.name = name;
            this.location = location;
            this.baseType = baseType;
            this.vectorSize = vectorSize;
            this.columns = columns;
            VertexBuffer.Type type = null;
            if (name.startsWith("in")) {
                try {
                    type = VertexBuffer.Type.valueOf(name.substring(2));
                } catch (IllegalArgumentException ignored) {
                    // not an engine attribute, reads as (0, 0, 0, 1)
                }
            }
            this.bufferType = type;
        }

        boolean isInteger() {
            return baseType == SPVC_BASETYPE_INT32 || baseType == SPVC_BASETYPE_UINT32;
        }
    }

    /** The interface between two stages, while linking. */
    private static final class Varying {
        final int decorationWord;
        final int slots;

        Varying(int decorationWord, int slots) {
            this.decorationWord = decorationWord;
            this.slots = slots;
        }
    }

    private static int nextId = 1;

    /** A number that is never reused, for cache keys. */
    final int id = nextId++;
    final Stage[] stages;
    final List<UniformBlock> uniformBlocks = new ArrayList<>();
    final List<Resource> resources = new ArrayList<>();
    final List<Input> inputs = new ArrayList<>();
    final boolean compute;
    final boolean rayTracing;
    /** True if a mesh shader takes the place of the vertex shader. */
    final boolean mesh;
    boolean writesStorage;
    /** True if a buffer object is bound, which another shader may write. */
    boolean usesBuffers;
    boolean uniformsDirty = true;
    boolean usesTextures;

    /** The textures that are read by number, or null. They are not among the resources. */
    Resource textureTable;

    long uniformSetLayout;
    long resourceSetLayout;
    long pipelineLayout;
    /** The color attachments that the fragment shader writes, one bit for each. */
    int fragmentOutputs;
    /** The memory where the renderer put the uniform values last, and the frame it is reserved for. */
    VulkanCommands.Chunk uniformChunk;
    long uniformFrame = -1;
    long uniformSet;

    private final Map<String, List<Slot>> slots = new HashMap<>();
    /** What belongs to each of the engine shader's uniforms, in the same order. */
    private Binding[] uniforms = new Binding[32];
    private final Map<String, Resource> resourcesByName = new LinkedHashMap<>();
    private final VulkanDevice device;

    VulkanProgram(VulkanDevice device, List<Stage> stageList, String name) {
        this.device = device;
        this.stages = stageList.toArray(new Stage[0]);
        this.compute = stages.length == 1 && stages[0].flag == VK_SHADER_STAGE_COMPUTE_BIT;
        this.mesh = Arrays.stream(stages).anyMatch(stage -> stage.type == ShaderType.Mesh);
        this.rayTracing = Arrays.stream(stages).anyMatch(stage -> stage.type == ShaderType.RayGeneration);
        try {
            link();
            createLayouts();
            createModules();
        } catch (RendererException exception) {
            throw new RendererException("Unable to link " + name + ": " + exception.getMessage());
        }
    }

    /** @return a name that programs in other runs share if their shaders are identical */
    String contentName() {
        MessageDigest digest = VulkanCache.digest();
        for (Stage stage : stages) {
            digest.update((stage.type + " " + stage.entryPoint + "\n").getBytes(StandardCharsets.UTF_8));
            digest.update(stage.code.duplicate());
        }
        return VulkanCache.name(digest);
    }

    static int stageFlag(ShaderType type) {
        switch (type) {
            case Vertex:
                return VK_SHADER_STAGE_VERTEX_BIT;
            case Fragment:
                return VK_SHADER_STAGE_FRAGMENT_BIT;
            case Geometry:
                return VK_SHADER_STAGE_GEOMETRY_BIT;
            case TessellationControl:
                return VK_SHADER_STAGE_TESSELLATION_CONTROL_BIT;
            case TessellationEvaluation:
                return VK_SHADER_STAGE_TESSELLATION_EVALUATION_BIT;
            case Compute:
                return VK_SHADER_STAGE_COMPUTE_BIT;
            case Task:
                return VK_SHADER_STAGE_TASK_BIT_EXT;
            case Mesh:
                return VK_SHADER_STAGE_MESH_BIT_EXT;
            case RayGeneration:
                return VK_SHADER_STAGE_RAYGEN_BIT_KHR;
            case AnyHit:
                return VK_SHADER_STAGE_ANY_HIT_BIT_KHR;
            case ClosestHit:
                return VK_SHADER_STAGE_CLOSEST_HIT_BIT_KHR;
            case Miss:
                return VK_SHADER_STAGE_MISS_BIT_KHR;
            case Callable:
                return VK_SHADER_STAGE_CALLABLE_BIT_KHR;
            default:
                throw new RendererException("Unsupported shader stage: " + type);
        }
    }

    /**
     * Sets the value that a uniform has until the application sets another one.
     *
     * @param values all components, or one for all of them, or for the diagonal of a matrix
     */
    void setDefault(String name, double[] values) {
        List<Slot> targets = slots.get(name);
        if (targets == null) {
            return;
        }
        for (Slot slot : targets) {
            int components = slot.columns * slot.vectorSize;
            if (slot.arrayLength > 0 || values == null || values.length != 1 && values.length != components) {
                throw new RendererException("The initial value of the uniform " + name + " is not a constant that"
                        + " can be used with Vulkan. Set it in the material definition instead.");
            }
            for (int i = 0; i < components; i++) {
                int column = i / slot.vectorSize;
                int row = i % slot.vectorSize;
                double value = values.length > 1 ? values[i] : slot.columns == 1 || column == row ? values[0] : 0;
                long address = slot.block.data + slot.offset + column * (long) slot.matrixStride + row * 4L;
                if (slot.baseType == SPVC_BASETYPE_FP32) {
                    MemoryUtil.memPutFloat(address, (float) value);
                } else {
                    MemoryUtil.memPutInt(address, (int) (long) value);
                }
            }
            slot.block.dirty = true;
        }
        uniformsDirty = true;
    }

    // Linking

    private void link() {
        try (MemoryStack stack = stackPush()) {
            PointerBuffer pp = stack.mallocPointer(1);
            checkSpvc(spvc_context_create(pp), 0L);
            long context = pp.get(0);
            try {
                Map<String, Varying> previousOutputs = null;
                Stage previous = null;
                for (Stage stage : stages) {
                    Reflection reflection = new Reflection(context, stage);
                    reflection.readUniforms();
                    reflection.readResources();
                    if (rayTracing) {
                        continue; // what rays carry has fixed locations
                    }
                    if (stage.flag == VK_SHADER_STAGE_VERTEX_BIT) {
                        reflection.readInputs();
                    }
                    if (previousOutputs != null && !(previous.precompiled && stage.precompiled)) {
                        assignLocations(previous.code, previousOutputs, stage.code,
                                reflection.readVaryings(SPVC_RESOURCE_TYPE_STAGE_INPUT,
                                        stage.flag != VK_SHADER_STAGE_FRAGMENT_BIT));
                    }
                    previousOutputs = reflection.readVaryings(SPVC_RESOURCE_TYPE_STAGE_OUTPUT,
                            stage.flag == VK_SHADER_STAGE_TESSELLATION_CONTROL_BIT
                                    || stage.flag == VK_SHADER_STAGE_MESH_BIT_EXT);
                    previous = stage;
                    if (stage.flag == VK_SHADER_STAGE_FRAGMENT_BIT) {
                        for (Varying output : previousOutputs.values()) {
                            int location = stage.code.getInt(output.decorationWord * 4);
                            fragmentOutputs |= (1 << output.slots) - 1 << location;
                        }
                    }
                }
            } finally {
                spvc_context_destroy(context);
            }
        }
    }

    /**
     * The stages of GLSL shaders are compiled one by one, so the compiler can't make their
     * locations agree. OpenGL matches them by name, which is done here.
     */
    private static void assignLocations(ByteBuffer outCode, Map<String, Varying> outputs,
            ByteBuffer inCode, Map<String, Varying> stageInputs) {
        int next = 0;
        for (Map.Entry<String, Varying> entry : outputs.entrySet()) {
            Varying output = entry.getValue();
            putWord(outCode, output.decorationWord, next);
            Varying input = stageInputs.remove(entry.getKey());
            if (input != null) {
                putWord(inCode, input.decorationWord, next);
            }
            next += output.slots;
        }
        // Inputs that the previous stage doesn't write are undefined, but need a free location.
        for (Varying input : stageInputs.values()) {
            putWord(inCode, input.decorationWord, next);
            next += input.slots;
        }
    }

    private static void putWord(ByteBuffer code, int word, int value) {
        code.putInt(word * 4, value);
    }

    private static void checkSpvc(int result, long context) {
        if (result != SPVC_SUCCESS) {
            throw new RendererException("SPIR-V reflection failed"
                    + (context == 0L ? "" : ": " + spvc_context_get_last_error_string(context)));
        }
    }

    /** Reads what one stage needs and rewrites its bindings. */
    private final class Reflection {
        private final long context;
        private final Stage stage;
        private final long compiler;
        private final long resourceList;

        Reflection(long context, Stage stage) {
            this.context = context;
            this.stage = stage;
            try (MemoryStack stack = stackPush()) {
                PointerBuffer pp = stack.mallocPointer(1);
                IntBuffer words = stage.code.duplicate().order(stage.code.order()).asIntBuffer();
                checkSpvc(spvc_context_parse_spirv(context, words, words.remaining(), pp), context);
                long ir = pp.get(0);
                checkSpvc(spvc_context_create_compiler(context, SPVC_BACKEND_NONE, ir,
                        SPVC_CAPTURE_MODE_TAKE_OWNERSHIP, pp), context);
                compiler = pp.get(0);
                checkSpvc(spvc_compiler_get_active_interface_variables(compiler, pp), context);
                long active = pp.get(0);
                checkSpvc(spvc_compiler_create_shader_resources_for_active_variables(compiler, pp, active),
                        context);
                resourceList = pp.get(0);
            }
        }

        private void readInputs() {
            try (MemoryStack stack = stackPush()) {
                SpvcReflectedResource.Buffer variables = list(stack, SPVC_RESOURCE_TYPE_STAGE_INPUT);
                for (int i = 0; i < variables.capacity(); i++) {
                    SpvcReflectedResource variable = variables.get(i);
                    long type = spvc_compiler_get_type_handle(compiler, variable.type_id());
                    inputs.add(new Input(variable.nameString(),
                            spvc_compiler_get_decoration(compiler, variable.id(), SpvDecorationLocation),
                            spvc_type_get_basetype(type), spvc_type_get_vector_size(type),
                            // Slang declares matrices as arrays of vectors.
                            Math.max(spvc_type_get_columns(type), arrayLength(type))));
                }
            }
        }

        private SpvcReflectedResource.Buffer list(MemoryStack stack, int type) {
            PointerBuffer pList = stack.mallocPointer(1);
            PointerBuffer pCount = stack.mallocPointer(1);
            checkSpvc(spvc_resources_get_resource_list_for_type(resourceList, type, pList, pCount), context);
            int count = (int) pCount.get(0);
            return count == 0 ? SpvcReflectedResource.create(0)
                    : SpvcReflectedResource.create(pList.get(0), count);
        }

        private int decorationWord(int variable, int decoration) {
            try (MemoryStack stack = stackPush()) {
                IntBuffer word = stack.mallocInt(1);
                if (!spvc_compiler_get_binary_offset_for_decoration(compiler, variable, decoration, word)) {
                    throw new RendererException("A variable of the " + stage.type
                            + " stage has no explicit " + (decoration == SpvDecorationLocation
                                    ? "location" : "binding"));
                }
                return word.get(0);
            }
        }

        private void bind(int variable, int set, int binding) {
            putWord(stage.code, decorationWord(variable, SpvDecorationDescriptorSet), set);
            putWord(stage.code, decorationWord(variable, SpvDecorationBinding), binding);
        }

        void readUniforms() {
            try (MemoryStack stack = stackPush()) {
                SpvcReflectedResource.Buffer blocks = list(stack, SPVC_RESOURCE_TYPE_UNIFORM_BUFFER);
                for (int i = 0; i < blocks.capacity(); i++) {
                    SpvcReflectedResource block = blocks.get(i);
                    long type = spvc_compiler_get_type_handle(compiler, block.base_type_id());
                    if (isPlainBlock(block.base_type_id(), type)) {
                        PointerBuffer size = stack.mallocPointer(1);
                        checkSpvc(spvc_compiler_get_declared_struct_size(compiler, type, size), context);
                        String name = spvc_compiler_get_name(compiler, block.base_type_id());
                        UniformBlock target = findUniformBlock(name, (int) size.get(0));
                        if (target == null) {
                            target = new UniformBlock(name, uniformBlocks.size(), (int) size.get(0), stage.flag);
                            uniformBlocks.add(target);
                        }
                        target.stages |= stage.flag;
                        bind(block.id(), UNIFORM_SET, target.binding);
                        readMembers(target, block.base_type_id(), type, "", null, 0);
                    } else {
                        addBuffer(block, ResourceKind.UniformBuffer);
                    }
                }
            }
        }

        /**
         * Finds a block that another stage uses too. Ray tracing shaders can have more stages
         * than there may be uniform buffers. Slang gives a block the same layout in all stages.
         */
        private UniformBlock findUniformBlock(String name, int size) {
            if (rayTracing && stage.precompiled) {
                for (UniformBlock block : uniformBlocks) {
                    if (block.name.equals(name) && block.size == size) {
                        return block;
                    }
                }
            }
            return null;
        }

        /** Distinguishes blocks filled by the engine from uniform buffers provided by the user. */
        private boolean isPlainBlock(int typeId, long type) {
            int count = spvc_type_get_num_member_types(type);
            for (int i = 0; i < count; i++) {
                String member = spvc_compiler_get_member_name(compiler, typeId, i);
                if (member != null && (member.startsWith("g_") || member.startsWith("m_"))) {
                    return true;
                }
            }
            String name = spvc_compiler_get_name(compiler, typeId);
            return name != null && name.startsWith("gl_DefaultUniformBlock");
        }

        /** Slang puts arrays in uniform blocks into a structure with the single member "data". */
        private boolean isArrayWrapper(int structId, long structType) {
            return spvc_type_get_num_member_types(structType) == 1
                    && "data".equals(spvc_compiler_get_member_name(compiler, structId, 0));
        }

        /**
         * @param prefix what to put before the names of the members
         * @param fixedName the name to use for the only member, or null
         */
        private void readMembers(UniformBlock block, int structId, long structType, String prefix,
                String fixedName, int base) {
            try (MemoryStack stack = stackPush()) {
                IntBuffer value = stack.mallocInt(1);
                int count = spvc_type_get_num_member_types(structType);
                for (int i = 0; i < count; i++) {
                    int memberTypeId = spvc_type_get_member_type(structType, i);
                    long type = spvc_compiler_get_type_handle(compiler, memberTypeId);
                    String name = fixedName != null ? fixedName
                            : prefix + spvc_compiler_get_member_name(compiler, structId, i);
                    checkSpvc(spvc_compiler_type_struct_member_offset(compiler, structType, i, value), context);
                    int offset = base + value.get(0);
                    int length = arrayLength(type);
                    int arrayStride = 0;
                    if (length > 0) {
                        checkSpvc(spvc_compiler_type_struct_member_array_stride(compiler, structType, i, value),
                                context);
                        arrayStride = value.get(0);
                    }
                    int baseType = spvc_type_get_basetype(type);
                    if (baseType == SPVC_BASETYPE_STRUCT) {
                        int memberBase = spvc_type_get_base_type_id(type);
                        long elementType = spvc_compiler_get_type_handle(compiler, memberBase);
                        if (length == 0 && isArrayWrapper(memberBase, elementType)) {
                            readMembers(block, memberBase, elementType, null, name, offset);
                            continue;
                        }
                        for (int e = 0; e < Math.max(length, 1); e++) {
                            String element = length > 0 ? name + "[" + e + "]." : name + ".";
                            readMembers(block, memberBase, elementType, element, null, offset + e * arrayStride);
                        }
                        continue;
                    }
                    int columns = spvc_type_get_columns(type);
                    int matrixStride = 0;
                    if (columns > 1) {
                        checkSpvc(spvc_compiler_type_struct_member_matrix_stride(compiler, structType, i, value),
                                context);
                        matrixStride = value.get(0);
                    }
                    List<Slot> places = slots.computeIfAbsent(name, n -> new ArrayList<>(2));
                    // Stages can share a block.
                    int place = offset;
                    if (places.stream().noneMatch(slot -> slot.block == block && slot.offset == place)) {
                        places.add(new Slot(block, offset, baseType, spvc_type_get_vector_size(type), columns,
                                length, arrayStride, matrixStride));
                    }
                }
            }
        }

        private int arrayLength(long type) {
            int dimensions = spvc_type_get_num_array_dimensions(type);
            int length = dimensions == 0 ? 0 : 1;
            for (int i = 0; i < dimensions; i++) {
                length *= Math.max(1, spvc_type_get_array_dimension(type, i));
            }
            return length;
        }

        void readResources() {
            try (MemoryStack stack = stackPush()) {
                addImages(list(stack, SPVC_RESOURCE_TYPE_SAMPLED_IMAGE), ResourceKind.Texture);
                addImages(list(stack, SPVC_RESOURCE_TYPE_STORAGE_IMAGE), ResourceKind.StorageImage);
                SpvcReflectedResource.Buffer buffers = list(stack, SPVC_RESOURCE_TYPE_STORAGE_BUFFER);
                for (int i = 0; i < buffers.capacity(); i++) {
                    addBuffer(buffers.get(i), ResourceKind.StorageBuffer);
                }
                addScenes(list(stack, SPVC_RESOURCE_TYPE_ACCELERATION_STRUCTURE));
            }
        }

        private void addImages(SpvcReflectedResource.Buffer images, ResourceKind kind) {
            for (int i = 0; i < images.capacity(); i++) {
                SpvcReflectedResource image = images.get(i);
                String name = image.nameString();
                if (isUnsized(spvc_compiler_get_type_handle(compiler, image.type_id()))) {
                    addTextureTable(image, kind);
                    continue;
                }
                Resource resource = resourcesByName.get(name);
                if (resource == null) {
                    long type = spvc_compiler_get_type_handle(compiler, image.type_id());
                    boolean arrayed = spvc_type_get_image_arrayed(type);
                    int viewType;
                    switch (spvc_type_get_image_dimension(type)) {
                        case SpvDim1D:
                            viewType = arrayed ? VK_IMAGE_VIEW_TYPE_1D_ARRAY : VK_IMAGE_VIEW_TYPE_1D;
                            break;
                        case SpvDim3D:
                            viewType = VK_IMAGE_VIEW_TYPE_3D;
                            break;
                        case SpvDimCube:
                            viewType = arrayed ? VK_IMAGE_VIEW_TYPE_CUBE_ARRAY : VK_IMAGE_VIEW_TYPE_CUBE;
                            break;
                        default:
                            viewType = arrayed ? VK_IMAGE_VIEW_TYPE_2D_ARRAY : VK_IMAGE_VIEW_TYPE_2D;
                    }
                    long sampledType = spvc_compiler_get_type_handle(compiler,
                            spvc_type_get_image_sampled_type(type));
                    boolean readOnly = kind == ResourceKind.Texture
                            || spvc_compiler_has_decoration(compiler, image.id(), SpvDecorationNonWritable);
                    resource = new Resource(name, kind, resources.size(), Math.max(1, arrayLength(type)),
                            viewType, spvc_type_get_basetype(sampledType), spvc_type_get_image_is_depth(type),
                            spvc_type_get_image_multisampled(type), readOnly, 0);
                    add(resource);
                }
                resource.stages |= stage.flag;
                bind(image.id(), RESOURCE_SET, resource.binding);
            }
        }

        private boolean isUnsized(long type) {
            return spvc_type_get_num_array_dimensions(type) == 1 && spvc_type_get_array_dimension(type, 0) == 0;
        }

        private void addTextureTable(SpvcReflectedResource image, ResourceKind kind) {
            String name = image.nameString();
            long type = spvc_compiler_get_type_handle(compiler, image.type_id());
            if (!device.bindlessTextures) {
                throw new RendererException("Textures can't be read by number with " + device.deviceName);
            }
            if (kind != ResourceKind.Texture || textureTable != null && !textureTable.name.equals(name)
                    || spvc_type_get_image_dimension(type) != SpvDim2D || spvc_type_get_image_arrayed(type)) {
                throw new RendererException(name + " has no size. Only one array of two-dimensional textures"
                        + " can be without.");
            }
            if (textureTable == null) {
                textureTable = new Resource(name, ResourceKind.TextureTable, 0, 1, VK_IMAGE_VIEW_TYPE_2D,
                        SPVC_BASETYPE_FP32, false, false, true, 0);
                resourcesByName.put(name, textureTable);
                usesTextures = true;
            }
            bind(image.id(), TEXTURE_TABLE_SET, 0);
        }

        private void addBuffer(SpvcReflectedResource block, ResourceKind kind) {
            // GLSL calls it by the name of the block, Slang by the name of the variable, since all its
            // structured buffers have the same type.
            String typeName = spvc_compiler_get_name(compiler, block.base_type_id());
            String name = stage.precompiled ? spvc_compiler_get_name(compiler, block.id()) : typeName;
            if (name == null || name.isEmpty()) {
                name = stage.precompiled ? typeName : block.nameString();
            }
            Resource resource = resourcesByName.get(name);
            if (resource == null) {
                boolean readOnly = kind == ResourceKind.UniformBuffer || isReadOnlyBuffer(block.id());
                resource = new Resource(name, kind, resources.size(), 1, -1, 0, false, false, readOnly,
                        spvc_compiler_get_decoration(compiler, block.id(), SpvDecorationBinding));
                add(resource);
            }
            resource.stages |= stage.flag;
            bind(block.id(), RESOURCE_SET, resource.binding);
        }

        private void addScenes(SpvcReflectedResource.Buffer scenes) {
            for (int i = 0; i < scenes.capacity(); i++) {
                SpvcReflectedResource scene = scenes.get(i);
                Resource resource = resourcesByName.get(scene.nameString());
                if (resource == null) {
                    resource = new Resource(scene.nameString(), ResourceKind.AccelerationStructure,
                            resources.size(), 1, -1, 0, false, false, true, 0);
                    add(resource);
                }
                resource.stages |= stage.flag;
                bind(scene.id(), RESOURCE_SET, resource.binding);
            }
        }

        private boolean isReadOnlyBuffer(int variable) {
            try (MemoryStack stack = stackPush()) {
                PointerBuffer pDecorations = stack.mallocPointer(1);
                PointerBuffer pCount = stack.mallocPointer(1);
                checkSpvc(spvc_compiler_get_buffer_block_decorations(compiler, variable, pDecorations, pCount),
                        context);
                IntBuffer decorations = pCount.get(0) == 0 ? stack.mallocInt(0)
                        : MemoryUtil.memIntBuffer(pDecorations.get(0), (int) pCount.get(0));
                for (int i = 0; i < decorations.remaining(); i++) {
                    if (decorations.get(i) == SpvDecorationNonWritable) {
                        return true;
                    }
                }
                return false;
            }
        }

        private void add(Resource resource) {
            resources.add(resource);
            resourcesByName.put(resource.name, resource);
            usesTextures |= resource.kind == ResourceKind.Texture || resource.kind == ResourceKind.StorageImage;
            usesBuffers |= resource.kind == ResourceKind.UniformBuffer || resource.kind == ResourceKind.StorageBuffer;
            writesStorage |= !resource.readOnly;
        }

        /**
         * Lists the inputs from the previous stage or the outputs to the next one.
         *
         * @param perVertex true if they are arrays with one element for each vertex
         */
        Map<String, Varying> readVaryings(int resourceType, boolean perVertex) {
            Map<String, Varying> result = new LinkedHashMap<>();
            try (MemoryStack stack = stackPush()) {
                SpvcReflectedResource.Buffer variables = list(stack, resourceType);
                for (int i = 0; i < variables.capacity(); i++) {
                    SpvcReflectedResource variable = variables.get(i);
                    long type = spvc_compiler_get_type_handle(compiler, variable.type_id());
                    if (!isBuiltIn(variable)) {
                        int slots = locations(type);
                        int dimensions = spvc_type_get_num_array_dimensions(type);
                        if (perVertex && dimensions > 0
                                && !spvc_compiler_has_decoration(compiler, variable.id(), SpvDecorationPatch)) {
                            // All vertices share the same locations.
                            slots /= Math.max(1, spvc_type_get_array_dimension(type, dimensions - 1));
                        }
                        result.put(variable.nameString(), new Varying(
                                decorationWord(variable.id(), SpvDecorationLocation), slots));
                    }
                }
            }
            return result;
        }

        private boolean isBuiltIn(SpvcReflectedResource variable) {
            return variable.nameString().startsWith("gl_");
        }

        private int locations(long type) {
            int count = Math.max(1, arrayLength(type));
            if (spvc_type_get_basetype(type) == SPVC_BASETYPE_STRUCT) {
                int members = 0;
                for (int i = 0; i < spvc_type_get_num_member_types(type); i++) {
                    members += locations(spvc_compiler_get_type_handle(compiler,
                            spvc_type_get_member_type(type, i)));
                }
                return count * members;
            }
            return count * Math.max(1, spvc_type_get_columns(type));
        }
    }

    private void createLayouts() {
        try (MemoryStack stack = stackPush()) {
            VkDescriptorSetLayoutBinding.Buffer bindings
                    = VkDescriptorSetLayoutBinding.calloc(uniformBlocks.size(), stack);
            for (int i = 0; i < bindings.capacity(); i++) {
                UniformBlock block = uniformBlocks.get(i);
                bindings.get(i).binding(block.binding).descriptorCount(1).stageFlags(block.stages)
                        .descriptorType(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC);
            }
            uniformSetLayout = createSetLayout(stack, bindings);

            bindings = VkDescriptorSetLayoutBinding.calloc(resources.size(), stack);
            for (int i = 0; i < bindings.capacity(); i++) {
                Resource resource = resources.get(i);
                bindings.get(i).binding(resource.binding).descriptorCount(resource.count)
                        .stageFlags(resource.stages).descriptorType(resource.descriptorType());
            }
            resourceSetLayout = createSetLayout(stack, bindings);

            VkPipelineLayoutCreateInfo info = VkPipelineLayoutCreateInfo.calloc(stack).sType$Default()
                    .pSetLayouts(textureTable == null ? stack.longs(uniformSetLayout, resourceSetLayout)
                            : stack.longs(uniformSetLayout, resourceSetLayout, device.textureTableLayout));
            info.setLayoutCount(info.pSetLayouts().remaining());
            LongBuffer pLayout = stack.mallocLong(1);
            VulkanDevice.check(vkCreatePipelineLayout(device.device, info, null, pLayout),
                    "create a pipeline layout");
            pipelineLayout = pLayout.get(0);
        }
    }

    private long createSetLayout(MemoryStack stack, VkDescriptorSetLayoutBinding.Buffer bindings) {
        LongBuffer pLayout = stack.mallocLong(1);
        VulkanDevice.check(vkCreateDescriptorSetLayout(device.device,
                VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default().pBindings(bindings), null, pLayout),
                "create a descriptor set layout");
        return pLayout.get(0);
    }

    private void createModules() {
        try (MemoryStack stack = stackPush()) {
            LongBuffer pModule = stack.mallocLong(1);
            for (Stage stage : stages) {
                VkShaderModuleCreateInfo info = VkShaderModuleCreateInfo.calloc(stack).sType$Default()
                        .pCode(stage.code);
                VulkanDevice.check(vkCreateShaderModule(device.device, info, null, pModule),
                        "create a shader module");
                stage.module = pModule.get(0);
            }
        }
    }

    // Uniform values

    Resource getResource(String name) {
        return resourcesByName.get(name);
    }

    /**
     * Copies the value of a uniform to where the shader reads it. Uniforms that
     * the shader doesn't use are ignored.
     *
     * @param index the position of the uniform in the shader's list
     * @return true if a texture unit changed
     */
    boolean setUniform(int index, Uniform uniform) {
        if (index >= uniforms.length) {
            uniforms = Arrays.copyOf(uniforms, Math.max(index + 1, uniforms.length * 2));
        }
        Binding binding = uniforms[index];
        if (binding == null || binding.uniform != uniform) {
            binding = new Binding(uniform, slots.get(uniform.getName()), resourcesByName.get(uniform.getName()));
            uniforms[index] = binding;
        }
        Object value = uniform.getValue();
        if (binding.slots != null) {
            for (Slot slot : binding.slots) {
                if (uniform.getVarType() == VarType.Matrix4Array && hasMatrices(slot, uniform.getMultiData())) {
                    continue; // parts of a character follow each other, with the same bones
                }
                uniformsDirty = true;
                slot.block.dirty = true;
                write(slot, uniform.getVarType(), value, uniform);
            }
            return false;
        }
        Resource resource = binding.resource;
        if (resource == null || value == null) {
            return false;
        }
        boolean changed = false;
        if (value instanceof RayTracingScene) {
            changed = resource.scene != value;
            resource.scene = (RayTracingScene) value;
        } else if (value instanceof TextureTable) {
            resource.table = (TextureTable) value; // checked before each use
        } else if (value instanceof Integer) {
            int unit = (Integer) value;
            changed = resource.units[0] != unit;
            resource.units[0] = unit;
        } else if (value instanceof IntBuffer) {
            IntBuffer units = (IntBuffer) value;
            int count = Math.min(units.limit(), resource.units.length);
            for (int i = 0; i < count; i++) {
                changed |= resource.units[i] != units.get(i);
                resource.units[i] = units.get(i);
            }
        }
        return changed;
    }

    /** Tests whether the shader already has the value of an array of matrices. */
    private static boolean hasMatrices(Slot slot, FloatBuffer data) {
        if (slot.vectorSize != 4 || slot.columns != 4 || slot.matrixStride != 16 || slot.arrayStride != 64) {
            return false;
        }
        int size = Math.min(data.limit() / 16, slot.arrayLength) * 64;
        return MemoryUtil.memByteBuffer(slot.block.data + slot.offset, size)
                .equals(MemoryUtil.memByteBuffer(MemoryUtil.memAddress(data, 0), size));
    }

    private static void write(Slot slot, VarType type, Object value, Uniform uniform) {
        long dst = slot.block.data + slot.offset;
        switch (type) {
            case Float:
                putNumber(slot, dst, (Float) value);
                break;
            case Int:
                putNumber(slot, dst, (Integer) value);
                break;
            case Boolean:
                putNumber(slot, dst, (Boolean) value ? 1 : 0);
                break;
            case Vector2: {
                Vector2f v = (Vector2f) value;
                putVector(slot, dst, v.x, v.y, 0f, 0f, 2);
                break;
            }
            case Vector3: {
                Vector3f v = (Vector3f) value;
                putVector(slot, dst, v.x, v.y, v.z, 0f, 3);
                break;
            }
            case Vector4:
                if (value instanceof ColorRGBA) {
                    ColorRGBA c = (ColorRGBA) value;
                    putVector(slot, dst, c.r, c.g, c.b, c.a, 4);
                } else if (value instanceof Vector4f) {
                    Vector4f v = (Vector4f) value;
                    putVector(slot, dst, v.x, v.y, v.z, v.w, 4);
                } else {
                    Quaternion q = (Quaternion) value;
                    putVector(slot, dst, q.getX(), q.getY(), q.getZ(), q.getW(), 4);
                }
                break;
            case Matrix3:
                putMatrices(slot, dst, uniform.getMultiData(), 3);
                break;
            case Matrix4:
            case Matrix4Array:
                putMatrices(slot, dst, uniform.getMultiData(), 4);
                break;
            case Matrix3Array:
                putMatrices(slot, dst, uniform.getMultiData(), 3);
                break;
            case IntArray: {
                IntBuffer data = (IntBuffer) value;
                int count = Math.min(data.limit(), Math.max(1, slot.arrayLength));
                for (int i = 0; i < count; i++) {
                    putNumber(slot, dst + (long) i * slot.arrayStride, data.get(i));
                }
                break;
            }
            case FloatArray:
                putVectors(slot, dst, uniform.getMultiData(), 1);
                break;
            case Vector2Array:
                putVectors(slot, dst, uniform.getMultiData(), 2);
                break;
            case Vector3Array:
                putVectors(slot, dst, uniform.getMultiData(), 3);
                break;
            case Vector4Array:
                putVectors(slot, dst, uniform.getMultiData(), 4);
                break;
            default:
                throw new UnsupportedOperationException("Unsupported uniform type: " + type);
        }
    }

    private static void putNumber(Slot slot, long dst, float value) {
        if (slot.baseType == SPVC_BASETYPE_FP32) {
            MemoryUtil.memPutFloat(dst, value);
        } else {
            MemoryUtil.memPutInt(dst, (int) value);
        }
    }

    private static void putNumber(Slot slot, long dst, int value) {
        if (slot.baseType == SPVC_BASETYPE_FP32) {
            MemoryUtil.memPutFloat(dst, value);
        } else {
            MemoryUtil.memPutInt(dst, value);
        }
    }

    /** Never writes more components than the shader declares, so neighbors stay intact. */
    private static void putVector(Slot slot, long dst, float x, float y, float z, float w, int count) {
        int n = Math.min(count, slot.vectorSize);
        putNumber(slot, dst, x);
        if (n > 1) {
            putNumber(slot, dst + 4, y);
        }
        if (n > 2) {
            putNumber(slot, dst + 8, z);
        }
        if (n > 3) {
            putNumber(slot, dst + 12, w);
        }
    }

    private static void putVectors(Slot slot, long dst, FloatBuffer data, int components) {
        int stride = slot.arrayLength > 0 ? slot.arrayStride : 0;
        int count = Math.min(data.limit() / components, Math.max(1, slot.arrayLength));
        int used = Math.min(components, slot.vectorSize);
        if (stride == components * 4 && used == components) {
            MemoryUtil.memCopy(MemoryUtil.memAddress(data, 0), dst, (long) count * stride);
            return;
        }
        for (int i = 0; i < count; i++) {
            for (int c = 0; c < used; c++) {
                MemoryUtil.memPutFloat(dst + (long) i * stride + c * 4L, data.get(i * components + c));
            }
        }
    }

    private static void putMatrices(Slot slot, long dst, FloatBuffer data, int size) {
        int floats = size * size;
        int count = Math.min(data.limit() / floats, Math.max(1, slot.arrayLength));
        boolean packed = slot.matrixStride == size * 4 && slot.columns == size;
        long src = MemoryUtil.memAddress(data, 0);
        for (int i = 0; i < count; i++) {
            long matrix = dst + (long) i * slot.arrayStride;
            if (packed) {
                MemoryUtil.memCopy(src + (long) i * floats * 4, matrix, floats * 4L);
            } else {
                int columns = Math.min(size, slot.columns);
                int rows = Math.min(size, slot.vectorSize);
                for (int c = 0; c < columns; c++) {
                    MemoryUtil.memCopy(src + ((long) i * floats + (long) c * size) * 4,
                            matrix + (long) c * slot.matrixStride, rows * 4L);
                }
            }
        }
    }

    void destroy() {
        for (UniformBlock block : uniformBlocks) {
            MemoryUtil.nmemFree(block.data);
        }
        for (Stage stage : stages) {
            vkDestroyShaderModule(device.device, stage.module, null);
        }
        vkDestroyPipelineLayout(device.device, pipelineLayout, null);
        vkDestroyDescriptorSetLayout(device.device, uniformSetLayout, null);
        vkDestroyDescriptorSetLayout(device.device, resourceSetLayout, null);
    }
}
