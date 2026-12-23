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
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderContext;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.RendererException;
import com.jme3.renderer.Statistics;
import com.jme3.renderer.TextureUnitException;
import com.jme3.renderer.opengl.GLFence;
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
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.RenderBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.TextureImage;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.IntMap;
import com.jme3.util.ListMap;
import com.jme3.util.MipMapGenerator;
import com.jme3.util.NativeObject;
import com.jme3.util.NativeObjectManager;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.util.spvc.Spvc.SPVC_BASETYPE_INT32;
import static org.lwjgl.util.spvc.Spvc.SPVC_BASETYPE_UINT32;
import static org.lwjgl.vulkan.EXTDebugUtils.vkCmdBeginDebugUtilsLabelEXT;
import static org.lwjgl.vulkan.EXTDebugUtils.vkCmdEndDebugUtilsLabelEXT;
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
    private static final int QUERY_COUNT = 1024;
    /** Where the integer values start in the buffer for missing attributes. */
    private static final int DEFAULT_INTEGERS = 64;

    /** A vertex or index buffer on the GPU. */
    private static final class GeometryBuffer {
        final VulkanBuffer buffer;
        /** True if the components were converted to 32-bit floats. */
        final boolean converted;
        final int indexType;

        GeometryBuffer(VulkanBuffer buffer, boolean converted, int indexType) {
            this.buffer = buffer;
            this.converted = converted;
            this.indexType = indexType;
        }
    }

    /** Identifies a set of bound resources. */
    private static final class ResourceKey {
        long layout;
        long[] values = new long[64];
        int count;

        void add(long value) {
            if (count == values.length) {
                values = Arrays.copyOf(values, count * 2);
            }
            values[count++] = value;
        }

        ResourceKey copy() {
            ResourceKey copy = new ResourceKey();
            copy.layout = layout;
            copy.values = Arrays.copyOf(values, count);
            copy.count = count;
            return copy;
        }

        @Override
        public int hashCode() {
            long h = layout;
            for (int i = 0; i < count; i++) {
                h = h * 31 + values[i];
            }
            return (int) (h ^ h >>> 32);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof ResourceKey)) {
                return false;
            }
            ResourceKey k = (ResourceKey) other;
            return k.layout == layout && k.count == count
                    && Arrays.equals(values, 0, count, k.values, 0, count);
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
    private VulkanShaderCompiler compiler;
    private boolean debug;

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
    private boolean clipEnabled;
    private int clipX;
    private int clipY;
    private int clipWidth;
    private int clipHeight;
    private boolean alphaToCoverage;
    private int defaultAnisotropicFilter = 1;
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
    private boolean dynamicStateDirty = true;
    private boolean pipelineDirty = true;
    private boolean resourcesDirty = true;
    private long recordedPipeline;
    private VulkanProgram recordedProgram;
    private int recordedTopology = -1;
    private final VulkanPipelines.Key pipelineKey = new VulkanPipelines.Key();
    private final ResourceKey resourceKey = new ResourceKey();
    private final Map<ResourceKey, Long> resourceSets = new HashMap<>();
    private long resourceEpoch = -1;
    private final long[] vertexHandles = new long[VulkanPipelines.Key.MAX_INPUTS];
    private final long[] vertexOffsets = new long[VulkanPipelines.Key.MAX_INPUTS];
    private final long[] recordedVertexHandles = new long[VulkanPipelines.Key.MAX_INPUTS];
    private final long[] recordedVertexOffsets = new long[VulkanPipelines.Key.MAX_INPUTS];
    private int recordedVertexCount;
    private long recordedIndexBuffer;
    private int recordedIndexType;

    private long queryPool;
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

    @Override
    public void initialize() {
        if (device != null) {
            return;
        }
        device = new VulkanDevice(window, debug);
        commands = new VulkanCommands(device);
        pipelines = new VulkanPipelines(device);
        compiler = new VulkanShaderCompiler();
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
                Caps.ShaderStorageBufferObject, Caps.UnpackRowLength));
        caps.addAll(EnumSet.of(Caps.HalfFloatTexture, Caps.HalfFloatTextureFilter, Caps.TextureShadowCompare,
                Caps.Rgba8, Caps.Depth32, Caps.SrgbWriteControl,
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
        if (device.samplerAnisotropy) {
            caps.add(Caps.TextureFilterAnisotropic);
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
    public Statistics getStatistics() {
        return statistics;
    }

    private void resetState() {
        backgroundColor.set(0, 0, 0, 0);
        depthTest = false;
        depthWrite = true;
        depthCompare = VK_COMPARE_OP_LESS;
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
        endRendering();
        commands.submit(0L, 0L);
        device.waitIdle();
        objects.deleteAllObjects(this);
        currentFrameBuffer = null;
        mainOverride = null;
        target = null;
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
        if (queryPool != 0L) {
            vkDestroyQueryPool(device.device, queryPool, null);
            queryPool = 0L;
            nextQuery = 0;
            activeQuery = -1;
        }
        defaultAttributes.destroy();
        emptyBuffer.destroy();
        pipelines.destroy();
        compiler.destroy();
        if (swapchain != null) {
            swapchain.destroy();
            swapchain = null;
        }
        device.destroy();
        device = null;
        resourceSets.clear();
        resourceEpoch = -1;
        statistics.clearMemory();
        resetState();
    }

    // Render state

    @Override
    public void setBackgroundColor(ColorRGBA color) {
        backgroundColor.set(color);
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

    private void recordDynamicState(VkCommandBuffer cmd) {
        if (!dynamicStateDirty) {
            return;
        }
        dynamicStateDirty = false;
        try (MemoryStack stack = stackPush()) {
            vkCmdSetViewport(cmd, 0, VkViewport.calloc(1, stack)
                    .x(viewportX).y(viewportY).width(Math.max(1, viewportWidth))
                    .height(Math.max(1, viewportHeight))
                    .minDepth(depthRangeStart).maxDepth(depthRangeEnd));
            VkRect2D.Buffer scissor = VkRect2D.calloc(1, stack);
            fillClipRect(scissor.get(0));
            vkCmdSetScissor(cmd, 0, scissor);
        }
        vkCmdSetCullMode(cmd, cullMode);
        vkCmdSetLineWidth(cmd, device.wideLines ? FastMath.clamp(lineWidth, 1f, device.maxLineWidth) : 1f);
        vkCmdSetDepthTestEnable(cmd, depthTest);
        vkCmdSetDepthWriteEnable(cmd, depthWrite);
        vkCmdSetDepthCompareOp(cmd, depthCompare);
        vkCmdSetDepthBiasEnable(cmd, polyOffset);
        vkCmdSetDepthBias(cmd, polyOffset ? polyOffsetUnits : 0f, 0f, polyOffset ? polyOffsetFactor : 0f);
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
            t.clearDepth |= depth;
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
                clears.get(colorCount).aspectMask(depthAspect).clearValue().depthStencil().set(1f, 0);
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
        flushStorageBarrier();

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
        info.clearValue().depthStencil().set(1f, 0);
        return info;
    }

    private void endRendering() {
        if (rendering) {
            vkCmdEndRendering(commands.main());
            rendering = false;
        }
    }

    /** Makes the results of shader writes to buffers and images visible to what follows. */
    private void flushStorageBarrier() {
        if (storageWritten) {
            storageWritten = false;
            VulkanCommands.memoryBarrier(commands.main(), VulkanCommands.ALL_SHADERS,
                    VK_ACCESS_2_SHADER_STORAGE_WRITE_BIT, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                    VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT);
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
                supportedSamples(fb.getSamples(), depth), usage, true);
        return new VulkanTarget.Attachment(image, null, buffer, 0, 0, srgb);
    }

    private int supportedSamples(int requested, boolean depth) {
        int supported = depth ? device.depthSampleCounts : device.colorSampleCounts;
        int samples = Integer.highestOneBit(Math.max(1, requested));
        while (samples > 1 && (supported & samples) == 0) {
            samples >>= 1;
        }
        return samples;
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
            if (t == target) {
                endRendering();
                target = null;
                currentFrameBuffer = null;
                pipelineDirty = true;
                dynamicStateDirty = true;
            }
            commands.whenUnused(() -> destroyOwnedImages(t));
        }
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

    private void blit(VulkanTarget.Attachment src, int[] srcRect, VulkanTarget.Attachment dst, int[] dstRect) {
        VulkanImage source = src.image;
        int level = src.level;
        int layer = src.layer;
        boolean depth = source.format.isDepth();
        if (depth && source.format.format != dst.image.format.format) {
            throw new RendererException("Depth buffers can only be copied to the same format");
        }
        if (dst.image.samples > 1) {
            if (source.samples != dst.image.samples || source.format.linearFormat != dst.image.format.linearFormat) {
                throw new RendererException("Multisampled framebuffers can only be filled from a framebuffer"
                        + " with the same format and number of samples");
            }
            copyLevel(source, level, layer, dst.image, dst.level, dst.layer);
            return;
        }
        if (source.samples > 1) {
            source = resolve(src);
            level = 0;
            layer = 0;
        }
        commands.transition(source, level, 1, layer, 1, VulkanImage.Use.CopySource, false);
        commands.transition(dst.image, dst.level, 1, dst.layer, 1, VulkanImage.Use.CopyDestination, false);
        commands.flushBarriers();
        try (MemoryStack stack = stackPush()) {
            VkImageBlit.Buffer region = VkImageBlit.calloc(1, stack);
            region.srcSubresource().set(source.format.aspect, level, layer, 1);
            region.dstSubresource().set(source.format.aspect, dst.level, dst.layer, 1);
            region.srcOffsets(0).set(srcRect[0], srcRect[1], 0);
            region.srcOffsets(1).set(srcRect[2], srcRect[3], 1);
            region.dstOffsets(0).set(dstRect[0], dstRect[1], 0);
            region.dstOffsets(1).set(dstRect[2], dstRect[3], 1);
            vkCmdBlitImage(commands.main(), source.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    dst.image.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region, VK_FILTER_NEAREST);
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
        VulkanImage image = src.image;
        boolean depth = image.format.isDepth();
        VulkanImage result = createImage(image.format, VK_IMAGE_VIEW_TYPE_2D, image.width, image.height,
                1, 1, 1, 1, depth ? VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT : 0, false);
        commands.whenUnused(result::destroy);
        if (depth) {
            resolveDepth(src, result);
            return result;
        }
        commands.transition(image, 0, 1, src.layer, 1, VulkanImage.Use.CopySource, false);
        commands.transition(result, VulkanImage.Use.CopyDestination);
        commands.flushBarriers();
        try (MemoryStack stack = stackPush()) {
            VkImageResolve.Buffer region = VkImageResolve.calloc(1, stack);
            region.srcSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, 0, src.layer, 1);
            region.dstSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1);
            region.extent().set(image.width, image.height, 1);
            vkCmdResolveImage(commands.main(), image.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    result.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);
        }
        return result;
    }

    /** Depth can't be resolved by a copy command, only at the end of a render pass. */
    private void resolveDepth(VulkanTarget.Attachment src, VulkanImage dst) {
        commands.transition(src.image, src.level, 1, src.layer, 1, VulkanImage.Use.DepthAttachment, false);
        commands.transition(dst, VulkanImage.Use.DepthAttachment);
        commands.flushBarriers();
        // Resolving counts as color output, which the barriers for depth attachments don't cover.
        VulkanCommands.memoryBarrier(commands.main(), VK_PIPELINE_STAGE_2_ALL_GRAPHICS_BIT,
                VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT, VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT,
                VK_ACCESS_2_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT);
        try (MemoryStack stack = stackPush()) {
            VkRenderingAttachmentInfo depth = VkRenderingAttachmentInfo.calloc(stack).sType$Default()
                    .imageView(src.view()).imageLayout(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL)
                    .resolveMode(VK_RESOLVE_MODE_SAMPLE_ZERO_BIT)
                    .resolveImageView(dst.attachmentView(0, 0, false))
                    .resolveImageLayout(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL)
                    .loadOp(VK_ATTACHMENT_LOAD_OP_LOAD).storeOp(VK_ATTACHMENT_STORE_OP_STORE);
            VkRenderingInfo info = VkRenderingInfo.calloc(stack).sType$Default().layerCount(1)
                    .pDepthAttachment(depth);
            if ((dst.format.aspect & VK_IMAGE_ASPECT_STENCIL_BIT) != 0) {
                info.pStencilAttachment(depth);
            }
            info.renderArea().extent().set(dst.width, dst.height);
            vkCmdBeginRendering(commands.main(), info);
            vkCmdEndRendering(commands.main());
        }
        VulkanCommands.memoryBarrier(commands.main(), VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT,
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
        int pixels = viewportWidth * viewportHeight;
        VulkanBuffer buffer = new VulkanBuffer(device, (long) pixels * image.format.bytesPerBlock,
                VK_BUFFER_USAGE_TRANSFER_DST_BIT, VulkanBuffer.Memory.Readback);
        try (MemoryStack stack = stackPush()) {
            commands.transition(image, level, 1, layer, 1, VulkanImage.Use.CopySource, false);
            commands.flushBarriers();
            VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack)
                    .bufferRowLength(viewportWidth);
            region.imageSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, level, layer, 1);
            region.imageOffset().set(viewportX, viewportY, 0);
            region.imageExtent().set(width, height, 1);
            vkCmdCopyImageToBuffer(commands.main(), image.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    buffer.handle, region);
            VulkanCommands.memoryBarrier(commands.main(), VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT,
                    VK_ACCESS_2_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_2_HOST_BIT, VK_ACCESS_2_HOST_READ_BIT);
            commands.submitAndWait();
            forgetRecordedState();
            VulkanPixels.read(image.format.linearFormat, buffer.address, format, byteBuf, pixels);
        } finally {
            buffer.destroy();
        }
    }

    // Images

    /**
     * @param clear true to fill the image with zeros, or ones for depth
     */
    private VulkanImage createImage(VulkanFormat format, int viewType, int width, int height, int depth,
            int levels, int layers, int samples, int usage, boolean clear) {
        VulkanImage image = new VulkanImage(device, format, viewType, width, height, depth, levels, layers,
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
        int samples = supportedSamples(image.getMultiSamples(), format.isDepth());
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
        int levels = source.hasMipmaps() ? source.getMipMapSizes().length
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
                && gpu.width == image.getWidth() && gpu.height == image.getHeight() && gpu.depth == depth
                && gpu.levels == levels && gpu.layers == layers && gpu.samples == samples
                && (gpu.usage & usage) == usage;
        if (!reuse) {
            checkSize(image, type);
            VulkanImage old = gpu;
            gpu = createImage(format, viewType(type), image.getWidth(), image.getHeight(), depth, levels, layers,
                    samples, usage, !hasData);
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
        if (hasData) {
            upload(source, gpu, !reuse);
            if (generate && levels > 1) {
                generateMipmaps(gpu, !reuse);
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

    private void replaceImage(VulkanImage old, VulkanImage replacement) {
        for (int i = 0; i < UNITS; i++) {
            if (boundImages[i] == old) {
                boundImages[i] = replacement;
                resourcesDirty = true;
            }
        }
        commands.whenUnused(old::destroy);
    }

    private void upload(Image image, VulkanImage gpu, boolean isNew) {
        VulkanFormat format = gpu.format;
        if (!format.isUploadable() || gpu.samples > 1) {
            throw new RendererException("Image data cannot be uploaded to " + image);
        }
        VkCommandBuffer cmd;
        if (isNew) {
            commands.transitionUpload(gpu, 0, gpu.levels, VulkanImage.Use.Undefined,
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
        int levels = mipSizes == null ? 1 : mipSizes.length;
        List<ByteBuffer> data = image.getData();
        try (MemoryStack stack = stackPush()) {
            VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack);
            for (int layer = 0; layer < Math.min(data.size(), gpu.layers); layer++) {
                ByteBuffer pixels = data.get(layer);
                if (pixels == null) {
                    continue;
                }
                int offset = 0;
                for (int level = 0; level < levels; level++) {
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
                    offset += mipSizes == null ? 0 : mipSizes[level];
                }
            }
        }
        if (isNew) {
            commands.transitionUpload(gpu, 0, gpu.levels, VulkanImage.Use.CopyDestination,
                    VulkanImage.Use.Sampled);
        }
    }

    /**
     * Fills all levels from the first one.
     *
     * @param isNew true if the image was filled by the upload commands just now
     */
    private void generateMipmaps(VulkanImage image, boolean isNew) {
        VkCommandBuffer cmd;
        if (isNew) {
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
                if (isNew) {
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
        if (isNew) {
            commands.transitionUpload(image, 0, image.levels - 1, VulkanImage.Use.CopySource,
                    VulkanImage.Use.Sampled);
            commands.transitionUpload(image, image.levels - 1, 1, VulkanImage.Use.CopyDestination,
                    VulkanImage.Use.Sampled);
        }
    }

    @Override
    public void modifyTexture(Texture tex, Image pixels, int x, int y) {
        VulkanImage gpu = updateImage(tex.getImage(), tex.getType(), 0);
        VulkanFormat format = VulkanFormat.of(device, pixels.getFormat(), false);
        if (format == null || format.linearFormat != gpu.format.linearFormat || format.isDepth()) {
            throw new RendererException("Cannot copy " + pixels.getFormat() + " pixels to " + tex.getImage());
        }
        flushClears();
        endRendering();
        flushStorageBarrier();
        int width = pixels.getWidth();
        int height = pixels.getHeight();
        long address = commands.allocate(format.uploadSize(width, height, 1), 16);
        format.write(pixels.getData(0), 0, width, height, 1, address);
        commands.transition(gpu, VulkanImage.Use.CopyDestination);
        commands.flushBarriers();
        try (MemoryStack stack = stackPush()) {
            VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack)
                    .bufferOffset(commands.chunkOffset);
            region.imageSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1);
            region.imageOffset().set(x, y, 0);
            region.imageExtent().set(width, height, 1);
            vkCmdCopyBufferToImage(commands.main(), commands.chunk.buffer.handle, gpu.handle,
                    VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);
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
        return key | clamp(anisotropy, 1, Math.max(1, (int) device.maxSamplerAnisotropy)) << 12;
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
                int anisotropy = key >>> 12;
                VkSamplerCreateInfo info = VkSamplerCreateInfo.calloc(stack).sType$Default()
                        .magFilter((key & 4) != 0 ? VK_FILTER_LINEAR : VK_FILTER_NEAREST)
                        .minFilter((key & 8) != 0 ? VK_FILTER_LINEAR : VK_FILTER_NEAREST)
                        .mipmapMode((key & 16) != 0 ? VK_SAMPLER_MIPMAP_MODE_LINEAR : VK_SAMPLER_MIPMAP_MODE_NEAREST)
                        .addressModeU(key >> 6 & 3).addressModeV(key >> 8 & 3).addressModeW(key >> 10 & 3)
                        .anisotropyEnable(anisotropy > 1).maxAnisotropy(anisotropy)
                        .compareEnable((key & 3) != 0)
                        .compareOp((key & 3) == 2 ? VK_COMPARE_OP_GREATER_OR_EQUAL : VK_COMPARE_OP_LESS_OR_EQUAL)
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
            image = createImage(VulkanFormat.of(device, format, false), resource.viewType, 1, 1, 1, 1, layers,
                    resource.multisampled ? VK_SAMPLE_COUNT_4_BIT : VK_SAMPLE_COUNT_1_BIT,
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
        boolean convert = !index && vb.getBufferType() != VertexBuffer.Type.InterleavedData
                && needsConversion(vb);
        long size = (long) count * (widen ? 2 : convert ? 4 : data instanceof ByteBuffer ? 1
                : vb.getFormat().getComponentSize());

        // A new buffer each time, because earlier draws of this frame still need the old contents.
        VulkanBuffer buffer = new VulkanBuffer(device, size, VulkanBuffer.GEOMETRY_USAGE,
                vb.getUsage() == VertexBuffer.Usage.Static ? VulkanBuffer.Memory.Device
                        : VulkanBuffer.Memory.Upload);
        long address = buffer.address != 0L ? buffer.address : commands.allocate(size, 16);
        if (widen) {
            for (int i = 0; i < count; i++) {
                MemoryUtil.memPutShort(address + i * 2L, (short) (MemoryUtil.memGetByte(source + i) & 0xff));
            }
        } else if (convert) {
            for (int i = 0; i < count; i++) {
                MemoryUtil.memPutFloat(address + i * 4L, component(vb, source, i));
            }
        } else {
            MemoryUtil.memCopy(source, address, size);
        }
        finishUpload(buffer, size);

        if (vb.getId() == NativeObject.INVALID_ID) {
            vb.setId(nextId++);
            objects.registerObject(vb);
        }
        GeometryBuffer old = geometryBuffers.put(vb.getId(), new GeometryBuffer(buffer, convert,
                vb.getFormat() == VertexBuffer.Format.UnsignedInt ? VK_INDEX_TYPE_UINT32 : VK_INDEX_TYPE_UINT16));
        if (old != null) {
            commands.whenUnused(old.buffer::destroy);
        }
        vb.clearUpdateNeeded();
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
            commands.whenUnused(buffer.buffer::destroy);
        }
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
                flushClears();
                endRendering();
                VkCommandBuffer cmd = commands.main();
                VulkanCommands.memoryBarrier(cmd, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                        VK_ACCESS_2_MEMORY_WRITE_BIT, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT,
                        VK_ACCESS_2_TRANSFER_WRITE_BIT);
                copyBuffer(cmd, commands.chunk.buffer, commands.chunkOffset, gpu, region.getStart(), size);
                VulkanCommands.memoryBarrier(cmd, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT,
                        VK_ACCESS_2_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                        VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT);
                region.clearDirty();
            }
        }
        bo.clearUpdateNeeded();
    }

    /** Creates a GPU buffer with all data of the object, replacing the old one. */
    private VulkanBuffer createBufferObject(BufferObject bo, VulkanBuffer old) {
        ByteBuffer data = bo.getData();
        long size = data.limit();
        VulkanBuffer buffer = new VulkanBuffer(device, size, VulkanBuffer.SHADER_USAGE,
                bo.getAccessHint() == BufferObject.AccessHint.Stream ? VulkanBuffer.Memory.Upload
                        : VulkanBuffer.Memory.Device);
        long address = buffer.address != 0L ? buffer.address : commands.allocate(size, 16);
        MemoryUtil.memCopy(MemoryUtil.memAddress0(data), address, size);
        finishUpload(buffer, size);
        if (bo.getId() == NativeObject.INVALID_ID) {
            bo.setId(nextId++);
            objects.registerObject(bo);
        }
        if (old != null) {
            commands.whenUnused(old::destroy);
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
                resourcesDirty |= next.setUniform(uniform);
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
            }
        }
        List<VulkanProgram.Stage> stages = new ArrayList<>();
        for (ShaderSource source : shader.getSources()) {
            boolean convertDepth = !device.depthClipControl && source.getType() == lastVertexStage;
            ByteBuffer code;
            byte[] bytes = source.getByteCode();
            if (bytes == null) {
                code = compiler.compile(source, linearizeSrgbImages, convertDepth);
            } else if (convertDepth) {
                throw new RendererException("SPIR-V shaders need the Vulkan extension VK_EXT_depth_clip_control,"
                        + " which is not supported by " + device.deviceName);
            } else {
                code = ByteBuffer.allocateDirect(bytes.length).order(ByteOrder.nativeOrder());
                code.put(bytes).flip();
            }
            stages.add(new VulkanProgram.Stage(source.getType(), source.getEntryPoint(), code));
            source.clearUpdateNeeded();
        }
        stages.sort((a, b) -> Integer.compare(a.flag, b.flag));

        VulkanProgram created = new VulkanProgram(device, stages, shader.toString());
        if (shader.getId() == NativeObject.INVALID_ID) {
            shader.setId(nextId++);
            objects.registerObject(shader);
            statistics.onNewShader();
        } else {
            releaseProgram(shader.getId());
        }
        programs.put(shader.getId(), created);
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
        int instances = Math.max(mesh.getInstanceCount(), count);
        statistics.onMeshDrawn(mesh, lod, instances);

        VertexBuffer indices = mesh.getNumLodLevels() > 0 ? mesh.getLodLevel(lod)
                : mesh.getBuffer(VertexBuffer.Type.Index);
        if (indices != null && indices.isUpdateNeeded()) {
            updateBufferData(indices);
        }
        gatherVertexBuffers(mesh, instanceData);
        prepareResources();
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
                if (buffer.converted && !input.isInteger()) {
                    format = vertexFormat(VertexBuffer.Format.Float, columnComponents, false, false);
                    stride = components * 4;
                } else if (buffer.converted) {
                    throw new RendererException("The mesh buffer " + vb.getBufferType()
                            + " can't be read as integers");
                } else {
                    format = vertexFormat(vb.getFormat(), columnComponents, vb.isNormalized(), input.isInteger());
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
        if (topology != recordedTopology) {
            vkCmdSetPrimitiveTopology(cmd, topology);
            recordedTopology = topology;
        }
    }

    /**
     * Brings all images that the shader reads into the right state. This may end
     * the current render pass, so it has to happen before drawing.
     */
    private void prepareResources() {
        VulkanTarget t = program.compute ? null : target();
        List<VulkanProgram.Resource> resources = program.resources;
        for (int i = 0; i < resources.size(); i++) {
            VulkanProgram.Resource resource = resources.get(i);
            switch (resource.kind) {
                case Texture:
                    for (int element = 0; element < resource.count; element++) {
                        VulkanImage image = sampledImage(resource, element);
                        prepareImage(image, sampledUse(image, t));
                    }
                    break;
                case StorageImage:
                    for (int element = 0; element < resource.count; element++) {
                        prepareImage(images.get(storageImage(resource, element).getImage().getId()),
                                VulkanImage.Use.Storage);
                    }
                    break;
                default:
                    resourceBuffer(resource); // uploads changes, which can't happen while rendering
            }
        }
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
        VulkanBuffer buffer = bo == null || bo.getId() == NativeObject.INVALID_ID ? null
                : bufferObjects.get(bo.getId());
        return buffer == null ? emptyBuffer : buffer;
    }

    private void bindDescriptors(VkCommandBuffer cmd, int bindPoint) {
        boolean programChanged = recordedProgram != program;
        if (program.uniformSize > 0) {
            boolean moved = uploadUniforms();
            if (moved || programChanged) {
                try (MemoryStack stack = stackPush()) {
                    int count = program.uniformBlocks.size();
                    IntBuffer offsets = stack.mallocInt(count);
                    for (int i = 0; i < count; i++) {
                        offsets.put(i, (int) (program.uniformOffset + program.uniformBlocks.get(i).offset));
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
        resourcesDirty = false;
        recordedProgram = program;
        storageWritten |= program.writesStorage;
    }

    /**
     * Copies the uniform values of the program to memory of this frame if needed.
     *
     * @return true if the values are in a new place
     */
    private boolean uploadUniforms() {
        long epoch = commands.descriptorEpoch();
        if (!program.uniformsDirty && program.uniformEpoch == epoch) {
            return false;
        }
        long address = commands.allocate(program.uniformSize, Math.max(16, device.uniformAlignment));
        List<VulkanProgram.UniformBlock> blocks = program.uniformBlocks;
        for (int i = 0; i < blocks.size(); i++) {
            VulkanProgram.UniformBlock block = blocks.get(i);
            MemoryUtil.memCopy(block.data, address + block.offset, block.size);
        }
        program.uniformsDirty = false;
        program.uniformOffset = commands.chunkOffset;
        if (program.uniformEpoch != epoch || program.uniformChunk != commands.chunk) {
            program.uniformEpoch = epoch;
            program.uniformChunk = commands.chunk;
            program.uniformSet = commands.allocateDescriptorSet(program.uniformSetLayout);
            try (MemoryStack stack = stackPush()) {
                VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(blocks.size(), stack);
                for (int i = 0; i < blocks.size(); i++) {
                    writes.get(i).sType$Default().dstSet(program.uniformSet).dstBinding(blocks.get(i).binding)
                            .descriptorCount(1).descriptorType(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC)
                            .pBufferInfo(VkDescriptorBufferInfo.calloc(1, stack)
                                    .buffer(commands.chunk.buffer.handle).range(blocks.get(i).size));
                }
                vkUpdateDescriptorSets(device.device, writes, null);
            }
        }
        return true;
    }

    /** Returns a descriptor set with everything that is bound, reusing one of this frame if possible. */
    private long resourceSet() {
        if (resourceEpoch != commands.descriptorEpoch()) {
            resourceEpoch = commands.descriptorEpoch();
            resourceSets.clear();
        }
        ResourceKey key = resourceKey;
        key.layout = program.resourceSetLayout;
        key.count = 0;
        List<VulkanProgram.Resource> resources = program.resources;
        for (int i = 0; i < resources.size(); i++) {
            VulkanProgram.Resource resource = resources.get(i);
            for (int element = 0; element < resource.count; element++) {
                addToKey(key, resource, element);
            }
        }
        Long set = resourceSets.get(key);
        if (set == null) {
            set = commands.allocateDescriptorSet(program.resourceSetLayout);
            writeResources(set, key);
            resourceSets.put(key.copy(), set);
        }
        return set;
    }

    /** Adds three numbers: view, sampler and layout of an image, or handle and size of a buffer. */
    private void addToKey(ResourceKey key, VulkanProgram.Resource resource, int element) {
        switch (resource.kind) {
            case Texture: {
                VulkanImage image = sampledImage(resource, element);
                key.add(image.sampledView());
                key.add(sampler(samplerKey(resource, element)));
                key.add(image.getUse().layout);
                break;
            }
            case StorageImage: {
                TextureImage texture = storageImage(resource, element);
                key.add(images.get(texture.getImage().getId()).storageView(texture.getLevel(),
                        texture.isLayered() ? -1 : texture.getLayer()));
                key.add(0L);
                key.add(VK_IMAGE_LAYOUT_GENERAL);
                break;
            }
            default: {
                VulkanBuffer buffer = resourceBuffer(resource);
                key.add(buffer.handle);
                key.add(Math.min(buffer.size, resource.kind == VulkanProgram.ResourceKind.UniformBuffer
                        ? device.maxUniformBufferRange : device.maxStorageBufferRange));
                key.add(0L);
            }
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

    private void writeResources(long set, ResourceKey key) {
        List<VulkanProgram.Resource> resources = program.resources;
        try (MemoryStack stack = stackPush()) {
            VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(resources.size(), stack);
            int k = 0;
            for (int i = 0; i < resources.size(); i++) {
                VulkanProgram.Resource resource = resources.get(i);
                VkWriteDescriptorSet write = writes.get(i).sType$Default().dstSet(set)
                        .dstBinding(resource.binding).descriptorCount(resource.count)
                        .descriptorType(resource.descriptorType());
                if (resource.kind == VulkanProgram.ResourceKind.Texture
                        || resource.kind == VulkanProgram.ResourceKind.StorageImage) {
                    VkDescriptorImageInfo.Buffer info = VkDescriptorImageInfo.calloc(resource.count, stack);
                    for (int element = 0; element < resource.count; element++, k += 3) {
                        info.get(element).imageView(key.values[k]).sampler(key.values[k + 1])
                                .imageLayout((int) key.values[k + 2]);
                    }
                    write.pImageInfo(info);
                } else {
                    VkDescriptorBufferInfo.Buffer info = VkDescriptorBufferInfo.calloc(resource.count, stack);
                    for (int element = 0; element < resource.count; element++, k += 3) {
                        info.get(element).buffer(key.values[k]).range(key.values[k + 1]);
                    }
                    write.pBufferInfo(info);
                }
            }
            vkUpdateDescriptorSets(device.device, writes, null);
        }
    }

    @Override
    public void dispatchCompute(Shader shader, int groupsX, int groupsY, int groupsZ) {
        Shader previous = boundShader;
        setShader(shader);
        if (!program.compute) {
            throw new RendererException("The shader has no compute stage: " + shader);
        }
        flushClears();
        endRendering();
        flushStorageBarrier();
        prepareResources();
        commands.flushBarriers();
        VkCommandBuffer cmd = commands.main();
        vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, pipelines.getCompute(program));
        // Compute has its own bindings, so nothing that was recorded for drawing counts, and vice versa.
        recordedProgram = null;
        bindDescriptors(cmd, VK_PIPELINE_BIND_POINT_COMPUTE);
        vkCmdDispatch(cmd, groupsX, groupsY, groupsZ);
        recordedProgram = null;
        program = previous == null ? null : programs.get(previous.getId());
        boundShader = previous;
        pipelineDirty = true;
        resourcesDirty = true;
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
        if (queryPool == 0L) {
            try (MemoryStack stack = stackPush()) {
                LongBuffer lp = stack.mallocLong(1);
                VulkanDevice.check(vkCreateQueryPool(device.device, VkQueryPoolCreateInfo.calloc(stack)
                        .sType$Default().queryType(VK_QUERY_TYPE_TIMESTAMP).queryCount(QUERY_COUNT), null, lp),
                        "create a query pool");
                queryPool = lp.get(0);
                vkResetQueryPool(device.device, queryPool, 0, QUERY_COUNT);
            }
        }
        if (nextQuery + numTasks * 2 > QUERY_COUNT) {
            throw new RendererException("Too many profiling tasks");
        }
        int[] tasks = new int[numTasks];
        for (int i = 0; i < numTasks; i++) {
            tasks[i] = nextQuery / 2 + 1; // OpenGL never uses zero either
            nextQuery += 2;
        }
        return tasks;
    }

    private static int firstQuery(int taskId) {
        return (taskId - 1) * 2;
    }

    @Override
    public void startProfiling(int taskId) {
        flushClears();
        activeQuery = firstQuery(taskId);
        vkResetQueryPool(device.device, queryPool, activeQuery, 2);
        vkCmdWriteTimestamp2(commands.main(), VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, queryPool, activeQuery);
    }

    @Override
    public void stopProfiling() {
        if (activeQuery >= 0) {
            flushClears();
            vkCmdWriteTimestamp2(commands.main(), VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, queryPool,
                    activeQuery + 1);
            activeQuery = -1;
        }
    }

    @Override
    public long getProfilingTime(int taskId) {
        try (MemoryStack stack = stackPush()) {
            LongBuffer times = stack.mallocLong(2);
            int result = vkGetQueryPoolResults(device.device, queryPool, firstQuery(taskId), 2, times, 8,
                    VK_QUERY_RESULT_64_BIT);
            return result == VK_SUCCESS ? (long) ((times.get(1) - times.get(0)) * device.timestampPeriod) : 0L;
        }
    }

    @Override
    public boolean isTaskResultAvailable(int taskId) {
        try (MemoryStack stack = stackPush()) {
            return vkGetQueryPoolResults(device.device, queryPool, firstQuery(taskId), 2, stack.mallocLong(2), 8,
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
