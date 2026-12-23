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

import com.jme3.renderer.RendererException;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkDescriptorPoolCreateInfo;
import org.lwjgl.vulkan.VkDescriptorPoolSize;
import org.lwjgl.vulkan.VkDescriptorSetAllocateInfo;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRAccelerationStructure.VK_DESCRIPTOR_TYPE_ACCELERATION_STRUCTURE_KHR;
import static org.lwjgl.vulkan.VK13.*;

/**
 * Keeps descriptor sets for as long as they are used, so that a scene that does not change
 * neither allocates nor writes any.
 * <p>
 * Keys consist of numbers that are never reused, such as {@link VulkanImage#id}. Sets of
 * deleted resources are therefore never found again, and are freed after a while.
 */
final class VulkanDescriptors {

    private static final int SETS_PER_POOL = 512;
    /** After this many frames without use a set is freed. Must be more than the frames in flight. */
    private static final int LIFETIME = 16;

    /** Identifies the layout of a set and everything that is bound with it. */
    static final class Key {
        private long[] values = new long[64];
        private int count;

        /**
         * @param layout a number that identifies the layout
         */
        void reset(long layout) {
            values[0] = layout;
            count = 1;
        }

        void add(long value) {
            if (count == values.length) {
                values = Arrays.copyOf(values, count * 2);
            }
            values[count++] = value;
        }

        private Key copy() {
            Key copy = new Key();
            copy.values = Arrays.copyOf(values, count);
            copy.count = count;
            return copy;
        }

        @Override
        public int hashCode() {
            long h = 0;
            for (int i = 0; i < count; i++) {
                h = h * 0x9E3779B97F4A7C15L + values[i];
            }
            return (int) (h ^ h >>> 32);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Key)) {
                return false;
            }
            Key k = (Key) other;
            return k.count == count && Arrays.equals(values, 0, count, k.values, 0, count);
        }
    }

    private static final class Pool {
        final long handle;
        boolean full;

        Pool(long handle) {
            this.handle = handle;
        }
    }

    private static final class Set {
        final long handle;
        final Pool pool;
        long lastFrame;

        Set(long handle, Pool pool) {
            this.handle = handle;
            this.pool = pool;
        }
    }

    private final VulkanDevice device;
    private final Map<Key, Set> sets = new HashMap<>();
    private final List<Pool> pools = new ArrayList<>();
    private long frame;

    VulkanDescriptors(VulkanDevice device) {
        this.device = device;
    }

    /**
     * Returns the set for a key, which may be used until the end of the frame.
     *
     * @return the set, or 0 if there is none
     */
    long find(Key key) {
        Set set = sets.get(key);
        if (set == null) {
            return 0L;
        }
        set.lastFrame = frame;
        return set.handle;
    }

    /** Allocates a set for a key that has none. The caller has to fill it. */
    long create(Key key, long layout) {
        Set set = null;
        for (int i = pools.size() - 1; set == null && i >= 0; i--) {
            Pool pool = pools.get(i);
            if (!pool.full) {
                set = allocate(pool, layout);
                pool.full = set == null;
            }
        }
        if (set == null) {
            Pool pool = new Pool(createPool());
            pools.add(pool);
            set = allocate(pool, layout);
            if (set == null) {
                throw new RendererException("The shader uses too many textures or buffers");
            }
        }
        set.lastFrame = frame;
        sets.put(key.copy(), set);
        return set.handle;
    }

    private Set allocate(Pool pool, long layout) {
        try (MemoryStack stack = stackPush()) {
            LongBuffer pSet = stack.mallocLong(1);
            int result = vkAllocateDescriptorSets(device.device, VkDescriptorSetAllocateInfo.calloc(stack)
                    .sType$Default().descriptorPool(pool.handle).pSetLayouts(stack.longs(layout)), pSet);
            if (result == VK_ERROR_OUT_OF_POOL_MEMORY || result == VK_ERROR_FRAGMENTED_POOL) {
                return null;
            }
            VulkanDevice.check(result, "allocate descriptors");
            return new Set(pSet.get(0), pool);
        }
    }

    private long createPool() {
        int count = SETS_PER_POOL;
        try (MemoryStack stack = stackPush()) {
            VkDescriptorPoolSize.Buffer sizes = VkDescriptorPoolSize.calloc(device.rayQuery ? 6 : 5, stack);
            sizes.get(0).set(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, count * 8);
            sizes.get(1).set(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, count * 2);
            sizes.get(2).set(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, count * 2);
            sizes.get(3).set(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, count);
            sizes.get(4).set(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC, count * 2);
            if (device.rayQuery) {
                sizes.get(5).set(VK_DESCRIPTOR_TYPE_ACCELERATION_STRUCTURE_KHR, count);
            }
            LongBuffer pPool = stack.mallocLong(1);
            VulkanDevice.check(vkCreateDescriptorPool(device.device,
                    VkDescriptorPoolCreateInfo.calloc(stack).sType$Default()
                            .flags(VK_DESCRIPTOR_POOL_CREATE_FREE_DESCRIPTOR_SET_BIT)
                            .maxSets(count).pPoolSizes(sizes),
                    null, pPool), "create a descriptor pool");
            return pPool.get(0);
        }
    }

    /** Ends the frame and frees what was not used for a while. */
    void nextFrame() {
        frame++;
        if (frame % LIFETIME != 0) {
            return;
        }
        for (Iterator<Set> it = sets.values().iterator(); it.hasNext();) {
            Set set = it.next();
            if (frame - set.lastFrame > LIFETIME) {
                vkFreeDescriptorSets(device.device, set.pool.handle, set.handle);
                set.pool.full = false;
                it.remove();
            }
        }
    }

    /** Destroys everything. The GPU must be idle. */
    void destroy() {
        for (Pool pool : pools) {
            vkDestroyDescriptorPool(device.device, pool.handle, null);
        }
        pools.clear();
        sets.clear();
    }
}
