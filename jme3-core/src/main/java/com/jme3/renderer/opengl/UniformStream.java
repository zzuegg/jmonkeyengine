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

import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * One large OpenGL buffer for the uniform blocks of all shaders. Every write goes
 * to a part that no earlier draw call reads, so OpenGL neither waits for the GPU
 * nor copies anything. When the buffer is full, OpenGL gives it new storage, and
 * everything that was written before is gone.
 */
final class UniformStream {

    private static final int MINIMUM_SIZE = 4 << 20;
    /**
     * Shared, because a shader can outlive the renderer that wrote its blocks.
     */
    private static final AtomicInteger GENERATIONS = new AtomicInteger();

    private final GL gl;
    private final GLExt glext;
    private int alignment = 256;
    private int bufferId;
    private int size;
    private int position;
    private int generation;

    UniformStream(GL gl, GLExt glext) {
        this.gl = gl;
        this.glext = glext;
    }

    /**
     * Sets the alignment that OpenGL needs for each block.
     *
     * @param alignment in bytes (&gt;0)
     */
    void setAlignment(int alignment) {
        this.alignment = alignment;
    }

    int getBufferId() {
        return bufferId;
    }

    /**
     * Returns a number that changes whenever the content is gone. No other stream
     * has the same number, and it is not 0 once there is a buffer.
     */
    int getGeneration() {
        return generation;
    }

    /**
     * Returns the space that a block takes, including the gap behind it.
     */
    int getAlignedSize(int blockSize) {
        return (blockSize + alignment - 1) / alignment * alignment;
    }

    /**
     * Makes room for the next blocks. This can start a new generation.
     *
     * @param byteCount the sum of the aligned sizes
     */
    void reserve(int byteCount) {
        if (bufferId != 0 && position + byteCount <= size) {
            return;
        }
        if (bufferId == 0) {
            IntBuffer id = BufferUtils.createIntBuffer(1);
            gl.glGenBuffers(id);
            bufferId = id.get(0);
        }
        size = Math.max(size, Math.max(MINIMUM_SIZE, 4 * byteCount));
        gl.glBindBuffer(GL3.GL_UNIFORM_BUFFER, bufferId);
        gl.glBufferData(GL3.GL_UNIFORM_BUFFER, size, GL.GL_STREAM_DRAW);
        position = 0;
        startGeneration();
    }

    /**
     * Writes a block, for which there must be room.
     *
     * @param data the content, from position 0 to the limit (not null)
     * @return the offset of the block in the buffer
     */
    int write(ByteBuffer data) {
        int offset = position;
        gl.glBindBuffer(GL3.GL_UNIFORM_BUFFER, bufferId);
        if (!glext.glWriteUnusedBufferRange(GL3.GL_UNIFORM_BUFFER, offset, data)) {
            gl.glBufferSubData(GL3.GL_UNIFORM_BUFFER, offset, data);
        }
        position += getAlignedSize(data.limit());
        return offset;
    }

    /**
     * Deletes the buffer. The next write creates a new one.
     */
    void delete() {
        if (bufferId != 0) {
            IntBuffer id = BufferUtils.createIntBuffer(1);
            id.put(0, bufferId);
            gl.glDeleteBuffers(id);
            forget();
        }
    }

    /**
     * Forgets the buffer after the OpenGL context was lost.
     */
    void forget() {
        bufferId = 0;
        startGeneration();
    }

    private void startGeneration() {
        generation = GENERATIONS.incrementAndGet();
    }
}
