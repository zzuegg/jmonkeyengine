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

import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.raytracing.RayTracingMesh;
import com.jme3.raytracing.RayTracingScene;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.renderer.PixelReader;
import com.jme3.renderer.RenderContext;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.RendererException;
import com.jme3.renderer.Statistics;
import com.jme3.renderer.TextureUnitException;
import com.jme3.renderer.opengl.GLFence;
import com.jme3.renderer.opengl.TextureUtil;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.shader.Shader.ShaderType;
import com.jme3.shader.ShaderBufferBlock;
import com.jme3.shader.Uniform;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.shader.bufferobject.BufferRegion;
import com.jme3.shader.bufferobject.DirtyRegionsIterator;
import com.jme3.shader.slang.SlangKey;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.RenderBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.TextureImage;
import com.jme3.texture.TextureTable;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.IntMap;
import com.jme3.util.ListMap;
import com.jme3.util.MipMapGenerator;
import com.jme3.util.NativeObject;
import com.jme3.util.NativeObjectManager;
import java.io.File;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkBufferCopy;
import org.lwjgl.vulkan.VkBufferImageCopy;
import org.lwjgl.vulkan.VkClearAttachment;
import org.lwjgl.vulkan.VkClearColorValue;
import org.lwjgl.vulkan.VkClearDepthStencilValue;
import org.lwjgl.vulkan.VkClearRect;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDebugUtilsLabelEXT;
import org.lwjgl.vulkan.VkDescriptorBufferInfo;
import org.lwjgl.vulkan.VkDescriptorImageInfo;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkImageCopy;
import org.lwjgl.vulkan.VkImageResolve;
import org.lwjgl.vulkan.VkImageSubresourceRange;
import org.lwjgl.vulkan.VkQueryPoolCreateInfo;
import org.lwjgl.vulkan.VkRect2D;
import org.lwjgl.vulkan.VkRenderingAttachmentInfo;
import org.lwjgl.vulkan.VkRenderingInfo;
import org.lwjgl.vulkan.VkSamplerCreateInfo;
import org.lwjgl.vulkan.VkViewport;
import org.lwjgl.vulkan.VkWriteDescriptorSet;
import org.lwjgl.vulkan.VkWriteDescriptorSetAccelerationStructureKHR;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.util.spvc.Spvc.SPVC_BASETYPE_INT32;
import static org.lwjgl.util.spvc.Spvc.SPVC_BASETYPE_UINT32;
import static org.lwjgl.vulkan.EXTMeshShader.vkCmdDrawMeshTasksIndirectEXT;
import static org.lwjgl.vulkan.EXTDebugUtils.vkCmdBeginDebugUtilsLabelEXT;
import static org.lwjgl.vulkan.EXTDebugUtils.vkCmdEndDebugUtilsLabelEXT;
import static org.lwjgl.vulkan.KHRRayTracingPipeline.VK_PIPELINE_BIND_POINT_RAY_TRACING_KHR;
import static org.lwjgl.vulkan.VK13.*;

/**
 * Renders with Vulkan 1.3.
 * <p>
 * The renderer behaves like the OpenGL one, so existing scenes, materials and
 * post-processing filters work unchanged. Images are stored bottom row first and
 * shaders write OpenGL clip coordinates. The picture is only turned over when it
 * is shown in the window.
 * <p>
 * A render pass begins lazily with the first draw, because by then all clears and
 * image transitions that belong before it are known.
 */
public final class VulkanRenderer implements Renderer {

    private static final Logger logger = Logger.getLogger(VulkanRenderer.class.getName());
    private static final int UNITS = RenderContext.maxTextureUnits;
    private static final Mesh NO_ATTRIBUTES = new Mesh();
    /** The number of timestamps in each query pool. */
    private static final int QUERY_COUNT = 256;
    /** Where the integer values start in the buffer for missing attributes. */
    private static final int DEFAULT_INTEGERS = 64;
    /** How many steps each mipmap level has when it fades in. */
    private static final int LOD_STEPS = 8;

    /** A vertex or index buffer on the GPU. */
    private static final class GeometryBuffer {
        final VulkanBuffer buffer;
        final int indexType;
        /** True if the GPU can't read the components as floats itself. */
        final boolean needsFloats;
        /** Attributes as 32-bit floats or integers, created when a shader can't read the original. */
        final Map<Integer, VulkanBuffer> converted = new HashMap<>(2);

        GeometryBuffer(VulkanBuffer buffer, int indexType, boolean needsFloats) {
            this.buffer = buffer;
            this.indexType = indexType;
            this.needsFloats = needsFloats;
        }

        /** Keeps the main buffer for later data, because this one was replaced and not deleted. */
        void recycle(VulkanBufferPool pool) {
            pool.recycle(buffer);
            destroyConverted();
        }

        void destroy() {
            buffer.destroy();
            destroyConverted();
        }

        private void destroyConverted() {
            for (VulkanBuffer copy : converted.values()) {
                copy.destroy();
            }
        }
    }

    private final VulkanSurface window;
    private final Statistics statistics = new Statistics();
    private final EnumSet<Caps> caps = EnumSet.noneOf(Caps.class);
    private final EnumMap<Limits, Integer> limits = new EnumMap<>(Limits.class);
    private final NativeObjectManager objects = new NativeObjectManager();

    private VulkanDevice device;
    private VulkanCommands commands;
    private VulkanSwapchain swapchain;
    private VulkanPipelines pipelines;
    private VulkanDescriptors descriptors;
    private VulkanBufferPool bufferPool;
    private VulkanShaderCompiler compiler;
    private boolean debug;
    private File cacheFolder;

    private int nextId = 1;
    private final IntMap<VulkanImage> images = new IntMap<>();
    private final IntMap<GeometryBuffer> geometryBuffers = new IntMap<>();
    private final IntMap<VulkanBuffer> bufferObjects = new IntMap<>();
    private final IntMap<VulkanProgram> programs = new IntMap<>();
    private final IntMap<VulkanTarget> targets = new IntMap<>();
    private final Map<Integer, Long> samplers = new HashMap<>();
    private final Map<Integer, VulkanImage> placeholders = new HashMap<>();
    private VulkanBuffer defaultAttributes;
    private VulkanBuffer emptyBuffer;
    private VulkanRayTracing rayTracing;
    private final IntMap<VulkanRayTracing.Structure> meshStructures = new IntMap<>();
    private final IntMap<VulkanRayTracing.Structure> sceneStructures = new IntMap<>();
    private final IntMap<VulkanTextureTable> textureTables = new IntMap<>();
    /** For shaders that read a texture table without having got one. */
    private final TextureTable emptyTextureTable = new TextureTable();
    /** The set for the current draw call. */
    private long textureTableSet;
    private long recordedTextureTableSet;
    private final BiPredicate<RayTracingMesh, VulkanRayTracing.Structure> structureCheck = this::isCurrent;
    private final VulkanRayTracing.Triangles triangles = new VulkanRayTracing.Triangles();

    // Render state as set by the engine
    private final ColorRGBA backgroundColor = new ColorRGBA(0, 0, 0, 0);
    private boolean depthTest;
    private boolean depthWrite = true;
    private int depthCompare = VK_COMPARE_OP_LESS;
    private int cullMode = VK_CULL_MODE_NONE;
    private boolean polyOffset;
    private float polyOffsetFactor;
    private float polyOffsetUnits;
    private float lineWidth = 1f;
    private boolean stencilTest;
    /** For each side: fail, depth fail and pass operation, compare function, reference and mask. */
    private final int[] stencil = new int[12];
    private int viewportX;
    private int viewportY;
    private int viewportWidth;
    private int viewportHeight;
    private float depthRangeStart;
    private float depthRangeEnd = 1f;
    private boolean reversedDepth;
    private boolean clipEnabled;
    private int clipX;
    private int clipY;
    private int clipWidth;
    private int clipHeight;
    private boolean alphaToCoverage;
    private int defaultAnisotropicFilter = 1;
    /** In steps of 1 / {@link #LOD_STEPS}. */
    private int textureLodBias;
    private boolean linearizeSrgbImages;
    private boolean mainFrameBufferSrgb;

    // Bound objects
    private Shader boundShader;
    private VulkanProgram program;
    private final VulkanImage[] boundImages = new VulkanImage[UNITS];
    private final int[] boundSamplers = new int[UNITS];
    private final TextureImage[] boundStorageImages = new TextureImage[UNITS];
    private final BufferObject[] boundUniformBuffers = new BufferObject[UNITS * 2];
    private final BufferObject[] boundStorageBuffers = new BufferObject[UNITS * 2];
    private FrameBuffer currentFrameBuffer;
    private FrameBuffer mainOverride;
    /** The target of the current framebuffer, or null if it has to be looked up. */
    private VulkanTarget target;
    private VulkanTarget mainTarget;

    // What was recorded in the current command buffer
    private boolean rendering;
    private VulkanImage.Use renderingDepthUse;
    private boolean storageWritten;
    /** True if the current pass used buffers that a shader may write later. */
    private boolean buffersRead;
    /** The same for everything before the current pass, since the last barrier. */
    private boolean buffersReadBefore;
    private boolean dynamicStateDirty = true;
    private boolean pipelineDirty = true;
    private boolean resourcesDirty = true;
    private long recordedPipeline;
    private VulkanProgram recordedProgram;
    private int recordedTopology = -1;
    private final VulkanPipelines.Key pipelineKey = new VulkanPipelines.Key();
    private final VulkanDescriptors.Key descriptorKey = new VulkanDescriptors.Key();
    private final long[] vertexHandles = new long[VulkanPipelines.Key.MAX_INPUTS];
    private final long[] vertexOffsets = new long[VulkanPipelines.Key.MAX_INPUTS];
    private final long[] recordedVertexHandles = new long[VulkanPipelines.Key.MAX_INPUTS];
    private final long[] recordedVertexOffsets = new long[VulkanPipelines.Key.MAX_INPUTS];
    private int recordedVertexCount;
    private long recordedIndexBuffer;
    private VulkanImage[] usedImages = new VulkanImage[32];
    private VulkanImage.Use[] imageUses = new VulkanImage.Use[32];
    private int usedImageCount;
    private int recordedIndexType;

    private final List<Long> queryPools = new ArrayList<>();
    /** The readers that have buffers. */
    private final Set<VulkanPixelReader> pixelReaders = new HashSet<>();
    private int nextQuery;
    private int activeQuery = -1;

    /**
     * Creates a renderer. The device is created by {@link #initialize()}.
     *
     * @param window the window to render to, or {@link VulkanSurface#headless}
     */
    public VulkanRenderer(VulkanSurface window) {
        this.window = window;
    }

    /**
     * Turns the Vulkan validation layer on or off. Must be called before
     * {@link #initialize()}.
     *
     * @param debug true to report wrong use of Vulkan
     */
    public void setDebugEnabled(boolean debug) {
        this.debug = debug;
    }

    /**
     * Chooses where compiled shaders and pipelines are kept for the next run. Must
     * be called before {@link #initialize()}.
     *
     * @param folder the folder, or null to keep nothing, which is the default
     */
    public void setCacheFolder(File folder) {
        this.cacheFolder = folder;
    }

    @Override
    public void initialize() {
        if (device != null) {
            return;
        }
        device = new VulkanDevice(window, debug);
        commands = new VulkanCommands(device);
        VulkanCache cache = new VulkanCache(cacheFolder);
        pipelines = new VulkanPipelines(device, cache);
        descriptors = new VulkanDescriptors(device);
        bufferPool = new VulkanBufferPool(device);
        compiler = new VulkanShaderCompiler(cache);
        rayTracing = new VulkanRayTracing(device, commands);
        swapchain = device.surface == 0L ? null : new VulkanSwapchain(device, window);
        loadCapabilities();

        // Attributes missing from a mesh read as (0, 0, 0, 1) in every matrix column.
        defaultAttributes = new VulkanBuffer(device, DEFAULT_INTEGERS * 2, VK_BUFFER_USAGE_VERTEX_BUFFER_BIT,
                VulkanBuffer.Memory.Upload);
        MemoryUtil.memSet(defaultAttributes.address, 0, defaultAttributes.size);
        for (int i = 12; i < DEFAULT_INTEGERS; i += 16) {
            MemoryUtil.memPutFloat(defaultAttributes.address + i, 1f);
            MemoryUtil.memPutInt(defaultAttributes.address + DEFAULT_INTEGERS + i, 1);
        }
        emptyBuffer = new VulkanBuffer(device, 65536, VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT
                | VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, VulkanBuffer.Memory.Upload);
        MemoryUtil.memSet(emptyBuffer.address, 0, emptyBuffer.size);
        resetState();
        forgetRecordedState();
        logger.log(Level.INFO, "Vulkan Renderer Information\n * Device: {0}\n * Vulkan Version: {1}",
                new Object[]{device.deviceName, VulkanDevice.versionString(device.apiVersion)});
    }

    private void loadCapabilities() {
        caps.clear();
        limits.clear();
        caps.addAll(EnumSet.of(Caps.Vulkan, Caps.SpirV, Caps.ComputeShader,
                Caps.OpenGL20, Caps.OpenGL21, Caps.OpenGL30, Caps.OpenGL31, Caps.OpenGL32, Caps.OpenGL33,
                Caps.OpenGL40, Caps.OpenGL41, Caps.OpenGL42, Caps.OpenGL43, Caps.OpenGL44, Caps.OpenGL45,
                Caps.GLSL100, Caps.GLSL110, Caps.GLSL120, Caps.GLSL130, Caps.GLSL140, Caps.GLSL150,
                Caps.GLSL330, Caps.GLSL400, Caps.GLSL410, Caps.GLSL420, Caps.GLSL430, Caps.GLSL440,
                Caps.GLSL450));
        caps.addAll(EnumSet.of(Caps.CoreProfile, Caps.VertexTextureFetch, Caps.TextureBuffer,
                Caps.FloatTexture, Caps.IntegerTexture, Caps.DepthTexture,
                Caps.Depth24, Caps.FloatDepthBuffer, Caps.PackedDepthStencilBuffer,
                Caps.PackedFloatTexture, Caps.PackedFloatColorBuffer, Caps.SharedExponentTexture,
                Caps.FloatColorBuffer, Caps.VertexBufferArray, Caps.NonPowerOfTwoTextures,
                Caps.TextureArray, Caps.FrameBuffer, Caps.FrameBufferBlit, Caps.FrameBufferMultisample,
                Caps.TextureMultisample, Caps.FrameBufferMRT, Caps.Multisample, Caps.MeshInstancing,
                Caps.IntegerIndexBuffer, Caps.Srgb, Caps.SeamlessCubemap, Caps.UniformBufferObject,
                Caps.ShaderStorageBufferObject, Caps.UnpackRowLength, Caps.TextureLevelStreaming));
        caps.addAll(EnumSet.of(Caps.HalfFloatTexture, Caps.HalfFloatTextureFilter, Caps.TextureShadowCompare,
                Caps.Rgba8, Caps.Depth32, Caps.ReversedDepth, Caps.SrgbWriteControl,
                Caps.FloatColorBufferR, Caps.FloatColorBufferRG, Caps.FloatColorBufferRGB,
                Caps.FloatColorBufferRGBA, Caps.HalfFloatColorBufferR, Caps.HalfFloatColorBufferRG,
                Caps.HalfFloatColorBufferRGB, Caps.HalfFloatColorBufferRGBA));
        if (device.supportsImage(VK_FORMAT_R32G32B32A32_SFLOAT,
                VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT)) {
            caps.add(Caps.FloatTextureFilter);
        }
        if (device.geometryShader) {
            caps.add(Caps.GeometryShader);
        }
        if (device.tessellationShader) {
            caps.add(Caps.TesselationShader);
        }
        if (device.textureCompressionBC) {
            caps.addAll(EnumSet.of(Caps.TextureCompressionS3TC, Caps.TextureCompressionBPTC,
                    Caps.TextureCompressionRGTC));
        }
        if (device.textureCompressionETC2) {
            caps.addAll(EnumSet.of(Caps.TextureCompressionETC2, Caps.TextureCompressionETC1));
        }
        if (device.textureCompressionASTC) {
            caps.add(Caps.TextureCompressionASTC);
        }
        if (device.timestampPeriod > 0f) {
            caps.add(Caps.GpuTimerQuery);
        }
        if (device.rayQuery) {
            caps.add(Caps.RayQuery);
        }
        if (device.meshShader) {
            caps.add(Caps.MeshShader);
        }
        if (device.rayTracingPipeline) {
            caps.add(Caps.RayTracingPipeline);
        }
        if (device.bindlessTextures) {
            caps.add(Caps.BindlessTexture);
        }
        if (device.samplerAnisotropy) {
            caps.add(Caps.TextureFilterAnisotropic);
        }

        if (linearizeSrgbImages) {
            caps.add(Caps.LinearizedTextures);
        }
        if (SlangKey.isSupported(caps)) {
            caps.add(Caps.Slang);
        }

        int colorSamples = Integer.highestOneBit(device.colorSampleCounts);
        int depthSamples = Integer.highestOneBit(device.depthSampleCounts);
        int uniformBuffers = Math.min(boundUniformBuffers.length, device.maxPerStageDescriptorUniformBuffers);
        int storageBuffers = Math.min(boundStorageBuffers.length, device.maxPerStageDescriptorStorageBuffers);
        int attachments = Math.min(pipelineKey.colorFormats.length, device.maxColorAttachments);
        limits.put(Limits.TextureAnisotropy, device.samplerAnisotropy ? (int) device.maxSamplerAnisotropy : 1);
        limits.put(Limits.VertexTextureUnits, device.maxPerStageDescriptorSamplers);
        limits.put(Limits.FragmentTextureUnits, device.maxPerStageDescriptorSamplers);
        limits.put(Limits.VertexUniformVectors, device.maxUniformBufferRange / 16);
        limits.put(Limits.FragmentUniformVectors, device.maxUniformBufferRange / 16);
        limits.put(Limits.VertexAttributes, device.maxVertexInputAttributes);
        limits.put(Limits.TextureSize, device.maxImageDimension2D);
        limits.put(Limits.CubemapSize, device.maxImageDimensionCube);
        limits.put(Limits.RenderBufferSize, device.maxImageDimension2D);
        limits.put(Limits.FrameBufferAttachments, attachments);
        limits.put(Limits.FrameBufferMrtAttachments, attachments);
        limits.put(Limits.FrameBufferSamples, Math.min(colorSamples, depthSamples));
        limits.put(Limits.ColorTextureSamples, colorSamples);
        limits.put(Limits.DepthTextureSamples, depthSamples);
        limits.put(Limits.UniformBufferObjectMaxBlockSize, device.maxUniformBufferRange);
        limits.put(Limits.UniformBufferObjectMaxFragmentBlocks, uniformBuffers);
        limits.put(Limits.UniformBufferObjectMaxGeometryBlocks, uniformBuffers);
        limits.put(Limits.UniformBufferObjectMaxVertexBlocks, uniformBuffers);
        limits.put(Limits.ShaderStorageBufferObjectMaxBlockSize, device.maxStorageBufferRange);
        for (Limits limit : EnumSet.of(Limits.ShaderStorageBufferObjectMaxFragmentBlocks,
                Limits.ShaderStorageBufferObjectMaxVertexBlocks,
                Limits.ShaderStorageBufferObjectMaxGeometryBlocks,
                Limits.ShaderStorageBufferObjectMaxTessControlBlocks,
                Limits.ShaderStorageBufferObjectMaxTessEvaluationBlocks)) {
            limits.put(limit, storageBuffers);
        }
        limits.put(Limits.ShaderStorageBufferObjectMaxComputeBlocks, storageBuffers);
        limits.put(Limits.ShaderStorageBufferObjectMaxCombineBlocks, storageBuffers);
    }

    @Override
    public EnumSet<Caps> getCaps() {
        return caps;
    }

    @Override
    public EnumMap<Limits, Integer> getLimits() {
        return limits;
    }

    @Override
    public int getTextureSamples(Image.Format format, int samples) {
        VulkanFormat gpuFormat = VulkanFormat.of(device, format, false);
        return gpuFormat == null ? 1 : supportedSamples(samples, gpuFormat);
    }

    @Override
    public Statistics getStatistics() {
        return statistics;
    }

    private void resetState() {
        backgroundColor.set(0, 0, 0, 0);
        depthTest = false;
        depthWrite = true;
        depthCompare = VK_COMPARE_OP_LESS;
        reversedDepth = false;
        pipelineKey.reversedDepth = false;
        cullMode = VK_CULL_MODE_NONE;
        polyOffset = false;
        lineWidth = 1f;
        stencilTest = false;
        clipEnabled = false;
        pipelineKey.wireframe = false;
        pipelineKey.colorWrite = true;
        pipelineKey.setBlend(RenderState.DEFAULT);
        boundShader = null;
        program = null;
        Arrays.fill(boundImages, null);
        Arrays.fill(boundStorageImages, null);
        Arrays.fill(boundUniformBuffers, null);
        Arrays.fill(boundStorageBuffers, null);
        dynamicStateDirty = true;
        pipelineDirty = true;
        resourcesDirty = true;
    }

    @Override
    public void invalidateState() {
        flushClears();
        endRendering();
        currentFrameBuffer = null;
        target = null;
        resetState();
    }

    // Frames

    /**
     * Submits the frame and shows it in the window, if there is one. Called by
     * the context in place of a buffer swap.
     */
    public void present() {
        flushClears();
        endRendering();
        if (swapchain != null) {
            swapchain.present(commands, mainTarget().colors.get(0).image);
        } else {
            commands.submit(0L, 0L);
        }
        forgetRecordedState();
    }

    @Override
    public void postFrame() {
        flushClears();
        endRendering();
        objects.deleteUnused(this);
        commands.nextFrame();
        descriptors.nextFrame();
        bufferPool.nextFrame();
        pipelines.saveIfNeeded();
        forgetRecordedState();
    }

    /** Must be called when a new command buffer begins, because it starts without state. */
    private void forgetRecordedState() {
        recordedPipeline = 0L;
        recordedProgram = null;
        recordedTopology = -1;
        recordedVertexCount = 0;
        recordedIndexBuffer = 0L;
        dynamicStateDirty = true;
        pipelineDirty = true;
        resourcesDirty = true;
    }

    @Override
    public void resetGLObjects() {
        cleanup();
        initialize();
    }

    @Override
    public void cleanup() {
        if (device == null) {
            return;
        }
        try {
            endRendering();
            commands.submit(0L, 0L);
        } catch (RendererException exception) {
            // Everything can still be released if the device was lost.
            logger.log(Level.WARNING, "The last commands could not be completed", exception);
        }
        device.waitIdle();
        objects.deleteAllObjects(this);
        for (VulkanPixelReader reader : pixelReaders) {
            reader.destroy();
        }
        pixelReaders.clear();
        currentFrameBuffer = null;
        mainOverride = null;
        target = null;
        rayTracing.destroy();
        if (mainTarget != null) {
            destroyOwnedImages(mainTarget);
            mainTarget = null;
        }
        commands.destroy();
        for (VulkanImage image : placeholders.values()) {
            image.destroy();
        }
        placeholders.clear();
        for (long sampler : samplers.values()) {
            vkDestroySampler(device.device, sampler, null);
        }
        samplers.clear();
        for (long pool : queryPools) {
            vkDestroyQueryPool(device.device, pool, null);
        }
        queryPools.clear();
        nextQuery = 0;
        activeQuery = -1;
        defaultAttributes.destroy();
        emptyBuffer.destroy();
        descriptors.destroy();
        bufferPool.destroy();
        pipelines.destroy();
        compiler.destroy();
        if (swapchain != null) {
            swapchain.destroy();
            swapchain = null;
        }
        device.destroy();
        device = null;
        statistics.clearMemory();
        resetState();
    }

    // Render state

    @Override
    public void setBackgroundColor(ColorRGBA color) {
        backgroundColor.set(color);
    }

    @Override
    public void setReversedDepth(boolean reversed) {
        if (reversed != reversedDepth) {
            reversedDepth = reversed;
            pipelineKey.reversedDepth = reversed;
            pipelineDirty = true;
            dynamicStateDirty = true;
        }
    }

    @Override
    public void setDepthRange(float start, float end) {
        if (start != depthRangeStart || end != depthRangeEnd) {
            depthRangeStart = start;
            depthRangeEnd = end;
            dynamicStateDirty = true;
        }
    }

    @Override
    public void setViewPort(int x, int y, int width, int height) {
        if (x != viewportX || y != viewportY || width != viewportWidth || height != viewportHeight) {
            viewportX = x;
            viewportY = y;
            viewportWidth = width;
            viewportHeight = height;
            dynamicStateDirty = true;
        }
    }

    @Override
    public void setClipRect(int x, int y, int width, int height) {
        if (!clipEnabled || x != clipX || y != clipY || width != clipWidth || height != clipHeight) {
            clipEnabled = true;
            clipX = x;
            clipY = y;
            clipWidth = width;
            clipHeight = height;
            dynamicStateDirty = true;
        }
    }

    @Override
    public void clearClipRect() {
        if (clipEnabled) {
            clipEnabled = false;
            dynamicStateDirty = true;
        }
    }

    @Override
    public void applyRenderState(RenderState state) {
        if (pipelineKey.wireframe != state.isWireframe() || pipelineKey.colorWrite != state.isColorWrite()) {
            pipelineKey.wireframe = state.isWireframe();
            pipelineKey.colorWrite = state.isColorWrite();
            pipelineDirty = true;
        }
        int oldBlend = blendBits();
        pipelineKey.setBlend(state);
        pipelineDirty |= oldBlend != blendBits();

        int cull = cullMode(state.getFaceCullMode());
        int compare = state.isDepthTest() ? compareOp(state.getDepthFunc()) : depthCompare;
        if (cull != cullMode || compare != depthCompare || depthTest != state.isDepthTest()
                || depthWrite != state.isDepthWrite() || lineWidth != state.getLineWidth()
                || stencilTest != state.isStencilTest() || polyOffset != state.isPolyOffset()
                || polyOffset && (polyOffsetFactor != state.getPolyOffsetFactor()
                || polyOffsetUnits != state.getPolyOffsetUnits())) {
            cullMode = cull;
            depthCompare = compare;
            depthTest = state.isDepthTest();
            depthWrite = state.isDepthWrite();
            lineWidth = state.getLineWidth();
            stencilTest = state.isStencilTest();
            polyOffset = state.isPolyOffset();
            polyOffsetFactor = state.getPolyOffsetFactor();
            polyOffsetUnits = state.getPolyOffsetUnits();
            dynamicStateDirty = true;
        }
        if (stencilTest) {
            setStencil(0, stencilOp(state.getFrontStencilStencilFailOperation()));
            setStencil(1, stencilOp(state.getFrontStencilDepthFailOperation()));
            setStencil(2, stencilOp(state.getFrontStencilDepthPassOperation()));
            setStencil(3, compareOp(state.getFrontStencilFunction()));
            setStencil(4, state.getFrontStencilReference());
            setStencil(5, state.getFrontStencilMask());
            setStencil(6, stencilOp(state.getBackStencilStencilFailOperation()));
            setStencil(7, stencilOp(state.getBackStencilDepthFailOperation()));
            setStencil(8, stencilOp(state.getBackStencilDepthPassOperation()));
            setStencil(9, compareOp(state.getBackStencilFunction()));
            setStencil(10, state.getBackStencilReference());
            setStencil(11, state.getBackStencilMask());
        }
    }

    private int blendBits() {
        return pipelineKey.srcColor | pipelineKey.dstColor << 5 | pipelineKey.srcAlpha << 10
                | pipelineKey.dstAlpha << 15 | pipelineKey.colorOp << 20 | pipelineKey.alphaOp << 23
                | (pipelineKey.blend ? 1 << 26 : 0);
    }

    private void setStencil(int index, int value) {
        if (stencil[index] != value) {
            stencil[index] = value;
            dynamicStateDirty = true;
        }
    }

    private static int cullMode(RenderState.FaceCullMode mode) {
        switch (mode) {
            case Off:
                return VK_CULL_MODE_NONE;
            case Front:
                return VK_CULL_MODE_FRONT_BIT;
            case Back:
                return VK_CULL_MODE_BACK_BIT;
            case FrontAndBack:
                return VK_CULL_MODE_FRONT_AND_BACK;
            default:
                throw new UnsupportedOperationException("Unrecognized face cull mode: " + mode);
        }
    }

    private static int stencilOp(RenderState.StencilOperation op) {
        switch (op) {
            case Keep:
                return VK_STENCIL_OP_KEEP;
            case Zero:
                return VK_STENCIL_OP_ZERO;
            case Replace:
                return VK_STENCIL_OP_REPLACE;
            case Increment:
                return VK_STENCIL_OP_INCREMENT_AND_CLAMP;
            case IncrementWrap:
                return VK_STENCIL_OP_INCREMENT_AND_WRAP;
            case Decrement:
                return VK_STENCIL_OP_DECREMENT_AND_CLAMP;
            case DecrementWrap:
                return VK_STENCIL_OP_DECREMENT_AND_WRAP;
            case Invert:
                return VK_STENCIL_OP_INVERT;
            default:
                throw new UnsupportedOperationException("Unrecognized stencil operation: " + op);
        }
    }

    private static int compareOp(RenderState.TestFunction func) {
        switch (func) {
            case Never:
                return VK_COMPARE_OP_NEVER;
            case Less:
                return VK_COMPARE_OP_LESS;
            case LessOrEqual:
                return VK_COMPARE_OP_LESS_OR_EQUAL;
            case Greater:
                return VK_COMPARE_OP_GREATER;
            case GreaterOrEqual:
                return VK_COMPARE_OP_GREATER_OR_EQUAL;
            case Equal:
                return VK_COMPARE_OP_EQUAL;
            case NotEqual:
                return VK_COMPARE_OP_NOT_EQUAL;
            case Always:
                return VK_COMPARE_OP_ALWAYS;
            default:
                throw new UnsupportedOperationException("Unrecognized test function: " + func);
        }
    }

    private static int mirror(int compareOp) {
        switch (compareOp) {
            case VK_COMPARE_OP_LESS:
                return VK_COMPARE_OP_GREATER;
            case VK_COMPARE_OP_LESS_OR_EQUAL:
                return VK_COMPARE_OP_GREATER_OR_EQUAL;
            case VK_COMPARE_OP_GREATER:
                return VK_COMPARE_OP_LESS;
            case VK_COMPARE_OP_GREATER_OR_EQUAL:
                return VK_COMPARE_OP_LESS_OR_EQUAL;
            default:
                return compareOp;
        }
    }

    private void recordDynamicState(VkCommandBuffer cmd) {
        if (!dynamicStateDirty) {
            return;
        }
        dynamicStateDirty = false;
        try (MemoryStack stack = stackPush()) {
            vkCmdSetViewport(cmd, 0, VkViewport.calloc(1, stack)
                    .x(viewportX).y(viewportY).width(Math.max(1, viewportWidth))
                    .height(Math.max(1, viewportHeight))
                    .minDepth(reversedDepth ? 1f - depthRangeEnd : depthRangeStart)
                    .maxDepth(reversedDepth ? 1f - depthRangeStart : depthRangeEnd));
            VkRect2D.Buffer scissor = VkRect2D.calloc(1, stack);
            fillClipRect(scissor.get(0));
            vkCmdSetScissor(cmd, 0, scissor);
        }
        vkCmdSetCullMode(cmd, cullMode);
        vkCmdSetLineWidth(cmd, device.wideLines ? FastMath.clamp(lineWidth, 1f, device.maxLineWidth) : 1f);
        vkCmdSetDepthTestEnable(cmd, depthTest);
        vkCmdSetDepthWriteEnable(cmd, depthWrite);
        vkCmdSetDepthCompareOp(cmd, reversedDepth ? mirror(depthCompare) : depthCompare);
        vkCmdSetDepthBiasEnable(cmd, polyOffset);
        float bias = !polyOffset ? 0f : reversedDepth ? -1f : 1f;
        vkCmdSetDepthBias(cmd, bias * polyOffsetUnits, 0f, bias * polyOffsetFactor);
        vkCmdSetStencilTestEnable(cmd, stencilTest);
        for (int i = 0; i < 2; i++) {
            int face = i == 0 ? VK_STENCIL_FACE_FRONT_BIT : VK_STENCIL_FACE_BACK_BIT;
            int base = i * 6;
            vkCmdSetStencilOp(cmd, face, stencil[base], stencil[base + 2], stencil[base + 1], stencil[base + 3]);
            vkCmdSetStencilReference(cmd, face, stencil[base + 4]);
            vkCmdSetStencilCompareMask(cmd, face, stencil[base + 5]);
            vkCmdSetStencilWriteMask(cmd, face, 0xff);
        }
    }

    /** Stores the part of the target that may be drawn to. */
    private void fillClipRect(VkRect2D rect) {
        int x0 = 0;
        int y0 = 0;
        int x1 = target.width;
        int y1 = target.height;
        if (clipEnabled) {
            x0 = clamp(clipX, 0, x1);
            y0 = clamp(clipY, 0, y1);
            x1 = clamp(clipX + clipWidth, x0, x1);
            y1 = clamp(clipY + clipHeight, y0, y1);
        }
        rect.offset().set(x0, y0);
        rect.extent().set(x1 - x0, y1 - y0);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    private boolean isClipped() {
        return clipEnabled && (clipX > 0 || clipY > 0 || clipX + clipWidth < target.width
                || clipY + clipHeight < target.height);
    }

    @Override
    public void clearBuffers(boolean color, boolean depth, boolean stencilBuffer) {
        VulkanTarget t = target();
        color &= !t.colors.isEmpty();
        depth &= t.depth != null;
        stencilBuffer &= t.hasStencil();
        if (!color && !depth && !stencilBuffer) {
            return;
        }
        if (!rendering && !isClipped()) {
            // Clearing at the beginning of a pass is the fastest way.
            if (color) {
                t.clearColor = true;
                t.clearValue[0] = backgroundColor.r;
                t.clearValue[1] = backgroundColor.g;
                t.clearValue[2] = backgroundColor.b;
                t.clearValue[3] = backgroundColor.a;
            }
            if (depth) {
                t.clearDepth = true;
                t.clearDepthValue = reversedDepth ? 0f : 1f;
            }
            t.clearStencil |= stencilBuffer;
            return;
        }
        beginRendering(depth || stencilBuffer);
        try (MemoryStack stack = stackPush()) {
            VkClearRect.Buffer rect = VkClearRect.calloc(1, stack).layerCount(1);
            fillClipRect(rect.get(0).rect());
            if (rect.get(0).rect().extent().width() == 0 || rect.get(0).rect().extent().height() == 0) {
                return;
            }
            int depthAspect = (depth ? VK_IMAGE_ASPECT_DEPTH_BIT : 0)
                    | (stencilBuffer ? VK_IMAGE_ASPECT_STENCIL_BIT : 0);
            int colorCount = color ? t.colors.size() : 0;
            VkClearAttachment.Buffer clears
                    = VkClearAttachment.calloc(colorCount + (depthAspect != 0 ? 1 : 0), stack);
            for (int i = 0; i < colorCount; i++) {
                clears.get(i).aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).colorAttachment(i);
                fillClearColor(clears.get(i).clearValue().color(), t.colors.get(i).image.format,
                        backgroundColor.r, backgroundColor.g, backgroundColor.b, backgroundColor.a);
            }
            if (depthAspect != 0) {
                clears.get(colorCount).aspectMask(depthAspect).clearValue().depthStencil()
                        .set(reversedDepth ? 0f : 1f, 0);
            }
            vkCmdClearAttachments(commands.main(), clears, rect);
        }
    }

    private static void fillClearColor(VkClearColorValue value, VulkanFormat format,
            float r, float g, float b, float a) {
        if (format.isInteger()) {
            value.int32(0, (int) r).int32(1, (int) g).int32(2, (int) b).int32(3, (int) a);
        } else {
            value.float32(0, r).float32(1, g).float32(2, b).float32(3, a);
        }
    }

    // Rendering to targets

    private VulkanTarget target() {
        if (target == null) {
            if (currentFrameBuffer != null && isOutdated(currentFrameBuffer)) {
                updateFrameBuffer(currentFrameBuffer);
            }
            target = currentFrameBuffer == null ? mainTarget() : targets.get(currentFrameBuffer.getId());
        }
        return target;
    }

    /** Returns the target that is shown in the window, at the current size of the window. */
    private VulkanTarget mainTarget() {
        int width = Math.max(1, window.getWidth());
        int height = Math.max(1, window.getHeight());
        if (mainTarget != null && (mainTarget.width != width || mainTarget.height != height)) {
            VulkanTarget old = mainTarget;
            if (target == old) {
                endRendering();
                target = null;
            }
            commands.whenUnused(() -> destroyOwnedImages(old));
            mainTarget = null;
        }
        if (mainTarget == null) {
            mainTarget = new VulkanTarget(width, height);
            VulkanImage color = createImage(VulkanFormat.of(device, Image.Format.RGBA8, true),
                    VK_IMAGE_VIEW_TYPE_2D, width, height, 1, 1, 1, 1, VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT, true);
            mainTarget.colors.add(new VulkanTarget.Attachment(color, null, null, 0, 0, mainFrameBufferSrgb));
            VulkanImage depth = createImage(VulkanFormat.of(device, Image.Format.Depth24Stencil8, false),
                    VK_IMAGE_VIEW_TYPE_2D, width, height, 1, 1, 1, 1,
                    VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT, true);
            mainTarget.depth = new VulkanTarget.Attachment(depth, null, null, 0, 0, false);
        }
        return mainTarget;
    }

    private static void destroyOwnedImages(VulkanTarget t) {
        for (VulkanTarget.Attachment attachment : t.colors) {
            if (attachment.source == null) {
                attachment.image.destroy();
            }
        }
        if (t.depth != null && t.depth.source == null) {
            t.depth.image.destroy();
        }
    }

    private void flushClears() {
        if (target != null && target.hasPendingClear()) {
            beginRendering(target.clearDepth || target.clearStencil);
        }
    }

    /**
     * Makes sure that a render pass is active.
     *
     * @param writesDepth true if the depth buffer will be written
     */
    private void beginRendering(boolean writesDepth) {
        VulkanTarget t = target();
        writesDepth |= t.clearDepth || t.clearStencil;
        VulkanImage.Use depthUse = null;
        if (t.depth != null) {
            VulkanImage.Use current = t.depth.image.getUse(t.depth.level, t.depth.layer);
            boolean sampled = current == VulkanImage.Use.Feedback
                    || current == VulkanImage.Use.DepthReadOnly && !writesDepth;
            depthUse = sampled ? current : VulkanImage.Use.DepthAttachment;
        }
        if (rendering) {
            if (depthUse == renderingDepthUse) {
                return;
            }
            endRendering();
        }
        renderingDepthUse = depthUse;
        flushStorageBarrier(program != null && program.writesStorage);

        for (int i = 0; i < t.colors.size(); i++) {
            VulkanTarget.Attachment a = t.colors.get(i);
            boolean feedback = a.image.getUse(a.level, a.layer) == VulkanImage.Use.Feedback;
            commands.transition(a.image, a.level, 1, a.layer, 1,
                    feedback ? VulkanImage.Use.Feedback : VulkanImage.Use.ColorAttachment,
                    t.clearColor && !feedback);
        }
        if (t.depth != null) {
            commands.transition(t.depth.image, t.depth.level, 1, t.depth.layer, 1, depthUse,
                    t.clearDepth && (t.clearStencil || !t.hasStencil())
                    && depthUse == VulkanImage.Use.DepthAttachment);
        }
        commands.flushBarriers();

        try (MemoryStack stack = stackPush()) {
            VkRenderingInfo info = VkRenderingInfo.calloc(stack).sType$Default().layerCount(1);
            info.renderArea().extent().set(t.width, t.height);
            if (!t.colors.isEmpty()) {
                VkRenderingAttachmentInfo.Buffer colors = VkRenderingAttachmentInfo.calloc(t.colors.size(), stack);
                for (int i = 0; i < t.colors.size(); i++) {
                    VulkanTarget.Attachment a = t.colors.get(i);
                    VkRenderingAttachmentInfo color = colors.get(i).sType$Default().imageView(a.view())
                            .imageLayout(a.image.getUse(a.level, a.layer).layout)
                            .loadOp(t.clearColor ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD)
                            .storeOp(VK_ATTACHMENT_STORE_OP_STORE);
                    fillClearColor(color.clearValue().color(), a.image.format,
                            t.clearValue[0], t.clearValue[1], t.clearValue[2], t.clearValue[3]);
                }
                info.pColorAttachments(colors);
            }
            if (t.depth != null) {
                info.pDepthAttachment(depthInfo(stack, t, depthUse, t.clearDepth));
                if (t.hasStencil()) {
                    info.pStencilAttachment(depthInfo(stack, t, depthUse, t.clearStencil));
                }
            }
            vkCmdBeginRendering(commands.main(), info);
        }
        t.clearColor = false;
        t.clearDepth = false;
        t.clearStencil = false;
        rendering = true;
    }

    private static VkRenderingAttachmentInfo depthInfo(MemoryStack stack, VulkanTarget t, VulkanImage.Use use,
            boolean clear) {
        VkRenderingAttachmentInfo info = VkRenderingAttachmentInfo.calloc(stack).sType$Default()
                .imageView(t.depth.view()).imageLayout(use.layout)
                .loadOp(clear ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD)
                .storeOp(use == VulkanImage.Use.DepthReadOnly
                        ? VK_ATTACHMENT_STORE_OP_NONE : VK_ATTACHMENT_STORE_OP_STORE);
        info.clearValue().depthStencil().set(t.clearDepthValue, 0);
        return info;
    }

    private void endRendering() {
        if (rendering) {
            vkCmdEndRendering(commands.main());
            rendering = false;
        }
        buffersReadBefore |= buffersRead;
        buffersRead = false;
    }

    /** Makes the results of shader writes to buffers and images visible to what follows. */
    private void flushStorageBarrier() {
        flushStorageBarrier(false);
    }

    /**
     * Makes the results of shader writes visible to what follows.
     *
     * @param writes true if buffers will be written, which has to wait until
     * earlier shaders, also those of the previous frame, have read them
     */
    private void flushStorageBarrier(boolean writes) {
        if (storageWritten || writes && (buffersRead || buffersReadBefore)) {
            commands.memoryBarrier(commands.main(), VulkanCommands.ALL_SHADERS
                    | VK_PIPELINE_STAGE_2_DRAW_INDIRECT_BIT | VK_PIPELINE_STAGE_2_INDEX_INPUT_BIT,
                    storageWritten ? VK_ACCESS_2_SHADER_STORAGE_WRITE_BIT : 0L, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                    VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT);
            storageWritten = false;
            buffersRead = false;
            buffersReadBefore = false;
        }
    }

    @Override
    public void setMainFrameBufferOverride(FrameBuffer fb) {
        mainOverride = null;
        if (currentFrameBuffer == null) {
            setFrameBuffer(fb);
        }
        mainOverride = fb;
    }

    @Override
    public FrameBuffer getCurrentFrameBuffer() {
        return currentFrameBuffer != null ? currentFrameBuffer : mainOverride;
    }

    @Override
    public void setFrameBuffer(FrameBuffer fb) {
        if (fb == null) {
            fb = mainOverride;
        }
        boolean outdated = fb != null && isOutdated(fb);
        if (fb == currentFrameBuffer && !outdated) {
            return;
        }
        flushClears();
        endRendering();
        generateFrameBufferMipmaps(currentFrameBuffer);

        currentFrameBuffer = fb;
        target = null;
        pipelineDirty = true;
        dynamicStateDirty = true;
        if (outdated) {
            updateFrameBuffer(fb);
        }
        statistics.onFrameBufferUse(fb, true);
        if (fb != null) {
            setViewPort(0, 0, fb.getWidth(), fb.getHeight());
        }
    }

    private boolean isOutdated(FrameBuffer fb) {
        VulkanTarget t = fb.getId() == NativeObject.INVALID_ID ? null : targets.get(fb.getId());
        if (t == null || fb.isUpdateNeeded()) {
            return true;
        }
        for (int i = 0; i < t.colors.size(); i++) {
            if (isOutdated(t.colors.get(i))) {
                return true;
            }
        }
        return t.depth != null && isOutdated(t.depth);
    }

    private boolean isOutdated(VulkanTarget.Attachment attachment) {
        Image source = attachment.source;
        return source != null && (source.getId() == NativeObject.INVALID_ID || source.isUpdateNeeded()
                || images.get(source.getId()) != attachment.image);
    }

    private void updateFrameBuffer(FrameBuffer fb) {
        if (fb.getNumColorTargets() == 0 && fb.getDepthTarget() == null) {
            throw new IllegalArgumentException("The framebuffer: " + fb
                    + "\nDoesn't have any color/depth buffers");
        }
        if (fb.getId() == NativeObject.INVALID_ID) {
            fb.setId(nextId++);
            objects.registerObject(fb);
            statistics.onNewFrameBuffer();
        }
        VulkanTarget old = targets.get(fb.getId());
        VulkanTarget t = new VulkanTarget(fb.getWidth(), fb.getHeight());
        if (fb.isMultiTarget() || fb.getNumColorTargets() <= 1) {
            for (int i = 0; i < fb.getNumColorTargets(); i++) {
                t.colors.add(attach(fb, fb.getColorTarget(i), old, false));
            }
        } else {
            t.colors.add(attach(fb, fb.getColorTarget(fb.getTargetIndex()), old, false));
        }
        if (fb.getDepthTarget() != null) {
            t.depth = attach(fb, fb.getDepthTarget(), old, true);
            t.samples = t.depth.image.samples;
        }
        for (VulkanTarget.Attachment attachment : t.colors) {
            t.samples = Math.max(t.samples, attachment.image.samples);
        }
        targets.put(fb.getId(), t);
        fb.clearUpdateNeeded();

        if (old != null) {
            for (VulkanTarget.Attachment attachment : old.colors) {
                releaseUnlessUsed(attachment, t);
            }
            releaseUnlessUsed(old.depth, t);
        }
    }

    private void releaseUnlessUsed(VulkanTarget.Attachment attachment, VulkanTarget t) {
        if (attachment != null && attachment.source == null && !t.isColor(attachment.image)
                && !t.isDepth(attachment.image)) {
            commands.whenUnused(attachment.image::destroy);
        }
    }

    private VulkanTarget.Attachment attach(FrameBuffer fb, RenderBuffer buffer, VulkanTarget old, boolean depth) {
        int usage = depth ? VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT : VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;
        boolean srgb = !depth && fb.isSrgb();
        Texture texture = buffer.getTexture();
        if (texture != null) {
            Image source = texture.getImage();
            VulkanImage image = updateImage(source, texture.getType(), usage);
            int layer = Math.max(0, texture.getType() == Texture.Type.CubeMap
                    ? buffer.getFace() : buffer.getLayer());
            return new VulkanTarget.Attachment(image, source, buffer, buffer.getLevel(), layer, srgb);
        }
        VulkanFormat format = VulkanFormat.of(device, buffer.getFormat(), srgb);
        if (format == null || format.isDepth() != depth || !device.supportsImage(format.format, depth
                ? VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT : VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT)) {
            throw new RendererException("Framebuffer format " + buffer.getFormat() + " cannot be rendered to.");
        }
        if (old != null) {
            // The contents survive when only other attachments change.
            for (VulkanTarget.Attachment attachment : old.colors) {
                if (attachment.renderBuffer == buffer && attachment.srgb == srgb) {
                    return attachment;
                }
            }
            if (old.depth != null && old.depth.renderBuffer == buffer) {
                return old.depth;
            }
        }
        VulkanImage image = createImage(format, VK_IMAGE_VIEW_TYPE_2D, fb.getWidth(), fb.getHeight(), 1, 1, 1,
                commonSamples(fb), usage, true);
        return new VulkanTarget.Attachment(image, null, buffer, 0, 0, srgb);
    }

    /** Returns the number of samples that all attachments owned by the framebuffer support. */
    private int commonSamples(FrameBuffer fb) {
        int counts = ~0;
        for (int i = 0; i < fb.getNumColorTargets(); i++) {
            counts &= sampleCounts(fb.getColorTarget(i), fb.isSrgb());
        }
        if (fb.getDepthTarget() != null) {
            counts &= sampleCounts(fb.getDepthTarget(), false);
        }
        return supportedSamples(fb.getSamples(), counts);
    }

    private int sampleCounts(RenderBuffer buffer, boolean srgb) {
        VulkanFormat format = buffer.getTexture() != null ? null
                : VulkanFormat.of(device, buffer.getFormat(), srgb);
        return format == null ? ~0 : device.sampleCounts(format);
    }

    private int supportedSamples(int requested, VulkanFormat format) {
        return requested <= 1 ? 1 : supportedSamples(requested, device.sampleCounts(format));
    }

    /**
     * Chooses the next higher number of samples if the device can't do the requested one, as
     * OpenGL does, or the highest one.
     *
     * @param counts all numbers that are possible, as VK_SAMPLE_COUNT_*
     */
    private static int supportedSamples(int requested, int counts) {
        if (requested <= 1) {
            return 1;
        }
        int lowest = Integer.highestOneBit(requested);
        if (lowest < requested) {
            lowest <<= 1;
        }
        for (int samples = lowest; samples <= VK_SAMPLE_COUNT_64_BIT; samples <<= 1) {
            if ((counts & samples) != 0) {
                return samples;
            }
        }
        return Math.max(1, Integer.highestOneBit(counts & (lowest - 1)));
    }

    private void generateFrameBufferMipmaps(FrameBuffer fb) {
        if (fb == null || Boolean.FALSE.equals(fb.getMipMapsGenerationHint())) {
            return;
        }
        for (int i = 0; i < fb.getNumColorTargets(); i++) {
            Texture texture = fb.getColorTarget(i).getTexture();
            if (texture == null || !texture.getImage().isGeneratedMipmapsRequired()) {
                continue;
            }
            VulkanImage image = updateImage(texture.getImage(), texture.getType(), 0);
            if (image.levels > 1 && canGenerateMipmaps(image.format)) {
                generateMipmaps(image, false);
                texture.getImage().setMipmapsGenerated(true);
            }
        }
    }

    @Override
    public void deleteFrameBuffer(FrameBuffer fb) {
        if (fb.getId() == NativeObject.INVALID_ID) {
            return;
        }
        VulkanTarget t = targets.remove(fb.getId());
        if (t != null) {
            if (fb == currentFrameBuffer) {
                endRendering();
                target = null;
                currentFrameBuffer = null;
                pipelineDirty = true;
                dynamicStateDirty = true;
            }
            commands.whenUnused(() -> destroyOwnedImages(t));
        }
        objects.unregisterObject(fb);
        fb.resetObject();
        statistics.onDeleteFrameBuffer();
    }

    // Copies

    @Override
    @Deprecated
    public void copyFrameBuffer(FrameBuffer src, FrameBuffer dst, boolean copyDepth) {
        copyFrameBuffer(src, dst, true, copyDepth);
    }

    @Override
    public void copyFrameBuffer(FrameBuffer src, FrameBuffer dst, boolean copyColor, boolean copyDepth) {
        flushClears();
        endRendering();
        flushStorageBarrier();
        VulkanTarget from = resolveTarget(src);
        VulkanTarget to = resolveTarget(dst);
        int[] srcRect = copyRect(src, from);
        int[] dstRect = copyRect(dst, to);
        if (copyColor && !from.colors.isEmpty()) {
            for (VulkanTarget.Attachment attachment : to.colors) {
                blit(from.colors.get(0), srcRect, attachment, dstRect);
            }
        }
        if (copyDepth && from.depth != null && to.depth != null) {
            blit(from.depth, srcRect, to.depth, dstRect);
        }
    }

    private VulkanTarget resolveTarget(FrameBuffer fb) {
        if (fb == null) {
            fb = mainOverride;
        }
        if (fb == null) {
            return mainTarget();
        }
        if (isOutdated(fb)) {
            updateFrameBuffer(fb);
            if (fb == currentFrameBuffer) {
                target = null;
            }
        }
        return targets.get(fb.getId());
    }

    /** Returns left, bottom, right and top of what is copied. In the window, this is the viewport. */
    private int[] copyRect(FrameBuffer fb, VulkanTarget t) {
        if (fb != null || mainOverride != null) {
            return new int[]{0, 0, t.width, t.height};
        }
        return new int[]{clamp(viewportX, 0, t.width), clamp(viewportY, 0, t.height),
            clamp(viewportX + viewportWidth, 0, t.width),
            clamp(viewportY + viewportHeight, 0, t.height)};
    }

    /**
     * Copies between attachments. As in OpenGL, colors are only converted if the
     * destination encodes what is drawn to it as sRGB.
     */
    private void blit(VulkanTarget.Attachment src, int[] srcRect, VulkanTarget.Attachment dst, int[] dstRect) {
        VulkanImage source = src.image;
        VulkanFormat from = source.format;
        VulkanFormat to = dst.image.format;
        int level = src.level;
        int layer = src.layer;
        int slice = src.slice;
        if (from.isDepth() && from.format != to.format) {
            logger.log(Level.WARNING, "Depth buffers can only be copied to the same format.");
            return;
        }
        if (dst.image.samples > 1) {
            if (source.samples != dst.image.samples || from.linearFormat != to.linearFormat) {
                throw new RendererException("Multisampled framebuffers can only be filled from a framebuffer"
                        + " with the same format and number of samples");
            }
            copyLevel(source, level, layer, dst.image, dst.level, dst.layer);
            return;
        }
        boolean decode = dst.srgb && from.isSrgb();
        boolean encode = dst.srgb && to.isSrgb();
        boolean sameSize = srcRect[2] - srcRect[0] == dstRect[2] - dstRect[0]
                && srcRect[3] - srcRect[1] == dstRect[3] - dstRect[1];
        boolean raw = decode == encode && sameSize && from.linearFormat == to.linearFormat;
        if (source.samples > 1) {
            if (raw && source.storedFormat == dst.image.storedFormat && dst.slice == 0
                    && dst.image.viewType != VK_IMAGE_VIEW_TYPE_3D
                    && isWhole(srcRect, source, level) && isWhole(dstRect, dst.image, dst.level)) {
                resolve(src, dst.image, dst.level, dst.layer);
                return;
            }
            source = resolve(src);
            level = 0;
            layer = 0;
        }
        if (source == dst.image && level == dst.level && layer == dst.layer) {
            // Vulkan can't copy between slices of one level directly.
            VulkanImage copy = temporaryImage(source, level, source.storedFormat);
            copyRect(source, level, layer, slice, 0, 0, copy, 0, 0, 0, 0, 0, copy.width, copy.height);
            source = copy;
            level = 0;
            layer = 0;
            slice = 0;
        }
        if (raw) {
            copyRect(source, level, layer, slice, srcRect[0], srcRect[1], dst.image, dst.level, dst.layer, dst.slice,
                    dstRect[0], dstRect[1], srcRect[2] - srcRect[0], srcRect[3] - srcRect[1]);
            return;
        }

        int sourceFormat = decode ? from.format : from.linearFormat;
        int targetFormat = encode ? to.format : to.linearFormat;
        if (!device.supportsImage(sourceFormat, VK_FORMAT_FEATURE_BLIT_SRC_BIT)
                || !device.supportsImage(targetFormat, VK_FORMAT_FEATURE_BLIT_DST_BIT)) {
            throw new RendererException("The video hardware can't copy a framebuffer to one with another size"
                    + " or format: " + dst.image.format.format);
        }
        if (source.storedFormat != sourceFormat) {
            VulkanImage converted = temporaryImage(source, level, sourceFormat);
            copyRect(source, level, layer, slice, 0, 0, converted, 0, 0, 0, 0, 0, converted.width, converted.height);
            source = converted;
            level = 0;
            layer = 0;
            slice = 0;
        }
        VulkanImage target = dst.image;
        boolean indirect = target.storedFormat != targetFormat;
        if (indirect) {
            target = temporaryImage(target, dst.level, targetFormat);
        }
        int targetLevel = indirect ? 0 : dst.level;
        int targetLayer = indirect ? 0 : dst.layer;
        int targetSlice = indirect ? 0 : dst.slice;
        commands.transition(source, level, 1, layer, 1, VulkanImage.Use.CopySource, false);
        commands.transition(target, targetLevel, 1, targetLayer, 1, VulkanImage.Use.CopyDestination, false);
        commands.flushBarriers();
        try (MemoryStack stack = stackPush()) {
            VkImageBlit.Buffer region = VkImageBlit.calloc(1, stack);
            region.srcSubresource().set(from.aspect, level, layer, 1);
            region.dstSubresource().set(from.aspect, targetLevel, targetLayer, 1);
            region.srcOffsets(0).set(srcRect[0], srcRect[1], slice);
            region.srcOffsets(1).set(srcRect[2], srcRect[3], slice + 1);
            region.dstOffsets(0).set(dstRect[0], dstRect[1], targetSlice);
            region.dstOffsets(1).set(dstRect[2], dstRect[3], targetSlice + 1);
            vkCmdBlitImage(commands.main(), source.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    target.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region, VK_FILTER_NEAREST);
        }
        if (indirect) {
            copyRect(target, 0, 0, 0, dstRect[0], dstRect[1], dst.image, dst.level, dst.layer, dst.slice,
                    dstRect[0], dstRect[1], dstRect[2] - dstRect[0], dstRect[3] - dstRect[1]);
        }
    }

    private static boolean isWhole(int[] rect, VulkanImage image, int level) {
        return rect[0] == 0 && rect[1] == 0 && rect[2] == image.levelWidth(level)
                && rect[3] == image.levelHeight(level);
    }

    /** Creates an image with the size of a level that lives for this frame only. */
    private VulkanImage temporaryImage(VulkanImage like, int level, int storedFormat) {
        VulkanImage result = createImage(like.format, storedFormat, VK_IMAGE_VIEW_TYPE_2D, like.levelWidth(level),
                like.levelHeight(level), 1, 1, 1, 1, like.format.isDepth()
                        ? VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT : VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT, false);
        commands.whenUnused(result::destroy);
        return result;
    }

    /** Copies pixels without any conversion. */
    private void copyRect(VulkanImage src, int srcLevel, int srcLayer, int srcSlice, int srcX, int srcY,
            VulkanImage dst, int dstLevel, int dstLayer, int dstSlice, int dstX, int dstY, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        commands.transition(src, srcLevel, 1, srcLayer, 1, VulkanImage.Use.CopySource, false);
        commands.transition(dst, dstLevel, 1, dstLayer, 1, VulkanImage.Use.CopyDestination, false);
        commands.flushBarriers();
        try (MemoryStack stack = stackPush()) {
            VkImageCopy.Buffer region = VkImageCopy.calloc(1, stack);
            region.srcSubresource().set(src.format.aspect, srcLevel, srcLayer, 1);
            region.dstSubresource().set(dst.format.aspect, dstLevel, dstLayer, 1);
            region.srcOffset().set(srcX, srcY, srcSlice);
            region.dstOffset().set(dstX, dstY, dstSlice);
            region.extent().set(width, height, 1);
            vkCmdCopyImage(commands.main(), src.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    dst.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);
        }
    }

    private void copyLevel(VulkanImage src, int srcLevel, int srcLayer, VulkanImage dst, int dstLevel,
            int dstLayer) {
        commands.transition(src, srcLevel, 1, srcLayer, 1, VulkanImage.Use.CopySource, false);
        commands.transition(dst, dstLevel, 1, dstLayer, 1, VulkanImage.Use.CopyDestination, false);
        commands.flushBarriers();
        try (MemoryStack stack = stackPush()) {
            VkImageCopy.Buffer region = VkImageCopy.calloc(1, stack);
            region.srcSubresource().set(src.format.aspect, srcLevel, srcLayer, 1);
            region.dstSubresource().set(dst.format.aspect, dstLevel, dstLayer, 1);
            region.extent().set(Math.min(src.levelWidth(srcLevel), dst.levelWidth(dstLevel)),
                    Math.min(src.levelHeight(srcLevel), dst.levelHeight(dstLevel)),
                    Math.min(src.levelDepth(srcLevel), dst.levelDepth(dstLevel)));
            vkCmdCopyImage(commands.main(), src.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    dst.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);
        }
    }

    /** Copies a multisampled attachment to a temporary image with one sample per pixel. */
    private VulkanImage resolve(VulkanTarget.Attachment src) {
        VulkanImage result = temporaryImage(src.image, 0, src.image.storedFormat);
        resolve(src, result, 0, 0);
        return result;
    }

    private void resolve(VulkanTarget.Attachment src, VulkanImage dst, int level, int layer) {
        VulkanImage image = src.image;
        if (image.format.isDepth()) {
            resolveDepth(src, dst, level, layer);
            return;
        }
        commands.transition(image, 0, 1, src.layer, 1, VulkanImage.Use.CopySource, false);
        commands.transition(dst, level, 1, layer, 1, VulkanImage.Use.CopyDestination, false);
        commands.flushBarriers();
        try (MemoryStack stack = stackPush()) {
            VkImageResolve.Buffer region = VkImageResolve.calloc(1, stack);
            region.srcSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, 0, src.layer, 1);
            region.dstSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, level, layer, 1);
            region.extent().set(image.width, image.height, 1);
            vkCmdResolveImage(commands.main(), image.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    dst.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);
        }
    }

    /** Depth can't be resolved by a copy command, only at the end of a render pass. */
    private void resolveDepth(VulkanTarget.Attachment src, VulkanImage dst, int level, int layer) {
        commands.transition(src.image, src.level, 1, src.layer, 1, VulkanImage.Use.DepthAttachment, false);
        commands.transition(dst, level, 1, layer, 1, VulkanImage.Use.DepthAttachment, false);
        commands.flushBarriers();
        // Resolving counts as color output, which the barriers for depth attachments don't cover.
        commands.memoryBarrier(commands.main(), VK_PIPELINE_STAGE_2_ALL_GRAPHICS_BIT,
                VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT, VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT,
                VK_ACCESS_2_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT);
        try (MemoryStack stack = stackPush()) {
            VkRenderingAttachmentInfo depth = VkRenderingAttachmentInfo.calloc(stack).sType$Default()
                    .imageView(src.view()).imageLayout(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL)
                    .resolveMode(VK_RESOLVE_MODE_SAMPLE_ZERO_BIT)
                    .resolveImageView(dst.attachmentView(level, layer, false))
                    .resolveImageLayout(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL)
                    .loadOp(VK_ATTACHMENT_LOAD_OP_LOAD).storeOp(VK_ATTACHMENT_STORE_OP_STORE);
            VkRenderingInfo info = VkRenderingInfo.calloc(stack).sType$Default().layerCount(1)
                    .pDepthAttachment(depth);
            if ((dst.format.aspect & VK_IMAGE_ASPECT_STENCIL_BIT) != 0) {
                info.pStencilAttachment(depth);
            }
            info.renderArea().extent().set(dst.levelWidth(level), dst.levelHeight(level));
            vkCmdBeginRendering(commands.main(), info);
            vkCmdEndRendering(commands.main());
        }
        commands.memoryBarrier(commands.main(), VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT,
                VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT);
    }

    @Override
    public void readFrameBuffer(FrameBuffer fb, ByteBuffer byteBuf) {
        readFrameBufferWithFormat(fb, byteBuf, Image.Format.RGBA8);
    }

    @Override
    public void readFrameBufferWithFormat(FrameBuffer fb, ByteBuffer byteBuf, Image.Format format) {
        if (fb != null && fb.getNumColorTargets() == 0) {
            throw new IllegalArgumentException("Specified framebuffer does not have a colorbuffer");
        }
        setFrameBuffer(fb);
        // Pixels of the main frame buffer are returned as the screen shows them.
        boolean encodeSrgb = fb == null && mainOverride != null && linearizeSrgbImages && !mainOverride.isSrgb()
                && (format == Image.Format.RGBA8 || format == Image.Format.BGRA8);
        int source = target().colors.get(0).image.format.linearFormat;
        VulkanBuffer buffer = copyPixels(null);
        try {
            commands.submitAndWait();
            forgetRecordedState();
            VulkanPixels.read(source, buffer.address, format, byteBuf, viewportWidth * viewportHeight, encodeSrgb);
        } finally {
            buffer.destroy();
        }
    }

    @Override
    public PixelReader createPixelReader() {
        return new VulkanPixelReader(this);
    }

    VulkanCommands commands() {
        return commands;
    }

    /** Remembers which readers have to free their buffers before the device is destroyed. */
    void setUsed(VulkanPixelReader reader, boolean used) {
        if (used) {
            pixelReaders.add(reader);
        } else {
            pixelReaders.remove(reader);
        }
    }

    /**
     * Records commands that copy all pixels of a frame buffer. It does not become the current
     * one.
     *
     * @param buffer the buffer to use if it is large enough, or null
     * @return the buffer with the pixels
     */
    VulkanBuffer copyPixels(FrameBuffer fb, VulkanBuffer buffer) {
        FrameBuffer previous = currentFrameBuffer;
        int x = viewportX;
        int y = viewportY;
        int width = viewportWidth;
        int height = viewportHeight;
        setFrameBuffer(fb);
        setViewPort(0, 0, fb.getWidth(), fb.getHeight());
        VulkanBuffer result = copyPixels(buffer);
        setFrameBuffer(previous);
        setViewPort(x, y, width, height);
        return result;
    }

    /** Returns the VkFormat of the pixels that {@link #copyPixels(FrameBuffer, VulkanBuffer)} copies. */
    int getPixelFormat(FrameBuffer fb) {
        if (isOutdated(fb)) {
            updateFrameBuffer(fb);
        }
        return targets.get(fb.getId()).colors.get(0).image.format.linearFormat;
    }

    /** Records commands that copy the pixels in the view port of the current frame buffer. */
    private VulkanBuffer copyPixels(VulkanBuffer buffer) {
        VulkanTarget t = target();
        flushClears();
        endRendering();
        flushStorageBarrier();
        VulkanTarget.Attachment attachment = t.colors.get(0);
        VulkanImage image = attachment.image;
        int level = attachment.level;
        int layer = attachment.layer;
        if (image.samples > 1) {
            image = resolve(attachment);
            level = 0;
            layer = 0;
        }
        int width = Math.min(viewportWidth, t.width - viewportX);
        int height = Math.min(viewportHeight, t.height - viewportY);
        long size = (long) viewportWidth * viewportHeight * image.format.bytesPerBlock;
        if (buffer == null || buffer.size < size) {
            if (buffer != null) {
                commands.whenUnused(buffer::destroy);
            }
            buffer = new VulkanBuffer(device, size, VK_BUFFER_USAGE_TRANSFER_DST_BIT, VulkanBuffer.Memory.Readback);
        }
        try (MemoryStack stack = stackPush()) {
            commands.transition(image, level, 1, layer, 1, VulkanImage.Use.CopySource, false);
            commands.flushBarriers();
            VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack)
                    .bufferRowLength(viewportWidth);
            region.imageSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, level, layer, 1);
            region.imageOffset().set(viewportX, viewportY, attachment.slice);
            region.imageExtent().set(width, height, 1);
            vkCmdCopyImageToBuffer(commands.main(), image.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    buffer.handle, region);
            commands.memoryBarrier(commands.main(), VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT,
                    VK_ACCESS_2_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_2_HOST_BIT, VK_ACCESS_2_HOST_READ_BIT);
        }
        return buffer;
    }

    // Images

    /**
     * @param clear true to fill the image with zeros, or ones for depth
     */
    private VulkanImage createImage(VulkanFormat format, int viewType, int width, int height, int depth,
            int levels, int layers, int samples, int usage, boolean clear) {
        // Copies between render targets take the values as they are, as in OpenGL. Only the images that
        // get mipmaps need the conversion.
        boolean linear = (usage & VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT) != 0 && levels == 1;
        return createImage(format, linear ? format.linearFormat : format.format, viewType, width, height, depth,
                levels, layers, samples, usage, clear);
    }

    private VulkanImage createImage(VulkanFormat format, int storedFormat, int viewType, int width, int height,
            int depth, int levels, int layers, int samples, int usage, boolean clear) {
        VulkanImage image = new VulkanImage(device, format, storedFormat, viewType, width, height, depth, levels, layers,
                samples, usage | VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT
                | VK_IMAGE_USAGE_SAMPLED_BIT);
        if (clear && !format.compressed) {
            // OpenGL drivers hand out cleared memory, and leftovers of other images would flicker.
            commands.transitionUpload(image, 0, levels, VulkanImage.Use.Undefined, VulkanImage.Use.CopyDestination);
            try (MemoryStack stack = stackPush()) {
                VkImageSubresourceRange range = VkImageSubresourceRange.calloc(stack)
                        .set(format.aspect, 0, levels, 0, layers);
                if (format.isDepth()) {
                    vkCmdClearDepthStencilImage(commands.uploads(), image.handle,
                            VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                            VkClearDepthStencilValue.calloc(stack).set(1f, 0), range);
                } else {
                    vkCmdClearColorImage(commands.uploads(), image.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                            VkClearColorValue.calloc(stack), range);
                }
            }
        }
        return image;
    }

    private boolean canGenerateMipmaps(VulkanFormat format) {
        return !format.isDepth() && device.supportsImage(format.format, VK_FORMAT_FEATURE_BLIT_SRC_BIT
                | VK_FORMAT_FEATURE_BLIT_DST_BIT | VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT);
    }

    private static int fullLevelCount(int width, int height, int depth) {
        return 32 - Integer.numberOfLeadingZeros(Math.max(width, Math.max(height, depth)));
    }

    private static int viewType(Texture.Type type) {
        switch (type) {
            case TwoDimensional:
                return VK_IMAGE_VIEW_TYPE_2D;
            case TwoDimensionalArray:
                return VK_IMAGE_VIEW_TYPE_2D_ARRAY;
            case ThreeDimensional:
                return VK_IMAGE_VIEW_TYPE_3D;
            case CubeMap:
                return VK_IMAGE_VIEW_TYPE_CUBE;
            default:
                throw new UnsupportedOperationException("Unknown texture type: " + type);
        }
    }

    /**
     * Creates or updates the GPU copy of an image.
     *
     * @param usage additional VK_IMAGE_USAGE_* flags that the image needs
     */
    private VulkanImage updateImage(Image image, Texture.Type type, int usage) {
        VulkanImage gpu = image.getId() == NativeObject.INVALID_ID ? null : images.get(image.getId());
        boolean generate = image.isGeneratedMipmapsRequired() && !image.hasMipmaps();
        if (gpu != null && !image.isUpdateNeeded()) {
            if (gpu.firstLevel != image.getFirstLevel()) {
                gpu = replaceLevels(image, gpu);
            }
            boolean addLevels = generate && gpu.levels == 1 && gpu.samples == 1 && canGenerateMipmaps(gpu.format)
                    && fullLevelCount(gpu.width, gpu.height, gpu.depth) > 1;
            return (gpu.usage & usage) == usage && !addLevels ? gpu : extendImage(image, gpu, usage, addLevels);
        }

        boolean srgb = linearizeSrgbImages && image.getColorSpace() == ColorSpace.sRGB;
        VulkanFormat format = VulkanFormat.of(device, image.getFormat(), srgb);
        if (format == null) {
            throw new RendererException("Image format '" + image.getFormat()
                    + "' is not supported by the video hardware.");
        }
        List<ByteBuffer> data = image.getData();
        boolean hasData = data != null && !data.isEmpty() && data.get(0) != null;
        if (type == Texture.Type.CubeMap && hasData && data.size() != 6) {
            throw new RendererException("Invalid texture: " + image
                    + "\nCubemap textures must contain 6 data units.");
        }
        int samples = supportedSamples(image.getMultiSamples(), format);
        if (samples > 1 && (generate || image.hasMipmaps())) {
            throw new RendererException("Multisample textures do not support mipmaps");
        }

        Image source = image;
        if (generate && !canGenerateMipmaps(format)) {
            generate = false;
            if (hasData && !image.getFormat().isCompressed()) {
                source = generateMipmapsOnCpu(image);
                data = source.getData();
                image.setMipmapsGenerated(true);
            }
        }
        int depth = type == Texture.Type.ThreeDimensional ? Math.max(1, image.getDepth()) : 1;
        int layers = 1;
        if (type == Texture.Type.CubeMap) {
            layers = 6;
        } else if (type == Texture.Type.TwoDimensionalArray) {
            layers = Math.max(1, hasData ? data.size() : image.getDepth());
        }
        int firstLevel = source.getFirstLevel();
        int width = Math.max(1, image.getWidth() >> firstLevel);
        int height = Math.max(1, image.getHeight() >> firstLevel);
        depth = Math.max(1, depth >> firstLevel);
        int levels = source.hasMipmaps() ? source.getMipMapSizes().length - firstLevel
                : generate ? fullLevelCount(image.getWidth(), image.getHeight(), depth) : 1;
        if (!hasData) {
            // Images without data are filled by the GPU.
            if (format.isDepth()) {
                usage |= VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT;
            } else if (device.supportsImage(format.linearFormat, VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT)) {
                usage |= VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;
            }
        }

        boolean reuse = gpu != null && gpu.format.format == format.format && gpu.viewType == viewType(type)
                && gpu.width == width && gpu.height == height && gpu.depth == depth
                && gpu.levels == levels && gpu.layers == layers && gpu.samples == samples
                && (gpu.usage & usage) == usage;
        if (!reuse) {
            checkSize(image, type);
            VulkanImage old = gpu;
            gpu = createImage(format, viewType(type), width, height, depth, levels, layers, samples, usage, !hasData);
            if (image.getId() == NativeObject.INVALID_ID) {
                image.setId(nextId++);
                objects.registerObject(image);
                statistics.onNewTexture();
            }
            images.put(image.getId(), gpu);
            if (old != null) {
                replaceImage(old, gpu);
            }
        }
        gpu.firstLevel = firstLevel;
        if (hasData) {
            boolean early = canUploadEarly(gpu);
            upload(source, gpu, early, levels);
            if (generate && levels > 1) {
                generateMipmaps(gpu, early);
                image.setMipmapsGenerated(true);
            }
        }
        image.clearUpdateNeeded();
        return gpu;
    }

    private void checkSize(Image image, Texture.Type type) {
        int max = type == Texture.Type.CubeMap ? device.maxImageDimensionCube : device.maxImageDimension2D;
        if (image.getWidth() > max || image.getHeight() > max) {
            throw new RendererException("Cannot upload texture " + image
                    + ". The maximum supported texture resolution is " + max);
        }
        if (type == Texture.Type.CubeMap && image.getWidth() != image.getHeight()) {
            throw new RendererException("Cubemaps must have square dimensions");
        }
    }

    /** Returns a copy of the image with mipmaps, for formats that the GPU can't filter. */
    private Image generateMipmapsOnCpu(Image image) {
        ArrayList<ByteBuffer> layers = new ArrayList<>();
        for (ByteBuffer layer : image.getData()) {
            ByteBuffer view = layer.duplicate().order(layer.order());
            view.rewind();
            layers.add(view);
        }
        Image result = new Image(image.getFormat(), image.getWidth(), image.getHeight(), image.getDepth(),
                layers, null, image.getColorSpace());
        MipMapGenerator.generateMipMaps(result);
        return result;
    }

    /** Replaces an image by one that can be used in more ways and has the same contents. */
    private VulkanImage extendImage(Image image, VulkanImage old, int usage, boolean addLevels) {
        flushClears();
        endRendering();
        flushStorageBarrier();
        int levels = addLevels ? fullLevelCount(old.width, old.height, old.depth) : old.levels;
        VulkanImage gpu = createImage(old.format, old.viewType, old.width, old.height, old.depth, levels,
                old.layers, old.samples, old.usage | usage, false);
        gpu.firstLevel = old.firstLevel;
        for (int level = 0; level < old.levels; level++) {
            for (int layer = 0; layer < old.layers; layer++) {
                copyLevel(old, level, layer, gpu, level, layer);
            }
        }
        images.put(image.getId(), gpu);
        replaceImage(old, gpu);
        if (addLevels) {
            generateMipmaps(gpu, false);
            image.setMipmapsGenerated(true);
        }
        return gpu;
    }

    /**
     * Adds or removes the largest mipmap levels. The size of an image is fixed, so this
     * creates another one, and copies the levels that both have. Draws that were recorded
     * before keep the old one.
     */
    private VulkanImage replaceLevels(Image image, VulkanImage old) {
        flushClears();
        endRendering();
        flushStorageBarrier();
        int first = image.getFirstLevel();
        int levels = image.getMipMapSizes().length - first;
        int depth = old.viewType == VK_IMAGE_VIEW_TYPE_3D ? Math.max(1, image.getDepth() >> first) : 1;
        VulkanImage gpu = createImage(old.format, old.storedFormat, old.viewType,
                Math.max(1, image.getWidth() >> first), Math.max(1, image.getHeight() >> first), depth, levels,
                old.layers, old.samples, old.usage, false);
        gpu.firstLevel = first;
        int added = Math.max(0, old.firstLevel - first);
        if (added > 0) {
            upload(image, gpu, true, added);
        }
        for (int level = added; level < levels; level++) {
            for (int layer = 0; layer < old.layers; layer++) {
                copyLevel(old, level + first - old.firstLevel, layer, gpu, level, layer);
            }
        }
        images.put(image.getId(), gpu);
        replaceImage(old, gpu);
        return gpu;
    }

    private void replaceImage(VulkanImage old, VulkanImage replacement) {
        for (int i = 0; i < UNITS; i++) {
            if (boundImages[i] == old) {
                boundImages[i] = replacement;
                resourcesDirty = true;
            }
        }
        if (target != null && (target.isColor(old) || target.isDepth(old))) {
            // The framebuffer has to use the new image from now on.
            flushClears();
            endRendering();
            target = null;
            pipelineDirty = true;
        }
        commands.whenUnused(old::destroy);
    }

    /**
     * @param early true to use the upload commands, see {@link #canUploadEarly}
     * @param levels the number of levels to upload, starting with the largest one
     */
    private void upload(Image image, VulkanImage gpu, boolean early, int levels) {
        VulkanFormat format = gpu.format;
        if (!format.isUploadable() || gpu.samples > 1) {
            throw new RendererException("Image data cannot be uploaded to " + image);
        }
        VkCommandBuffer cmd;
        if (early) {
            commands.transitionUpload(gpu, 0, image.hasMipmaps() ? levels : gpu.levels, gpu.getUse(),
                    VulkanImage.Use.CopyDestination);
            cmd = commands.uploads();
        } else {
            // Earlier draws of this frame still need the old contents, so this can't run first.
            flushClears();
            endRendering();
            flushStorageBarrier();
            commands.transition(gpu, VulkanImage.Use.CopyDestination);
            commands.flushBarriers();
            cmd = commands.main();
        }
        int[] mipSizes = image.getMipMapSizes();
        int numUploads = mipSizes == null ? 1 : levels;
        List<ByteBuffer> data = image.getData();
        try (MemoryStack stack = stackPush()) {
            VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack);
            for (int layer = 0; layer < Math.min(data.size(), gpu.layers); layer++) {
                ByteBuffer pixels = data.get(layer);
                if (pixels == null) {
                    continue;
                }
                int offset = 0;
                for (int level = 0; level < numUploads; level++) {
                    int w = gpu.levelWidth(level);
                    int h = gpu.levelHeight(level);
                    int d = gpu.levelDepth(level);
                    if (offset + format.sourceSize(w, h, d) > pixels.capacity()) {
                        throw new RendererException("Not enough data for level " + level + " of " + image);
                    }
                    long address = commands.allocate(format.uploadSize(w, h, d), 16);
                    format.write(pixels, offset, w, h, d, address);
                    region.bufferOffset(commands.chunkOffset);
                    region.imageSubresource().set(format.isDepth() ? VK_IMAGE_ASPECT_DEPTH_BIT
                            : VK_IMAGE_ASPECT_COLOR_BIT, level, layer, 1);
                    region.imageExtent().set(w, h, d);
                    vkCmdCopyBufferToImage(cmd, commands.chunk.buffer.handle, gpu.handle,
                            VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);
                    offset += mipSizes == null ? 0 : mipSizes[gpu.firstLevel + level];
                }
            }
        }
        if (early) {
            commands.transitionUpload(gpu, 0, image.hasMipmaps() ? levels : gpu.levels, VulkanImage.Use.CopyDestination,
                    VulkanImage.Use.Sampled);
        }
    }

    /**
     * Fills all levels from the first one.
     *
     * @param early true if the image was filled by the upload commands just now
     */
    private void generateMipmaps(VulkanImage image, boolean early) {
        VkCommandBuffer cmd;
        if (early) {
            cmd = commands.uploads();
        } else {
            flushClears();
            endRendering();
            flushStorageBarrier();
            cmd = commands.main();
        }
        try (MemoryStack stack = stackPush()) {
            VkImageBlit.Buffer region = VkImageBlit.calloc(1, stack);
            for (int level = 1; level < image.levels; level++) {
                if (early) {
                    commands.transitionUpload(image, level - 1, 1, image.getUse(level - 1, 0),
                            VulkanImage.Use.CopySource);
                    commands.transitionUpload(image, level, 1, VulkanImage.Use.Sampled,
                            VulkanImage.Use.CopyDestination);
                } else {
                    commands.transition(image, level - 1, 1, 0, image.layers, VulkanImage.Use.CopySource, false);
                    commands.transition(image, level, 1, 0, image.layers, VulkanImage.Use.CopyDestination, true);
                    commands.flushBarriers();
                }
                region.srcSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, level - 1, 0, image.layers);
                region.dstSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, level, 0, image.layers);
                region.srcOffsets(1).set(image.levelWidth(level - 1), image.levelHeight(level - 1),
                        image.levelDepth(level - 1));
                region.dstOffsets(1).set(image.levelWidth(level), image.levelHeight(level),
                        image.levelDepth(level));
                vkCmdBlitImage(cmd, image.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                        image.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region, VK_FILTER_LINEAR);
            }
        }
        if (early) {
            commands.transitionUpload(image, 0, image.levels - 1, VulkanImage.Use.CopySource,
                    VulkanImage.Use.Sampled);
            commands.transitionUpload(image, image.levels - 1, 1, VulkanImage.Use.CopyDestination,
                    VulkanImage.Use.Sampled);
        }
    }

    /**
     * Returns true if the upload commands can change the image, because no earlier
     * draw needs the old contents. This doesn't interrupt the current render pass.
     */
    private boolean canUploadEarly(VulkanImage image) {
        boolean cleared = target != null && target.hasPendingClear()
                && (target.isColor(image) || target.isDepth(image));
        return !cleared && image.usedIn != commands.recordingId() && image.getUse() != null;
    }

    @Override
    public void modifyTexture(Texture tex, Image pixels, int x, int y) {
        VulkanImage gpu = updateImage(tex.getImage(), tex.getType(), 0);
        VulkanFormat format = VulkanFormat.of(device, pixels.getFormat(), gpu.format.isSrgb());
        if (format == null || format.linearFormat != gpu.format.linearFormat || format.isDepth()) {
            throw new RendererException("Cannot copy " + pixels.getFormat() + " pixels to " + tex.getImage());
        }
        int width = pixels.getWidth();
        int height = pixels.getHeight();
        long address = commands.allocate(format.uploadSize(width, height, 1), 16);
        format.write(pixels.getData(0), 0, width, height, 1, address);
        long offset = commands.chunkOffset;
        boolean early = canUploadEarly(gpu);
        if (early) {
            commands.transitionUpload(gpu, 0, gpu.levels, gpu.getUse(), VulkanImage.Use.CopyDestination);
        } else {
            flushClears();
            endRendering();
            flushStorageBarrier();
            commands.transition(gpu, VulkanImage.Use.CopyDestination);
            commands.flushBarriers();
        }
        try (MemoryStack stack = stackPush()) {
            VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack).bufferOffset(offset);
            region.imageSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1);
            region.imageOffset().set(x, y, 0);
            region.imageExtent().set(width, height, 1);
            vkCmdCopyBufferToImage(early ? commands.uploads() : commands.main(), commands.chunk.buffer.handle,
                    gpu.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);
        }
        if (early) {
            commands.transitionUpload(gpu, 0, gpu.levels, VulkanImage.Use.CopyDestination,
                    VulkanImage.Use.Sampled);
        }
    }

    @Override
    public void deleteImage(Image image) {
        if (image.getId() == NativeObject.INVALID_ID) {
            return;
        }
        VulkanImage gpu = images.remove(image.getId());
        if (gpu != null) {
            for (int i = 0; i < UNITS; i++) {
                if (boundImages[i] == gpu) {
                    boundImages[i] = null;
                    resourcesDirty = true;
                }
            }
            if (target != null && (target.isColor(gpu) || target.isDepth(gpu))) {
                // The framebuffer creates the image again when it is used next.
                flushClears();
                endRendering();
                target = null;
                currentFrameBuffer = null;
                pipelineDirty = true;
                dynamicStateDirty = true;
            }
            commands.whenUnused(gpu::destroy);
        }
        objects.unregisterObject(image);
        image.resetObject();
        statistics.onDeleteTexture();
    }

    @Override
    public void setTexture(int unit, Texture tex) throws TextureUnitException {
        if (unit < 0 || unit >= UNITS) {
            throw new TextureUnitException();
        }
        Image image = tex.getImage();
        VulkanImage gpu = updateImage(image, tex.getType(), 0);
        int sampler = samplerKey(tex, gpu);
        boolean changed = boundImages[unit] != gpu || boundSamplers[unit] != sampler;
        if (changed) {
            boundImages[unit] = gpu;
            boundSamplers[unit] = sampler;
            resourcesDirty = true;
        }
        statistics.onTextureUse(image, changed);
    }

    @Override
    public void setTextureImage(int unit, TextureImage tex) throws TextureUnitException {
        if (unit < 0 || unit >= UNITS) {
            throw new TextureUnitException();
        }
        VulkanFormat format = VulkanFormat.of(device, tex.getFormat(), false);
        if (format == null || !device.supportsImage(format.linearFormat, VK_FORMAT_FEATURE_STORAGE_IMAGE_BIT)) {
            throw new RendererException("The video hardware can't write images of the format " + tex.getFormat()
                    + " in shaders");
        }
        updateImage(tex.getImage(), tex.getTexture().getType(), VK_IMAGE_USAGE_STORAGE_BIT);
        tex.clearUpdateNeeded();
        boundStorageImages[unit] = tex;
        resourcesDirty = true;
    }

    /** Packs the sampling parameters of a texture. The lowest two bits hold the compare mode. */
    private int samplerKey(Texture tex, VulkanImage gpu) {
        int key;
        switch (tex.getShadowCompareMode()) {
            case GreaterOrEqual:
                key = 2;
                break;
            case LessOrEqual:
                key = 1;
                break;
            default:
                key = 0;
        }
        boolean linear = device.supportsImage(gpu.format.format, VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT);
        if (linear && tex.getMagFilter() == Texture.MagFilter.Bilinear) {
            key |= 4;
        }
        switch (tex.getMinFilter()) {
            case Trilinear:
                key |= linear ? 8 | 16 : 0;
                break;
            case BilinearNearestMipMap:
            case BilinearNoMipMaps:
                key |= linear ? 8 : 0;
                break;
            case NearestLinearMipMap:
                key |= linear ? 16 : 0;
                break;
            default:
        }
        if (tex.getMinFilter().usesMipMapLevels()) {
            key |= 32;
        }
        key |= wrap(tex.getWrap(Texture.WrapAxis.S)) << 6 | wrap(tex.getWrap(Texture.WrapAxis.T)) << 8;
        if (tex.getType() == Texture.Type.ThreeDimensional || tex.getType() == Texture.Type.CubeMap) {
            key |= wrap(tex.getWrap(Texture.WrapAxis.R)) << 10;
        }
        int anisotropy = tex.getAnisotropicFilter() == 0 ? defaultAnisotropicFilter : tex.getAnisotropicFilter();
        if (!device.samplerAnisotropy || (key & 8) == 0) {
            anisotropy = 1;
        }
        if (tex.getImage().getMinLod() > gpu.firstLevel && (key & 32) != 0) {
            // Each value needs another sampler, so there are only some steps.
            key |= clamp((int) Math.ceil((tex.getImage().getMinLod() - gpu.firstLevel) * LOD_STEPS), 0, 127) << 17;
        }
        if (textureLodBias != 0 && (key & 32) != 0 && TextureUtil.takesLodBias(tex)) {
            key |= (textureLodBias & 127) << 24;
        }
        return key | clamp(anisotropy, 1, clamp((int) device.maxSamplerAnisotropy, 1, 31)) << 12;
    }

    private static int wrap(Texture.WrapMode mode) {
        switch (mode) {
            case Repeat:
                return VK_SAMPLER_ADDRESS_MODE_REPEAT;
            case MirroredRepeat:
                return VK_SAMPLER_ADDRESS_MODE_MIRRORED_REPEAT;
            default:
                return VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
        }
    }

    private long sampler(int key) {
        Long sampler = samplers.get(key);
        if (sampler == null) {
            try (MemoryStack stack = stackPush()) {
                int anisotropy = key >> 12 & 31;
                VkSamplerCreateInfo info = VkSamplerCreateInfo.calloc(stack).sType$Default()
                        .magFilter((key & 4) != 0 ? VK_FILTER_LINEAR : VK_FILTER_NEAREST)
                        .minFilter((key & 8) != 0 ? VK_FILTER_LINEAR : VK_FILTER_NEAREST)
                        .mipmapMode((key & 16) != 0 ? VK_SAMPLER_MIPMAP_MODE_LINEAR : VK_SAMPLER_MIPMAP_MODE_NEAREST)
                        .addressModeU(key >> 6 & 3).addressModeV(key >> 8 & 3).addressModeW(key >> 10 & 3)
                        .anisotropyEnable(anisotropy > 1).maxAnisotropy(anisotropy)
                        .compareEnable((key & 3) != 0)
                        .compareOp((key & 3) == 2 ? VK_COMPARE_OP_GREATER_OR_EQUAL : VK_COMPARE_OP_LESS_OR_EQUAL)
                        .minLod((float) (key >> 17 & 127) / LOD_STEPS)
                        // The shift to the left and back keeps the sign.
                        .mipLodBias(FastMath.clamp((float) (key << 1 >> 25) / LOD_STEPS,
                                -device.maxSamplerLodBias, device.maxSamplerLodBias))
                        // A quarter selects the first level, but still allows different min and mag filters.
                        .maxLod((key & 32) != 0 ? VK_LOD_CLAMP_NONE : 0.25f);
                LongBuffer lp = stack.mallocLong(1);
                VulkanDevice.check(vkCreateSampler(device.device, info, null, lp), "create a sampler");
                sampler = lp.get(0);
            }
            samplers.put(key, sampler);
        }
        return sampler;
    }

    /** Returns what a shader reads from a sampler without texture: opaque black, as in OpenGL. */
    private VulkanImage placeholder(VulkanProgram.Resource resource) {
        int key = resource.viewType | (resource.shadow ? 16 : 0) | (resource.multisampled ? 32 : 0)
                | resource.baseType << 8;
        VulkanImage image = placeholders.get(key);
        if (image == null) {
            Image.Format format = resource.shadow ? Image.Format.Depth32F
                    : resource.baseType == SPVC_BASETYPE_UINT32 ? Image.Format.RGB8UI
                    : resource.baseType == SPVC_BASETYPE_INT32 ? Image.Format.RGB8I : Image.Format.RGB8;
            int layers = resource.viewType == VK_IMAGE_VIEW_TYPE_CUBE
                    || resource.viewType == VK_IMAGE_VIEW_TYPE_CUBE_ARRAY ? 6 : 1;
            VulkanFormat gpuFormat = VulkanFormat.of(device, format, false);
            image = createImage(gpuFormat, resource.viewType, 1, 1, 1, 1, layers,
                    resource.multisampled ? supportedSamples(4, gpuFormat) : 1,
                    resource.shadow ? VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT
                            : VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT, true);
            placeholders.put(key, image);
        }
        return image;
    }

    // Buffers

    @Override
    public void updateBufferData(VertexBuffer vb) {
        Buffer data = vb.getData();
        data.rewind();
        int count = data.limit();
        long source = MemoryUtil.memAddress0(data);
        boolean index = vb.getBufferType() == VertexBuffer.Type.Index;
        boolean widen = index && vb.getFormat() == VertexBuffer.Format.UnsignedByte;
        long size = (long) count * (widen ? 2 : data instanceof ByteBuffer ? 1
                : vb.getFormat().getComponentSize());

        // A new buffer each time, because earlier draws of this frame still need the old contents.
        boolean isStatic = vb.getUsage() == VertexBuffer.Usage.Static;
        VulkanBuffer buffer = bufferPool.obtain(isStatic ? size : roundUp(size), VulkanBuffer.GEOMETRY_USAGE,
                isStatic ? VulkanBuffer.Memory.Device : VulkanBuffer.Memory.Upload);
        long address = buffer.address != 0L ? buffer.address : commands.allocate(size, 16);
        if (widen) {
            for (int i = 0; i < count; i++) {
                MemoryUtil.memPutShort(address + i * 2L, (short) (MemoryUtil.memGetByte(source + i) & 0xff));
            }
        } else {
            MemoryUtil.memCopy(source, address, size);
        }
        finishUpload(buffer, size);

        if (vb.getId() == NativeObject.INVALID_ID) {
            vb.setId(nextId++);
            objects.registerObject(vb);
        }
        GeometryBuffer old = geometryBuffers.put(vb.getId(), new GeometryBuffer(buffer,
                vb.getFormat() == VertexBuffer.Format.UnsignedInt ? VK_INDEX_TYPE_UINT32 : VK_INDEX_TYPE_UINT16,
                !index && vb.getBufferType() != VertexBuffer.Type.InterleavedData && needsConversion(vb)));
        if (old != null) {
            commands.whenUnused(() -> old.recycle(bufferPool));
        }
        vb.clearUpdateNeeded();
    }

    /** Lets buffers whose size changes a little be reused, at the cost of up to an eighth more memory. */
    private static long roundUp(long size) {
        long step = Math.max(256, Long.highestOneBit(size) >> 3);
        return size + step - 1 & -step;
    }

    /** Returns a buffer with the components converted to 32-bit floats or integers. */
    private VulkanBuffer convertedBuffer(VertexBuffer vb, VertexBuffer storage, GeometryBuffer buffer,
            boolean integers) {
        int key = vb.getOffset() << 6 | vb.getFormat().ordinal() << 2 | (vb.isNormalized() ? 2 : 0)
                | (integers ? 1 : 0);
        VulkanBuffer result = buffer.converted.get(key);
        if (result != null) {
            return result;
        }
        Buffer data = storage.getData();
        long source = MemoryUtil.memAddress0(data) + vb.getOffset();
        int components = vb.getNumComponents();
        int vertexSize = components * vb.getFormat().getComponentSize();
        int stride = vb.getStride() != 0 ? vb.getStride() : vertexSize;
        long bytes = (long) data.limit() * (data instanceof ByteBuffer ? 1 : storage.getFormat().getComponentSize());
        int vertices = (int) Math.max(0L, (bytes - vb.getOffset() - vertexSize + stride) / stride);
        long size = Math.max(1, vertices) * components * 4L;
        result = new VulkanBuffer(device, size, VulkanBuffer.GEOMETRY_USAGE,
                storage.getUsage() == VertexBuffer.Usage.Static ? VulkanBuffer.Memory.Device
                        : VulkanBuffer.Memory.Upload);
        long address = result.address != 0L ? result.address : commands.allocate(size, 16);
        for (int vertex = 0, i = 0; vertex < vertices; vertex++) {
            for (int component = 0; component < components; component++, i++) {
                if (integers) {
                    MemoryUtil.memPutInt(address + i * 4L,
                            integerComponent(vb.getFormat(), source + (long) vertex * stride, component));
                } else {
                    MemoryUtil.memPutFloat(address + i * 4L,
                            component(vb, source + (long) vertex * stride, component));
                }
            }
        }
        finishUpload(result, size);
        buffer.converted.put(key, result);
        return result;
    }

    private static int integerComponent(VertexBuffer.Format format, long source, int i) {
        switch (format) {
            case Byte:
                return MemoryUtil.memGetByte(source + i);
            case UnsignedByte:
                return MemoryUtil.memGetByte(source + i) & 0xff;
            case Short:
                return MemoryUtil.memGetShort(source + i * 2L);
            case UnsignedShort:
                return MemoryUtil.memGetShort(source + i * 2L) & 0xffff;
            default:
                return MemoryUtil.memGetInt(source + i * 4L);
        }
    }

    /** Returns true if the components of an interleaved buffer are not where the GPU can read them. */
    private static boolean isMisaligned(VertexBuffer vb) {
        int size = vb.getFormat().getComponentSize();
        return vb.getOffset() % size != 0 || vb.getStride() % size != 0;
    }

    private static boolean isUnsigned(VertexBuffer.Format format) {
        return format == VertexBuffer.Format.UnsignedByte || format == VertexBuffer.Format.UnsignedShort
                || format == VertexBuffer.Format.UnsignedInt;
    }

    private static boolean isUnsigned(VulkanProgram.Input input) {
        return input.baseType == SPVC_BASETYPE_UINT32;
    }

    private static boolean isSmallInteger(VertexBuffer.Format format) {
        return format == VertexBuffer.Format.Byte || format == VertexBuffer.Format.UnsignedByte
                || format == VertexBuffer.Format.Short || format == VertexBuffer.Format.UnsignedShort;
    }

    /** Completes filling a new buffer, whose data is in its own memory or in the last allocation. */
    private void finishUpload(VulkanBuffer buffer, long size) {
        if (buffer.address != 0L) {
            buffer.flush(0, size);
        } else if (size > 0) {
            copyBuffer(commands.uploads(), commands.chunk.buffer, commands.chunkOffset, buffer, 0, size);
        }
    }

    private static void copyBuffer(VkCommandBuffer cmd, VulkanBuffer src, long srcOffset, VulkanBuffer dst,
            long dstOffset, long size) {
        try (MemoryStack stack = stackPush()) {
            vkCmdCopyBuffer(cmd, src.handle, dst.handle,
                    VkBufferCopy.calloc(1, stack).srcOffset(srcOffset).dstOffset(dstOffset).size(size));
        }
    }

    /** Returns true if the GPU can't read the components as floats itself. */
    private boolean needsConversion(VertexBuffer vb) {
        if (vb.getFormat() == VertexBuffer.Format.Double) {
            return true;
        }
        int format = vertexFormat(vb.getFormat(), Math.min(4, vb.getNumComponents()), vb.isNormalized(), false);
        return format == VK_FORMAT_UNDEFINED || !device.supportsVertexFormat(format);
    }

    private static float component(VertexBuffer vb, long source, int i) {
        boolean normalized = vb.isNormalized();
        switch (vb.getFormat()) {
            case Byte: {
                byte v = MemoryUtil.memGetByte(source + i);
                return normalized ? Math.max(v / 127f, -1f) : v;
            }
            case UnsignedByte: {
                int v = MemoryUtil.memGetByte(source + i) & 0xff;
                return normalized ? v / 255f : v;
            }
            case Short: {
                short v = MemoryUtil.memGetShort(source + i * 2L);
                return normalized ? Math.max(v / 32767f, -1f) : v;
            }
            case UnsignedShort: {
                int v = MemoryUtil.memGetShort(source + i * 2L) & 0xffff;
                return normalized ? v / 65535f : v;
            }
            case Int: {
                int v = MemoryUtil.memGetInt(source + i * 4L);
                return normalized ? Math.max(v / 2147483647f, -1f) : v;
            }
            case UnsignedInt: {
                long v = MemoryUtil.memGetInt(source + i * 4L) & 0xffffffffL;
                return normalized ? v / 4294967295f : v;
            }
            case Half:
                return FastMath.convertHalfToFloat(MemoryUtil.memGetShort(source + i * 2L));
            case Double:
                return (float) MemoryUtil.memGetDouble(source + i * 8L);
            default:
                return MemoryUtil.memGetFloat(source + i * 4L);
        }
    }

    /**
     * @param integer true if the shader reads the attribute as integers
     * @return a VkFormat, or VK_FORMAT_UNDEFINED if there is none
     */
    private static int vertexFormat(VertexBuffer.Format format, int components, boolean normalized,
            boolean integer) {
        // The formats of 8 and 16 bits follow each other as unorm, snorm, uscaled, sscaled, uint, sint.
        int variant = integer ? 4 : normalized ? 0 : 2;
        switch (format) {
            case UnsignedByte:
                return pick(components, VK_FORMAT_R8_UNORM, VK_FORMAT_R8G8_UNORM, VK_FORMAT_R8G8B8_UNORM,
                        VK_FORMAT_R8G8B8A8_UNORM) + variant;
            case Byte:
                return pick(components, VK_FORMAT_R8_SNORM, VK_FORMAT_R8G8_SNORM, VK_FORMAT_R8G8B8_SNORM,
                        VK_FORMAT_R8G8B8A8_SNORM) + variant;
            case UnsignedShort:
                return pick(components, VK_FORMAT_R16_UNORM, VK_FORMAT_R16G16_UNORM, VK_FORMAT_R16G16B16_UNORM,
                        VK_FORMAT_R16G16B16A16_UNORM) + variant;
            case Short:
                return pick(components, VK_FORMAT_R16_SNORM, VK_FORMAT_R16G16_SNORM, VK_FORMAT_R16G16B16_SNORM,
                        VK_FORMAT_R16G16B16A16_SNORM) + variant;
            case Half:
                return pick(components, VK_FORMAT_R16_SFLOAT, VK_FORMAT_R16G16_SFLOAT,
                        VK_FORMAT_R16G16B16_SFLOAT, VK_FORMAT_R16G16B16A16_SFLOAT);
            case UnsignedInt:
                return !integer ? VK_FORMAT_UNDEFINED : pick(components, VK_FORMAT_R32_UINT,
                        VK_FORMAT_R32G32_UINT, VK_FORMAT_R32G32B32_UINT, VK_FORMAT_R32G32B32A32_UINT);
            case Int:
                return !integer ? VK_FORMAT_UNDEFINED : pick(components, VK_FORMAT_R32_SINT,
                        VK_FORMAT_R32G32_SINT, VK_FORMAT_R32G32B32_SINT, VK_FORMAT_R32G32B32A32_SINT);
            case Float:
                return pick(components, VK_FORMAT_R32_SFLOAT, VK_FORMAT_R32G32_SFLOAT,
                        VK_FORMAT_R32G32B32_SFLOAT, VK_FORMAT_R32G32B32A32_SFLOAT);
            default:
                return VK_FORMAT_UNDEFINED;
        }
    }

    private static int pick(int components, int one, int two, int three, int four) {
        return components == 1 ? one : components == 2 ? two : components == 3 ? three : four;
    }

    @Override
    public void deleteBuffer(VertexBuffer vb) {
        if (vb.getId() == NativeObject.INVALID_ID) {
            return;
        }
        GeometryBuffer buffer = geometryBuffers.remove(vb.getId());
        if (buffer != null) {
            commands.whenUnused(buffer::destroy);
        }
        objects.unregisterObject(vb);
        vb.resetObject();
    }

    @Override
    public void updateShaderStorageBufferObjectData(BufferObject bo) {
        updateBufferObject(bo);
    }

    @Override
    public void updateUniformBufferObjectData(BufferObject bo) {
        updateBufferObject(bo);
    }

    private void updateBufferObject(BufferObject bo) {
        if (bo.getAccessHint() == BufferObject.AccessHint.CpuOnly) {
            deleteBuffer(bo);
            return;
        }
        VulkanBuffer gpu = bo.getId() == NativeObject.INVALID_ID ? null : bufferObjects.get(bo.getId());
        DirtyRegionsIterator regions = bo.getDirtyRegions();
        BufferRegion region;
        while ((region = regions.next()) != null) {
            ByteBuffer data = region.getData();
            if (gpu == null || region.isFullBufferRegion()) {
                gpu = createBufferObject(bo, gpu);
                region.clearDirty();
                if (region.isFullBufferRegion()) {
                    break;
                }
            } else {
                // Shaders may have written other parts of the buffer, so it is changed in place.
                int size = data.remaining();
                long address = commands.allocate(size, 16);
                MemoryUtil.memCopy(MemoryUtil.memAddress(data), address, size);
                boolean early = gpu.usedIn != commands.recordingId();
                if (!early) {
                    flushClears();
                    endRendering();
                }
                VkCommandBuffer cmd = early ? commands.uploads() : commands.main();
                commands.memoryBarrier(cmd, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                        VK_ACCESS_2_MEMORY_WRITE_BIT, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT,
                        VK_ACCESS_2_TRANSFER_WRITE_BIT);
                copyBuffer(cmd, commands.chunk.buffer, commands.chunkOffset, gpu, region.getStart(), size);
                if (!early) {
                    // The upload commands end with such a barrier.
                    commands.memoryBarrier(cmd, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT,
                            VK_ACCESS_2_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                            VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT);
                }
                region.clearDirty();
            }
        }
        bo.clearUpdateNeeded();
    }

    /** Creates a GPU buffer with all data of the object, replacing the old one. */
    private VulkanBuffer createBufferObject(BufferObject bo, VulkanBuffer old) {
        boolean gpuOnly = bo.getGpuOnlySize() > 0;
        ByteBuffer data = gpuOnly ? null : bo.getData();
        long size = gpuOnly ? bo.getGpuOnlySize() : data.limit();
        VulkanBuffer buffer = bufferPool.obtain(size, VulkanBuffer.SHADER_USAGE,
                !gpuOnly && bo.getAccessHint() == BufferObject.AccessHint.Stream ? VulkanBuffer.Memory.Upload
                        : VulkanBuffer.Memory.Device);
        if (!gpuOnly) {
            long address = buffer.address != 0L ? buffer.address : commands.allocate(size, 16);
            MemoryUtil.memCopy(MemoryUtil.memAddress0(data), address, size);
            finishUpload(buffer, size);
        }
        if (bo.getId() == NativeObject.INVALID_ID) {
            bo.setId(nextId++);
            objects.registerObject(bo);
        }
        if (old != null) {
            commands.whenUnused(() -> bufferPool.recycle(old));
        }
        bufferObjects.put(bo.getId(), buffer);
        resourcesDirty = true;
        return buffer;
    }

    @Override
    public void deleteBuffer(BufferObject bo) {
        if (bo.getId() == NativeObject.INVALID_ID) {
            return;
        }
        VulkanBuffer buffer = bufferObjects.remove(bo.getId());
        if (buffer != null) {
            commands.whenUnused(buffer::destroy);
        }
        resourcesDirty = true;
        objects.unregisterObject(bo);
        bo.resetObject();
    }

    @Override
    public void setShaderStorageBufferObject(int bindingPoint, BufferObject bufferObject) {
        bind(boundStorageBuffers, bindingPoint, bufferObject);
    }

    @Override
    public void setUniformBufferObject(int bindingPoint, BufferObject bufferObject) {
        bind(boundUniformBuffers, bindingPoint, bufferObject);
    }

    private void bind(BufferObject[] bindings, int bindingPoint, BufferObject bufferObject) {
        if (bufferObject.isUpdateNeeded()) {
            updateBufferObject(bufferObject);
        }
        if (bindings[bindingPoint] != bufferObject) {
            bindings[bindingPoint] = bufferObject;
            resourcesDirty = true;
        }
    }

    // Shaders

    @Override
    public void setShader(Shader shader) {
        if (shader == null) {
            throw new IllegalArgumentException("Shader cannot be null");
        }
        if (shader.isUpdateNeeded()) {
            updateShader(shader);
        }
        VulkanProgram next = programs.get(shader.getId());
        ListMap<String, Uniform> uniforms = shader.getUniformMap();
        for (int i = 0; i < uniforms.size(); i++) {
            Uniform uniform = uniforms.getValue(i);
            if (uniform.isUpdateNeeded() && uniform.getVarType() != null) {
                resourcesDirty |= next.setUniform(i, uniform);
                uniform.clearUpdateNeeded();
                statistics.onUniformSet();
            }
        }
        ListMap<String, ShaderBufferBlock> blocks = shader.getBufferBlockMap();
        for (int i = 0; i < blocks.size(); i++) {
            ShaderBufferBlock block = blocks.getValue(i);
            BufferObject buffer = block.getBufferObject();
            if (buffer != null && buffer.isUpdateNeeded()) {
                updateBufferObject(buffer);
            }
            VulkanProgram.Resource resource = next.getResource(block.getName());
            if (resource != null && resource.buffer != buffer) {
                resource.buffer = buffer;
                resourcesDirty = true;
            }
            block.clearUpdateNeeded();
        }
        boolean switched = program != next;
        if (switched) {
            program = next;
            pipelineDirty = true;
            resourcesDirty = true;
        }
        boundShader = shader;
        statistics.onShaderUse(shader, switched);
    }

    private void updateShader(Shader shader) {
        ShaderType lastVertexStage = ShaderType.Vertex;
        for (ShaderSource source : shader.getSources()) {
            if (source.getType() == ShaderType.Geometry || source.getType() == ShaderType.TessellationEvaluation
                    && lastVertexStage != ShaderType.Geometry) {
                lastVertexStage = source.getType();
            } else if (source.getType() == ShaderType.Mesh) {
                lastVertexStage = ShaderType.Mesh;
            }
        }
        List<VulkanProgram.Stage> stages = new ArrayList<>();
        Map<String, double[]> defaults = new HashMap<>();
        for (ShaderSource source : shader.getSources()) {
            boolean convertDepth = !device.depthClipControl && source.getType() == lastVertexStage;
            ByteBuffer code;
            byte[] bytes = source.getByteCode();
            if (bytes == null) {
                code = compiler.compile(source, linearizeSrgbImages, convertDepth);
                defaults.putAll(VulkanShaderCompiler.uniformDefaults(source));
            } else if (convertDepth) {
                throw new RendererException("SPIR-V shaders need the Vulkan extension VK_EXT_depth_clip_control,"
                        + " which is not supported by " + device.deviceName);
            } else {
                code = ByteBuffer.allocateDirect(bytes.length).order(ByteOrder.nativeOrder());
                code.put(bytes).flip();
            }
            stages.add(new VulkanProgram.Stage(source.getType(), source.getGroup(), source.getEntryPoint(), code,
                    bytes != null));
            source.clearUpdateNeeded();
        }
        // In the order in which they run. The flags have that order too, apart from mesh shaders.
        stages.sort(Comparator.comparing((VulkanProgram.Stage stage) -> stage.type == ShaderType.Fragment)
                .thenComparing(stage -> stage.flag));

        VulkanProgram created = new VulkanProgram(device, stages, shader.toString());
        defaults.forEach(created::setDefault);
        if (shader.getId() == NativeObject.INVALID_ID) {
            shader.setId(nextId++);
            objects.registerObject(shader);
            statistics.onNewShader();
        } else {
            releaseProgram(shader.getId());
        }
        programs.put(shader.getId(), created);
        pipelines.prepare(created);
        ListMap<String, Uniform> uniforms = shader.getUniformMap();
        for (int i = 0; i < uniforms.size(); i++) {
            // The new program has none of the values yet.
            uniforms.getValue(i).reset();
        }
        shader.clearUpdateNeeded();
    }

    private void releaseProgram(int id) {
        VulkanProgram old = programs.remove(id);
        if (old == null) {
            return;
        }
        if (program == old) {
            program = null;
            boundShader = null;
        }
        VulkanPipelines owner = pipelines;
        commands.whenUnused(() -> {
            owner.remove(old);
            old.destroy();
        });
    }

    @Override
    public void deleteShader(Shader shader) {
        if (shader.getId() == NativeObject.INVALID_ID) {
            logger.warning("Shader is not uploaded to GPU, cannot delete.");
            return;
        }
        releaseProgram(shader.getId());
        objects.unregisterObject(shader);
        shader.resetObject();
        statistics.onDeleteShader();
    }

    @Override
    public void deleteShaderSource(ShaderSource source) {
        source.resetObject();
    }

    // Drawing

    @Override
    public void renderMesh(Mesh mesh, int lod, int count, VertexBuffer[] instanceData) {
        if (mesh.getVertexCount() == 0 || mesh.getTriangleCount() == 0 || count == 0) {
            return;
        }
        if (program == null) {
            throw new IllegalStateException("Cannot render mesh without shader bound");
        }
        if (program.mesh) {
            throw new RendererException("A mesh shader can't read vertices: " + boundShader);
        }
        int instances = Math.max(mesh.getInstanceCount(), count);
        statistics.onMeshDrawn(mesh, lod, instances);

        VertexBuffer indices = mesh.getNumLodLevels() > 0 ? mesh.getLodLevel(lod)
                : mesh.getBuffer(VertexBuffer.Type.Index);
        if (indices != null && indices.isUpdateNeeded()) {
            updateBufferData(indices);
        }
        gatherVertexBuffers(mesh, instanceData);
        prepareResources();
        if (program.writesStorage && buffersReadBefore) {
            endRendering();
        }
        beginRendering(depthTest && depthWrite || stencilTest);

        VkCommandBuffer cmd = commands.main();
        recordDynamicState(cmd);
        recordVertexBuffers(cmd);
        Mesh.Mode mode = mesh.getMode();
        if (mode == Mesh.Mode.Hybrid) {
            drawHybrid(cmd, mesh, indices, instances);
            return;
        }
        bindPipeline(cmd, topology(mode), mode == Mesh.Mode.Patch ? mesh.getPatchVertexCount() : 0);
        bindDescriptors(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS);
        int elements = indices == null ? mesh.getVertexCount() : indices.getData().limit();
        if (mode == Mesh.Mode.LineLoop) {
            drawLineLoop(cmd, indices, elements, instances);
        } else if (indices != null) {
            bindIndexBuffer(cmd, indices);
            vkCmdDrawIndexed(cmd, elements, instances, 0, 0, 0);
        } else {
            vkCmdDraw(cmd, elements, instances, 0, 0);
        }
    }

    @Override
    public void drawIndirect(Mesh.Mode mode, BufferObject indices, BufferObject arguments, int offset) {
        if (mode == Mesh.Mode.Hybrid || mode == Mesh.Mode.LineLoop || mode == Mesh.Mode.Patch) {
            throw new IllegalArgumentException("Indirect drawing doesn't support the mode " + mode);
        }
        if (indices != null && indices.isUpdateNeeded()) {
            updateBufferObject(indices);
        }
        VkCommandBuffer cmd = beginIndirect(arguments, false);
        bindPipeline(cmd, topology(mode), 0);
        bindDescriptors(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS);
        long argumentBuffer = usedBuffer(arguments).handle;
        if (indices == null) {
            vkCmdDrawIndirect(cmd, argumentBuffer, offset, 1, 0);
        } else {
            vkCmdBindIndexBuffer(cmd, usedBuffer(indices).handle, 0, VK_INDEX_TYPE_UINT32);
            recordedIndexBuffer = 0L;
            vkCmdDrawIndexedIndirect(cmd, argumentBuffer, offset, 1, 0);
        }
    }

    @Override
    public void drawMeshTasksIndirect(BufferObject arguments, int offset) {
        VkCommandBuffer cmd = beginIndirect(arguments, true);
        bindPipeline(cmd, VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST, 0);
        bindDescriptors(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS);
        vkCmdDrawMeshTasksIndirectEXT(cmd, usedBuffer(arguments).handle, offset, 1, 0);
    }

    /** Prepares everything but the pipeline for an indirect draw without vertex buffers. */
    private VkCommandBuffer beginIndirect(BufferObject arguments, boolean mesh) {
        if (program == null) {
            throw new IllegalStateException("Cannot draw without shader bound");
        }
        if (program.mesh != mesh) {
            throw new RendererException("The shader has " + (mesh ? "no" : "a") + " mesh shader: " + boundShader);
        }
        if (arguments.isUpdateNeeded()) {
            updateBufferObject(arguments);
        }
        gatherVertexBuffers(NO_ATTRIBUTES, null);
        prepareResources();
        if (storageWritten || program.writesStorage && buffersReadBefore) {
            endRendering();
        }
        beginRendering(depthTest && depthWrite || stencilTest);
        buffersRead = true;
        VkCommandBuffer cmd = commands.main();
        recordDynamicState(cmd);
        recordVertexBuffers(cmd);
        return cmd;
    }

    private static int topology(Mesh.Mode mode) {
        switch (mode) {
            case Points:
                return VK_PRIMITIVE_TOPOLOGY_POINT_LIST;
            case Lines:
                return VK_PRIMITIVE_TOPOLOGY_LINE_LIST;
            case LineLoop:
            case LineStrip:
                return VK_PRIMITIVE_TOPOLOGY_LINE_STRIP;
            case Triangles:
                return VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
            case TriangleFan:
                return VK_PRIMITIVE_TOPOLOGY_TRIANGLE_FAN;
            case TriangleStrip:
                return VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP;
            case Patch:
                return VK_PRIMITIVE_TOPOLOGY_PATCH_LIST;
            default:
                throw new UnsupportedOperationException("Unrecognized mesh mode: " + mode);
        }
    }

    private static int topologyClass(int topology) {
        switch (topology) {
            case VK_PRIMITIVE_TOPOLOGY_POINT_LIST:
            case VK_PRIMITIVE_TOPOLOGY_PATCH_LIST:
                return topology;
            case VK_PRIMITIVE_TOPOLOGY_LINE_LIST:
            case VK_PRIMITIVE_TOPOLOGY_LINE_STRIP:
                return VK_PRIMITIVE_TOPOLOGY_LINE_LIST;
            default:
                return VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
        }
    }

    private void drawHybrid(VkCommandBuffer cmd, Mesh mesh, VertexBuffer indices, int instances) {
        int[] modeStart = mesh.getModeStart();
        int[] lengths = mesh.getElementLengths();
        bindIndexBuffer(cmd, indices);
        int topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
        int first = 0;
        for (int i = 0; i < lengths.length; i++) {
            if (i == modeStart[1]) {
                topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP;
            } else if (i == modeStart[2]) {
                topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_FAN;
            }
            bindPipeline(cmd, topology, 0);
            bindDescriptors(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS);
            vkCmdDrawIndexed(cmd, lengths[i], instances, first, 0, 0);
            first += lengths[i];
        }
    }

    /** Vulkan has no line loops, so the first vertex is repeated at the end of a strip. */
    private void drawLineLoop(VkCommandBuffer cmd, VertexBuffer indices, int elements, int instances) {
        long address = commands.allocate((elements + 1) * 4L, 16);
        for (int i = 0; i <= elements; i++) {
            int element = i == elements ? 0 : i;
            MemoryUtil.memPutInt(address + i * 4L, indices == null ? element : readIndex(indices, element));
        }
        vkCmdBindIndexBuffer(cmd, commands.chunk.buffer.handle, commands.chunkOffset, VK_INDEX_TYPE_UINT32);
        recordedIndexBuffer = 0L;
        vkCmdDrawIndexed(cmd, elements + 1, instances, 0, 0, 0);
    }

    private static int readIndex(VertexBuffer indices, int element) {
        long data = MemoryUtil.memAddress0(indices.getData());
        switch (indices.getFormat()) {
            case UnsignedByte:
                return MemoryUtil.memGetByte(data + element) & 0xff;
            case UnsignedShort:
                return MemoryUtil.memGetShort(data + element * 2L) & 0xffff;
            default:
                return MemoryUtil.memGetInt(data + element * 4L);
        }
    }

    private void bindIndexBuffer(VkCommandBuffer cmd, VertexBuffer indices) {
        GeometryBuffer buffer = geometryBuffers.get(indices.getId());
        if (recordedIndexBuffer != buffer.buffer.handle || recordedIndexType != buffer.indexType) {
            vkCmdBindIndexBuffer(cmd, buffer.buffer.handle, 0, buffer.indexType);
            recordedIndexBuffer = buffer.buffer.handle;
            recordedIndexType = buffer.indexType;
        }
    }

    /** Finds the buffer of every shader input and describes its layout in the pipeline key. */
    private void gatherVertexBuffers(Mesh mesh, VertexBuffer[] instanceData) {
        VertexBuffer interleaved = mesh.getBuffer(VertexBuffer.Type.InterleavedData);
        if (interleaved != null && interleaved.isUpdateNeeded()) {
            updateBufferData(interleaved);
        }
        List<VulkanProgram.Input> inputs = program.inputs;
        int count = inputs.size();
        if (count > VulkanPipelines.Key.MAX_INPUTS) {
            throw new RendererException("The shader has too many vertex attributes: " + count);
        }
        for (int i = 0; i < count; i++) {
            VulkanProgram.Input input = inputs.get(i);
            VertexBuffer vb = findBuffer(mesh, instanceData, input.bufferType);
            int format;
            int stride;
            int step;
            if (vb == null) {
                vertexHandles[i] = defaultAttributes.handle;
                vertexOffsets[i] = input.isInteger() ? DEFAULT_INTEGERS : 0;
                format = !input.isInteger() ? VK_FORMAT_R32G32B32A32_SFLOAT
                        : input.baseType == SPVC_BASETYPE_UINT32
                                ? VK_FORMAT_R32G32B32A32_UINT : VK_FORMAT_R32G32B32A32_SINT;
                stride = 0;
                step = 0;
            } else {
                VertexBuffer storage = vb;
                if (vb.getStride() != 0 && interleaved != null) {
                    storage = interleaved;
                } else if (vb.isUpdateNeeded()) {
                    updateBufferData(vb);
                }
                GeometryBuffer buffer = geometryBuffers.get(storage.getId());
                vertexHandles[i] = buffer.buffer.handle;
                vertexOffsets[i] = vb.getOffset();
                int components = vb.getNumComponents();
                int columnComponents = Math.min(4, components);
                boolean misaligned = isMisaligned(vb);
                boolean needsFloats = storage == vb ? buffer.needsFloats : needsConversion(vb);
                if ((needsFloats || misaligned) && !input.isInteger()) {
                    vertexHandles[i] = convertedBuffer(vb, storage, buffer, false).handle;
                    vertexOffsets[i] = 0;
                    format = vertexFormat(VertexBuffer.Format.Float, columnComponents, false, false);
                    stride = components * 4;
                } else if (input.isInteger() && (misaligned || isSmallInteger(vb.getFormat())
                        && isUnsigned(vb.getFormat()) != isUnsigned(input))) {
                    vertexHandles[i] = convertedBuffer(vb, storage, buffer, true).handle;
                    vertexOffsets[i] = 0;
                    format = vertexFormat(isUnsigned(input) ? VertexBuffer.Format.UnsignedInt
                            : VertexBuffer.Format.Int, columnComponents, false, true);
                    stride = components * 4;
                } else {
                    VertexBuffer.Format source = vb.getFormat();
                    if (input.isInteger() && source.getComponentSize() == 4) {
                        source = isUnsigned(input) ? VertexBuffer.Format.UnsignedInt : VertexBuffer.Format.Int;
                    }
                    format = vertexFormat(source, columnComponents, vb.isNormalized(), input.isInteger());
                    stride = vb.getStride() != 0 ? vb.getStride()
                            : components * vb.getFormat().getComponentSize();
                }
                step = vb.isInstanced() ? Math.max(1, vb.getInstanceSpan()) : 0;
                if (step > 1 && !device.vertexAttributeDivisor) {
                    throw new RendererException("Instance spans above 1 are not supported by "
                            + device.deviceName);
                }
            }
            setKeyInput(i * VulkanPipelines.Key.INPUT_SIZE, input.location, format, stride, step);
        }
        if (pipelineKey.inputCount != count) {
            pipelineKey.inputCount = count;
            pipelineDirty = true;
        }
    }

    private void setKeyInput(int base, int location, int format, int stride, int step) {
        int[] key = pipelineKey.inputs;
        if (key[base] != location || key[base + 1] != format || key[base + 2] != stride || key[base + 3] != step) {
            key[base] = location;
            key[base + 1] = format;
            key[base + 2] = stride;
            key[base + 3] = step;
            pipelineDirty = true;
        }
    }

    private static VertexBuffer findBuffer(Mesh mesh, VertexBuffer[] instanceData, VertexBuffer.Type type) {
        if (type == null) {
            return null;
        }
        VertexBuffer vb = mesh.getBuffer(type);
        if (vb != null && vb.getUsage() != VertexBuffer.Usage.CpuOnly) {
            return vb;
        }
        if (instanceData != null) {
            for (VertexBuffer instance : instanceData) {
                if (instance != null && instance.getBufferType() == type) {
                    return instance;
                }
            }
        }
        return null;
    }

    private void recordVertexBuffers(VkCommandBuffer cmd) {
        int count = program.inputs.size();
        boolean same = recordedVertexCount >= count;
        for (int i = 0; same && i < count; i++) {
            same = recordedVertexHandles[i] == vertexHandles[i] && recordedVertexOffsets[i] == vertexOffsets[i];
        }
        if (same) {
            return;
        }
        try (MemoryStack stack = stackPush()) {
            LongBuffer handles = stack.mallocLong(count);
            handles.put(vertexHandles, 0, count).flip();
            LongBuffer offsets = stack.mallocLong(count);
            offsets.put(vertexOffsets, 0, count).flip();
            vkCmdBindVertexBuffers(cmd, 0, handles, offsets);
        }
        System.arraycopy(vertexHandles, 0, recordedVertexHandles, 0, count);
        System.arraycopy(vertexOffsets, 0, recordedVertexOffsets, 0, count);
        recordedVertexCount = Math.max(recordedVertexCount, count);
    }

    private void bindPipeline(VkCommandBuffer cmd, int topology, int patchVertices) {
        int topologyClass = topologyClass(topology);
        if (pipelineKey.topologyClass != topologyClass || pipelineKey.patchVertices != patchVertices) {
            pipelineKey.topologyClass = topologyClass;
            pipelineKey.patchVertices = patchVertices;
            pipelineDirty = true;
        }
        if (pipelineDirty) {
            pipelineDirty = false;
            pipelineKey.program = program;
            pipelineKey.samples = target.samples;
            pipelineKey.alphaToCoverage = alphaToCoverage && target.samples > 1;
            pipelineKey.colorCount = target.colors.size();
            for (int i = 0; i < pipelineKey.colorCount; i++) {
                pipelineKey.colorFormats[i] = target.colors.get(i).format();
            }
            pipelineKey.depthFormat = target.depth == null ? VK_FORMAT_UNDEFINED : target.depth.format();
            pipelineKey.stencilFormat = target.hasStencil() ? pipelineKey.depthFormat : VK_FORMAT_UNDEFINED;
            long pipeline = pipelines.get(pipelineKey);
            if (pipeline != recordedPipeline) {
                vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);
                recordedPipeline = pipeline;
            }
        }
        if (program.mesh) {
            recordedTopology = -1; // the pipeline has none, so the next one needs it again
        } else if (topology != recordedTopology) {
            vkCmdSetPrimitiveTopology(cmd, topology);
            recordedTopology = topology;
        }
    }

    /**
     * Brings all images that the shader reads into the right state. This may end
     * the current render pass, so it has to happen before drawing.
     */
    private void prepareResources() {
        VulkanTarget t = program.compute || program.rayTracing ? null : target();
        List<VulkanProgram.Resource> resources = program.resources;
        for (int i = 0; i < resources.size(); i++) {
            VulkanProgram.Resource resource = resources.get(i);
            switch (resource.kind) {
                case Texture:
                    for (int element = 0; element < resource.count; element++) {
                        VulkanImage image = sampledImage(resource, element);
                        addUse(image, sampledUse(image, t));
                    }
                    break;
                case StorageImage:
                    for (int element = 0; element < resource.count; element++) {
                        addUse(images.get(storageImage(resource, element).getImage().getId()),
                                VulkanImage.Use.Storage);
                    }
                    break;
                case AccelerationStructure:
                    sceneStructure(resource); // builds changes, which can't happen while rendering
                    break;
                default:
                    resourceBuffer(resource); // uploads changes, which can't happen while rendering
            }
        }
        if (program.textureTable != null) {
            useTableImages(textureTable(), t);
        }
        for (int i = 0; i < usedImageCount; i++) {
            prepareImage(usedImages[i], imageUses[i]);
            usedImages[i] = null;
        }
        usedImageCount = 0;
        if (program.textureTable != null) {
            updateTextureTable(textureTable());
        }
    }

    private TextureTable textureTable() {
        TextureTable table = program.textureTable.table;
        return table == null ? emptyTextureTable : table;
    }

    /** Uploads the images of a table and collects those that are not ready to be sampled. */
    private void useTableImages(TextureTable table, VulkanTarget t) {
        for (int i = 0; i < table.size(); i++) {
            Texture texture = table.get(i);
            if (texture != null) {
                VulkanImage image = updateImage(texture.getImage(), texture.getType(), 0);
                VulkanImage.Use use = sampledUse(image, t);
                image.usedIn = commands.recordingId();
                if (image.getUse() != use) {
                    addUse(image, use);
                }
            }
        }
    }

    /** Brings the descriptor set of a table up to date. */
    private void updateTextureTable(TextureTable table) {
        if (table.getId() == NativeObject.INVALID_ID) {
            table.setId(nextId++);
            objects.registerObject(table);
            textureTables.put(table.getId(), new VulkanTextureTable(device, commands));
        }
        VulkanTextureTable gpuTable = textureTables.get(table.getId());
        // An empty table still has one place, because shaders may read it.
        int size = Math.max(1, table.size());
        gpuTable.begin(size);
        for (int i = 0; i < size; i++) {
            Texture texture = i < table.size() ? table.get(i) : null;
            VulkanImage image = texture == null ? null : images.get(texture.getImage().getId());
            int key = 1 << 12;
            if (image == null) {
                image = placeholder(program.textureTable);
                if (image.getUse() != VulkanImage.Use.Sampled) {
                    prepareImage(image, VulkanImage.Use.Sampled);
                }
            } else {
                key = samplerKey(texture, image) & ~3 & 0xffffff; // never compares, and shaders choose the level
            }
            gpuTable.put(i, image, sampler(key));
        }
        textureTableSet = gpuTable.finish(size);
    }

    @Override
    public void deleteTextureTable(TextureTable table) {
        if (table.getId() == NativeObject.INVALID_ID) {
            return;
        }
        VulkanTextureTable gpuTable = textureTables.remove(table.getId());
        if (gpuTable != null) {
            gpuTable.destroyLater();
        }
        recordedTextureTableSet = 0L;
        objects.unregisterObject(table);
        table.resetObject();
    }

    /** Collects how the images are used, because the same image can be bound in several ways. */
    private void addUse(VulkanImage image, VulkanImage.Use use) {
        image.usedIn = commands.recordingId();
        for (int i = 0; i < usedImageCount; i++) {
            if (usedImages[i] == image) {
                if (imageUses[i] != use) {
                    imageUses[i] = VulkanImage.Use.Feedback;
                }
                return;
            }
        }
        if (usedImageCount == usedImages.length) {
            usedImages = Arrays.copyOf(usedImages, usedImageCount * 2);
            imageUses = Arrays.copyOf(imageUses, usedImageCount * 2);
        }
        usedImages[usedImageCount] = image;
        imageUses[usedImageCount++] = use;
    }

    /** Returns how an image is used that a shader samples while drawing to a target. */
    private VulkanImage.Use sampledUse(VulkanImage image, VulkanTarget t) {
        if (t != null && t.isColor(image)) {
            return VulkanImage.Use.Feedback;
        } else if (t != null && t.isDepth(image)) {
            boolean written = depthTest && depthWrite || stencilTest || t.clearDepth || t.clearStencil;
            return written ? VulkanImage.Use.Feedback : VulkanImage.Use.DepthReadOnly;
        }
        return VulkanImage.Use.Sampled;
    }

    private void prepareImage(VulkanImage image, VulkanImage.Use use) {
        if (image.getUse() != use) {
            flushClears();
            endRendering();
            flushStorageBarrier();
            commands.transition(image, use);
            resourcesDirty = true;
        }
    }

    private VulkanImage sampledImage(VulkanProgram.Resource resource, int element) {
        int unit = resource.units[element];
        VulkanImage image = unit >= 0 && unit < UNITS ? boundImages[unit] : null;
        if (image == null || image.viewType != resource.viewType || image.samples > 1 != resource.multisampled
                || resource.shadow && !image.format.isDepth()) {
            return placeholder(resource);
        }
        return image;
    }

    private TextureImage storageImage(VulkanProgram.Resource resource, int element) {
        int unit = resource.units[element];
        TextureImage image = unit >= 0 && unit < UNITS ? boundStorageImages[unit] : null;
        if (image == null) {
            throw new RendererException("No image is set for " + resource.name);
        }
        return image;
    }

    private VulkanBuffer resourceBuffer(VulkanProgram.Resource resource) {
        BufferObject bo = resource.buffer;
        if (bo == null) {
            BufferObject[] bindings = resource.kind == VulkanProgram.ResourceKind.UniformBuffer
                    ? boundUniformBuffers : boundStorageBuffers;
            int binding = resource.declaredBinding;
            bo = binding >= 0 && binding < bindings.length ? bindings[binding] : null;
        }
        if (bo != null && bo.isUpdateNeeded()) {
            updateBufferObject(bo);
        }
        VulkanBuffer buffer = bo == null || bo.getId() == NativeObject.INVALID_ID ? null : usedBuffer(bo);
        return buffer == null ? emptyBuffer : buffer;
    }

    /** Returns the buffer for use in the main commands, which later uploads must not overtake. */
    private VulkanBuffer usedBuffer(BufferObject bo) {
        VulkanBuffer buffer = bufferObjects.get(bo.getId());
        if (buffer != null) {
            buffer.usedIn = commands.recordingId();
        }
        return buffer;
    }

    private void bindDescriptors(VkCommandBuffer cmd, int bindPoint) {
        boolean programChanged = recordedProgram != program;
        if (!program.uniformBlocks.isEmpty()) {
            boolean moved = uploadUniforms();
            if (moved || programChanged) {
                try (MemoryStack stack = stackPush()) {
                    int count = program.uniformBlocks.size();
                    IntBuffer offsets = stack.mallocInt(count);
                    for (int i = 0; i < count; i++) {
                        offsets.put(i, (int) program.uniformBlocks.get(i).uploadedOffset);
                    }
                    vkCmdBindDescriptorSets(cmd, bindPoint, program.pipelineLayout, VulkanProgram.UNIFORM_SET,
                            stack.longs(program.uniformSet), offsets);
                }
            }
        }
        if (!program.resources.isEmpty() && (resourcesDirty || programChanged)) {
            long set = resourceSet();
            try (MemoryStack stack = stackPush()) {
                vkCmdBindDescriptorSets(cmd, bindPoint, program.pipelineLayout, VulkanProgram.RESOURCE_SET,
                        stack.longs(set), null);
            }
        }
        if (program.textureTable != null && (programChanged || textureTableSet != recordedTextureTableSet)) {
            try (MemoryStack stack = stackPush()) {
                vkCmdBindDescriptorSets(cmd, bindPoint, program.pipelineLayout,
                        VulkanProgram.TEXTURE_TABLE_SET, stack.longs(textureTableSet), null);
            }
            recordedTextureTableSet = textureTableSet;
        }
        resourcesDirty = false;
        recordedProgram = program;
        storageWritten |= program.writesStorage;
        buffersRead |= program.usesBuffers;
    }

    /**
     * Copies the uniform values of the program to memory of this frame if needed.
     *
     * @return true if the values are in a new place
     */
    private boolean uploadUniforms() {
        boolean newFrame = program.uniformFrame != commands.frameNumber();
        if (!program.uniformsDirty && !newFrame) {
            return false;
        }
        List<VulkanProgram.UniformBlock> blocks = program.uniformBlocks;
        int alignment = Math.max(16, device.uniformAlignment);
        boolean all = newFrame;
        long address = commands.allocate(uniformUploadSize(blocks, all, alignment), alignment);
        if (!all && program.uniformChunk != commands.chunk) {
            // All blocks have to be in the same buffer.
            all = true;
            address = commands.allocate(uniformUploadSize(blocks, true, alignment), alignment);
        }
        long offset = commands.chunkOffset;
        for (int i = 0; i < blocks.size(); i++) {
            VulkanProgram.UniformBlock block = blocks.get(i);
            if (all || block.dirty) {
                MemoryUtil.memCopy(block.data, address, block.size);
                block.uploadedOffset = offset;
                block.dirty = false;
                long used = block.size + alignment - 1 & -alignment;
                address += used;
                offset += used;
            }
        }
        program.uniformsDirty = false;
        if (newFrame || program.uniformChunk != commands.chunk) {
            program.uniformFrame = commands.frameNumber();
            program.uniformChunk = commands.chunk;
            program.uniformSet = uniformSet(commands.chunk.buffer);
        }
        return true;
    }

    private static long uniformUploadSize(List<VulkanProgram.UniformBlock> blocks, boolean all, int alignment) {
        long size = 0;
        for (int i = 0; i < blocks.size(); i++) {
            if (all || blocks.get(i).dirty) {
                size += blocks.get(i).size + alignment - 1 & -alignment;
            }
        }
        return size;
    }

    /** Returns a descriptor set for the uniform blocks of the program in the given buffer. */
    private long uniformSet(VulkanBuffer buffer) {
        descriptorKey.reset(program.id * 2L);
        descriptorKey.add(buffer.id);
        long set = descriptors.find(descriptorKey);
        if (set != 0L) {
            return set;
        }
        set = descriptors.create(descriptorKey, program.uniformSetLayout);
        List<VulkanProgram.UniformBlock> blocks = program.uniformBlocks;
        try (MemoryStack stack = stackPush()) {
            VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(blocks.size(), stack);
            for (int i = 0; i < blocks.size(); i++) {
                writes.get(i).sType$Default().dstSet(set).dstBinding(blocks.get(i).binding)
                        .descriptorCount(1).descriptorType(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC)
                        .pBufferInfo(VkDescriptorBufferInfo.calloc(1, stack)
                                .buffer(buffer.handle).range(blocks.get(i).size));
            }
            vkUpdateDescriptorSets(device.device, writes, null);
        }
        return set;
    }

    /** Returns a descriptor set with everything that is bound, reusing an older one if possible. */
    private long resourceSet() {
        descriptorKey.reset(program.id * 2L + 1);
        List<VulkanProgram.Resource> resources = program.resources;
        for (int i = 0; i < resources.size(); i++) {
            VulkanProgram.Resource resource = resources.get(i);
            for (int element = 0; element < resource.count; element++) {
                addToKey(descriptorKey, resource, element);
            }
        }
        long set = descriptors.find(descriptorKey);
        if (set == 0L) {
            set = descriptors.create(descriptorKey, program.resourceSetLayout);
            writeResources(set);
        }
        return set;
    }

    /** Adds two numbers: what is bound, and how. */
    private void addToKey(VulkanDescriptors.Key key, VulkanProgram.Resource resource, int element) {
        switch (resource.kind) {
            case Texture: {
                VulkanImage image = sampledImage(resource, element);
                key.add(image.id);
                key.add((long) image.getUse().layout << 32 | samplerKey(resource, element));
                break;
            }
            case StorageImage: {
                TextureImage texture = storageImage(resource, element);
                key.add(images.get(texture.getImage().getId()).id);
                key.add((long) texture.getLevel() << 32 | (texture.isLayered() ? -1 : texture.getLayer()) & 0xffffffffL);
                break;
            }
            case AccelerationStructure:
                key.add(sceneStructure(resource).id);
                key.add(0L);
                break;
            default:
                key.add(resourceBuffer(resource).id);
                key.add(0L);
        }
    }

    private int samplerKey(VulkanProgram.Resource resource, int element) {
        int unit = resource.units[element];
        int key = unit >= 0 && unit < UNITS && boundImages[unit] != null && !resource.multisampled
                ? boundSamplers[unit] : 1 << 12;
        // Comparing depends on the shader. OpenGL leaves it undefined if the texture disagrees.
        if (!resource.shadow) {
            return key & ~3;
        }
        return (key & 3) == 0 ? key | 1 : key;
    }

    private void writeResources(long set) {
        List<VulkanProgram.Resource> resources = program.resources;
        try (MemoryStack stack = stackPush()) {
            VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(resources.size(), stack);
            for (int i = 0; i < resources.size(); i++) {
                VulkanProgram.Resource resource = resources.get(i);
                VkWriteDescriptorSet write = writes.get(i).sType$Default().dstSet(set)
                        .dstBinding(resource.binding).descriptorCount(resource.count)
                        .descriptorType(resource.descriptorType());
                if (resource.kind == VulkanProgram.ResourceKind.Texture
                        || resource.kind == VulkanProgram.ResourceKind.StorageImage) {
                    VkDescriptorImageInfo.Buffer info = VkDescriptorImageInfo.calloc(resource.count, stack);
                    for (int element = 0; element < resource.count; element++) {
                        if (resource.kind == VulkanProgram.ResourceKind.Texture) {
                            VulkanImage image = sampledImage(resource, element);
                            info.get(element).imageView(image.sampledView())
                                    .sampler(sampler(samplerKey(resource, element)))
                                    .imageLayout(image.getUse().layout);
                        } else {
                            TextureImage texture = storageImage(resource, element);
                            info.get(element).imageView(images.get(texture.getImage().getId()).storageView(
                                    texture.getLevel(), texture.isLayered() ? -1 : texture.getLayer()))
                                    .imageLayout(VK_IMAGE_LAYOUT_GENERAL);
                        }
                    }
                    write.pImageInfo(info);
                } else if (resource.kind == VulkanProgram.ResourceKind.AccelerationStructure) {
                    write.pNext(VkWriteDescriptorSetAccelerationStructureKHR.calloc(stack).sType$Default()
                            .pAccelerationStructures(stack.longs(sceneStructure(resource).handle)));
                } else {
                    VkDescriptorBufferInfo.Buffer info = VkDescriptorBufferInfo.calloc(resource.count, stack);
                    long limit = resource.kind == VulkanProgram.ResourceKind.UniformBuffer
                            ? device.maxUniformBufferRange : device.maxStorageBufferRange;
                    for (int element = 0; element < resource.count; element++) {
                        VulkanBuffer buffer = resourceBuffer(resource);
                        info.get(element).buffer(buffer.handle).range(Math.min(buffer.size, limit));
                    }
                    write.pBufferInfo(info);
                }
            }
            vkUpdateDescriptorSets(device.device, writes, null);
        }
    }

    @Override
    public void dispatchCompute(Shader shader, int groupsX, int groupsY, int groupsZ) {
        dispatch(shader, false, null, () -> vkCmdDispatch(commands.main(), groupsX, groupsY, groupsZ));
    }

    @Override
    public void dispatchComputeIndirect(Shader shader, BufferObject arguments, int offset) {
        dispatch(shader, false, arguments, () -> vkCmdDispatchIndirect(commands.main(),
                usedBuffer(arguments).handle, offset));
    }

    @Override
    public void traceRays(Shader shader, int width, int height, int depth) {
        if (!device.rayTracingPipeline) {
            throw new RendererException("Ray tracing pipelines are not supported by " + device.deviceName);
        }
        dispatch(shader, true, null, () -> pipelines.getRayTracing(program)
                .trace(commands.main(), width, height, depth));
    }

    /** Runs a command for a compute shader or a ray tracing shader. */
    private void dispatch(Shader shader, boolean rays, BufferObject arguments, Runnable command) {
        Shader previous = boundShader;
        setShader(shader);
        if (!(rays ? program.rayTracing : program.compute)) {
            throw new RendererException("The shader has no " + (rays ? "ray generation" : "compute") + " stage: "
                    + shader);
        }
        int bindPoint = rays ? VK_PIPELINE_BIND_POINT_RAY_TRACING_KHR : VK_PIPELINE_BIND_POINT_COMPUTE;
        flushClears();
        endRendering();
        flushStorageBarrier(program.writesStorage);
        if (arguments != null) {
            if (arguments.isUpdateNeeded()) {
                updateBufferObject(arguments);
            }
            buffersRead = true;
        }
        prepareResources();
        commands.flushBarriers();
        VkCommandBuffer cmd = commands.main();
        vkCmdBindPipeline(cmd, bindPoint,
                rays ? pipelines.getRayTracing(program).handle : pipelines.getCompute(program));
        // This has its own bindings, so nothing that was recorded for drawing counts, and vice versa.
        recordedProgram = null;
        bindDescriptors(cmd, bindPoint);
        command.run();
        recordedProgram = null;
        program = previous == null ? null : programs.get(previous.getId());
        boundShader = previous;
        pipelineDirty = true;
        resourcesDirty = true;
    }

    // Ray tracing

    @Override
    public void updateRayTracingScene(RayTracingScene scene) {
        if (!device.rayQuery) {
            throw new RendererException("Ray tracing is not supported by " + device.deviceName);
        }
        List<RayTracingScene.Instance> instances = scene.getInstances();
        // Uploading a buffer may record copies, so all uploads come first.
        for (int i = 0; i < instances.size(); i++) {
            uploadTriangles(instances.get(i).getMesh());
        }
        flushClears();
        endRendering();
        flushStorageBarrier();
        rayTracing.beginBuilds();
        VulkanRayTracing.Structure[] meshes = new VulkanRayTracing.Structure[instances.size()];
        boolean built = false;
        for (int i = 0; i < meshes.length; i++) {
            RayTracingMesh mesh = instances.get(i).getMesh();
            built |= updateStructure(mesh);
            meshes[i] = mesh.getId() == NativeObject.INVALID_ID ? null : meshStructures.get(mesh.getId());
        }
        if (built) {
            rayTracing.finishBuilds();
        }
        if (scene.getId() == NativeObject.INVALID_ID) {
            scene.setId(nextId++);
            objects.registerObject(scene);
        }
        sceneStructures.put(scene.getId(),
                rayTracing.buildScene(sceneStructures.get(scene.getId()), instances, meshes));
        rayTracing.endBuilds();
        scene.clearUpdateNeeded();
        resourcesDirty = true;
    }

    /** Brings the buffers that hold the triangles of a mesh to the GPU. */
    private void uploadTriangles(RayTracingMesh source) {
        BufferObject positions = source.getPositions();
        if (positions != null) {
            if (positions.isUpdateNeeded()) {
                updateBufferObject(positions);
            }
        } else {
            VertexBuffer storage = positionStorage(source.getMesh());
            if (storage.isUpdateNeeded()) {
                updateBufferData(storage);
            }
        }
        VertexBuffer indices = source.getTriangleIndices();
        if (indices != null && indices.isUpdateNeeded()) {
            updateBufferData(indices);
        }
    }

    private static VertexBuffer positionStorage(Mesh mesh) {
        VertexBuffer position = mesh.getBuffer(VertexBuffer.Type.Position);
        VertexBuffer interleaved = mesh.getBuffer(VertexBuffer.Type.InterleavedData);
        return position.getStride() != 0 && interleaved != null ? interleaved : position;
    }

    /** Finds the uploaded buffers that hold the triangles of a mesh. */
    private void describeTriangles(RayTracingMesh source, VulkanRayTracing.Triangles t) {
        Mesh mesh = source.getMesh();
        VulkanBuffer vertices;
        if (source.getPositions() != null) {
            vertices = bufferObjects.get(source.getPositions().getId());
            t.vertexOffset = 0;
            t.vertexStride = RayTracingMesh.POSITION_STRIDE;
        } else {
            VertexBuffer position = mesh.getBuffer(VertexBuffer.Type.Position);
            vertices = geometryBuffers.get(positionStorage(mesh).getId()).buffer;
            t.vertexOffset = position.getOffset();
            t.vertexStride = position.getStride() != 0 ? position.getStride() : position.getNumComponents() * 4;
        }
        t.vertexCount = mesh.getVertexCount();
        VertexBuffer indices = source.getTriangleIndices();
        if (indices == null) {
            t.setBuffers(vertices, null);
            t.indexType = 0;
            t.triangleCount = t.vertexCount / 3;
        } else {
            GeometryBuffer buffer = geometryBuffers.get(indices.getId());
            t.setBuffers(vertices, buffer.buffer);
            t.indexType = buffer.indexType;
            t.triangleCount = indices.getData().limit() / 3;
        }
    }

    /** Tests whether a structure matches its mesh. The mesh has none if it has no triangles. */
    private boolean isCurrent(RayTracingMesh source, VulkanRayTracing.Structure structure) {
        BufferObject positions = source.getPositions();
        VertexBuffer indices = source.getTriangleIndices();
        if (source.isUpdateNeeded() && structure != null || indices != null && isOutdated(indices)
                || (positions != null ? positions.isUpdateNeeded()
                        : isOutdated(positionStorage(source.getMesh())))) {
            return false;
        }
        describeTriangles(source, triangles);
        return structure == null ? triangles.triangleCount == 0 : structure.triangles.isSame(triangles)
                && meshStructures.get(source.getId()) == structure;
    }

    private static boolean isOutdated(VertexBuffer buffer) {
        return buffer.isUpdateNeeded() || buffer.getId() == NativeObject.INVALID_ID;
    }

    /**
     * Builds the acceleration structure of a mesh if something changed.
     *
     * @return true if commands were recorded
     */
    private boolean updateStructure(RayTracingMesh source) {
        VulkanRayTracing.Triangles t = triangles;
        describeTriangles(source, t);
        VulkanRayTracing.Structure old = source.getId() == NativeObject.INVALID_ID ? null
                : meshStructures.get(source.getId());
        if (t.triangleCount == 0) {
            deleteRayTracingMesh(source);
            return false;
        }
        if (old != null && !source.isUpdateNeeded() && old.triangles.isSame(t)) {
            return false;
        }
        if (old == null) {
            source.setId(nextId++);
            objects.registerObject(source);
        }
        t.vertices.usedIn = commands.recordingId();
        meshStructures.put(source.getId(), rayTracing.buildMesh(old, t, source.isDeforming()));
        source.clearUpdateNeeded();
        return true;
    }

    private VulkanRayTracing.Structure sceneStructure(VulkanProgram.Resource resource) {
        RayTracingScene scene = resource.scene;
        if (scene == null) {
            if (!rayTracing.hasEmpty()) {
                flushClears();
                endRendering();
            }
            return rayTracing.empty();
        }
        if (scene.isUpdateNeeded() || VulkanRayTracing.hasChangedMeshes(
                sceneStructures.get(scene.getId()), structureCheck)) {
            updateRayTracingScene(scene);
        }
        return sceneStructures.get(scene.getId());
    }

    @Override
    public void deleteRayTracingScene(RayTracingScene scene) {
        if (scene.getId() == NativeObject.INVALID_ID) {
            return;
        }
        VulkanRayTracing.Structure structure = sceneStructures.remove(scene.getId());
        if (structure != null) {
            rayTracing.destroyLater(structure);
        }
        resourcesDirty = true;
        objects.unregisterObject(scene);
        scene.resetObject();
    }

    @Override
    public void deleteRayTracingMesh(RayTracingMesh mesh) {
        if (mesh.getId() == NativeObject.INVALID_ID) {
            return;
        }
        VulkanRayTracing.Structure structure = meshStructures.remove(mesh.getId());
        if (structure != null) {
            rayTracing.destroyLater(structure);
        }
        objects.unregisterObject(mesh);
        mesh.resetObject();
    }

    // Settings and queries

    @Override
    public void setDefaultAnisotropicFilter(int level) {
        if (level < 1) {
            throw new IllegalArgumentException("level cannot be less than 1");
        }
        defaultAnisotropicFilter = level;
    }

    @Override
    public int getDefaultAnisotropicFilter() {
        return defaultAnisotropicFilter;
    }

    @Override
    public void setTextureLodBias(float bias) {
        if (!(bias >= -4f && bias < 4f)) {
            throw new IllegalArgumentException("bias must be from -4 to less than 4: " + bias);
        }
        textureLodBias = Math.max(Math.round(bias * LOD_STEPS), -4 * LOD_STEPS);
    }

    @Override
    public float getTextureLodBias() {
        return (float) textureLodBias / LOD_STEPS;
    }

    @Override
    public void setAlphaToCoverage(boolean value) {
        if (alphaToCoverage != value) {
            alphaToCoverage = value;
            pipelineDirty = true;
        }
    }

    @Override
    public boolean getAlphaToCoverage() {
        return alphaToCoverage;
    }

    @Override
    public void setMainFrameBufferSrgb(boolean srgb) {
        if (mainFrameBufferSrgb == srgb) {
            return;
        }
        mainFrameBufferSrgb = srgb;
        if (mainTarget != null) {
            if (target == mainTarget) {
                flushClears();
                endRendering();
                pipelineDirty = true;
            }
            VulkanImage image = mainTarget.colors.get(0).image;
            mainTarget.colors.set(0, new VulkanTarget.Attachment(image, null, null, 0, 0, srgb));
        }
    }

    @Override
    public boolean isMainFrameBufferSrgb() {
        return mainFrameBufferSrgb;
    }

    @Override
    public void setLinearizeSrgbImages(boolean linearize) {
        linearizeSrgbImages = linearize;
        if (linearize) {
            caps.add(Caps.LinearizedTextures);
        } else {
            caps.remove(Caps.LinearizedTextures);
        }
    }

    @Override
    public boolean isLinearizeSrgbImages() {
        return linearizeSrgbImages;
    }

    @Override
    public float getMaxLineWidth() {
        return device.wideLines ? device.maxLineWidth : 1f;
    }

    @Override
    public int[] generateProfilingTasks(int numTasks) {
        int[] tasks = new int[numTasks];
        for (int i = 0; i < numTasks; i++) {
            if (nextQuery == queryPools.size() * QUERY_COUNT) {
                queryPools.add(createQueryPool());
            }
            tasks[i] = nextQuery / 2 + 1; // OpenGL never uses zero either
            nextQuery += 2;
        }
        return tasks;
    }

    private long createQueryPool() {
        try (MemoryStack stack = stackPush()) {
            LongBuffer lp = stack.mallocLong(1);
            VulkanDevice.check(vkCreateQueryPool(device.device, VkQueryPoolCreateInfo.calloc(stack)
                    .sType$Default().queryType(VK_QUERY_TYPE_TIMESTAMP).queryCount(QUERY_COUNT), null, lp),
                    "create a query pool");
            vkResetQueryPool(device.device, lp.get(0), 0, QUERY_COUNT);
            return lp.get(0);
        }
    }

    private long queryPool(int query) {
        return queryPools.get(query / QUERY_COUNT);
    }

    private static int firstQuery(int taskId) {
        return (taskId - 1) * 2;
    }

    @Override
    public void startProfiling(int taskId) {
        flushClears();
        activeQuery = firstQuery(taskId);
        vkResetQueryPool(device.device, queryPool(activeQuery), activeQuery % QUERY_COUNT, 2);
        vkCmdWriteTimestamp2(commands.main(), VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                queryPool(activeQuery), activeQuery % QUERY_COUNT);
    }

    @Override
    public void stopProfiling() {
        if (activeQuery >= 0) {
            flushClears();
            vkCmdWriteTimestamp2(commands.main(), VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                    queryPool(activeQuery), activeQuery % QUERY_COUNT + 1);
            activeQuery = -1;
        }
    }

    @Override
    public long getProfilingTime(int taskId) {
        try (MemoryStack stack = stackPush()) {
            LongBuffer times = stack.mallocLong(2);
            int result = vkGetQueryPoolResults(device.device, queryPool(firstQuery(taskId)),
                    firstQuery(taskId) % QUERY_COUNT, 2, times, 8,
                    VK_QUERY_RESULT_64_BIT);
            return result == VK_SUCCESS ? (long) ((times.get(1) - times.get(0)) * device.timestampPeriod) : 0L;
        }
    }

    @Override
    public boolean isTaskResultAvailable(int taskId) {
        try (MemoryStack stack = stackPush()) {
            return vkGetQueryPoolResults(device.device, queryPool(firstQuery(taskId)),
                    firstQuery(taskId) % QUERY_COUNT, 2, stack.mallocLong(2), 8,
                    VK_QUERY_RESULT_64_BIT) == VK_SUCCESS;
        }
    }

    @Override
    public void pushDebugGroup(String name) {
        if (device.debugUtils) {
            try (MemoryStack stack = stackPush()) {
                vkCmdBeginDebugUtilsLabelEXT(commands.main(), VkDebugUtilsLabelEXT.calloc(stack).sType$Default()
                        .pLabelName(stack.UTF8(name == null ? "Group" : name)));
            }
        }
    }

    @Override
    public void popDebugGroup() {
        if (device.debugUtils) {
            vkCmdEndDebugUtilsLabelEXT(commands.main());
        }
    }

    @Override
    public void deleteFence(GLFence fence) {
        // Fences are created with OpenGL calls, so none can belong to this renderer.
    }

    @Override
    public void registerNativeObject(NativeObject nativeObject) {
        objects.registerObject(nativeObject);
    }
}
