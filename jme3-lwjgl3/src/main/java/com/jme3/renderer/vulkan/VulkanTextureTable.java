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
package com.jme3.renderer.vulkan;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK13.*;

import com.jme3.renderer.RendererException;
import java.nio.LongBuffer;
import java.util.Arrays;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkDescriptorImageInfo;
import org.lwjgl.vulkan.VkDescriptorPoolCreateInfo;
import org.lwjgl.vulkan.VkDescriptorPoolSize;
import org.lwjgl.vulkan.VkDescriptorSetAllocateInfo;
import org.lwjgl.vulkan.VkDescriptorSetVariableDescriptorCountAllocateInfo;
import org.lwjgl.vulkan.VkWriteDescriptorSet;

/**
 * The descriptor set of a {@link com.jme3.texture.TextureTable}. New textures are added to the
 * set that is in use. If a place gets another texture, commands that the GPU has not finished
 * may still need the old one, so there is a new set.
 */
final class VulkanTextureTable {

    private static final int MIN_CAPACITY = 64;

    private final VulkanDevice device;
    private final VulkanCommands commands;
    private long pool;
    private long set;
    private int capacity;
    /** The places that have been written. */
    private int count;
    /** For each place, the view, the sampler, and the number of the image with the layout. */
    private long[] written = new long[0];
    private long[] wanted = new long[0];

    VulkanTextureTable(VulkanDevice device, VulkanCommands commands) {
        this.device = device;
        this.commands = commands;
    }

    /** Starts to describe what the table has to hold. */
    void begin(int size) {
        if (size > device.maxTextureTableSize) {
            throw new RendererException("The texture table has " + size + " places, but "
                    + device.deviceName + " only supports " + device.maxTextureTableSize);
        }
        if (wanted.length < size * 3) {
            wanted = Arrays.copyOf(wanted, Math.max(size, MIN_CAPACITY) * 6);
        }
    }

    void put(int place, VulkanImage image, long sampler) {
        wanted[place * 3] = image.sampledView();
        wanted[place * 3 + 1] = sampler;
        wanted[place * 3 + 2] = (long) image.number << 32 | image.getUse().layout;
    }

    /**
     * Writes what is new.
     *
     * @return the set to bind
     */
    long finish(int size) {
        int same = Math.min(size, count) * 3;
        if (set == VK_NULL_HANDLE || size > capacity || !Arrays.equals(wanted, 0, same, written, 0, same)) {
            destroyLater();
            create(Math.min(device.maxTextureTableSize, Math.max(MIN_CAPACITY, size + size / 2)));
        }
        if (size > count) {
            write(count, size);
            written = written.length < size * 3 ? Arrays.copyOf(written, wanted.length) : written;
            System.arraycopy(wanted, count * 3, written, count * 3, (size - count) * 3);
            count = size;
        }
        return set;
    }

    private void create(int newCapacity) {
        try (MemoryStack stack = stackPush()) {
            VkDescriptorPoolSize.Buffer sizes = VkDescriptorPoolSize.calloc(1, stack)
                    .type(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).descriptorCount(newCapacity);
            LongBuffer handle = stack.mallocLong(1);
            VulkanDevice.check(vkCreateDescriptorPool(device.device, VkDescriptorPoolCreateInfo.calloc(stack)
                    .sType$Default().flags(VK_DESCRIPTOR_POOL_CREATE_UPDATE_AFTER_BIND_BIT).maxSets(1)
                    .pPoolSizes(sizes), null, handle), "create a descriptor pool for a texture table");
            pool = handle.get(0);
            VkDescriptorSetVariableDescriptorCountAllocateInfo variable
                    = VkDescriptorSetVariableDescriptorCountAllocateInfo.calloc(stack).sType$Default()
                            .pDescriptorCounts(stack.ints(newCapacity));
            VulkanDevice.check(vkAllocateDescriptorSets(device.device, VkDescriptorSetAllocateInfo.calloc(stack)
                    .sType$Default().pNext(variable).descriptorPool(pool)
                    .pSetLayouts(stack.longs(device.textureTableLayout)), handle), "allocate a texture table");
            set = handle.get(0);
        }
        capacity = newCapacity;
        count = 0;
    }

    private void write(int start, int end) {
        VkDescriptorImageInfo.Buffer images = VkDescriptorImageInfo.calloc(end - start);
        try (MemoryStack stack = stackPush()) {
            for (int i = start; i < end; i++) {
                images.get(i - start).imageView(wanted[i * 3]).sampler(wanted[i * 3 + 1])
                        .imageLayout((int) wanted[i * 3 + 2]);
            }
            vkUpdateDescriptorSets(device.device, VkWriteDescriptorSet.calloc(1, stack).sType$Default()
                    .dstSet(set).dstBinding(0).dstArrayElement(start).descriptorCount(end - start)
                    .descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).pImageInfo(images), null);
        } finally {
            images.free();
        }
    }

    /** Frees the set when the GPU has finished with it. */
    void destroyLater() {
        if (pool != VK_NULL_HANDLE) {
            long old = pool;
            commands.whenUnused(() -> vkDestroyDescriptorPool(device.device, old, null));
            pool = VK_NULL_HANDLE;
            set = VK_NULL_HANDLE;
        }
    }
}
