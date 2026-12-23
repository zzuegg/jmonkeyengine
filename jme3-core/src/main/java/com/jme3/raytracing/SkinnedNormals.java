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

/**
 * The normals of all models with hardware skinning, which a compute shader writes for hits.
 */
final class SkinnedNormals {

    private static final int MIN_CAPACITY = 1 << 14;

    private BufferObject buffer;
    private FreeRanges free;
    private int capacity;
    private int used;
    private int version;

    /**
     * Returns the number of times that all normals were lost, because the buffer was too small.
     * Their places are not valid any more then.
     */
    int getVersion() {
        return version;
    }

    /** Finds a place for some normals. */
    int allocate(int count) {
        int start = free == null ? -1 : free.allocate(count);
        if (start < 0) {
            dispose();
            capacity = Math.max(MIN_CAPACITY, 2 * (used + count));
            buffer = new BufferObject();
            buffer.setName("Ray tracing normals");
            buffer.initializeGpuOnly(capacity * 4);
            free = new FreeRanges();
            free.release(0, capacity);
            used = 0;
            version++;
            start = free.allocate(count);
        }
        used += count;
        return start;
    }

    void release(int start, int count) {
        free.release(start, count);
        used -= count;
    }

    /** Returns the buffer, or null if there were no normals yet. */
    BufferObject getBuffer() {
        return buffer;
    }

    void dispose() {
        if (buffer != null) {
            buffer.dispose();
            buffer = null;
        }
    }
}
