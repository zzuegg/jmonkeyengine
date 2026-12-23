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
package com.jme3.renderer.vulkan;

import com.jme3.renderer.PixelReader;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * Copies pixels to memory that the CPU can read, and fetches them when the GPU has completed
 * the commands.
 */
final class VulkanPixelReader implements PixelReader {

    /** The GPU is at most two frames behind, plus the frame that is recorded. */
    private static final int MAX_READS = 4;

    private static final class Read {
        VulkanBuffer buffer;
        /** The VkFormat of the pixels in the buffer. */
        int source;
        Image.Format format;
        int pixels;
        long completionValue;
    }

    private final VulkanRenderer renderer;
    private final ArrayDeque<Read> free = new ArrayDeque<>();
    private final ArrayDeque<Read> pending = new ArrayDeque<>();

    VulkanPixelReader(VulkanRenderer renderer) {
        this.renderer = renderer;
    }

    @Override
    public boolean start(FrameBuffer frameBuffer, Image.Format format) {
        if (frameBuffer.getNumColorTargets() == 0 || frameBuffer.getSamples() > 1) {
            throw new IllegalArgumentException("needs a color target without multisampling");
        }
        if (format.isCompressed() || format.getBitsPerPixel() % 32 != 0) {
            throw new IllegalArgumentException("needs a format with 4, 8, 12 or 16 bytes per pixel: " + format);
        }
        if (pending.size() == MAX_READS) {
            return false;
        }
        renderer.setUsed(this, true);
        Read read = free.isEmpty() ? new Read() : free.removeFirst();
        read.format = format;
        read.pixels = frameBuffer.getWidth() * frameBuffer.getHeight();
        read.source = renderer.getPixelFormat(frameBuffer);
        read.buffer = renderer.copyPixels(frameBuffer, read.buffer);
        read.completionValue = renderer.commands().completionValue();
        pending.addLast(read);
        return true;
    }

    @Override
    public boolean poll(ByteBuffer target) {
        Read read = pending.peekFirst();
        if (read == null) {
            return false;
        }
        int size = read.pixels * (read.format.getBitsPerPixel() / 8);
        if (!target.isDirect() || target.remaining() < size) {
            throw new IllegalArgumentException("needs a direct buffer with " + size + " bytes");
        }
        if (!renderer.commands().isCompleted(read.completionValue)) {
            return false;
        }
        pending.removeFirst();
        VulkanPixels.read(read.source, read.buffer.address, read.format, target, read.pixels, false);
        free.addLast(read);
        return true;
    }

    @Override
    public int getPendingReads() {
        return pending.size();
    }

    @Override
    public void dispose() {
        renderer.setUsed(this, false);
        for (ArrayDeque<Read> reads : Arrays.asList(free, pending)) {
            for (Read read : reads) {
                renderer.commands().whenUnused(read.buffer::destroy);
            }
            reads.clear();
        }
    }

    /** Frees all memory at once, when the GPU has finished all commands. */
    void destroy() {
        for (ArrayDeque<Read> reads : Arrays.asList(free, pending)) {
            for (Read read : reads) {
                read.buffer.destroy();
            }
            reads.clear();
        }
    }
}
