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
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import org.lwjgl.system.MemoryStack;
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
import org.lwjgl.vulkan.VkSpecializationInfo;
import org.lwjgl.vulkan.VkSpecializationMapEntry;
import org.lwjgl.vulkan.VkVertexInputAttributeDescription;
import org.lwjgl.vulkan.VkVertexInputBindingDescription;
import org.lwjgl.vulkan.VkVertexInputBindingDivisorDescriptionEXT;

import static org.lwjgl.system.MemoryStack.stackPush;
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

    private final VulkanDevice device;
    private final long cache;
    private final Map<Key, Long> graphics = new HashMap<>();
    private final Map<VulkanProgram, Long> compute = new HashMap<>();

    VulkanPipelines(VulkanDevice device) {
        this.device = device;
        try (MemoryStack stack = stackPush()) {
            LongBuffer lp = stack.mallocLong(1);
            VulkanDevice.check(vkCreatePipelineCache(device.device,
                    VkPipelineCacheCreateInfo.calloc(stack).sType$Default(), null, lp),
                    "create the pipeline cache");
            cache = lp.get(0);
        }
    }

    long get(Key key) {
        Long pipeline = graphics.get(key);
        if (pipeline == null) {
            pipeline = create(key);
            graphics.put(key.copy(), pipeline);
        }
        return pipeline;
    }

    long getCompute(VulkanProgram program) {
        Long pipeline = compute.get(program);
        if (pipeline == null) {
            try (MemoryStack stack = stackPush()) {
                VkComputePipelineCreateInfo.Buffer info = VkComputePipelineCreateInfo.calloc(1, stack)
                        .sType$Default().layout(program.pipelineLayout);
                fillStage(stack, info.stage(), program.stages[0]);
                LongBuffer lp = stack.mallocLong(1);
                VulkanDevice.check(vkCreateComputePipelines(device.device, cache, info, null, lp),
                        "create a compute pipeline");
                pipeline = lp.get(0);
            }
            compute.put(program, pipeline);
        }
        return pipeline;
    }

    private static void fillStage(MemoryStack stack, VkPipelineShaderStageCreateInfo info,
            VulkanProgram.Stage stage) {
        ByteBuffer entryPoint = stack.UTF8(stage.entryPoint);
        info.sType$Default().stage(stage.flag).module(stage.module).pName(entryPoint);
    }

    private long create(Key key) {
        VulkanProgram program = key.program;
        if (program.compute) {
            throw new RendererException("A compute shader cannot draw meshes");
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
                boolean blendable = device.supportsImage(key.colorFormats[i],
                        VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BLEND_BIT);
                boolean written = key.colorWrite && (program.fragmentOutputs >> i & 1) != 0;
                attachments.get(i).blendEnable(key.blend && blendable)
                        .srcColorBlendFactor(key.srcColor).dstColorBlendFactor(key.dstColor)
                        .colorBlendOp(key.colorOp)
                        .srcAlphaBlendFactor(key.srcAlpha).dstAlphaBlendFactor(key.dstAlpha)
                        .alphaBlendOp(key.alphaOp).colorWriteMask(written ? mask : 0);
            }
            VkPipelineColorBlendStateCreateInfo blend = VkPipelineColorBlendStateCreateInfo.calloc(stack)
                    .sType$Default().pAttachments(attachments);

            IntBuffer dynamic = stack.ints(VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR,
                    VK_DYNAMIC_STATE_LINE_WIDTH, VK_DYNAMIC_STATE_CULL_MODE,
                    VK_DYNAMIC_STATE_PRIMITIVE_TOPOLOGY,
                    VK_DYNAMIC_STATE_DEPTH_TEST_ENABLE, VK_DYNAMIC_STATE_DEPTH_WRITE_ENABLE,
                    VK_DYNAMIC_STATE_DEPTH_COMPARE_OP, VK_DYNAMIC_STATE_DEPTH_BIAS_ENABLE,
                    VK_DYNAMIC_STATE_DEPTH_BIAS, VK_DYNAMIC_STATE_STENCIL_TEST_ENABLE,
                    VK_DYNAMIC_STATE_STENCIL_OP, VK_DYNAMIC_STATE_STENCIL_COMPARE_MASK,
                    VK_DYNAMIC_STATE_STENCIL_WRITE_MASK, VK_DYNAMIC_STATE_STENCIL_REFERENCE);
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
        for (Iterator<Map.Entry<Key, Long>> it = graphics.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Key, Long> entry = it.next();
            if (entry.getKey().program == program) {
                vkDestroyPipeline(device.device, entry.getValue(), null);
                it.remove();
            }
        }
        Long pipeline = compute.remove(program);
        if (pipeline != null) {
            vkDestroyPipeline(device.device, pipeline, null);
        }
    }

    void destroy() {
        for (long pipeline : graphics.values()) {
            vkDestroyPipeline(device.device, pipeline, null);
        }
        for (long pipeline : compute.values()) {
            vkDestroyPipeline(device.device, pipeline, null);
        }
        vkDestroyPipelineCache(device.device, cache, null);
    }
}
