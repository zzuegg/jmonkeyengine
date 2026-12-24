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
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * A {@link ToneMapping} that makes dark parts of the picture brighter and bright parts darker,
 * so that a room and the sunny street behind its window are both visible. Small details keep
 * their contrast, and objects get no seams. Large even areas such as the sky can get a soft
 * gradient near darker things. For {@link RenderSlots#TONE_MAPPING}.
 * <p>
 * Higher qualities find the edges between dark and bright parts more exactly.
 */
public class LocalToneMapping extends ToneMapping {

    private float shadows = 2f;
    private float highlights = 2f;
    private Material material;

    public LocalToneMapping() {
    }

    /**
     * Creates a local tone mapping with a curve.
     *
     * @param curve the curve (not null)
     */
    public LocalToneMapping(Curve curve) {
        super(curve);
    }

    public float getShadows() {
        return shadows;
    }

    /**
     * Sets how much brighter dark parts can get.
     *
     * @param stops 1 for up to twice as bright, 2 for four times (0 to 6, default 2)
     */
    public void setShadows(float stops) {
        shadows = checkStops(stops);
    }

    public float getHighlights() {
        return highlights;
    }

    /**
     * Sets how much darker bright parts can get.
     *
     * @param stops 1 for down to half as bright, 2 for a quarter (0 to 6, default 2)
     */
    public void setHighlights(float stops) {
        highlights = checkStops(stops);
    }

    private static float checkStops(float stops) {
        if (!(stops >= 0f && stops <= 6f)) {
            throw new IllegalArgumentException("must be 0 to 6 stops: " + stops);
        }
        return stops;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return super.isSupported(renderer) && renderer.getCaps().contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        material = new Material(assetManager, "Common/MatDefs/FrameGraph/LocalExposure.j3md");
    }

    @Override
    void setCurveOf(Material material) {
        super.setCurveOf(material);
        material.setVector2("Stops", new Vector2f(highlights, shadows));
    }

    @Override
    FrameTexture buildLocalExposure(FrameGraphBuilder builder) {
        FrameTexture scene = builder.get(FrameKeys.SCENE_COLOR);
        int divisor = byQuality(4, 2, 2, 1);
        int width = Math.max(1, scene.getWidth() / divisor);
        int height = Math.max(1, scene.getHeight() / divisor);

        List<FrameTexture> exposures = new ArrayList<>();
        List<FrameTexture> weights = new ArrayList<>();
        exposures.add(create(builder, "Exposures 0", width, height));
        FramePass first = addStep(builder, 0, exposures.get(0)).texture("Texture", scene)
                .prepare(context -> setCurveOf(material));
        FrameTexture sceneExposure = builder.find(FrameKeys.EXPOSURE);
        if (sceneExposure != null) {
            first.texture("SceneExposure", sceneExposure);
        }
        weights.add(create(builder, "Exposure weights 0", width, height));
        addStep(builder, 1, weights.get(0)).texture("Texture", exposures.get(0));
        while (Math.min(width, height) >= 8) {
            width = (width + 1) / 2;
            height = (height + 1) / 2;
            int level = exposures.size();
            FrameTexture smaller = create(builder, "Exposures " + level, width, height);
            addStep(builder, 2, smaller).texture("Texture", exposures.get(level - 1));
            exposures.add(smaller);
            FrameTexture smallerWeights = create(builder, "Exposure weights " + level, width, height);
            addStep(builder, 2, smallerWeights).texture("Texture", weights.get(level - 1));
            weights.add(smallerWeights);
        }

        FrameTexture result = null;
        for (int i = exposures.size() - 1; i >= 0; i--) {
            FrameTexture level = exposures.get(i);
            FrameTexture mixed = create(builder, "Mixed exposures " + i, level.getWidth(), level.getHeight());
            FramePass pass = addStep(builder, 3, mixed).texture("Texture", level).texture("Weights", weights.get(i));
            if (result != null) {
                pass.texture("Smaller", exposures.get(i + 1)).texture("SmallerResult", result);
            }
            result = mixed;
        }
        FrameTexture change = create(builder, "Local exposure", result.getWidth(), result.getHeight());
        addStep(builder, 4, change).texture("Texture", result).texture("Source", exposures.get(0))
                .prepare(context -> setCurveOf(material));
        return change;
    }

    private FramePass addStep(FrameGraphBuilder builder, int step, FrameTexture target) {
        return builder.addPass(target.getName()).write(target).fullscreen(material).param("Step", step);
    }

    private static FrameTexture create(FrameGraphBuilder builder, String name, int width, int height) {
        return builder.createTexture(name, TextureDesc.fixed(Format.RGBA16F, width, height));
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        super.cleanup(renderManager);
        material = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(shadows, "shadows", 2f);
        oc.write(highlights, "highlights", 2f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        shadows = ic.readFloat("shadows", 2f);
        highlights = ic.readFloat("highlights", 2f);
    }
}
