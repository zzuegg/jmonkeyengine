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
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.material.Material;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.TextureDesc;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * A soft round glow, made by repeatedly shrinking the image and blending the results
 * back together. The fastest bloom. Needs OpenGL 3.2 or OpenGL ES 3.0.
 */
public class MipBloom extends Bloom {

    private float spread = 0.8f;
    private Material upsample;

    /**
     * Returns how far the light is spread.
     *
     * @return the spread, between 0 and 1
     */
    public float getSpread() {
        return spread;
    }

    /**
     * Sets how far the light is spread.
     *
     * @param spread between 0 for a tight glow and 1 for a haze over the whole
     *     screen (default 0.8)
     */
    public void setSpread(float spread) {
        if (!(spread >= 0f && spread <= 1f)) {
            throw new IllegalArgumentException("spread must be between 0 and 1: " + spread);
        }
        this.spread = spread;
        if (upsample != null) {
            upsample.setFloat("Spread", spread);
        }
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        upsample = new Material(assetManager, "Common/MatDefs/FrameGraph/Upsample.j3md");
        upsample.setFloat("Spread", spread);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        List<FrameTexture> levels = new ArrayList<>();
        FrameTexture source = builder.get(FrameKeys.SCENE_COLOR);
        do {
            source = halve(builder, "Bloom down " + levels.size(), source, levels.isEmpty());
            levels.add(source);
        } while (Math.min(source.getWidth(), source.getHeight()) >= 16);

        FrameTexture result = source;
        // The glow is so soft that a quarter of the size looks almost the same.
        int largest = Math.min(byQuality(1, 0, 0, 0), levels.size() - 1);
        for (int i = levels.size() - 2; i >= largest; i--) {
            FrameTexture level = levels.get(i);
            FrameTexture target = builder.createTexture("Bloom up " + i, TextureDesc.fixed(
                    level.getDesc().getFormat(), level.getWidth(), level.getHeight()));
            builder.addPass("Bloom up " + i).write(target).fullscreen(upsample)
                    .texture("Texture", level)
                    .texture("Smaller", result);
            result = target;
        }
        composite(builder, result, null);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(spread, "spread", 0.8f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        spread = ic.readFloat("spread", 0.8f);
    }
}
