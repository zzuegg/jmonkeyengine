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
import com.jme3.math.Vector4f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.shader.VarType;
import java.io.IOException;

/**
 * Shows reflections of bright lights inside the lens: colored disks on a line through the center
 * of the picture, and a ring around it. For {@link RenderSlots#LENS_FLARES}.
 * <p>
 * Works for everything bright in the picture, without setting up lights. There is no
 * brightness threshold: a small part of all light is reflected, so only what is much brighter
 * than the rest has visible flares. Lights outside of the picture have none.
 */
public class LensFlares extends RenderTechnique {

    private static final String MATERIALS = "Common/MatDefs/Lens/";
    /** The radius of the disks, relative to the height of the picture. */
    private static final float DISK_RADIUS = 0.035f;
    /** The disks are made at about this height. */
    private static final int DISK_HEIGHT = 120;
    /** The color of each reflection, and how much larger than the picture it is. */
    private static final float[][] GHOSTS = {
        {0.9f, 0.55f, 0.25f, -0.45f},
        {0.3f, 0.6f, 0.45f, -1.3f},
        {0.35f, 0.5f, 0.9f, 0.35f},
        {0.45f, 0.25f, 0.45f, -0.8f},
        {0.15f, 0.25f, 0.4f, 1.7f},
        {0.9f, 0.75f, 0.45f, -0.2f},
        {0.25f, 0.5f, 0.35f, 0.65f},
        {0.12f, 0.09f, 0.14f, -2.2f}
    };
    private static final Vector4f HALO = new Vector4f(0.16f, 0.16f, 0.2f, 0.4f);

    private float intensity = 0.015f;
    private Material downsample;
    private Material disks;
    private Material ghosts;
    private Material composite;

    public float getIntensity() {
        return intensity;
    }

    /**
     * Sets how bright the reflections are.
     *
     * @param intensity 0 for none (0 to 1, default 0.015)
     */
    public void setIntensity(float intensity) {
        if (!(intensity >= 0f && intensity <= 1f)) {
            throw new IllegalArgumentException("intensity must be between 0 and 1: " + intensity);
        }
        if ((intensity == 0f) != (this.intensity == 0f)) {
            invalidate();
        }
        this.intensity = intensity;
        updateMaterial();
    }

    private void updateMaterial() {
        if (composite != null) {
            composite.setFloat("Intensity", intensity);
        }
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return renderer.getCaps().contains(Caps.GLSL330) || renderer.getCaps().contains(Caps.OpenGLES30);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        downsample = new Material(assetManager, "Common/MatDefs/FrameGraph/Downsample.j3md");
        disks = new Material(assetManager, MATERIALS + "FlareDisks.j3md");
        disks.setFloat("Radius", DISK_RADIUS);
        ghosts = new Material(assetManager, MATERIALS + "FlareGhosts.j3md");
        ghosts.setVector4("Halo", HALO);
        composite = new Material(assetManager, MATERIALS + "FlareComposite.j3md");
        updateMaterial();
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        if (intensity == 0f) {
            return;
        }
        int samples = byQuality(16, 32, 48, 96);
        Vector4f[] reflections = new Vector4f[byQuality(4, 6, 8, 8)];
        for (int i = 0; i < reflections.length; i++) {
            float[] ghost = GHOSTS[i];
            reflections[i] = new Vector4f(ghost[0], ghost[1], ghost[2], 1f / ghost[3]);
        }

        FrameTexture color = builder.get(FrameKeys.SCENE_COLOR);
        FrameTexture small = color;
        int level = 0;
        do {
            FrameTexture half = builder.createTexture("Lens flares down " + level, TextureDesc.fixed(
                    builder.getColorFormat(), Math.max(1, (small.getWidth() + 1) / 2),
                    Math.max(1, (small.getHeight() + 1) / 2)));
            builder.addPass("Lens flares down " + level).write(half).fullscreen(downsample)
                    .texture("Texture", small)
                    .param("First", level == 0)
                    .param("Stabilize", false);
            small = half;
            level++;
        } while (small.getHeight() >= DISK_HEIGHT * 2);

        TextureDesc desc = small.getDesc();
        FrameTexture shapes = builder.createTexture("Lens flare disks", desc);
        builder.addPass("Lens flare disks").write(shapes).fullscreen(disks)
                .texture("Texture", small)
                .prepare(context -> disks.setInt("Samples", samples));
        FrameTexture flares = builder.createTexture("Lens flares", TextureDesc.fixed(
                desc.getFormat(), desc.getWidth() * 2, desc.getHeight() * 2));
        builder.addPass("Lens flare reflections").write(flares).fullscreen(ghosts)
                .texture("Texture", shapes)
                .prepare(context -> {
                    ghosts.setInt("GhostCount", reflections.length);
                    ghosts.setParam("Ghosts", VarType.Vector4Array, reflections);
                });

        FrameTexture result = builder.createTexture("Color with lens flares",
                TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Lens flares").write(result).fullscreen(composite)
                .texture("Texture", color)
                .texture("Flares", flares);
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        downsample = null;
        disks = null;
        ghosts = null;
        composite = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(intensity, "intensity", 0.015f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        intensity = ic.readFloat("intensity", 0.015f);
    }
}
