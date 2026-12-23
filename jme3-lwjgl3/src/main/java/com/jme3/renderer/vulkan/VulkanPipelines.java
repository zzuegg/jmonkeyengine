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
import com.jme3.material.RenderState.BlendFunc;
import com.jme3.renderer.RendererException;
import com.jme3.shader.Shader.ShaderType;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkComputePipelineCreateInfo;
import org.lwjgl.vulkan.VkGraphicsPipelineCreateInfo;
import org.lwjgl.vulkan.VkPipelineCacheCreateInfo;
import org.lwjgl.vulkan.VkPipelineColorBlendAttachmentState;
import org.lwjgl.vulkan.VkPipelineColorBlendStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineDepthStencilStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineDynamicStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineInputAssemblyStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineMultisampleStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineRasterizationStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineRenderingCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkPipelineTessellationStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineVertexInputDivisorStateCreateInfoEXT;
import org.lwjgl.vulkan.VkPipelineVertexInputStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineViewportDepthClipControlCreateInfoEXT;
import org.lwjgl.vulkan.VkPipelineViewportStateCreateInfo;
import org.lwjgl.vulkan.VkRayTracingPipelineCreateInfoKHR;
import org.lwjgl.vulkan.VkRayTracingShaderGroupCreateInfoKHR;
import org.lwjgl.vulkan.VkStridedDeviceAddressRegionKHR;
import org.lwjgl.vulkan.VkSpecializationInfo;
import org.lwjgl.vulkan.VkSpecializationMapEntry;
import org.lwjgl.vulkan.VkVertexInputAttributeDescription;
import org.lwjgl.vulkan.VkVertexInputBindingDescription;
import org.lwjgl.vulkan.VkVertexInputBindingDivisorDescriptionEXT;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRRayTracingPipeline.*;
import static org.lwjgl.vulkan.VK13.*;

/**
 * Creates pipelines and keeps them for reuse.
 */
final class VulkanPipelines {

    /**
     * Everything that is baked into a graphics pipeline. All other state is
     * dynamic. Instances are used as map keys and are copied when stored.
     */
    static final class Key implements Cloneable {
        static final int MAX_INPUTS = 32;
        /** Integers for each vertex input: location, format, stride and instance step. */
        static final int INPUT_SIZE = 4;
        private static final int FIXED_INTS = 14;

        VulkanProgram program;
        /** One of the VK_PRIMITIVE_TOPOLOGY_*_LIST values. */
        int topologyClass;
        int patchVertices;
        boolean wireframe;
        boolean colorWrite = true;
        /** Clip space goes from 0 to 1 instead of -1 to 1. */
        boolean reversedDepth;
        boolean alphaToCoverage;
        boolean blend;
        int srcColor;
        int dstColor;
        int srcAlpha;
        int dstAlpha;
        int colorOp;
        int alphaOp;
        int samples = 1;
        int depthFormat;
        int stencilFormat;
        int colorCount;
        int[] colorFormats = new int[8];
        int inputCount;
        int[] inputs = new int[MAX_INPUTS * INPUT_SIZE];

        void setBlend(RenderState state) {
            blend = state.getBlendMode() != RenderState.BlendMode.Off;
            colorOp = VK_BLEND_OP_ADD;
            alphaOp = VK_BLEND_OP_ADD;
            switch (state.getBlendMode()) {
                case Off:
                    setFactors(BlendFunc.One, BlendFunc.Zero);
                    break;
                case Additive:
                    setFactors(BlendFunc.One, BlendFunc.One);
                    break;
                case AlphaAdditive:
                    setFactors(BlendFunc.Src_Alpha, BlendFunc.One);
                    break;
                case Alpha:
                    setFactors(BlendFunc.Src_Alpha, BlendFunc.One_Minus_Src_Alpha);
                    break;
                case AlphaSumA:
                    setFactors(BlendFunc.Src_Alpha, BlendFunc.One_Minus_Src_Alpha);
                    srcAlpha = VK_BLEND_FACTOR_ONE;
                    dstAlpha = VK_BLEND_FACTOR_ONE;
                    break;
                case PremultAlpha:
                    setFactors(BlendFunc.One, BlendFunc.One_Minus_Src_Alpha);
                    break;
                case Modulate:
                    setFactors(BlendFunc.Dst_Color, BlendFunc.Zero);
                    break;
                case ModulateX2:
                    setFactors(BlendFunc.Dst_Color, BlendFunc.Src_Color);
                    break;
                case Color:
                case Screen:
                    setFactors(BlendFunc.One, BlendFunc.One_Minus_Src_Color);
                    break;
                case Exclusion:
                    setFactors(BlendFunc.One_Minus_Dst_Color, BlendFunc.One_Minus_Src_Color);
                    break;
                case Custom:
                    srcColor = factor(state.getCustomSfactorRGB());
                    dstColor = factor(state.getCustomDfactorRGB());
                    srcAlpha = factor(state.getCustomSfactorAlpha());
                    dstAlpha = factor(state.getCustomDfactorAlpha());
                    colorOp = blendOp(state.getBlendEquation().name());
                    alphaOp = state.getBlendEquationAlpha() == RenderState.BlendEquationAlpha.InheritColor
                            ? colorOp : blendOp(state.getBlendEquationAlpha().name());
                    break;
                default:
                    throw new UnsupportedOperationException("Unrecognized blend mode: " + state.getBlendMode());
            }
        }

        private void setFactors(BlendFunc src, BlendFunc dst) {
            srcColor = factor(src);
            dstColor = factor(dst);
            srcAlpha = srcColor;
            dstAlpha = dstColor;
        }

        private static int blendOp(String equation) {
            switch (equation) {
                case "Add":
                    return VK_BLEND_OP_ADD;
                case "Subtract":
                    return VK_BLEND_OP_SUBTRACT;
                case "ReverseSubtract":
                    return VK_BLEND_OP_REVERSE_SUBTRACT;
                case "Min":
                    return VK_BLEND_OP_MIN;
                case "Max":
                    return VK_BLEND_OP_MAX;
                default:
                    throw new UnsupportedOperationException("Unrecognized blend operation: " + equation);
            }
        }

        private static int factor(BlendFunc func) {
            switch (func) {
                case Zero:
                    return VK_BLEND_FACTOR_ZERO;
                case One:
                    return VK_BLEND_FACTOR_ONE;
                case Src_Color:
                    return VK_BLEND_FACTOR_SRC_COLOR;
                case One_Minus_Src_Color:
                    return VK_BLEND_FACTOR_ONE_MINUS_SRC_COLOR;
                case Dst_Color:
                    return VK_BLEND_FACTOR_DST_COLOR;
                case One_Minus_Dst_Color:
                    return VK_BLEND_FACTOR_ONE_MINUS_DST_COLOR;
                case Src_Alpha:
                    return VK_BLEND_FACTOR_SRC_ALPHA;
                case One_Minus_Src_Alpha:
                    return VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA;
                case Dst_Alpha:
                    return VK_BLEND_FACTOR_DST_ALPHA;
                case One_Minus_Dst_Alpha:
                    return VK_BLEND_FACTOR_ONE_MINUS_DST_ALPHA;
                case Src_Alpha_Saturate:
                    return VK_BLEND_FACTOR_SRC_ALPHA_SATURATE;
                default:
                    throw new UnsupportedOperationException("Unrecognized blend function: " + func);
            }
        }

        @Override
        public int hashCode() {
            int h = program.id;
            h = h * 31 + topologyClass;
            h = h * 31 + patchVertices;
            h = h * 31 + (wireframe ? 1 : 0) + (colorWrite ? 2 : 0) + (alphaToCoverage ? 4 : 0) + (blend ? 8 : 0)
                    + (reversedDepth ? 16 : 0);
            h = h * 31 + (srcColor | dstColor << 5 | srcAlpha << 10 | dstAlpha << 15 | colorOp << 20 | alphaOp << 23);
            h = h * 31 + samples;
            h = h * 31 + depthFormat;
            for (int i = 0; i < colorCount; i++) {
                h = h * 31 + colorFormats[i];
            }
            for (int i = 0; i < inputCount * INPUT_SIZE; i++) {
                h = h * 31 + inputs[i];
            }
            return h;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Key)) {
                return false;
            }
            Key k = (Key) other;
            return program == k.program && topologyClass == k.topologyClass
                    && patchVertices == k.patchVertices && wireframe == k.wireframe
                    && colorWrite == k.colorWrite && reversedDepth == k.reversedDepth
                    && alphaToCoverage == k.alphaToCoverage
                    && blend == k.blend && srcColor == k.srcColor && dstColor == k.dstColor
                    && srcAlpha == k.srcAlpha && dstAlpha == k.dstAlpha && colorOp == k.colorOp
                    && alphaOp == k.alphaOp && samples == k.samples && depthFormat == k.depthFormat
                    && stencilFormat == k.stencilFormat && colorCount == k.colorCount
                    && inputCount == k.inputCount
                    && Arrays.equals(colorFormats, 0, colorCount, k.colorFormats, 0, colorCount)
                    && Arrays.equals(inputs, 0, inputCount * INPUT_SIZE, k.inputs, 0, inputCount * INPUT_SIZE);
        }

        /** Returns everything except the program, for storing it. */
        int[] toInts() {
            int[] result = new int[FIXED_INTS + colorCount + inputCount * INPUT_SIZE];
            int flags = (wireframe ? 1 : 0) | (colorWrite ? 2 : 0) | (alphaToCoverage ? 4 : 0) | (blend ? 8 : 0)
                    | (reversedDepth ? 16 : 0);
            int[] fixed = {topologyClass, patchVertices, flags, srcColor, dstColor, srcAlpha, dstAlpha, colorOp,
                alphaOp, samples, depthFormat, stencilFormat, colorCount, inputCount};
            System.arraycopy(fixed, 0, result, 0, FIXED_INTS);
            System.arraycopy(colorFormats, 0, result, FIXED_INTS, colorCount);
            System.arraycopy(inputs, 0, result, FIXED_INTS + colorCount, inputCount * INPUT_SIZE);
            return result;
        }

        /** Reverses {@link #toInts()}. */
        static Key fromInts(int[] values, VulkanProgram program) {
            Key key = new Key();
            key.program = program;
            key.topologyClass = values[0];
            key.patchVertices = values[1];
            key.wireframe = (values[2] & 1) != 0;
            key.colorWrite = (values[2] & 2) != 0;
            key.alphaToCoverage = (values[2] & 4) != 0;
            key.blend = (values[2] & 8) != 0;
            key.reversedDepth = (values[2] & 16) != 0;
            key.srcColor = values[3];
            key.dstColor = values[4];
            key.srcAlpha = values[5];
            key.dstAlpha = values[6];
            key.colorOp = values[7];
            key.alphaOp = values[8];
            key.samples = values[9];
            key.depthFormat = values[10];
            key.stencilFormat = values[11];
            key.colorCount = values[12];
            key.inputCount = values[13];
            System.arraycopy(values, FIXED_INTS, key.colorFormats, 0, key.colorCount);
            System.arraycopy(values, FIXED_INTS + key.colorCount, key.inputs, 0, key.inputCount * INPUT_SIZE);
            return key;
        }

        Key copy() {
            try {
                Key copy = (Key) super.clone();
                copy.colorFormats = colorFormats.clone();
                copy.inputs = Arrays.copyOf(inputs, inputCount * INPUT_SIZE);
                return copy;
            } catch (CloneNotSupportedException exception) {
                throw new AssertionError(exception);
            }
        }
    }

    /** The pipelines that a shader needed before, in this or in an earlier run. */
    private static final class Known {
        long lastUsedDay;
        final List<int[]> keys = new ArrayList<>();
    }

    private static final Logger logger = Logger.getLogger(VulkanPipelines.class.getName());
    private static final int FILE_VERSION = 2;
    private static final long DAY_MILLIS = 24L * 60 * 60 * 1000;
    private static final long KEPT_DAYS = 90;
    /** How long no new pipeline must have been needed before they are stored. */
    private static final long SAVE_DELAY_NANOS = 5_000_000_000L;

    private final VulkanDevice device;
    private final VulkanCache files;
    private final long cache;
    /** The tasks are finished, or run in the background, or wait for a thread. */
    private final Map<Key, FutureTask<Long>> graphics = new HashMap<>();
    private final Map<VulkanProgram, FutureTask<Long>> compute = new HashMap<>();
    /** Not among those that are created early, but the pipeline cache keeps their shaders. */
    private final Map<VulkanProgram, RayPipeline> rayTracing = new HashMap<>();
    /** What is stored on disk, by {@link VulkanProgram#contentName()}. */
    private final Map<String, Known> known = new HashMap<>();
    private final Map<VulkanProgram, Known> knownByProgram = new HashMap<>();
    private final ThreadPoolExecutor background;
    private boolean unsaved;
    private long lastChange;

    VulkanPipelines(VulkanDevice device, VulkanCache files) {
        this.device = device;
        this.files = files;
        int threads = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
        background = new ThreadPoolExecutor(threads, threads, 5, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                task -> {
                    Thread thread = new Thread(task, "Vulkan pipelines");
                    thread.setDaemon(true);
                    return thread;
                });
        background.allowCoreThreadTimeOut(true);
        ByteBuffer data = files.readBuffer(fileName("pipelines"));
        try (MemoryStack stack = stackPush()) {
            LongBuffer lp = stack.mallocLong(1);
            VkPipelineCacheCreateInfo info = VkPipelineCacheCreateInfo.calloc(stack).sType$Default();
            if (vkCreatePipelineCache(device.device, info.pInitialData(data), null, lp) != VK_SUCCESS) {
                VulkanDevice.check(vkCreatePipelineCache(device.device, info.pInitialData(null), null, lp),
                        "create the pipeline cache");
            }
            cache = lp.get(0);
        }
        if (!files.read(fileName("used"), this::readKnown)) {
            known.clear();
        }
    }

    private String fileName(String kind) {
        return kind + '-' + device.pipelineCacheId;
    }

    /**
     * Starts creating the pipelines that the program needed in earlier runs, so
     * that they are ready when they are drawn with.
     */
    void prepare(VulkanProgram program) {
        if (!files.isEnabled() || program.rayTracing) {
            return;
        }
        Known usual = known.computeIfAbsent(program.contentName(), name -> new Known());
        long today = System.currentTimeMillis() / DAY_MILLIS;
        if (!usual.keys.isEmpty() && today - usual.lastUsedDay > 7) {
            unsaved = true;
        }
        usual.lastUsedDay = today;
        knownByProgram.put(program, usual);
        if (program.compute) {
            FutureTask<Long> task = new FutureTask<>(() -> createCompute(program));
            compute.put(program, task);
            background.execute(task);
            return;
        }
        for (int[] values : usual.keys) {
            Key key = Key.fromInts(values, program);
            if (key.inputCount == program.inputs.size() && !graphics.containsKey(key)) {
                for (int i = 0; i < key.colorCount; i++) {
                    isBlendable(key.colorFormats[i]); // other threads can only look up what is known already
                }
                FutureTask<Long> task = new FutureTask<>(() -> create(key));
                graphics.put(key, task);
                background.execute(task);
            }
        }
    }

    long get(Key key) {
        FutureTask<Long> task = graphics.get(key);
        if (task == null) {
            Key copy = key.copy();
            task = new FutureTask<>(() -> create(copy));
            graphics.put(copy, task);
            Known usual = knownByProgram.get(key.program);
            if (usual != null) {
                usual.keys.add(copy.toInts());
                unsaved = true;
                lastChange = System.nanoTime();
            }
        }
        return finish(task);
    }

    long getCompute(VulkanProgram program) {
        return finish(compute.computeIfAbsent(program, p -> new FutureTask<>(() -> createCompute(p))));
    }

    /** Returns the pipeline, which this thread creates itself if no other has started to. */
    private static long finish(FutureTask<Long> task) {
        task.run();
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    return task.get();
                } catch (InterruptedException exception) {
                    interrupted = true;
                } catch (ExecutionException exception) {
                    throw exception.getCause() instanceof RendererException
                            ? (RendererException) exception.getCause()
                            : new RendererException("Can't create a pipeline: " + exception.getCause());
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private long createCompute(VulkanProgram program) {
        try (MemoryStack stack = stackPush()) {
            VkComputePipelineCreateInfo.Buffer info = VkComputePipelineCreateInfo.calloc(1, stack)
                    .sType$Default().layout(program.pipelineLayout);
            fillStage(stack, info.stage(), program.stages[0]);
            LongBuffer lp = stack.mallocLong(1);
            VulkanDevice.check(vkCreateComputePipelines(device.device, cache, info, null, lp),
                    "create a compute pipeline");
            return lp.get(0);
        }
    }

    // Files

    /** Stores new pipelines in the background once the application has not needed any for a while. */
    void saveIfNeeded() {
        if (unsaved && System.nanoTime() - lastChange > SAVE_DELAY_NANOS) {
            save(background);
        }
    }

    private void save(Executor executor) {
        unsaved = false;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            writeKnown(new DataOutputStream(bytes));
        } catch (IOException exception) {
            throw new AssertionError(exception); // can't happen in memory
        }
        executor.execute(() -> {
            files.write(fileName("used"), bytes::writeTo);
            ByteBuffer data = cacheData();
            if (data != null) {
                files.writeBuffer(fileName("pipelines"), data);
                MemoryUtil.memFree(data);
            }
        });
    }

    private ByteBuffer cacheData() {
        try (MemoryStack stack = stackPush()) {
            PointerBuffer size = stack.mallocPointer(1);
            if (vkGetPipelineCacheData(device.device, cache, size, null) != VK_SUCCESS || size.get(0) == 0) {
                return null;
            }
            ByteBuffer data = MemoryUtil.memAlloc((int) size.get(0));
            int result = vkGetPipelineCacheData(device.device, cache, size, data);
            if (result != VK_SUCCESS && result != VK_INCOMPLETE) {
                logger.log(Level.FINE, "Cannot read the pipeline cache: {0}", result);
                MemoryUtil.memFree(data);
                return null;
            }
            // Even if another thread has added to the cache since, this much is valid.
            return data.limit((int) size.get(0));
        }
    }

    private void writeKnown(DataOutputStream out) throws IOException {
        long oldest = System.currentTimeMillis() / DAY_MILLIS - KEPT_DAYS;
        known.values().removeIf(usual -> usual.lastUsedDay < oldest);
        out.writeInt(FILE_VERSION);
        out.writeInt(known.size());
        for (Map.Entry<String, Known> entry : known.entrySet()) {
            out.writeUTF(entry.getKey());
            out.writeLong(entry.getValue().lastUsedDay);
            out.writeInt(entry.getValue().keys.size());
            for (int[] values : entry.getValue().keys) {
                out.writeInt(values.length);
                for (int value : values) {
                    out.writeInt(value);
                }
            }
        }
    }

    private void readKnown(DataInputStream in) throws IOException {
        if (in.readInt() != FILE_VERSION) {
            return;
        }
        int programs = in.readInt();
        for (int i = 0; i < programs; i++) {
            Known usual = new Known();
            known.put(in.readUTF(), usual);
            usual.lastUsedDay = in.readLong();
            int count = in.readInt();
            for (int k = 0; k < count; k++) {
                int[] values = new int[in.readInt()];
                for (int v = 0; v < values.length; v++) {
                    values[v] = in.readInt();
                }
                usual.keys.add(values);
            }
        }
    }

    // Creation

    /** Where the GPU finds the shaders of a ray tracing pipeline. */
    static final class RayPipeline {
        final long handle;
        private final VulkanBuffer table;
        /** Where the table starts, which has to be aligned. */
        private final long address;
        /** The size of the first part of the table, which is only for the ray generation shader. */
        private final int generationSize;
        private final int stride;
        private final int[] starts = new int[3];
        private final int[] counts = new int[3];

        private RayPipeline(long handle, VulkanBuffer table, long address, int generationSize, int stride) {
            this.handle = handle;
            this.table = table;
            this.address = address;
            this.generationSize = generationSize;
            this.stride = stride;
        }

        void trace(VkCommandBuffer commands, int width, int height, int depth) {
            try (MemoryStack stack = stackPush()) {
                VkStridedDeviceAddressRegionKHR generation = VkStridedDeviceAddressRegionKHR.calloc(stack)
                        .deviceAddress(address).stride(generationSize).size(generationSize);
                VkStridedDeviceAddressRegionKHR[] regions = new VkStridedDeviceAddressRegionKHR[3];
                for (int i = 0; i < regions.length; i++) {
                    regions[i] = VkStridedDeviceAddressRegionKHR.calloc(stack)
                            .deviceAddress(address + starts[i]).stride(stride)
                            .size(counts[i] * (long) stride);
                }
                vkCmdTraceRaysKHR(commands, generation, regions[MISS], regions[HIT], regions[CALLABLE],
                        width, height, depth);
            }
        }
    }

    // The parts of the table after the first one
    private static final int MISS = 0;
    private static final int HIT = 1;
    private static final int CALLABLE = 2;

    RayPipeline getRayTracing(VulkanProgram program) {
        RayPipeline pipeline = rayTracing.get(program);
        if (pipeline == null) {
            pipeline = createRayTracing(program);
            rayTracing.put(program, pipeline);
        }
        return pipeline;
    }

    private static int part(ShaderType type) {
        switch (type) {
            case Miss:
                return MISS;
            case Callable:
                return CALLABLE;
            default:
                return HIT;
        }
    }

    private RayPipeline createRayTracing(VulkanProgram program) {
        VulkanProgram.Stage[] stages = program.stages;
        // Each part has at least one entry. Empty ones stay 0, which means that nothing runs.
        int[] counts = {1, 1, 1};
        int generation = -1;
        for (int i = 0; i < stages.length; i++) {
            if (stages[i].type != ShaderType.RayGeneration) {
                int part = part(stages[i].type);
                counts[part] = Math.max(counts[part], stages[i].group + 1);
            } else if (generation >= 0) {
                throw new RendererException("A shader can have only one ray generation stage");
            } else {
                generation = i;
            }
        }
        // For each group of the pipeline, its part and its place there
        List<int[]> places = new ArrayList<>();
        try (MemoryStack stack = stackPush()) {
            VkPipelineShaderStageCreateInfo.Buffer stageInfos
                    = VkPipelineShaderStageCreateInfo.calloc(stages.length, stack);
            VkRayTracingShaderGroupCreateInfoKHR.Buffer groups
                    = VkRayTracingShaderGroupCreateInfoKHR.calloc(stages.length, stack);
            VkRayTracingShaderGroupCreateInfoKHR[] hitGroups = new VkRayTracingShaderGroupCreateInfoKHR[counts[HIT]];
            for (int i = 0; i < stages.length; i++) {
                VulkanProgram.Stage stage = stages[i];
                fillStage(stack, stageInfos.get(i), stage);
                boolean general = i == generation || part(stage.type) != HIT;
                VkRayTracingShaderGroupCreateInfoKHR group = general ? null : hitGroups[stage.group];
                if (group == null) {
                    group = groups.get(places.size()).sType$Default().generalShader(VK_SHADER_UNUSED_KHR)
                            .closestHitShader(VK_SHADER_UNUSED_KHR).anyHitShader(VK_SHADER_UNUSED_KHR)
                            .intersectionShader(VK_SHADER_UNUSED_KHR)
                            .type(general ? VK_RAY_TRACING_SHADER_GROUP_TYPE_GENERAL_KHR
                                    : VK_RAY_TRACING_SHADER_GROUP_TYPE_TRIANGLES_HIT_GROUP_KHR);
                    places.add(new int[]{i == generation ? -1 : part(stage.type), stage.group});
                }
                if (general) {
                    group.generalShader(i);
                } else {
                    hitGroups[stage.group] = group;
                    if (stage.type == ShaderType.AnyHit) {
                        group.anyHitShader(i);
                    } else {
                        group.closestHitShader(i);
                    }
                }
            }
            groups.limit(places.size());

            VkRayTracingPipelineCreateInfoKHR.Buffer info = VkRayTracingPipelineCreateInfoKHR.calloc(1, stack)
                    .sType$Default().layout(program.pipelineLayout).pStages(stageInfos).pGroups(groups)
                    .maxPipelineRayRecursionDepth(device.maxRayRecursion);
            LongBuffer lp = stack.mallocLong(1);
            VulkanDevice.check(vkCreateRayTracingPipelinesKHR(device.device, 0L, cache, info, null, lp),
                    "create a ray tracing pipeline");

            int handleSize = device.shaderGroupHandleSize;
            int stride = align(handleSize, device.shaderGroupHandleAlignment);
            int generationSize = align(handleSize, device.shaderGroupBaseAlignment);
            int[] starts = new int[counts.length];
            int size = generationSize;
            for (int i = 0; i < counts.length; i++) {
                starts[i] = size;
                size = align(size + counts[i] * stride, device.shaderGroupBaseAlignment);
            }
            ByteBuffer handles = MemoryUtil.memAlloc(places.size() * handleSize);
            try {
                VulkanDevice.check(vkGetRayTracingShaderGroupHandlesKHR(device.device, lp.get(0), 0, places.size(),
                        handles), "read the shader groups of a pipeline");
                // The memory of a buffer can have a smaller alignment than the table needs.
                int space = size + device.shaderGroupBaseAlignment;
                VulkanBuffer table = new VulkanBuffer(device, space, VK_BUFFER_USAGE_SHADER_BINDING_TABLE_BIT_KHR
                        | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT, VulkanBuffer.Memory.Upload);
                MemoryUtil.memSet(table.address, 0, space);
                int shift = (int) (-table.deviceAddress() & device.shaderGroupBaseAlignment - 1);
                for (int i = 0; i < places.size(); i++) {
                    int[] place = places.get(i);
                    int offset = place[0] < 0 ? 0 : starts[place[0]] + place[1] * stride;
                    MemoryUtil.memCopy(MemoryUtil.memAddress(handles) + i * (long) handleSize,
                            table.address + shift + offset, handleSize);
                }
                RayPipeline result = new RayPipeline(lp.get(0), table, table.deviceAddress() + shift,
                        generationSize, stride);
                System.arraycopy(starts, 0, result.starts, 0, starts.length);
                System.arraycopy(counts, 0, result.counts, 0, counts.length);
                return result;
            } finally {
                MemoryUtil.memFree(handles);
            }
        }
    }

    private static int align(int value, int alignment) {
        return value + alignment - 1 & -alignment;
    }

    private void destroy(RayPipeline pipeline) {
        vkDestroyPipeline(device.device, pipeline.handle, null);
        pipeline.table.destroy();
    }

    private static void fillStage(MemoryStack stack, VkPipelineShaderStageCreateInfo info,
            VulkanProgram.Stage stage) {
        ByteBuffer entryPoint = stack.UTF8(stage.entryPoint);
        info.sType$Default().stage(stage.flag).module(stage.module).pName(entryPoint);
    }

    private boolean isBlendable(int format) {
        return device.supportsImage(format, VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BLEND_BIT);
    }

    private long create(Key key) {
        VulkanProgram program = key.program;
        if (program.compute || program.rayTracing) {
            throw new RendererException("A compute or ray tracing shader cannot draw meshes");
        }
        try (MemoryStack stack = stackPush()) {
            VkPipelineShaderStageCreateInfo.Buffer stages
                    = VkPipelineShaderStageCreateInfo.calloc(program.stages.length, stack);
            for (int i = 0; i < program.stages.length; i++) {
                fillStage(stack, stages.get(i), program.stages[i]);
                if (key.reversedDepth && !device.depthClipControl) {
                    // Leaves out what the shader compiler has added.
                    VkSpecializationMapEntry.Buffer entry = VkSpecializationMapEntry.calloc(1, stack);
                    entry.get(0).set(VulkanShaderCompiler.CONVERT_DEPTH_CONSTANT, 0, 4);
                    stages.get(i).pSpecializationInfo(VkSpecializationInfo.calloc(stack)
                            .pMapEntries(entry).pData(stack.calloc(4)));
                }
            }

            VkPipelineInputAssemblyStateCreateInfo assembly = VkPipelineInputAssemblyStateCreateInfo
                    .calloc(stack).sType$Default().topology(key.topologyClass);
            VkPipelineTessellationStateCreateInfo tessellation
                    = key.topologyClass != VK_PRIMITIVE_TOPOLOGY_PATCH_LIST ? null
                            : VkPipelineTessellationStateCreateInfo.calloc(stack).sType$Default()
                                    .patchControlPoints(key.patchVertices);

            VkPipelineViewportStateCreateInfo viewport = VkPipelineViewportStateCreateInfo.calloc(stack)
                    .sType$Default().viewportCount(1).scissorCount(1);
            if (device.depthClipControl && !key.reversedDepth) {
                viewport.pNext(VkPipelineViewportDepthClipControlCreateInfoEXT.calloc(stack).sType$Default()
                        .negativeOneToOne(true));
            }

            VkPipelineRasterizationStateCreateInfo rasterization = VkPipelineRasterizationStateCreateInfo
                    .calloc(stack).sType$Default()
                    .polygonMode(key.wireframe && device.fillModeNonSolid
                            ? VK_POLYGON_MODE_LINE : VK_POLYGON_MODE_FILL)
                    // Rows are stored bottom first, which reverses the winding that Vulkan sees.
                    .frontFace(VK_FRONT_FACE_CLOCKWISE).lineWidth(1f);

            VkPipelineMultisampleStateCreateInfo multisample = VkPipelineMultisampleStateCreateInfo
                    .calloc(stack).sType$Default().rasterizationSamples(key.samples)
                    .alphaToCoverageEnable(key.alphaToCoverage);

            VkPipelineDepthStencilStateCreateInfo depth = VkPipelineDepthStencilStateCreateInfo
                    .calloc(stack).sType$Default();

            VkPipelineColorBlendAttachmentState.Buffer attachments
                    = VkPipelineColorBlendAttachmentState.calloc(key.colorCount, stack);
            int mask = VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT | VK_COLOR_COMPONENT_B_BIT
                    | VK_COLOR_COMPONENT_A_BIT;
            for (int i = 0; i < key.colorCount; i++) {
                boolean written = key.colorWrite && (program.fragmentOutputs >> i & 1) != 0;
                attachments.get(i).blendEnable(key.blend && isBlendable(key.colorFormats[i]))
                        .srcColorBlendFactor(key.srcColor).dstColorBlendFactor(key.dstColor)
                        .colorBlendOp(key.colorOp)
                        .srcAlphaBlendFactor(key.srcAlpha).dstAlphaBlendFactor(key.dstAlpha)
                        .alphaBlendOp(key.alphaOp).colorWriteMask(written ? mask : 0);
            }
            VkPipelineColorBlendStateCreateInfo blend = VkPipelineColorBlendStateCreateInfo.calloc(stack)
                    .sType$Default().pAttachments(attachments);

            IntBuffer dynamic = stack.ints(VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR,
                    VK_DYNAMIC_STATE_LINE_WIDTH, VK_DYNAMIC_STATE_CULL_MODE,
                    VK_DYNAMIC_STATE_DEPTH_TEST_ENABLE, VK_DYNAMIC_STATE_DEPTH_WRITE_ENABLE,
                    VK_DYNAMIC_STATE_DEPTH_COMPARE_OP, VK_DYNAMIC_STATE_DEPTH_BIAS_ENABLE,
                    VK_DYNAMIC_STATE_DEPTH_BIAS, VK_DYNAMIC_STATE_STENCIL_TEST_ENABLE,
                    VK_DYNAMIC_STATE_STENCIL_OP, VK_DYNAMIC_STATE_STENCIL_COMPARE_MASK,
                    VK_DYNAMIC_STATE_STENCIL_WRITE_MASK, VK_DYNAMIC_STATE_STENCIL_REFERENCE,
                    VK_DYNAMIC_STATE_PRIMITIVE_TOPOLOGY);
            if (program.mesh) {
                // Mesh shaders have no vertices to assemble, so the last state must not be there.
                dynamic.limit(dynamic.limit() - 1);
            }
            VkPipelineRenderingCreateInfo rendering = VkPipelineRenderingCreateInfo.calloc(stack)
                    .sType$Default().colorAttachmentCount(key.colorCount)
                    .pColorAttachmentFormats(stack.ints(Arrays.copyOf(key.colorFormats, key.colorCount)))
                    .depthAttachmentFormat(key.depthFormat).stencilAttachmentFormat(key.stencilFormat);

            VkGraphicsPipelineCreateInfo.Buffer info = VkGraphicsPipelineCreateInfo.calloc(1, stack)
                    .sType$Default().pNext(rendering).pStages(stages)
                    .pVertexInputState(vertexInput(stack, key)).pInputAssemblyState(assembly)
                    .pTessellationState(tessellation).pViewportState(viewport)
                    .pRasterizationState(rasterization).pMultisampleState(multisample)
                    .pDepthStencilState(depth).pColorBlendState(blend)
                    .pDynamicState(VkPipelineDynamicStateCreateInfo.calloc(stack).sType$Default()
                            .pDynamicStates(dynamic))
                    .layout(program.pipelineLayout);
            LongBuffer lp = stack.mallocLong(1);
            VulkanDevice.check(vkCreateGraphicsPipelines(device.device, cache, info, null, lp),
                    "create a graphics pipeline");
            return lp.get(0);
        }
    }

    /** Every vertex input has a binding of its own, in the order of the program's inputs. */
    private VkPipelineVertexInputStateCreateInfo vertexInput(MemoryStack stack, Key key) {
        int attributeCount = 0;
        int divisorCount = 0;
        for (int i = 0; i < key.inputCount; i++) {
            attributeCount += Math.max(1, key.program.inputs.get(i).columns);
            divisorCount += key.inputs[i * Key.INPUT_SIZE + 3] > 1 ? 1 : 0;
        }
        VkVertexInputBindingDescription.Buffer bindings
                = VkVertexInputBindingDescription.calloc(key.inputCount, stack);
        VkVertexInputAttributeDescription.Buffer attributes
                = VkVertexInputAttributeDescription.calloc(attributeCount, stack);
        VkVertexInputBindingDivisorDescriptionEXT.Buffer divisors
                = VkVertexInputBindingDivisorDescriptionEXT.calloc(divisorCount, stack);
        int attribute = 0;
        int divisor = 0;
        for (int i = 0; i < key.inputCount; i++) {
            int base = i * Key.INPUT_SIZE;
            int step = key.inputs[base + 3];
            bindings.get(i).set(i, key.inputs[base + 2],
                    step > 0 ? VK_VERTEX_INPUT_RATE_INSTANCE : VK_VERTEX_INPUT_RATE_VERTEX);
            if (step > 1) {
                divisors.get(divisor++).set(i, step);
            }
            int columns = Math.max(1, key.program.inputs.get(i).columns);
            for (int c = 0; c < columns; c++) {
                // The columns of a matrix follow each other, four floats each.
                attributes.get(attribute++).set(key.inputs[base] + c, i, key.inputs[base + 1], c * 16);
            }
        }
        VkPipelineVertexInputStateCreateInfo result = VkPipelineVertexInputStateCreateInfo.calloc(stack)
                .sType$Default().pVertexBindingDescriptions(bindings).pVertexAttributeDescriptions(attributes);
        if (divisorCount > 0) {
            result.pNext(VkPipelineVertexInputDivisorStateCreateInfoEXT.calloc(stack).sType$Default()
                    .pVertexBindingDivisors(divisors));
        }
        return result;
    }

    /** Destroys the pipelines of a program that is not used any more. */
    void remove(VulkanProgram program) {
        for (Iterator<Map.Entry<Key, FutureTask<Long>>> it = graphics.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Key, FutureTask<Long>> entry = it.next();
            if (entry.getKey().program == program) {
                destroy(entry.getValue());
                it.remove();
            }
        }
        destroy(compute.remove(program));
        knownByProgram.remove(program);
        RayPipeline rayPipeline = rayTracing.remove(program);
        if (rayPipeline != null) {
            destroy(rayPipeline);
        }
    }

    private void destroy(FutureTask<Long> task) {
        if (task == null) {
            return;
        }
        if (background.remove(task) && !task.isDone()) {
            return; // nobody has started it, so there is nothing to destroy
        }
        try {
            vkDestroyPipeline(device.device, finish(task), null);
        } catch (RendererException exception) {
            logger.log(Level.FINE, "A pipeline was never created", exception);
        }
    }

    void destroy() {
        graphics.values().forEach(this::destroy);
        compute.values().forEach(this::destroy);
        rayTracing.values().forEach(this::destroy);
        background.shutdown();
        boolean interrupted = false;
        while (!background.isTerminated()) {
            try {
                background.awaitTermination(1, TimeUnit.MINUTES);
            } catch (InterruptedException exception) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        if (unsaved) {
            save(Runnable::run);
        }
        vkDestroyPipelineCache(device.device, cache, null);
    }
}
