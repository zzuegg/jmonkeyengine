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
package com.jme3.renderer.opengl;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests that uniform blocks never overwrite data that a draw call may still read.
 */
public class UniformStreamTest {

    private final List<String> calls = new ArrayList<>();
    private boolean losesData;

    private <T> T fake(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "glGenBuffers":
                            ((IntBuffer) args[0]).put(0, 7);
                            return null;
                        case "glWriteUnusedBufferRange":
                            calls.add("write " + args[1]);
                            return !losesData;
                        default:
                            calls.add(method.getName());
                            return null;
                    }
                }));
    }

    @Test
    public void testBlocksDoNotOverlap() {
        UniformStream stream = new UniformStream(fake(GL.class), fake(GLExt.class));
        stream.setAlignment(256);
        stream.reserve(768);
        int generation = stream.getGeneration();
        assertNotEquals(0, generation);
        assertEquals(7, stream.getBufferId());
        assertEquals(0, stream.write(ByteBuffer.allocateDirect(300)));
        assertEquals(512, stream.write(ByteBuffer.allocateDirect(16)));

        // New storage comes with a new generation, and only when the old one is full.
        int offset = 768;
        while (stream.getGeneration() == generation) {
            stream.reserve(1 << 20);
            int written = stream.write(ByteBuffer.allocateDirect(1 << 20));
            assertEquals(stream.getGeneration() == generation ? offset : 0, written);
            offset += 1 << 20;
        }
        assertEquals(2, calls.stream().filter("glBufferData"::equals).count());
    }

    @Test
    public void testLostDataIsWrittenAgain() {
        UniformStream stream = new UniformStream(fake(GL.class), fake(GLExt.class));
        stream.reserve(256);
        losesData = true;
        stream.write(ByteBuffer.allocateDirect(16));
        assertEquals("glBufferSubData", calls.get(calls.size() - 1));
    }

    @Test
    public void testStreamsHaveDifferentGenerations() {
        UniformStream first = new UniformStream(fake(GL.class), fake(GLExt.class));
        UniformStream second = new UniformStream(fake(GL.class), fake(GLExt.class));
        first.reserve(1);
        second.reserve(1);
        assertNotEquals(first.getGeneration(), second.getGeneration());
    }
}
