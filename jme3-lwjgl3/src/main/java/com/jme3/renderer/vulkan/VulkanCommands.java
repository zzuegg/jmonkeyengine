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

import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo;
import org.lwjgl.vulkan.VkCommandBufferBeginInfo;
import org.lwjgl.vulkan.VkCommandBufferSubmitInfo;
import org.lwjgl.vulkan.VkCommandPoolCreateInfo;
import org.lwjgl.vulkan.VkDependencyInfo;
import org.lwjgl.vulkan.VkDescriptorPoolCreateInfo;
import org.lwjgl.vulkan.VkDescriptorPoolSize;
import org.lwjgl.vulkan.VkDescriptorSetAllocateInfo;
import org.lwjgl.vulkan.VkImageMemoryBarrier2;
import org.lwjgl.vulkan.VkImageSubresourceRange;
import org.lwjgl.vulkan.VkMemoryBarrier2;
import org.lwjgl.vulkan.VkSemaphoreCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreSubmitInfo;
import org.lwjgl.vulkan.VkSemaphoreTypeCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreWaitInfo;
import org.lwjgl.vulkan.VkSubmitInfo2;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRAccelerationStructure.VK_DESCRIPTOR_TYPE_ACCELERATION_STRUCTURE_KHR;
import static org.lwjgl.vulkan.KHRSynchronization2.VK_PIPELINE_STAGE_2_RAY_TRACING_SHADER_BIT_KHR;
import static org.lwjgl.vulkan.VK13.*;

/**
 * Records and submits command buffers, and recycles what belongs to a frame once
 * the GPU is done with it.
 * <p>
 * Two command buffers are recorded side by side. The upload commands fill new
 * buffers and images and run first, so they never interrupt rendering. All else
 * goes into the main commands.
 */
final class VulkanCommands {

    static final long ALL_SHADERS = VK_PIPELINE_STAGE_2_PRE_RASTERIZATION_SHADERS_BIT
            | VK_PIPELINE_STAGE_2_FRAGMENT_SHADER_BIT | VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT;

    private static final int FRAMES_IN_FLIGHT = 2;
    private static final long CHUNK_SIZE = 4 << 20;
    private static final int SETS_PER_POOL = 512;
    private static final int MAX_BARRIERS = 64;

    /** Memory for data that the GPU reads during one frame only. */
    static final class Chunk {
        final VulkanBuffer buffer;
        long used;

        Chunk(VulkanBuffer buffer) {
            this.buffer = buffer;
        }
    }

    private static final class Frame {
        long commandPool;
        final List<VkCommandBuffer> commandBuffers = new ArrayList<>();
        int commandBuffersUsed;
        final List<Runnable> garbage = new ArrayList<>();
        final List<Chunk> chunks = new ArrayList<>();
        final List<Long> descriptorPools = new ArrayList<>();
        int descriptorPoolsUsed;
        long completionValue;
    }

    private final VulkanDevice device;
    private final Frame[] frames = new Frame[FRAMES_IN_FLIGHT];
    private final List<Chunk> freeChunks = new ArrayList<>();
    private final long timeline;
    private long submitted;
    private int frameIndex;
    private Frame frame;
    private boolean recording;
    private VkCommandBuffer uploads;
    private VkCommandBuffer main;
    /** Increases whenever descriptors allocated before are not valid any more. */
    private long descriptorEpoch;

    /** The result of the last {@link #allocate(long, int)}. */
    Chunk chunk;
    long chunkOffset;

    private final VkImageMemoryBarrier2.Buffer barriers = VkImageMemoryBarrier2.calloc(MAX_BARRIERS);
    private int barrierCount;

    VulkanCommands(VulkanDevice device) {
        this.device = device;
        try (MemoryStack stack = stackPush()) {
            LongBuffer lp = stack.mallocLong(1);
            VkSemaphoreCreateInfo info = VkSemaphoreCreateInfo.calloc(stack).sType$Default()
                    .pNext(VkSemaphoreTypeCreateInfo.calloc(stack).sType$Default()
                            .semaphoreType(VK_SEMAPHORE_TYPE_TIMELINE));
            VulkanDevice.check(vkCreateSemaphore(device.device, info, null, lp), "create a semaphore");
            timeline = lp.get(0);
            for (int i = 0; i < frames.length; i++) {
                frames[i] = new Frame();
                VulkanDevice.check(vkCreateCommandPool(device.device,
                        VkCommandPoolCreateInfo.calloc(stack).sType$Default()
                                .flags(VK_COMMAND_POOL_CREATE_TRANSIENT_BIT)
                                .queueFamilyIndex(device.queueFamily), null, lp), "create a command pool");
                frames[i].commandPool = lp.get(0);
            }
        }
        frame = frames[0];
    }

    /** @return true if commands were recorded since the last submission */
    boolean isRecording() {
        return recording;
    }

    /** @return the main command buffer, beginning a frame if necessary */
    VkCommandBuffer main() {
        begin();
        return main;
    }

    /** @return the command buffer that runs before the main one */
    VkCommandBuffer uploads() {
        begin();
        if (uploads == null) {
            uploads = beginCommandBuffer();
        }
        return uploads;
    }

    long descriptorEpoch() {
        return descriptorEpoch;
    }

    private void begin() {
        if (recording) {
            return;
        }
        recording = true;
        main = beginCommandBuffer();
    }

    private VkCommandBuffer beginCommandBuffer() {
        try (MemoryStack stack = stackPush()) {
            if (frame.commandBuffersUsed == frame.commandBuffers.size()) {
                PointerBuffer pp = stack.mallocPointer(1);
                VulkanDevice.check(vkAllocateCommandBuffers(device.device,
                        VkCommandBufferAllocateInfo.calloc(stack).sType$Default()
                                .commandPool(frame.commandPool).level(VK_COMMAND_BUFFER_LEVEL_PRIMARY)
                                .commandBufferCount(1), pp), "allocate a command buffer");
                frame.commandBuffers.add(new VkCommandBuffer(pp.get(0), device.device));
            }
            VkCommandBuffer result = frame.commandBuffers.get(frame.commandBuffersUsed++);
            VulkanDevice.check(vkBeginCommandBuffer(result, VkCommandBufferBeginInfo.calloc(stack)
                    .sType$Default().flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT)),
                    "begin a command buffer");
            return result;
        }
    }

    /**
     * Submits everything recorded so far. The current frame continues.
     *
     * @param waitFor a semaphore to wait for before color output and copies, or 0
     * @param signal a semaphore to signal when done, or 0
     */
    void submit(long waitFor, long signal) {
        if (!recording) {
            return;
        }
        flushBarriers();
        try (MemoryStack stack = stackPush()) {
            VkCommandBufferSubmitInfo.Buffer buffers
                    = VkCommandBufferSubmitInfo.calloc(uploads == null ? 1 : 2, stack);
            if (uploads != null) {
                // New resources may be used in any way after this.
                memoryBarrier(uploads, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT,
                        VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                        VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT);
                VulkanDevice.check(vkEndCommandBuffer(uploads), "record commands");
                buffers.get(0).sType$Default().commandBuffer(uploads);
            }
            VulkanDevice.check(vkEndCommandBuffer(main), "record commands");
            buffers.get(buffers.capacity() - 1).sType$Default().commandBuffer(main);

            submitted++;
            VkSemaphoreSubmitInfo.Buffer signals = VkSemaphoreSubmitInfo.calloc(signal == 0L ? 1 : 2, stack);
            signals.get(0).sType$Default().semaphore(timeline).value(submitted)
                    .stageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT);
            if (signal != 0L) {
                signals.get(1).sType$Default().semaphore(signal)
                        .stageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT);
            }
            VkSubmitInfo2.Buffer info = VkSubmitInfo2.calloc(1, stack).sType$Default()
                    .pCommandBufferInfos(buffers).pSignalSemaphoreInfos(signals);
            if (waitFor != 0L) {
                info.pWaitSemaphoreInfos(VkSemaphoreSubmitInfo.calloc(1, stack).sType$Default()
                        .semaphore(waitFor).stageMask(VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT
                                | VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT));
            }
            VulkanDevice.check(vkQueueSubmit2(device.queue, info, VK_NULL_HANDLE), "submit commands");
        }
        frame.completionValue = submitted;
        recording = false;
        uploads = null;
        main = null;
    }

    /** Submits everything recorded so far and waits until the GPU is done. */
    void submitAndWait() {
        submit(0L, 0L);
        waitFor(submitted);
    }

    private void waitFor(long value) {
        if (value == 0L) {
            return;
        }
        try (MemoryStack stack = stackPush()) {
            VkSemaphoreWaitInfo info = VkSemaphoreWaitInfo.calloc(stack).sType$Default()
                    .semaphoreCount(1).pSemaphores(stack.longs(timeline)).pValues(stack.longs(value));
            VulkanDevice.check(vkWaitSemaphores(device.device, info, -1L), "wait for the GPU");
        }
    }

    /** Ends the frame and makes the resources of the oldest one available again. */
    void nextFrame() {
        submit(0L, 0L);
        frameIndex = (frameIndex + 1) % frames.length;
        frame = frames[frameIndex];
        waitFor(frame.completionValue);
        recycle(frame);
        chunk = null;
        descriptorEpoch++;
    }

    private void recycle(Frame f) {
        for (int i = 0; i < f.garbage.size(); i++) {
            f.garbage.get(i).run();
        }
        f.garbage.clear();
        for (Chunk c : f.chunks) {
            if (c.buffer.size > CHUNK_SIZE) {
                c.buffer.destroy();
            } else {
                c.used = 0;
                freeChunks.add(c);
            }
        }
        f.chunks.clear();
        for (int i = 0; i < f.descriptorPools.size(); i++) {
            vkResetDescriptorPool(device.device, f.descriptorPools.get(i), 0);
        }
        f.descriptorPoolsUsed = 0;
        vkResetCommandPool(device.device, f.commandPool, 0);
        f.commandBuffersUsed = 0;
    }

    /** Runs an action when the GPU can't be using anything from this frame any more. */
    void whenUnused(Runnable action) {
        frame.garbage.add(action);
    }

    /**
     * Reserves memory for this frame. The result is in {@link #chunk} and
     * {@link #chunkOffset}.
     *
     * @return the CPU address to write to
     */
    long allocate(long size, int alignment) {
        if (chunk != null) {
            long offset = (chunk.used + alignment - 1) & -alignment;
            if (offset + size <= chunk.buffer.size) {
                chunk.used = offset + size;
                chunkOffset = offset;
                return chunk.buffer.address + offset;
            }
        }
        int usage = VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT | VK_BUFFER_USAGE_TRANSFER_SRC_BIT
                | VK_BUFFER_USAGE_INDEX_BUFFER_BIT | VK_BUFFER_USAGE_VERTEX_BUFFER_BIT;
        Chunk next;
        if (size > CHUNK_SIZE) {
            next = new Chunk(new VulkanBuffer(device, size, usage, VulkanBuffer.Memory.Upload));
        } else if (!freeChunks.isEmpty()) {
            next = freeChunks.remove(freeChunks.size() - 1);
        } else {
            next = new Chunk(new VulkanBuffer(device, CHUNK_SIZE, usage, VulkanBuffer.Memory.Upload));
        }
        frame.chunks.add(next);
        next.used = size;
        chunk = next;
        chunkOffset = 0;
        return next.buffer.address;
    }

    /** Allocates a descriptor set that stays valid until the end of the frame. */
    long allocateDescriptorSet(long layout) {
        try (MemoryStack stack = stackPush()) {
            LongBuffer pSet = stack.mallocLong(1);
            VkDescriptorSetAllocateInfo info = VkDescriptorSetAllocateInfo.calloc(stack).sType$Default()
                    .pSetLayouts(stack.longs(layout));
            if (frame.descriptorPoolsUsed > 0) {
                info.descriptorPool(frame.descriptorPools.get(frame.descriptorPoolsUsed - 1));
                if (vkAllocateDescriptorSets(device.device, info, pSet) == VK_SUCCESS) {
                    return pSet.get(0);
                }
            }
            if (frame.descriptorPoolsUsed == frame.descriptorPools.size()) {
                frame.descriptorPools.add(createDescriptorPool(device, SETS_PER_POOL));
            }
            info.descriptorPool(frame.descriptorPools.get(frame.descriptorPoolsUsed++));
            VulkanDevice.check(vkAllocateDescriptorSets(device.device, info, pSet), "allocate descriptors");
            return pSet.get(0);
        }
    }

    static long createDescriptorPool(VulkanDevice device, int sets) {
        try (MemoryStack stack = stackPush()) {
            VkDescriptorPoolSize.Buffer sizes = VkDescriptorPoolSize.calloc(device.rayQuery ? 6 : 5, stack);
            sizes.get(0).set(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, sets * 8);
            sizes.get(1).set(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, sets * 2);
            sizes.get(2).set(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, sets * 2);
            sizes.get(3).set(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, sets);
            sizes.get(4).set(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC, sets * 2);
            if (device.rayQuery) {
                sizes.get(5).set(VK_DESCRIPTOR_TYPE_ACCELERATION_STRUCTURE_KHR, sets);
            }
            LongBuffer pPool = stack.mallocLong(1);
            VulkanDevice.check(vkCreateDescriptorPool(device.device,
                    VkDescriptorPoolCreateInfo.calloc(stack).sType$Default().maxSets(sets).pPoolSizes(sizes),
                    null, pPool), "create a descriptor pool");
            return pPool.get(0);
        }
    }

    // Barriers

    /** @return true if using the image in this way requires a barrier first */
    static boolean needsTransition(VulkanImage image, int level, int levels, int layer, int layers,
            VulkanImage.Use use) {
        VulkanImage.Use common = image.getUse();
        if (common != null) {
            return common != use || use.writeAccess != 0L;
        }
        for (int l = level; l < level + levels; l++) {
            for (int a = layer; a < layer + layers; a++) {
                VulkanImage.Use current = image.getUse(l, a);
                if (current != use || use.writeAccess != 0L) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Prepares part of an image for a new use. The barrier is issued by the next
     * {@link #flushBarriers()}, which must not happen while rendering.
     *
     * @param discard true if the old contents are not needed
     */
    void transition(VulkanImage image, int level, int levels, int layer, int layers,
            VulkanImage.Use use, boolean discard) {
        VulkanImage.Use common = image.getUse();
        if (common != null) {
            if (common != use || use.writeAccess != 0L) {
                addBarrier(image, level, levels, layer, layers, common, use, discard);
            }
        } else {
            for (int l = level; l < level + levels; l++) {
                for (int a = layer; a < layer + layers; a++) {
                    VulkanImage.Use current = image.getUse(l, a);
                    if (current != use || use.writeAccess != 0L) {
                        addBarrier(image, l, 1, a, 1, current, use, discard);
                    }
                }
            }
        }
        image.setUse(level, levels, layer, layers, use);
    }

    void transition(VulkanImage image, VulkanImage.Use use) {
        transition(image, 0, image.levels, 0, image.layers, use, false);
    }

    private void addBarrier(VulkanImage image, int level, int levels, int layer, int layers,
            VulkanImage.Use from, VulkanImage.Use to, boolean discard) {
        // Barriers that are issued together have no order, so an image can't change twice.
        for (int i = 0; i < barrierCount; i++) {
            if (barriers.get(i).image() == image.handle) {
                VkImageSubresourceRange range = barriers.get(i).subresourceRange();
                if (level < range.baseMipLevel() + range.levelCount() && range.baseMipLevel() < level + levels
                        && layer < range.baseArrayLayer() + range.layerCount()
                        && range.baseArrayLayer() < layer + layers) {
                    flushBarriers();
                }
            }
        }
        if (barrierCount == MAX_BARRIERS) {
            flushBarriers();
        }
        fillBarrier(barriers.get(barrierCount++), image, level, levels, layer, layers, from, to, discard);
    }

    private void fillBarrier(VkImageMemoryBarrier2 barrier, VulkanImage image, int level, int levels,
            int layer, int layers, VulkanImage.Use from, VulkanImage.Use to, boolean discard) {
        barrier.sType$Default()
                .srcStageMask(withRays(from.stages)).srcAccessMask(from.writeAccess)
                .dstStageMask(withRays(to.stages)).dstAccessMask(to.access)
                .oldLayout(discard ? VK_IMAGE_LAYOUT_UNDEFINED : from.layout).newLayout(to.layout)
                .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                .image(image.handle)
                .subresourceRange().set(image.format.aspect, level, levels, layer, layers);
    }

    void flushBarriers() {
        if (barrierCount == 0) {
            return;
        }
        try (MemoryStack stack = stackPush()) {
            barriers.position(0).limit(barrierCount);
            vkCmdPipelineBarrier2(main(), VkDependencyInfo.calloc(stack).sType$Default()
                    .pImageMemoryBarriers(barriers));
            barriers.clear();
        }
        barrierCount = 0;
    }

    /** Issues a barrier for a whole new image in the upload commands. */
    void transitionUpload(VulkanImage image, int level, int levels, VulkanImage.Use from, VulkanImage.Use to) {
        try (MemoryStack stack = stackPush()) {
            VkImageMemoryBarrier2.Buffer barrier = VkImageMemoryBarrier2.calloc(1, stack);
            fillBarrier(barrier.get(0), image, level, levels, 0, image.layers, from, to, false);
            vkCmdPipelineBarrier2(uploads(), VkDependencyInfo.calloc(stack).sType$Default()
                    .pImageMemoryBarriers(barrier));
        }
        image.setUse(level, levels, 0, image.layers, to);
    }

    /** Shaders that rays run can use whatever compute shaders can. */
    private long withRays(long stages) {
        return device.rayTracingPipeline && (stages & VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT) != 0L
                ? stages | VK_PIPELINE_STAGE_2_RAY_TRACING_SHADER_BIT_KHR : stages;
    }

    void memoryBarrier(VkCommandBuffer commands, long srcStages, long srcAccess,
            long dstStages, long dstAccess) {
        try (MemoryStack stack = stackPush()) {
            vkCmdPipelineBarrier2(commands, VkDependencyInfo.calloc(stack).sType$Default()
                    .pMemoryBarriers(VkMemoryBarrier2.calloc(1, stack).sType$Default()
                            .srcStageMask(withRays(srcStages)).srcAccessMask(srcAccess)
                            .dstStageMask(withRays(dstStages)).dstAccessMask(dstAccess)));
        }
    }

    /** Destroys everything. The GPU must be idle. */
    void destroy() {
        for (Frame f : frames) {
            recycle(f);
            for (long pool : f.descriptorPools) {
                vkDestroyDescriptorPool(device.device, pool, null);
            }
            vkDestroyCommandPool(device.device, f.commandPool, null);
        }
        for (Chunk c : freeChunks) {
            c.buffer.destroy();
        }
        freeChunks.clear();
        vkDestroySemaphore(device.device, timeline, null);
        MemoryUtil.memFree(barriers);
    }
}
