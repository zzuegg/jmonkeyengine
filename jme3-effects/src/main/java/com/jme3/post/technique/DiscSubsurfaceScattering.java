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
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.material.Material;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.io.IOException;

/**
 * Soft light in skin, wax, leaves and marble, for {@link RenderSlots#SUBSURFACE_SCATTERING}. It
 * does the same as {@link SubsurfaceScattering}, with the same materials and profiles:
 * <pre>
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
 * graph.setTechnique(RenderSlots.SUBSURFACE_SCATTERING, new DiscSubsurfaceScattering());
 * </pre>
 * SubsurfaceScattering spreads light in two steps, first along one axis and then along the other.
 * This technique reads places in a disc around each pixel instead. That needs less than half of the
 * memory, reads fewer pixels, and works in the same way for all directions. The groups of pixels that
 * share their samples can show at very thin objects. There is no noise either.
 */
public class DiscSubsurfaceScattering extends SubsurfaceTechnique {

    /** 0 to choose it by the quality. */
    private int samples;

    private Material collect;
    private Material spread;
    private Material mix;

    /**
     * Creates the technique with profiles for {@link #SKIN}, {@link #WAX}, {@link #LEAF} and
     * {@link #MARBLE}. The numbers from 4 to 7 are free for your own ones, and are skin until then.
     */
    public DiscSubsurfaceScattering() {
    }

    public int getSamples() {
        return samples > 0 ? samples : byQuality(6, 12, 24, 48);
    }

    /**
     * Sets how many places around a pixel are read. Choose more if bright spots very close to the
     * camera leave a pattern, and fewer for speed.
     *
     * @param samples 4 to 256 (default=12, or by the quality)
     */
    public void setSamples(int samples) {
        if (samples < 4 || samples > 256) {
            throw new IllegalArgumentException("samples must be 4 to 256: " + samples);
        }
        this.samples = samples;
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        collect = new Material(assetManager, "Common/MatDefs/Subsurface/Collect.j3md");
        spread = new Material(assetManager, "Common/MatDefs/Subsurface/Disc.j3md");
        mix = new Material(assetManager, "Common/MatDefs/Subsurface/DiscMix.j3md");
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture light = builder.find(FrameKeys.SUBSURFACE_LIGHT);
        if (light == null) {
            // The lighting does not support it.
            return;
        }
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        // It keeps its contents, because the pass is left out in frames without objects that need it.
        GBufferObjects objects = builder.get(FrameKeys.GBUFFER_OBJECTS);
        FrameTexture visible = builder.createPersistentTexture("Visible subsurface light",
                TextureDesc.screen(Format.RGBA16F).withMipMaps(true));
        builder.addPass("Collect subsurface light").write(visible).onlyIf(objects::isScatteringLight)
                .fullscreen(collect)
                .texture("Light", light)
                .texture("Depth", depth);

        FrameTexture material = builder.get(FrameKeys.GBUFFER_MATERIAL);
        FrameTexture around = builder.createPersistentTexture("Light from around",
                TextureDesc.screen(Format.RGBA16F).withLinearFilter(false));
        scaledProfiles.bind(builder.addPass("Spread light in a disc").write(around)
                .onlyIf(objects::isScatteringLight).fullscreen(spread))
                .texture("Light", visible)
                .texture("Depth", depth)
                .texture("GBufferMaterial", material)
                .prepare(context -> {
                    spread.setInt("Samples", getSamples());
                    updatePixelSize(spread, context);
                });

        FrameTexture result = builder.createTexture("SceneColor", TextureDesc.screen(builder.getColorFormat()));
        scaledProfiles.bind(builder.addPass("Add spread light").write(result).fullscreen(mix))
                .texture("Light", visible)
                .texture("Spread", around)
                .texture("SceneColor", builder.get(FrameKeys.SCENE_COLOR))
                .texture("GBufferColor", builder.get(FrameKeys.GBUFFER_COLOR))
                .texture("Depth", depth)
                .texture("GBufferMaterial", material)
                .prepare(context -> {
                    mix.setBoolean("Active", objects.isScatteringLight());
                    updatePixelSize(mix, context);
                });
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        collect = null;
        spread = null;
        mix = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        ex.getCapsule(this).write(samples, "samples", 0);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        samples = im.getCapsule(this).readInt("samples", 0);
    }
}
