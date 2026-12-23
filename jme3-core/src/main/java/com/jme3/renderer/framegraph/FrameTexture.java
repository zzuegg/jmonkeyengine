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
 * A handle to a texture in a frame graph. The real texture is only assigned when
 * the graph is compiled, and several handles can share one, so use
 * {@link PassContext#getTexture(FrameTexture)} from inside a pass to reach it.
 */
public final class FrameTexture {

    enum Kind {
        /** Contents only live within a frame. */
        TRANSIENT,
        /** Owned by someone outside the graph. */
        IMPORTED,
        /** The history texture written this frame. */
        HISTORY_CURRENT,
        /** The history texture written last frame. */
        HISTORY_PREVIOUS
    }

    final String name;
    final TextureDesc desc;
    int resolvedSamples = 1;
    final Kind kind;
    final FrameHistory history;

    // Assigned by the compiler. Index 1 is used on odd frames.
    final Texture2D[] physical = new Texture2D[2];
    boolean rendersToOutput;
    /** Holds the depth of the scene, which can be reversed. */
    boolean sceneDepth;
    int firstUse;
    int lastUse;

    FrameTexture(String name, TextureDesc desc, Kind kind, FrameHistory history) {
        this.name = name;
        this.desc = desc;
        this.kind = kind;
        this.history = history;
    }

    public String getName() {
        return name;
    }

    /**
     * Returns the description of this texture, with its size in pixels.
     *
     * @return the description (not null)
     */
    public TextureDesc getDesc() {
        return desc;
    }

    /**
     * Returns how many samples each pixel had before the graph turned them into one value. The
     * depth is then the one of the closest sample, which may not be in the center of the pixel.
     *
     * @return the number of samples, 1 if there were not more
     * @see FrameGraph#setSamples(int)
     */
    public int getResolvedSamples() {
        return resolvedSamples;
    }

    public int getWidth() {
        return desc.getWidth();
    }

    public int getHeight() {
        return desc.getHeight();
    }

    boolean isHistory() {
        return history != null;
    }

    @Override
    public String toString() {
        return name;
    }
}
