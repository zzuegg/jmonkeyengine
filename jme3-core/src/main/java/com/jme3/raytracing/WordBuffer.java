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
package com.jme3.raytracing;

import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.shader.bufferobject.BufferRegion;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/**
 * A buffer for shaders that hands out ranges of itself, grows when it is full, and sends only
 * what has changed to the GPU. All places and sizes are in units of 4 bytes.
 */
final class WordBuffer {

    private final BufferObject buffer = new BufferObject();
    /** The size of each free range by its start. */
    private final TreeMap<Integer, Integer> free = new TreeMap<>();
    private int capacity;
    private int dirtyStart = Integer.MAX_VALUE;
    private int dirtyEnd;
    /** What the buffer was told to send last, in case that has not happened yet. */
    private int sentStart;
    private int sentEnd;
    private boolean partial;

    WordBuffer(String name, int capacity) {
        buffer.setName(name);
        buffer.setAccessHint(BufferObject.AccessHint.Static);
        grow(capacity);
    }

    /**
     * Finds an unused range.
     *
     * @param size more than 0
     * @return where it starts
     */
    int allocate(int size) {
        while (true) {
            for (Map.Entry<Integer, Integer> range : free.entrySet()) {
                int start = range.getKey();
                int available = range.getValue();
                if (available >= size) {
                    free.remove(start);
                    if (available > size) {
                        free.put(start + size, available - size);
                    }
                    return start;
                }
            }
            grow(Math.max(size, capacity));
        }
    }

    /** Takes back a range. */
    void release(int start, int size) {
        Integer after = free.remove(start + size);
        if (after != null) {
            size += after;
        }
        Map.Entry<Integer, Integer> before = free.floorEntry(start);
        if (before != null && before.getKey() + before.getValue() == start) {
            start = before.getKey();
            size += before.getValue();
        }
        free.put(start, size);
    }

    /** Writes a number if it is not there yet. */
    void put(int place, int value) {
        ByteBuffer data = buffer.getData();
        if (data.getInt(place * 4) != value) {
            data.putInt(place * 4, value);
            dirtyStart = Math.min(dirtyStart, place);
            dirtyEnd = Math.max(dirtyEnd, place + 1);
        }
    }

    void put(int place, float value) {
        put(place, Float.floatToRawIntBits(value));
    }

    /** Returns the buffer with everything written so far. */
    BufferObject getBuffer() {
        if (dirtyEnd > dirtyStart) {
            if (!buffer.isUpdateNeeded() || partial) { // otherwise all of it is new
                if (buffer.isUpdateNeeded()) {
                    dirtyStart = Math.min(dirtyStart, sentStart);
                    dirtyEnd = Math.max(dirtyEnd, sentEnd);
                }
                sentStart = dirtyStart;
                sentEnd = dirtyEnd;
                partial = true;
                // A buffer whose regions all changed is replaced, so there is one that didn't.
                BufferRegion unchanged = new BufferRegion(0, 3);
                buffer.setRegions(Arrays.asList(
                        new BufferRegion(dirtyStart * 4, dirtyEnd * 4 - 1), unchanged));
                unchanged.clearDirty();
            }
            dirtyStart = Integer.MAX_VALUE;
            dirtyEnd = 0;
        }
        return buffer;
    }

    void dispose() {
        buffer.dispose();
    }

    private void grow(int added) {
        long bytes = (capacity + (long) added) * 4;
        if (bytes > Integer.MAX_VALUE) {
            throw new IllegalStateException(buffer.getName() + " needs more than 2 GB");
        }
        ByteBuffer old = capacity == 0 ? null : BufferUtils.clone(buffer.getData());
        buffer.unsetRegions();
        buffer.initializeEmpty((int) bytes);
        if (old != null) {
            old.rewind();
            ByteBuffer data = buffer.getData();
            data.put(old);
            data.rewind();
            BufferUtils.destroyDirectBuffer(old);
        }
        buffer.setUpdateNeeded();
        partial = false;
        capacity += added;
        release(capacity - added, added);
    }
}
