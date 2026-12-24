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
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.io.IOException;

/**
 * Adapts the brightness of the picture to the scene, like eyes and cameras do. For
 * {@link RenderSlots#EXPOSURE}, together with {@link ToneMapping}, whose own exposure is
 * added to this one. {@link AverageExposure} is simpler and also works on older hardware.
 */
public class AutoExposure extends AdaptiveExposure {

    private static final int WIDTH = 64;
    private static final int HEIGHT = 36;
    /** The number of samples in each direction, as in Metering.frag. */
    private static final int SAMPLES = 6;

    private float darkestPart = 0.1f;
    private float brightestPart = 0.1f;
    private float centerWeight = 0.5f;

    private Material metering;
    private Material adaptation;

    public float getDarkestPart() {
        return darkestPart;
    }

    public float getBrightestPart() {
        return brightestPart;
    }

    /**
     * Sets which parts of the picture don't count, so that deep shadows and small bright
     * lights don't change the exposure.
     *
     * @param darkest the part with the darkest pixels (&ge;0, default 0.1)
     * @param brightest the part with the brightest pixels (&ge;0, the sum must be less
     *     than 1, default 0.1)
     */
    public void setIgnoredParts(float darkest, float brightest) {
        if (!(darkest >= 0f && brightest >= 0f && darkest + brightest < 1f)) {
            throw new IllegalArgumentException("parts must not be negative, and their sum less than 1: "
                    + darkest + ", " + brightest);
        }
        darkestPart = darkest;
        brightestPart = brightest;
    }

    public float getCenterWeight() {
        return centerWeight;
    }

    /**
     * Sets how much more the center of the picture counts than its edges.
     *
     * @param centerWeight 0 if everything counts the same, up to 1 (default 0.5)
     */
    public void setCenterWeight(float centerWeight) {
        this.centerWeight = checkFraction(centerWeight, "centerWeight");
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return (renderer.getCaps().contains(Caps.GLSL330) || renderer.getCaps().contains(Caps.OpenGLES30))
                && renderer.getCaps().contains(Caps.HalfFloatColorBufferRG)
                && renderer.getCaps().contains(Caps.FloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        metering = new Material(assetManager, "Common/MatDefs/FrameGraph/Metering.j3md");
        metering.setVector2("Step", new Vector2f(1f / (WIDTH * SAMPLES), 1f / (HEIGHT * SAMPLES)));
        adaptation = new Material(assetManager, "Common/MatDefs/FrameGraph/AutoExposure.j3md");
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture brightness = builder.createTexture("Metering",
                TextureDesc.fixed(Format.RG16F, WIDTH, HEIGHT).withLinearFilter(false));
        builder.addPass("Metering").write(brightness).fullscreen(metering)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR));
        // At high frame rates, the steps are too small for half floats.
        FrameHistory exposure = builder.createHistory("Exposure",
                TextureDesc.fixed(Format.RGBA32F, 1, 1).withLinearFilter(false));
        builder.addPass("Auto exposure").write(exposure.current()).fullscreen(adaptation)
                .texture("Metering", brightness)
                .texture("Previous", exposure.previous())
                .prepare(context -> prepare(context, exposure));
        builder.publish(FrameKeys.EXPOSURE, exposure.current());
    }

    private void prepare(PassContext context, FrameHistory exposure) {
        setAdaptation(adaptation, context, exposure);
        adaptation.setVector2("Range", new Vector2f(darkestPart, 1f - brightestPart));
        adaptation.setFloat("CenterWeight", centerWeight);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        super.cleanup(renderManager);
        metering = null;
        adaptation = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(darkestPart, "darkestPart", 0.1f);
        oc.write(brightestPart, "brightestPart", 0.1f);
        oc.write(centerWeight, "centerWeight", 0.5f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        darkestPart = ic.readFloat("darkestPart", 0.1f);
        brightestPart = ic.readFloat("brightestPart", 0.1f);
        centerWeight = ic.readFloat("centerWeight", 0.5f);
    }
}
