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
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.util.vma.VmaAllocationInfo;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkBufferDeviceAddressInfo;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.util.vma.Vma.*;
import static org.lwjgl.vulkan.KHRAccelerationStructure.VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_BUILD_INPUT_READ_ONLY_BIT_KHR;
import static org.lwjgl.vulkan.VK13.*;

/**
 * A buffer and its memory.
 */
final class VulkanBuffer {

    static final int GEOMETRY_USAGE = VK_BUFFER_USAGE_VERTEX_BUFFER_BIT
            | VK_BUFFER_USAGE_INDEX_BUFFER_BIT | VK_BUFFER_USAGE_STORAGE_BUFFER_BIT
            | VK_BUFFER_USAGE_TRANSFER_DST_BIT | VK_BUFFER_USAGE_TRANSFER_SRC_BIT;
    static final int SHADER_USAGE = VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT
            | VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT
            | VK_BUFFER_USAGE_VERTEX_BUFFER_BIT | VK_BUFFER_USAGE_INDEX_BUFFER_BIT
            | VK_BUFFER_USAGE_TRANSFER_DST_BIT | VK_BUFFER_USAGE_TRANSFER_SRC_BIT;

    /** Where a buffer lives and how the CPU reaches it. */
    enum Memory {
        /** GPU memory. The CPU writes directly when the hardware allows it. */
        Device,
        /** GPU memory that only the GPU accesses. */
        Private,
        /** CPU-visible memory for data written by the CPU every frame or so. */
        Upload,
        /** CPU-visible memory for reading results back. */
        Readback
    }

    /** A number that is never reused, unlike the handle. */
    final long id;
    private final VulkanDevice device;
    private final long allocator;
    private final long allocation;
    final long handle;
    final long size;
    final int usage;
    final Memory memory;
    /** The CPU address of the memory, or 0 if it can't be mapped. */
    final long address;
    /** The {@link VulkanCommands#recordingId()} when the main commands used the buffer last. */
    long usedIn = -1;
    /** Another number each time the {@link VulkanBufferPool} hands out the buffer for new data. */
    long contentId;
    private long deviceAddress;

    VulkanBuffer(VulkanDevice device, long size, int usage, Memory memory) {
        this.id = device.nextId();
        this.contentId = id;
        this.allocator = device.allocator;
        this.size = Math.max(size, 4);
        this.usage = usage;
        this.memory = memory;
        this.device = device;
        if (device.rayQuery && (usage & (VK_BUFFER_USAGE_VERTEX_BUFFER_BIT | VK_BUFFER_USAGE_INDEX_BUFFER_BIT)) != 0) {
            // Rays may be traced against whatever can be drawn.
            usage |= VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_BUILD_INPUT_READ_ONLY_BIT_KHR
                    | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT;
        }
        try (MemoryStack stack = stackPush()) {
            VkBufferCreateInfo info = VkBufferCreateInfo.calloc(stack).sType$Default()
                    .size(this.size).usage(usage);
            VmaAllocationCreateInfo allocationInfo = VmaAllocationCreateInfo.calloc(stack)
                    .usage(VMA_MEMORY_USAGE_AUTO);
            switch (memory) {
                case Device:
                    allocationInfo.usage(VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE)
                            .flags(VMA_ALLOCATION_CREATE_MAPPED_BIT
                                    | VMA_ALLOCATION_CREATE_HOST_ACCESS_SEQUENTIAL_WRITE_BIT
                                    | VMA_ALLOCATION_CREATE_HOST_ACCESS_ALLOW_TRANSFER_INSTEAD_BIT);
                    break;
                case Private:
                    allocationInfo.usage(VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE);
                    break;
                case Upload:
                    allocationInfo.flags(VMA_ALLOCATION_CREATE_MAPPED_BIT
                            | VMA_ALLOCATION_CREATE_HOST_ACCESS_SEQUENTIAL_WRITE_BIT)
                            .requiredFlags(VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
                    break;
                default:
                    allocationInfo.flags(VMA_ALLOCATION_CREATE_MAPPED_BIT
                            | VMA_ALLOCATION_CREATE_HOST_ACCESS_RANDOM_BIT)
                            .requiredFlags(VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
            }
            LongBuffer pBuffer = stack.mallocLong(1);
            PointerBuffer pAllocation = stack.mallocPointer(1);
            VmaAllocationInfo result = VmaAllocationInfo.calloc(stack);
            VulkanDevice.check(vmaCreateBuffer(allocator, info, allocationInfo, pBuffer, pAllocation, result),
                    "allocate a buffer of " + size + " bytes");
            handle = pBuffer.get(0);
            allocation = pAllocation.get(0);
            address = result.pMappedData();
        }
    }

    /** Makes CPU writes visible to the GPU. Does nothing for coherent memory. */
    void flush(long offset, long length) {
        vmaFlushAllocation(allocator, allocation, offset, length);
    }

    /** Returns the GPU address. The buffer needs VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT. */
    long deviceAddress() {
        if (deviceAddress == 0L) {
            try (MemoryStack stack = stackPush()) {
                deviceAddress = vkGetBufferDeviceAddress(device.device,
                        VkBufferDeviceAddressInfo.calloc(stack).sType$Default().buffer(handle));
            }
        }
        return deviceAddress;
    }

    void destroy() {
        vmaDestroyBuffer(allocator, handle, allocation);
    }
}
