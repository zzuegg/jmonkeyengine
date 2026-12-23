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
package com.jme3.meshopt;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.meshoptimizer.MeshoptMeshlet;

/**
 * Native memory that is freed together when the arena is closed. Importing a
 * large mesh takes many short-lived buffers, too many to leave them to the
 * garbage collector.
 */
final class NativeArena implements AutoCloseable {

    private final List<ByteBuffer> blocks = new ArrayList<>();

    ByteBuffer bytes(int size) {
        // Never 0, because the address of an empty buffer may be null.
        ByteBuffer block = MemoryUtil.memCalloc(Math.max(size, 16));
        blocks.add(block);
        block.limit(size);
        return block;
    }

    IntBuffer ints(int size) {
        return bytes(Math.multiplyExact(size, Integer.BYTES)).asIntBuffer();
    }

    IntBuffer ints(int[] data) {
        IntBuffer buffer = ints(data.length);
        buffer.put(data).flip();
        return buffer;
    }

    FloatBuffer floats(int size) {
        return bytes(Math.multiplyExact(size, Float.BYTES)).asFloatBuffer();
    }

    FloatBuffer floats(float[] data) {
        FloatBuffer buffer = floats(data.length);
        buffer.put(data).flip();
        return buffer;
    }

    MeshoptMeshlet.Buffer meshlets(int size) {
        ByteBuffer block = bytes(Math.multiplyExact(size, MeshoptMeshlet.SIZEOF));
        return new MeshoptMeshlet.Buffer(block);
    }

    @Override
    public void close() {
        for (ByteBuffer block : blocks) {
            MemoryUtil.memFree(block);
        }
        blocks.clear();
    }
}
