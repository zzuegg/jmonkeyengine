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
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import java.io.IOException;

/**
 * Makes the finished picture crisper, for {@link RenderSlots#SHARPENING}. Takes back the small
 * blur that anti-aliasing, upscaling or moving pictures of {@link TemporalAntiAliasing} have.
 * There are no bright or dark lines beside edges, and flat areas stay free of noise.
 * <p>
 * Without anti-aliasing, this also makes the steps in edges more visible.
 * <p>
 * The quality LOW reads 5 pixels, MEDIUM 9, HIGH 25 and ULTRA 49. More of them find finer
 * details in a picture that is blurred more.
 */
public class Sharpening extends RenderTechnique {

    private float strength = 0.5f;
    private Material material;

    public float getStrength() {
        return strength;
    }

    /**
     * Sets how much sharper the picture gets.
     *
     * @param strength 0 to leave it as it is, 1 for a picture that is clearly blurred (0 to 1,
     *     default 0.5)
     */
    public void setStrength(float strength) {
        if (!(strength >= 0f && strength <= 1f)) {
            throw new IllegalArgumentException("strength must be between 0 and 1: " + strength);
        }
        if (this.strength == 0f != (strength == 0f)) {
            invalidate();
        }
        this.strength = strength;
        updateMaterial();
    }

    private void updateMaterial() {
        if (material != null) {
            material.setFloat("Strength", strength);
        }
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return renderer.getCaps().contains(Caps.GLSL330) || renderer.getCaps().contains(Caps.OpenGLES30);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        material = new Material(assetManager, "Common/MatDefs/AntiAliasing/Sharpen.j3md");
        updateMaterial();
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        if (strength == 0f) {
            return;
        }
        FrameTexture result = builder.createTexture("Sharp color", TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Sharpening").write(result).fullscreen(material)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .param("Quality", getQuality().ordinal());
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        material = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(strength, "strength", 0.5f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        strength = ic.readFloat("strength", 0.5f);
    }
}
