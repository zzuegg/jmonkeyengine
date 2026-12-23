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
package com.jme3.renderer.framegraph;

import com.jme3.texture.Texture2D;

/**
 * A texture that keeps its contents for the next frame, for temporal techniques.
 * Write to {@link #current()} and read last frame's result from
 * {@link #previous()}. The two swap after every frame.
 * <p>
 * There is nothing to read in the first frame, or after the size changed. Check
 * {@link PassContext#isHistoryValid(FrameHistory)}.
 */
public final class FrameHistory {

    final String name;
    final TextureDesc desc;
    final FrameTexture current;
    /** Null for a persistent texture, which does not swap. */
    final FrameTexture previous;
    Storage storage;

    /**
     * The real textures. They outlive the handles, so that recompiling the graph
     * does not lose the history.
     */
    static final class Storage {
        final TextureDesc desc;
        final Texture2D[] textures = new Texture2D[2];
        long lastWritten = -2;
        private boolean uploaded;

        Storage(TextureDesc desc, boolean swaps) {
            this.desc = desc;
            textures[0] = TransientPool.createTexture(desc);
            textures[1] = swaps ? TransientPool.createTexture(desc) : textures[0];
        }

        /**
         * Notices when the renderer has lost its textures, for example because the
         * display was restarted.
         */
        void checkContents() {
            boolean exists = textures[0].getImage().getId() != -1;
            if (uploaded && !exists) {
                lastWritten = -2;
            }
            uploaded = exists;
        }

        boolean swaps() {
            return textures[0] != textures[1];
        }

        void dispose() {
            textures[0].getImage().dispose();
            if (swaps()) {
                textures[1].getImage().dispose();
            }
        }
    }

    FrameHistory(String name, TextureDesc desc, boolean swaps) {
        this.name = name;
        this.desc = desc;
        this.current = new FrameTexture(name, desc, FrameTexture.Kind.HISTORY_CURRENT, this);
        this.previous = swaps ? new FrameTexture(name + " (previous)", desc,
                FrameTexture.Kind.HISTORY_PREVIOUS, this) : null;
    }

    public String getName() {
        return name;
    }

    /**
     * Returns the texture to write this frame.
     *
     * @return the handle (not null)
     */
    public FrameTexture current() {
        return current;
    }

    /**
     * Returns what was written in the previous frame.
     *
     * @return the handle (not null)
     */
    public FrameTexture previous() {
        return previous;
    }
}
