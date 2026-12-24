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
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Makes the picture look like it was filmed, with dark corners (vignette), color fringes and
 * film grain. For {@link RenderSlots#LENS_EFFECTS}. All three are done in a single pass, and each
 * can be turned off by setting it to 0.
 */
public class LensEffects extends RenderTechnique {

    /** How often the grain changes, as in films. */
    private static final float GRAINS_PER_SECOND = 24f;

    private float vignette = 0.3f;
    private float fringes = 0.0015f;
    private float grain = 0.015f;
    private float grainSize = 1.5f / 1080f;
    private Material material;
    /** Each view has its own, because each is drawn once a frame. */
    private final Map<ViewPort, Float> times = new WeakHashMap<>();

    public float getVignette() {
        return vignette;
    }

    /**
     * Sets how much darker the corners are than the center.
     *
     * @param vignette the part of the light that is missing at the corners (0 to 0.95, default
     *     0.3)
     */
    public void setVignette(float vignette) {
        checkRange(vignette, 0.95f, "vignette");
        boolean passThrough = isPassThrough();
        this.vignette = vignette;
        update(passThrough);
    }

    public float getFringes() {
        return fringes;
    }

    /**
     * Sets how wide the red and blue fringes are that edges have near the corners.
     *
     * @param fringes how far red and blue are away from green at the corners, relative to the
     *     height of the picture (0 to 0.02, default 0.0015)
     */
    public void setFringes(float fringes) {
        checkRange(fringes, 0.02f, "fringes");
        boolean passThrough = isPassThrough();
        this.fringes = fringes;
        update(passThrough);
    }

    public float getGrain() {
        return grain;
    }

    /**
     * Sets how strong the film grain is. The brightness of the picture practically stays the same.
     *
     * @param grain the standard deviation of the middle tones on a display, where 1 is white
     *     (0 to 0.1, default 0.015)
     */
    public void setGrain(float grain) {
        checkRange(grain, 0.1f, "grain");
        boolean passThrough = isPassThrough();
        this.grain = grain;
        update(passThrough);
    }

    public float getGrainSize() {
        return grainSize;
    }

    /**
     * Sets how large the grains are, but they are never smaller than a pixel.
     *
     * @param size relative to the height of the picture (0 to 0.02, default 1.5 / 1080)
     */
    public void setGrainSize(float size) {
        checkRange(size, 0.02f, "size");
        grainSize = size;
    }

    private static void checkRange(float value, float largest, String name) {
        if (!(value >= 0f && value <= largest)) {
            throw new IllegalArgumentException(name + " must be between 0 and " + largest + ": " + value);
        }
    }

    private boolean isPassThrough() {
        return vignette == 0f && fringes == 0f && grain == 0f;
    }

    private void update(boolean wasPassThrough) {
        if (wasPassThrough != isPassThrough()) {
            invalidate();
        }
        updateMaterial();
    }

    @Override
    protected void qualityChanged() {
        updateMaterial();
    }

    private void updateMaterial() {
        if (material == null) {
            return;
        }
        // So that this part of the light is missing where the distance is 1.
        material.setFloat("Vignette", 1f / FastMath.sqrt(1f - vignette) - 1f);
        if (fringes > 0f) {
            int samples = byQuality(3, 5, 9, 17);
            material.setInt("FringeSamples", samples);
            // The samples between green and red pull the center of red towards green.
            int side = samples / 2;
            float center = (2f * side + 1f) / (3f * side);
            material.setFloat("Fringes", fringes / center);
        } else {
            material.clearParam("FringeSamples");
        }
        material.setBoolean("HasGrain", grain > 0f);
        material.setFloat("Grain", grain);
        material.setBoolean("RoundGrains", byQuality(0, 1, 1, 1) == 1);
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return renderer.getCaps().contains(Caps.GLSL330) || renderer.getCaps().contains(Caps.OpenGLES30);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        material = new Material(assetManager, "Common/MatDefs/Lens/LensEffects.j3md");
        updateMaterial();
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        if (isPassThrough()) {
            return;
        }
        FrameTexture result = builder.createTexture("Color with lens effects",
                TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Lens effects").write(result).fullscreen(material)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .prepare(this::prepare);
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    private void prepare(PassContext context) {
        float time = (times.getOrDefault(context.getViewPort(), 0f) + context.getTpf()) % 3600f;
        times.put(context.getViewPort(), time);
        material.setInt("Seed", (int) (time * GRAINS_PER_SECOND));
        float size = Math.max(1f, grainSize * context.getHeight());
        material.setFloat("GrainSize", byQuality(Math.round(size), size, size, size));
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        material = null;
        times.clear();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(vignette, "vignette", 0.3f);
        oc.write(fringes, "fringes", 0.0015f);
        oc.write(grain, "grain", 0.015f);
        oc.write(grainSize, "grainSize", 1.5f / 1080f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        vignette = ic.readFloat("vignette", 0.3f);
        fringes = ic.readFloat("fringes", 0.0015f);
        grain = ic.readFloat("grain", 0.015f);
        grainSize = ic.readFloat("grainSize", 1.5f / 1080f);
    }
}
