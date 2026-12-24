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
package com.jme3.post.technique;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.TextureDesc;

/**
 * Makes a picture with the resolution of the output from a single frame.
 */
final class Upscaler {

    private final DisplayColors displayColors;
    private Material material;

    Upscaler(DisplayColors displayColors) {
        this.displayColors = displayColors;
    }

    void initialize(AssetManager assetManager) {
        material = new Material(assetManager, "Common/MatDefs/AntiAliasing/Upscale.j3md");
    }

    static boolean isNeeded(FrameGraphBuilder builder) {
        return builder.getWidth() < builder.getOutputWidth() || builder.getHeight() < builder.getOutputHeight();
    }

    /**
     * Enlarges the image if the scene has fewer pixels than the output, and changes the
     * resolution for what follows.
     *
     * @return the larger image, or the same one if it is large enough
     */
    FrameTexture build(FrameGraphBuilder builder, FrameTexture image, Quality quality) {
        if (!isNeeded(builder)) {
            return image;
        }
        // Some of the details of textures that fit to the full resolution. All of them would flicker.
        builder.setTextureLodBias(Math.max(-1f,
                0.5f * FastMath.log((float) builder.getWidth() / builder.getOutputWidth(), 2f)));
        builder.setResolution(Math.max(builder.getWidth(), builder.getOutputWidth()),
                Math.max(builder.getHeight(), builder.getOutputHeight()));
        FrameTexture result = builder.createTexture("Upscaled color", TextureDesc.screen(builder.getColorFormat()));
        FramePass pass = builder.addPass("Upscaling").write(result).fullscreen(material)
                .texture("Texture", image)
                .param("Quality", quality.ordinal());
        displayColors.apply(builder, pass, material);
        return result;
    }
}
