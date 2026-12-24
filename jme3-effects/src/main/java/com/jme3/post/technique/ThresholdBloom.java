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
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.TextureDesc;
import java.io.IOException;

/**
 * A strong glow around everything brighter than a threshold, like neon signs and magic in
 * stylized games. Unlike the other glows it adds light, and dark things don't glow at all.
 */
public class ThresholdBloom extends Bloom {

    private float threshold = 1f;
    private float softness = 0.5f;
    private float limit = 10f;
    private float radius = 0.08f;
    private Material brightParts;
    private Material blur;

    public ThresholdBloom() {
        setIntensity(0.5f);
    }

    /**
     * Sets how strong the glow is. This light is added to the picture.
     *
     * @param intensity 0 for no glow (up to 100, default 0.5)
     */
    @Override
    public final void setIntensity(float intensity) {
        if (!(intensity >= 0f && intensity <= 100f)) {
            throw new IllegalArgumentException("intensity must be between 0 and 100: " + intensity);
        }
        applyIntensity(intensity);
    }

    public float getThreshold() {
        return threshold;
    }

    /**
     * Sets how bright something must be to glow.
     *
     * @param threshold the brightness after the {@link RenderSlots#EXPOSURE} technique. 1 is
     *     as bright as a white surface in good light. (&ge;0, default 1)
     */
    public void setThreshold(float threshold) {
        this.threshold = checkNotNegative(threshold, "threshold");
    }

    public float getSoftness() {
        return softness;
    }

    /**
     * Sets how smoothly the glow starts around the threshold.
     *
     * @param softness 0 for a hard start, up to 1 (default 0.5)
     */
    public void setSoftness(float softness) {
        if (!(softness >= 0f && softness <= 1f)) {
            throw new IllegalArgumentException("softness must be between 0 and 1: " + softness);
        }
        this.softness = softness;
    }

    public float getLimit() {
        return limit;
    }

    /**
     * Sets the brightness above the threshold from which on the glow doesn't get stronger. So
     * the sun doesn't cover the whole picture.
     *
     * @param limit the brightness (&ge;0, default 10)
     */
    public void setLimit(float limit) {
        this.limit = checkNotNegative(limit, "limit");
    }

    public float getRadius() {
        return radius;
    }

    /**
     * Sets how far the glow reaches.
     *
     * @param radius the distance as a part of the height of the picture (0.005 to 0.5,
     *     default 0.08)
     */
    public void setRadius(float radius) {
        if (!(radius >= 0.005f && radius <= 0.5f)) {
            throw new IllegalArgumentException("radius must be between 0.005 and 0.5: " + radius);
        }
        this.radius = radius;
        invalidate();
    }

    private static float checkNotNegative(float value, String name) {
        if (!(value >= 0f && value < Float.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException(name + " must not be negative: " + value);
        }
        return value;
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        brightParts = new Material(assetManager, "Common/MatDefs/FrameGraph/BrightParts.j3md");
        blur = new Material(assetManager, "Common/MatDefs/FrameGraph/Blur.j3md");
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture source = halve(builder, "Glow half", builder.get(FrameKeys.SCENE_COLOR), true);
        FrameTexture bright = create(builder, "Glow source", source);
        FramePass pass = builder.addPass("Glow source").write(bright).fullscreen(brightParts)
                .texture("Texture", source)
                .prepare(context -> {
                    brightParts.setFloat("Threshold", threshold);
                    brightParts.setFloat("Softness", softness);
                    brightParts.setFloat("Limit", limit);
                });
        FrameTexture exposure = builder.find(FrameKeys.EXPOSURE);
        if (exposure != null) {
            pass.texture("SceneExposure", exposure);
        }

        // Smaller pictures are blurred faster. The blur hides that they are small.
        float maxTexels = byQuality(12f, 20f, 32f, 60f);
        float reach = radius * builder.getOutputHeight();
        FrameTexture small = bright;
        int level = 0;
        while (reach * small.getHeight() / builder.getOutputHeight() > maxTexels && small.getHeight() > 32) {
            small = halve(builder, "Glow " + ++level, small, false);
        }
        int texels = Math.max(1, Math.round(reach * small.getHeight() / builder.getOutputHeight()));
        FrameTexture horizontal = create(builder, "Glow horizontal", small);
        builder.addPass("Glow horizontal").write(horizontal).fullscreen(blur)
                .texture("Texture", small)
                .param("Radius", texels)
                .param("Direction", new Vector2f(1f, 0f));
        FrameTexture both = create(builder, "Glow", small);
        builder.addPass("Glow vertical").write(both).fullscreen(blur)
                .texture("Texture", horizontal)
                .param("Radius", texels)
                .param("Direction", new Vector2f(0f, 1f));
        composite(builder, both, null, true);
    }

    private static FrameTexture create(FrameGraphBuilder builder, String name, FrameTexture size) {
        return builder.createTexture(name, TextureDesc.fixed(size.getDesc().getFormat(),
                size.getWidth(), size.getHeight()));
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(threshold, "threshold", 1f);
        oc.write(softness, "softness", 0.5f);
        oc.write(limit, "limit", 10f);
        oc.write(radius, "radius", 0.08f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        threshold = ic.readFloat("threshold", 1f);
        softness = ic.readFloat("softness", 0.5f);
        limit = ic.readFloat("limit", 10f);
        radius = ic.readFloat("radius", 0.08f);
    }
}
