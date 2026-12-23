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
import com.jme3.raytracing.RayTracingWorld;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.io.IOException;

/**
 * Darkens corners and places close to other objects, where little ambient light arrives,
 * for {@link RenderSlots#AMBIENT_OCCLUSION}. Unlike techniques that only know the picture,
 * it also takes into account what is hidden or outside the view.
 * <p>
 * If a technique in an earlier slot fills a G-buffer, the result becomes
 * {@link FrameKeys#AMBIENT_OCCLUSION}, and the lighting only reduces the ambient light.
 * Otherwise the finished picture gets darker.
 */
public class RayTracedAmbientOcclusion extends RayTracedTechnique {

    /** How many frames are averaged at most. */
    private static final int MAX_FRAMES = 32;

    private float radius = 1f;
    private float intensity = 1f;

    private final Denoiser denoiser = new Denoiser("Occlusion", MAX_FRAMES);
    private boolean usesGBuffer;
    private Material trace;
    private Material apply;

    public float getRadius() {
        return radius;
    }

    /**
     * Sets how far away other surfaces have an effect. It fades out with the distance.
     *
     * @param radius the distance in world units (more than 0, default 1)
     */
    public void setRadius(float radius) {
        if (!(radius > 0f)) {
            throw new IllegalArgumentException("radius must be positive: " + radius);
        }
        this.radius = radius;
    }

    public float getIntensity() {
        return intensity;
    }

    /**
     * Sets how strong the effect is.
     *
     * @param intensity 0 for invisible, 1 for the real amount (default), more for darker
     */
    public void setIntensity(float intensity) {
        if (!(intensity >= 0f && intensity < Float.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("intensity must be 0 or more: " + intensity);
        }
        this.intensity = intensity;
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        trace = createTraceMaterial(assetManager, "Common/MatDefs/RayTracing/OcclusionTrace.j3md");
        apply = new Material(assetManager, "Common/MatDefs/RayTracing/OcclusionApply.j3md");
        denoiser.initialize(assetManager);
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.after(RenderSlots.LIGHTING, builder -> {
            if (!usesGBuffer) {
                darken(builder, addPasses(builder, null));
            }
        });
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture normals = findNormals(builder);
        // Without a G-buffer, the depth only exists after lighting.
        usesGBuffer = normals != null;
        if (usesGBuffer) {
            FrameTexture smooth = addPasses(builder, normals);
            FrameTexture result = builder.createTexture("Occlusion result", TextureDesc.screen(Format.RGBA8));
            builder.addPass("Occlusion").write(result).fullscreen(apply)
                    .texture("Occlusion", smooth);
            builder.publish(FrameKeys.AMBIENT_OCCLUSION, result);
        }
    }

    private FrameTexture addPasses(FrameGraphBuilder builder, FrameTexture normals) {
        RayTracingWorld world = getWorld(builder);
        FrameHistory surface = denoiser.createSurface(builder);
        builder.addPass("Occlusion parameters").keep().execute(context -> {
            updateTraceMaterial(trace, context, world);
            trace.setFloat("Radius", radius);
            apply.setFloat("Intensity", intensity);
        });
        FrameTexture noisy = builder.createTexture("Occlusion rays", TextureDesc.screen(Format.RGBA8));
        FramePass pass = builder.addPass("Occlusion rays").write(noisy).write(surface.current()).fullscreen(trace)
                .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH));
        if (normals != null) {
            pass.texture("Normals", normals);
        }
        return denoiser.build(builder, noisy, surface);
    }

    /** Darkens the finished picture. */
    private void darken(FrameGraphBuilder builder, FrameTexture occlusion) {
        FrameTexture shaded = builder.createTexture("Occluded", TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Occlusion").write(shaded).fullscreen(apply)
                .texture("Color", builder.get(FrameKeys.SCENE_COLOR))
                .texture("Occlusion", occlusion);
        builder.publish(FrameKeys.SCENE_COLOR, shaded);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        super.cleanup(renderManager);
        denoiser.cleanup();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(radius, "radius", 1f);
        oc.write(intensity, "intensity", 1f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        radius = ic.readFloat("radius", 1f);
        intensity = ic.readFloat("intensity", 1f);
    }
}
