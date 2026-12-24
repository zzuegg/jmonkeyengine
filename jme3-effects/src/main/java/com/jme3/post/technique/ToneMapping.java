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
import com.jme3.math.FastMath;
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
import java.util.Objects;

/**
 * Converts HDR colors to the range of the display, for {@link RenderSlots#TONE_MAPPING}.
 * The result is linear, so gamma correction must be on in the application settings.
 */
public class ToneMapping extends RenderTechnique {

    /** The curve that compresses bright colors. */
    public enum Curve {
        /** Natural colors that fade to white when they get very bright. */
        AGX,
        /** Strong contrast and saturated colors, like in many films and games. */
        ACES,
        /** Keeps colors as they are, and only compresses the brightest ones. */
        NEUTRAL,
        /** Cuts off everything that is too bright. */
        CLAMP,
        /** Like AGX, with more contrast and stronger colors. */
        AGX_PUNCHY,
        /** Soft shadows and highlights with little contrast, like older games with HDR. */
        FILMIC,
        /** Changes the brightness and keeps the colors, with bright shadows. */
        REINHARD
    }

    private Curve curve = Curve.AGX;
    private float exposure = 0f;
    private boolean dithered = true;
    private Material material;

    public ToneMapping() {
    }

    /**
     * Creates a tone mapping with a curve.
     *
     * @param curve the curve (not null)
     */
    public ToneMapping(Curve curve) {
        this.curve = Objects.requireNonNull(curve, "curve");
    }

    public Curve getCurve() {
        return curve;
    }

    public void setCurve(Curve curve) {
        this.curve = Objects.requireNonNull(curve, "curve");
        updateMaterial();
    }

    public float getExposure() {
        return exposure;
    }

    /**
     * Sets how bright the image is. With {@link AutoExposure}, this is added to its result.
     *
     * @param exposure in stops: 1 doubles the brightness, -1 halves it (between -32 and
     *     32, default 0)
     */
    public void setExposure(float exposure) {
        if (!(exposure >= -32f && exposure <= 32f)) {
            throw new IllegalArgumentException("exposure must be between -32 and 32: " + exposure);
        }
        this.exposure = exposure;
        updateMaterial();
    }

    public boolean isDithered() {
        return dithered;
    }

    /**
     * Hides the steps in smooth gradients, such as skies and glows, with a pattern
     * that is too faint to see.
     *
     * @param dithered true to hide the steps (default true)
     */
    public void setDithered(boolean dithered) {
        this.dithered = dithered;
        updateMaterial();
    }

    private void updateMaterial() {
        if (material != null) {
            setCurveOf(material);
            material.setBoolean("Dither", dithered);
        }
    }

    /** Sets the parameters that all shaders with these curves need. */
    void setCurveOf(Material material) {
        material.setInt("Curve", curve.ordinal());
        material.setFloat("Exposure", FastMath.pow(2f, exposure));
    }

    /**
     * Adds the passes of {@link LocalToneMapping}.
     *
     * @return the change of the exposure for each part of the picture, or null for none
     */
    FrameTexture buildLocalExposure(FrameGraphBuilder builder) {
        return null;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return renderer.getCaps().contains(Caps.GLSL150) || renderer.getCaps().contains(Caps.OpenGLES30);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        material = new Material(assetManager, "Common/MatDefs/FrameGraph/ToneMapping.j3md");
        updateMaterial();
    }

    @Override
    protected void declare(Requirements requirements) {
        // Techniques that search for edges need to know how bright the picture is going to be.
        requirements.before(RenderSlots.ANTI_ALIASING, builder -> builder.publish(DisplayColors.TONE_MAPPING, this));
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture localExposure = buildLocalExposure(builder);
        FrameTexture result = builder.createTexture("Tone mapped", TextureDesc.screen(builder.getColorFormat()));
        FramePass pass = builder.addPass("Tone mapping").write(result).fullscreen(material)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR));
        FrameTexture sceneExposure = builder.find(FrameKeys.EXPOSURE);
        if (sceneExposure != null) {
            pass.texture("SceneExposure", sceneExposure);
        }
        if (localExposure != null) {
            pass.texture("LocalExposure", localExposure);
            pass.prepare(context -> setCurveOf(material));
        }
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(curve, "curve", Curve.AGX);
        oc.write(exposure, "exposure", 0f);
        oc.write(dithered, "dithered", true);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        curve = ic.readEnum("curve", Curve.class, Curve.AGX);
        exposure = ic.readFloat("exposure", 0f);
        dithered = ic.readBoolean("dithered", true);
    }
}
