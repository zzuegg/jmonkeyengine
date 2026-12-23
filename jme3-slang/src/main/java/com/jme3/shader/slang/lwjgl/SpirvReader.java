/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.shader.slang.lwjgl;

import com.jme3.asset.AssetLoadException;
import com.jme3.shader.UniformBlockLayout;
import com.jme3.shader.UniformBlockLayout.BaseType;
import com.jme3.shader.UniformBlockLayout.Member;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.spvc.Spv;
import org.lwjgl.util.spvc.Spvc;
import org.lwjgl.util.spvc.SpvcBufferRange;
import org.lwjgl.util.spvc.SpvcReflectedResource;

/**
 * Reads the uniform blocks of a SPIR-V module, and translates the module to
 * GLSL for the OpenGL renderer.
 */
final class SpirvReader implements AutoCloseable {

    private static final int[] BUFFER_TYPES = {
        Spvc.SPVC_RESOURCE_TYPE_UNIFORM_BUFFER, Spvc.SPVC_RESOURCE_TYPE_STORAGE_BUFFER
    };
    private static final int[] BOUND_TYPES = {
        Spvc.SPVC_RESOURCE_TYPE_UNIFORM_BUFFER, Spvc.SPVC_RESOURCE_TYPE_STORAGE_BUFFER,
        Spvc.SPVC_RESOURCE_TYPE_SAMPLED_IMAGE, Spvc.SPVC_RESOURCE_TYPE_STORAGE_IMAGE
    };

    private final String name;
    private long context;
    private long compiler;
    private long resources;

    SpirvReader(String name, byte[] module) {
        this.name = name;
        IntBuffer code = MemoryUtil.memAllocInt(module.length / 4);
        code.put(ByteBuffer.wrap(module).order(ByteOrder.nativeOrder()).asIntBuffer()).flip();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer pointer = stack.mallocPointer(1);
            if (Spvc.spvc_context_create(pointer) != Spvc.SPVC_SUCCESS) {
                throw new AssetLoadException("Cannot start SPIRV-Cross");
            }
            context = pointer.get(0);
            check(Spvc.spvc_context_parse_spirv(context, code, code.remaining(), pointer));
            check(Spvc.spvc_context_create_compiler(context, Spvc.SPVC_BACKEND_GLSL,
                    pointer.get(0), Spvc.SPVC_CAPTURE_MODE_TAKE_OWNERSHIP, pointer));
            compiler = pointer.get(0);
            check(Spvc.spvc_compiler_create_shader_resources(compiler, pointer));
            resources = pointer.get(0);
        } catch (RuntimeException ex) {
            close();
            throw ex;
        } finally {
            MemoryUtil.memFree(code);
        }
    }

    @Override
    public void close() {
        if (context != MemoryUtil.NULL) {
            Spvc.spvc_context_destroy(context);
            context = MemoryUtil.NULL;
        }
    }

    /**
     * Tests whether the native library can be loaded.
     *
     * @throws LinkageError if it cannot
     */
    static void checkLibrary() {
        Spvc.getLibrary();
    }

    private void check(int result) {
        if (result != Spvc.SPVC_SUCCESS) {
            throw new AssetLoadException("SPIRV-Cross cannot process " + name + ": "
                    + Spvc.spvc_context_get_last_error_string(context));
        }
    }

    private SpvcReflectedResource.Buffer getResources(int type, MemoryStack stack) {
        PointerBuffer list = stack.mallocPointer(1);
        PointerBuffer count = stack.mallocPointer(1);
        check(Spvc.spvc_resources_get_resource_list_for_type(resources, type, list, count));
        return SpvcReflectedResource.create(list.get(0), (int) count.get(0));
    }

    /**
     * Reads the blocks that hold plain uniforms, with the members that the
     * module uses. A block whose name is that of
     * a material parameter is left out, because the application provides it.
     */
    List<UniformBlockLayout> readUniformBlocks() {
        List<UniformBlockLayout> result = new ArrayList<>();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            if (getResources(Spvc.SPVC_RESOURCE_TYPE_PUSH_CONSTANT, stack).remaining() > 0) {
                throw new AssetLoadException(name + " has push constants or uniform parameters"
                        + " of an entry point. Declare global uniforms instead.");
            }
            PointerBuffer size = stack.mallocPointer(1);
            for (SpvcReflectedResource resource
                    : getResources(Spvc.SPVC_RESOURCE_TYPE_UNIFORM_BUFFER, stack)) {
                String blockName = Spvc.spvc_compiler_get_name(compiler, resource.id());
                if (blockName.startsWith("m_")) {
                    continue;
                }
                long type = Spvc.spvc_compiler_get_type_handle(compiler, resource.base_type_id());
                check(Spvc.spvc_compiler_get_declared_struct_size(compiler, type, size));
                List<Member> members = new ArrayList<>();
                readMembers(type, 0, members);
                BitSet usedOffsets = readUsedOffsets(resource.id(), stack);
                members.removeIf(member -> !usedOffsets.get(member.getOffset()));
                result.add(new UniformBlockLayout(blockName, (int) size.get(0), members));
            }
        }
        return result;
    }

    /**
     * Finds the bytes of a block that the module reads.
     */
    private BitSet readUsedOffsets(int blockId, MemoryStack stack) {
        PointerBuffer list = stack.mallocPointer(1);
        PointerBuffer count = stack.mallocPointer(1);
        check(Spvc.spvc_compiler_get_active_buffer_ranges(compiler, blockId, list, count));
        BitSet result = new BitSet();
        for (SpvcBufferRange range
                : SpvcBufferRange.create(list.get(0), (int) count.get(0))) {
            result.set((int) range.offset(), (int) (range.offset() + range.range()));
        }
        return result;
    }

    private void readMembers(long struct, int structOffset, List<Member> members) {
        int structId = Spvc.spvc_type_get_base_type_id(struct);
        int count = Spvc.spvc_type_get_num_member_types(struct);
        for (int i = 0; i < count; i++) {
            String memberName = Spvc.spvc_compiler_get_member_name(compiler, structId, i);
            int offset = structOffset + memberOffset(struct, i);
            long type = memberType(struct, i);
            if (Spvc.spvc_type_get_basetype(type) != Spvc.SPVC_BASETYPE_STRUCT) {
                members.add(readMember(memberName, struct, i, type, offset));
            } else if (isArrayWrapper(type)) {
                members.add(readMember(memberName, type, 0, memberType(type, 0), offset));
            } else if (Spvc.spvc_type_get_num_array_dimensions(type) == 0) {
                readMembers(type, offset, members);
            }
        }
    }

    /**
     * Slang puts an array that is in a uniform block into a struct of its own.
     */
    private boolean isArrayWrapper(long struct) {
        return Spvc.spvc_type_get_num_member_types(struct) == 1
                && Spvc.spvc_type_get_num_array_dimensions(struct) == 0
                && "data".equals(Spvc.spvc_compiler_get_member_name(compiler,
                        Spvc.spvc_type_get_base_type_id(struct), 0))
                && Spvc.spvc_type_get_num_array_dimensions(memberType(struct, 0)) == 1;
    }

    private long memberType(long struct, int index) {
        return Spvc.spvc_compiler_get_type_handle(compiler,
                Spvc.spvc_type_get_member_type(struct, index));
    }

    private int memberOffset(long struct, int index) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer value = stack.mallocInt(1);
            check(Spvc.spvc_compiler_type_struct_member_offset(compiler, struct, index, value));
            return value.get(0);
        }
    }

    private Member readMember(String memberName, long struct, int index, long type, int offset) {
        int columns = Spvc.spvc_type_get_columns(type);
        int arrayLength = 1;
        int arrayStride = 0;
        int matrixStride = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer value = stack.mallocInt(1);
            if (Spvc.spvc_type_get_num_array_dimensions(type) > 0) {
                arrayLength = Spvc.spvc_type_get_array_dimension(type, 0);
                check(Spvc.spvc_compiler_type_struct_member_array_stride(compiler, struct, index,
                        value));
                arrayStride = value.get(0);
            }
            if (columns > 1) {
                check(Spvc.spvc_compiler_type_struct_member_matrix_stride(compiler, struct, index,
                        value));
                matrixStride = value.get(0);
            }
        }
        BaseType baseType = Spvc.spvc_type_get_basetype(type) == Spvc.SPVC_BASETYPE_FP32
                ? BaseType.Float : BaseType.Int;
        return new Member(memberName, baseType, Spvc.spvc_type_get_vector_size(type), columns,
                arrayLength, offset, arrayStride, matrixStride);
    }

    /**
     * Translates the module to GLSL, without the #version line.
     *
     * @param version the version number, such as 330
     * @param isEs true for GLSL ES
     * @param drawBuffer the color buffer that a fragment shader with one
     *     output draws to
     */
    String translate(int version, boolean isEs, int drawBuffer) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer pointer = stack.mallocPointer(1);
            check(Spvc.spvc_compiler_create_compiler_options(compiler, pointer));
            long options = pointer.get(0);
            check(Spvc.spvc_compiler_options_set_uint(options,
                    Spvc.SPVC_COMPILER_OPTION_GLSL_VERSION, version));
            check(Spvc.spvc_compiler_options_set_bool(options,
                    Spvc.SPVC_COMPILER_OPTION_GLSL_ES, isEs));
            check(Spvc.spvc_compiler_options_set_bool(options,
                    Spvc.SPVC_COMPILER_OPTION_GLSL_ENABLE_420PACK_EXTENSION, false));
            check(Spvc.spvc_compiler_options_set_bool(options,
                    Spvc.SPVC_COMPILER_OPTION_GLSL_ES_DEFAULT_FLOAT_PRECISION_HIGHP, true));
            check(Spvc.spvc_compiler_options_set_bool(options,
                    Spvc.SPVC_COMPILER_OPTION_GLSL_ES_DEFAULT_INT_PRECISION_HIGHP, true));
            check(Spvc.spvc_compiler_install_compiler_options(compiler, options));

            renameInterface(stack);
            if (isEs) {
                moveColorOutput(drawBuffer, stack);
            }
            List<Integer> buffers = new ArrayList<>();
            List<String> bufferNames = new ArrayList<>();
            for (int type : BUFFER_TYPES) {
                for (SpvcReflectedResource resource : getResources(type, stack)) {
                    String bufferName = Spvc.spvc_compiler_get_name(compiler, resource.id());
                    buffers.add(resource.id());
                    bufferNames.add(bufferName);
                    // The block itself takes over the name of the variable.
                    Spvc.spvc_compiler_set_name(compiler, resource.id(), bufferName + "_block");
                }
            }
            for (int type : BOUND_TYPES) {
                for (SpvcReflectedResource resource : getResources(type, stack)) {
                    // The renderer binds resources by name.
                    Spvc.spvc_compiler_unset_decoration(compiler, resource.id(),
                            Spv.SpvDecorationBinding);
                    Spvc.spvc_compiler_unset_decoration(compiler, resource.id(),
                            Spv.SpvDecorationDescriptorSet);
                }
            }

            check(Spvc.spvc_compiler_compile(compiler, pointer));
            String source = MemoryUtil.memUTF8(pointer.get(0));
            for (int i = 0; i < buffers.size(); i++) {
                String declared = Spvc.spvc_compiler_get_remapped_declared_block_name(compiler,
                        buffers.get(i));
                Pattern pattern = Pattern.compile("((?:uniform|buffer) )"
                        + Pattern.quote(declared) + "(\\s*\\{)");
                source = pattern.matcher(source).replaceFirst(
                        "$1" + Matcher.quoteReplacement(bufferNames.get(i)) + "$2");
            }
            return source.substring(source.indexOf('\n') + 1);
        }
    }

    /**
     * Gives the values that pass between two stages names that depend on their
     * location only, because older GLSL versions connect them by name.
     */
    private void renameInterface(MemoryStack stack) {
        int model = Spvc.spvc_compiler_get_execution_model(compiler);
        if (model != Spv.SpvExecutionModelVertex && model != Spv.SpvExecutionModelGLCompute) {
            renameByLocation(Spvc.SPVC_RESOURCE_TYPE_STAGE_INPUT, stack);
        }
        if (model != Spv.SpvExecutionModelFragment) {
            renameByLocation(Spvc.SPVC_RESOURCE_TYPE_STAGE_OUTPUT, stack);
        }
    }

    /**
     * Moves the only output of a fragment shader to a color buffer. OpenGL ES
     * can only draw to a color buffer from the output with the same number.
     */
    private void moveColorOutput(int drawBuffer, MemoryStack stack) {
        if (Spvc.spvc_compiler_get_execution_model(compiler) != Spv.SpvExecutionModelFragment) {
            return;
        }
        SpvcReflectedResource.Buffer outputs
                = getResources(Spvc.SPVC_RESOURCE_TYPE_STAGE_OUTPUT, stack);
        if (outputs.remaining() == 1) {
            Spvc.spvc_compiler_set_decoration(compiler, outputs.get(0).id(),
                    Spv.SpvDecorationLocation, drawBuffer);
        }
    }

    private void renameByLocation(int resourceType, MemoryStack stack) {
        for (SpvcReflectedResource resource : getResources(resourceType, stack)) {
            int location = Spvc.spvc_compiler_get_decoration(compiler, resource.id(),
                    Spv.SpvDecorationLocation);
            Spvc.spvc_compiler_set_name(compiler, resource.id(), "stageValue" + location);
        }
    }
}
