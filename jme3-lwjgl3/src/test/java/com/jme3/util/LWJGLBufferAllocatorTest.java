/*
 * Copyright (c) 2009-2025 jMonkeyEngine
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
package com.jme3.util;

import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class LWJGLBufferAllocatorTest {

    private static final int BUFFER_SIZE = 16 << 20;

    /** Without a garbage collection, the program runs out of memory. */
    @Test
    public void droppedBuffersAreFreed() throws InterruptedException {
        LWJGLBufferAllocator allocator = new LWJGLBufferAllocator();
        long limit = Runtime.getRuntime().maxMemory();
        long largest = 0;
        for (long total = 0; total < 4 * limit; total += BUFFER_SIZE) {
            allocator.allocate(BUFFER_SIZE);
            largest = Math.max(largest, LWJGLBufferAllocator.getAllocatedBytes());
            Thread.sleep(1);
        }
        assertTrue(largest < 2 * limit, "Buffers took " + largest + " bytes with a limit of " + limit);
    }

    @Test
    public void destroyedBuffersAreNotCounted() {
        LWJGLBufferAllocator allocator = new LWJGLBufferAllocator();
        ByteBuffer buffer = allocator.allocate(1000);
        long before = LWJGLBufferAllocator.getAllocatedBytes();
        allocator.destroyDirectBuffer(buffer);
        // Dropped buffers of other tests can be freed at the same time.
        assertTrue(LWJGLBufferAllocator.getAllocatedBytes() <= before - 1000);
    }
}
