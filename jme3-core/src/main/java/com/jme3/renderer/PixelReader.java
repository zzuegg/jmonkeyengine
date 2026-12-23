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
package com.jme3.renderer;

import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import java.nio.ByteBuffer;

/**
 * Reads pixels of frame buffers without waiting for the graphics card. They arrive some
 * frames later, which {@link Renderer#readFrameBufferWithFormat} avoids by stopping
 * everything until the graphics card has finished.
 * <pre>
 * reader.start(frameBuffer, Image.Format.RGBA32F); // in each frame
 * while (reader.poll(pixels)) {
 *     // Use the pixels of an earlier frame.
 * }
 * </pre>
 * All methods have to be called on the rendering thread.
 *
 * @see Renderer#createPixelReader()
 */
public interface PixelReader {

    /**
     * Starts to read all pixels of the first color target. The frame buffer can be drawn to
     * again right after this call. The current frame buffer of the renderer stays the same.
     *
     * @param frameBuffer a frame buffer with a color target and without multisampling (not null)
     * @param format the format of the result. RGBA8 for targets with bytes and RGBA32F for
     *     targets with floating point numbers work everywhere. OpenGL ES supports few others.
     *     (not null, at least 4 bytes per pixel)
     * @return false if nothing was read, because the results of too many earlier reads have not
     *     been fetched yet
     */
    boolean start(FrameBuffer frameBuffer, Image.Format format);

    /**
     * Fetches the result of the oldest read if it has arrived. Never waits.
     *
     * @param target receives the pixels from its position on, in the byte order of the
     *     hardware, starting with the bottom row. The position does not change. (not null,
     *     direct, with enough space)
     * @return true if the pixels were written, which ends this read, or false if they have not
     *     arrived yet or nothing is being read
     */
    boolean poll(ByteBuffer target);

    /**
     * Returns how many reads were started, but not fetched. Reads get lost when the display is
     * restarted. Who remembers something for each read can use this to forget the oldest ones.
     *
     * @return the number of reads (&ge;0)
     */
    int getPendingReads();

    /**
     * Frees all memory. Needed when the reader is no longer used. Reads that were not fetched are lost.
     */
    void dispose();
}
