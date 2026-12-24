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
import com.jme3.math.Vector2f;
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
import java.io.IOException;

/**
 * Base class of the glow effects for {@link RenderSlots#BLOOM}. Most of them imitate how a
 * lens spreads a small part of all light, so there is no brightness threshold: only
 * areas much brighter than the rest visibly glow. This needs HDR colors, so use it
 * together with a {@link ToneMapping}.
 *
 * @see MipBloom
 * @see FftBloom
 * @see ThresholdBloom
 */
public abstract class Bloom extends RenderTechnique {

    private float intensity = 0.05f;
    private boolean stabilized = true;
    private Material downsample;
    private Material composite;

    /**
     * Returns the part of the light that is spread.
     *
     * @return the intensity
     */
    public float getIntensity() {
        return intensity;
    }

    /**
     * Sets the part of the light that is spread. The image does not get brighter
     * overall.
     *
     * @param intensity between 0 for no glow and 1 for only glow (default 0.05)
     */
    public void setIntensity(float intensity) {
        if (!(intensity >= 0f && intensity <= 1f)) {
            throw new IllegalArgumentException("intensity must be between 0 and 1: " + intensity);
        }
        applyIntensity(intensity);
    }

    void applyIntensity(float intensity) {
        this.intensity = intensity;
        if (composite != null) {
            composite.setFloat("Intensity", intensity);
        }
    }

    public boolean isStabilized() {
        return stabilized;
    }

    /**
     * Reduces the glow of single very bright pixels, which would flicker when the
     * camera moves.
     *
     * @param stabilized true to reduce flicker, false to spread the exact amount of
     *     light (default true)
     */
    public void setStabilized(boolean stabilized) {
        if (this.stabilized != stabilized) {
            this.stabilized = stabilized;
            invalidate();
        }
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return renderer.getCaps().contains(Caps.GLSL150) || renderer.getCaps().contains(Caps.OpenGLES30);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        downsample = new Material(assetManager, "Common/MatDefs/FrameGraph/Downsample.j3md");
        composite = new Material(assetManager, "Common/MatDefs/FrameGraph/BloomComposite.j3md");
        composite.setFloat("Intensity", intensity);
    }

    /**
     * Adds a pass that halves the size of a texture.
     *
     * @param builder the builder (not null)
     * @param name the name of the pass and the texture (not null)
     * @param source the texture to read (not null)
     * @param first true if the source is the scene, false if it already is a result
     *     of this method
     * @return the smaller texture
     */
    protected FrameTexture halve(FrameGraphBuilder builder, String name, FrameTexture source, boolean first) {
        FrameTexture target = builder.createTexture(name, TextureDesc.fixed(source.getDesc().getFormat(),
                Math.max(1, source.getWidth() / 2), Math.max(1, source.getHeight() / 2)));
        builder.addPass(name).write(target).fullscreen(downsample)
                .texture("Texture", source)
                .param("First", first)
                .param("Stabilize", first && stabilized);
        return target;
    }

    /**
     * Adds a pass that mixes the spread light into the scene.
     *
     * @param builder the builder (not null)
     * @param bloom the spread light (not null)
     * @param area the part of the texture that covers the screen, or null for all of it
     */
    protected void composite(FrameGraphBuilder builder, FrameTexture bloom, Vector2f area) {
        composite(builder, bloom, area, false);
    }

    /** Adds the light instead of spreading it if added is true. */
    void composite(FrameGraphBuilder builder, FrameTexture bloom, Vector2f area, boolean added) {
        FrameTexture result = builder.createTexture("SceneColor with bloom",
                TextureDesc.screen(builder.getColorFormat()));
        FramePass pass = builder.addPass("Bloom composite").write(result).fullscreen(composite)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .texture("Bloom", bloom);
        pass.param("Area", area == null ? new Vector2f(1f, 1f) : area).param("Added", added);
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(intensity, "intensity", 0.05f);
        oc.write(stabilized, "stabilized", true);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        intensity = ic.readFloat("intensity", 0.05f);
        stabilized = ic.readBoolean("stabilized", true);
    }
}
