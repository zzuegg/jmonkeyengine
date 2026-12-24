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
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.io.IOException;

/**
 * Smooths edges in a single frame, by mixing pixels where the brightness changes. The fastest
 * anti-aliasing. It works with all lighting techniques, leaves no trails behind moving objects,
 * and also smooths edges inside of textures, which makes these a little softer. Goes into
 * {@link RenderSlots#ANTI_ALIASING}.
 * <p>
 * {@link Smaa} finds the shapes of edges more precisely. Only {@link TemporalAntiAliasing}
 * helps against flicker of things that are thinner than a pixel.
 * <p>
 * If {@link com.jme3.renderer.framegraph.FrameGraph#setRenderScale(float)} is below 1, the
 * picture is enlarged afterwards, like with {@link SpatialUpscaling}.
 */
public class Fxaa extends RenderTechnique {

    private float smoothing = 0.75f;
    private Material display;
    private Material material;
    private final DisplayColors displayColors = new DisplayColors(this);
    private final Upscaler upscaler = new Upscaler(displayColors);

    public float getSmoothing() {
        return smoothing;
    }

    /**
     * Sets how much things as small as a pixel are softened. More hides steps and flicker, but
     * also details of textures.
     *
     * @param smoothing the strength (0 to 1, default 0.75)
     */
    public void setSmoothing(float smoothing) {
        if (!(smoothing >= 0f && smoothing <= 1f)) {
            throw new IllegalArgumentException("smoothing must be between 0 and 1: " + smoothing);
        }
        this.smoothing = smoothing;
        updateMaterial();
    }

    private void updateMaterial() {
        if (material != null) {
            material.setFloat("Smoothing", smoothing);
        }
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return renderer.getCaps().contains(Caps.GLSL330) || renderer.getCaps().contains(Caps.OpenGLES30);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        displayColors.initialize(assetManager);
        upscaler.initialize(assetManager);
        display = new Material(assetManager, "Common/MatDefs/AntiAliasing/DisplayColor.j3md");
        material = new Material(assetManager, "Common/MatDefs/AntiAliasing/Fxaa.j3md");
        updateMaterial();
    }

    @Override
    protected void declare(Requirements requirements) {
        displayColors.declare(requirements);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        displayColors.begin(builder);
        FrameTexture scene = builder.get(FrameKeys.SCENE_COLOR);
        FrameTexture shown = displayColors.buildTexture(builder, scene, display);
        FrameTexture result = builder.createTexture("Smooth color", TextureDesc.screen(builder.getColorFormat()));
        FramePass pass = builder.addPass("FXAA").write(result).fullscreen(material)
                .texture("Texture", scene)
                .texture("Display", shown)
                .param("Quality", getQuality().ordinal());
        displayColors.apply(builder, pass, material);
        builder.publish(FrameKeys.SCENE_COLOR, upscaler.build(builder, result, getQuality()));
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        display = null;
        material = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(smoothing, "smoothing", 0.75f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        smoothing = ic.readFloat("smoothing", 0.75f);
    }
}
