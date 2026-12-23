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

import com.jme3.renderer.PixelReader;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;

/**
 * Reads pixels into buffers of the graphics card, and copies them when a fence tells that
 * they are complete.
 */
final class GLPixelReader implements PixelReader {

    /** Graphics cards are rarely more than three frames behind. */
    static final int MAX_READS = 4;

    private static final class Read {
        /** The renderer deletes it if nobody uses this reader any more. */
        final BufferObject buffer = new BufferObject();
        int capacity;
        int size;
        Object fence;
    }

    private final GLRenderer renderer;
    private final GL gl;
    private final GLExt glext;
    private final ArrayDeque<Read> free = new ArrayDeque<>();
    private final ArrayDeque<Read> pending = new ArrayDeque<>();

    GLPixelReader(GLRenderer renderer, GL gl, GLExt glext) {
        this.renderer = renderer;
        this.gl = gl;
        this.glext = glext;
    }

    @Override
    public boolean start(FrameBuffer frameBuffer, Image.Format format) {
        if (frameBuffer.getNumColorTargets() == 0 || frameBuffer.getSamples() > 1) {
            throw new IllegalArgumentException("needs a color target without multisampling");
        }
        if (format.isCompressed() || format.getBitsPerPixel() % 32 != 0) {
            throw new IllegalArgumentException("needs a format with 4, 8, 12 or 16 bytes per pixel: " + format);
        }
        removeLostReads();
        if (pending.size() == MAX_READS) {
            return false;
        }
        Read read = free.isEmpty() ? new Read() : free.removeFirst();
        read.size = frameBuffer.getWidth() * frameBuffer.getHeight() * (format.getBitsPerPixel() / 8);
        if (read.buffer.getId() == -1) {
            renderer.createPixelBuffer(read.buffer);
            read.capacity = 0;
        }
        renderer.readPixels(frameBuffer, format, read.buffer.getId(), read.capacity < read.size ? read.size : 0);
        read.capacity = Math.max(read.capacity, read.size);
        read.fence = glext.glFenceSync(GLExt.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        pending.addLast(read);
        return true;
    }

    @Override
    public boolean poll(ByteBuffer target) {
        removeLostReads();
        Read read = pending.peekFirst();
        if (read == null) {
            return false;
        }
        if (!target.isDirect() || target.remaining() < read.size) {
            throw new IllegalArgumentException("needs a direct buffer with " + read.size + " bytes");
        }
        // Without the flush, the fence might never reach the graphics card.
        int status = glext.glClientWaitSync(read.fence, GLExt.GL_SYNC_FLUSH_COMMANDS_BIT, 0L);
        if (status != GLExt.GL_ALREADY_SIGNALED && status != GLExt.GL_CONDITION_SATISFIED) {
            return false;
        }
        pending.removeFirst();
        glext.glDeleteSync(read.fence);
        read.fence = null;
        ByteBuffer destination = target.duplicate();
        destination.limit(destination.position() + read.size);
        gl.glBindBuffer(GLExt.GL_PIXEL_PACK_BUFFER_ARB, read.buffer.getId());
        try {
            gl.glGetBufferSubData(GLExt.GL_PIXEL_PACK_BUFFER_ARB, 0L, destination);
        } finally {
            gl.glBindBuffer(GLExt.GL_PIXEL_PACK_BUFFER_ARB, 0);
        }
        free.addLast(read);
        return true;
    }

    @Override
    public int getPendingReads() {
        removeLostReads();
        return pending.size();
    }

    @Override
    public void dispose() {
        removeLostReads();
        for (Read read : pending) {
            glext.glDeleteSync(read.fence);
            renderer.deleteBuffer(read.buffer);
        }
        pending.clear();
        for (Read read : free) {
            renderer.deleteBuffer(read.buffer);
        }
        free.clear();
    }

    /** The buffers and fences are gone after a restart of the display. */
    private void removeLostReads() {
        while (!pending.isEmpty() && pending.peekFirst().buffer.getId() == -1) {
            Read read = pending.removeFirst();
            read.fence = null;
            free.addLast(read);
        }
    }
}
