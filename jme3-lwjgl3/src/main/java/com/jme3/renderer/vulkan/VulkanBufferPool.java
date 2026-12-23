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

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Keeps the buffers of data that was replaced, for the next data of the same size.
 * Meshes that change in every frame get their memory from here after a few frames.
 */
final class VulkanBufferPool {

    /** After this many frames without use a buffer is destroyed. */
    private static final int LIFETIME = 60;

    /** The buffers of one kind, the last used one at the end. */
    private static final class Shelf {
        final ArrayDeque<VulkanBuffer> buffers = new ArrayDeque<>();
        final ArrayDeque<Long> frames = new ArrayDeque<>();
    }

    private static final class Kind {
        long size;
        int usage;
        VulkanBuffer.Memory memory;

        Kind set(long size, int usage, VulkanBuffer.Memory memory) {
            this.size = size;
            this.usage = usage;
            this.memory = memory;
            return this;
        }

        @Override
        public int hashCode() {
            return (Long.hashCode(size) * 31 + usage) * 31 + memory.ordinal();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Kind && ((Kind) other).size == size && ((Kind) other).usage == usage
                    && ((Kind) other).memory == memory;
        }
    }

    private final VulkanDevice device;
    private final Map<Kind, Shelf> shelves = new HashMap<>();
    private final Kind wanted = new Kind();
    private long frame;

    VulkanBufferPool(VulkanDevice device) {
        this.device = device;
    }

    /** @return a buffer with undefined contents */
    VulkanBuffer obtain(long size, int usage, VulkanBuffer.Memory memory) {
        Shelf shelf = shelves.get(wanted.set(Math.max(size, 4), usage, memory));
        if (shelf == null || shelf.buffers.isEmpty()) {
            return new VulkanBuffer(device, size, usage, memory);
        }
        shelf.frames.removeLast();
        VulkanBuffer buffer = shelf.buffers.removeLast();
        buffer.contentId = device.nextId();
        return buffer;
    }

    /** Takes back a buffer that the GPU doesn't use any more. */
    void recycle(VulkanBuffer buffer) {
        Shelf shelf = shelves.get(wanted.set(buffer.size, buffer.usage, buffer.memory));
        if (shelf == null) {
            shelf = new Shelf();
            shelves.put(new Kind().set(buffer.size, buffer.usage, buffer.memory), shelf);
        }
        shelf.buffers.addLast(buffer);
        shelf.frames.addLast(frame);
    }

    /** Destroys the buffers that nothing needed for a while. */
    void nextFrame() {
        frame++;
        if (frame % LIFETIME != 0) {
            return;
        }
        for (Iterator<Shelf> it = shelves.values().iterator(); it.hasNext();) {
            Shelf shelf = it.next();
            while (!shelf.buffers.isEmpty() && frame - shelf.frames.getFirst() > LIFETIME) {
                shelf.frames.removeFirst();
                shelf.buffers.removeFirst().destroy();
            }
            if (shelf.buffers.isEmpty()) {
                it.remove();
            }
        }
    }

    /** Destroys everything. The GPU must be idle. */
    void destroy() {
        for (Shelf shelf : shelves.values()) {
            shelf.buffers.forEach(VulkanBuffer::destroy);
        }
        shelves.clear();
    }
}
