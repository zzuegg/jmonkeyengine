/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.atmosphere;

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.material.Material;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.SunLightMap;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image;
import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Darkens the haze that the scene hides from the sun. This makes shafts of
 * light, and keeps the glow of a low sun from shining through mountains.
 * This is the {@link AirShadowFilter} for a frame graph:
 *
 * <pre>
 * graph.addTechnique(RenderSlots.WATER, new AirShadowTechnique(sky.getAtmosphere()));
 * </pre>
 *
 * <p>Add it after the water, if there is any. It must run after the
 * {@link AerialPerspectiveTechnique}, but before transparent objects and
 * particles, because these are not in the depth buffer. A
 * {@link CloudsTechnique} can run before or after it.</p>
 *
 * <p>Objects cast such shadows if their shadow mode is
 * {@link com.jme3.renderer.queue.RenderQueue.ShadowMode#Cast} or
 * {@code CastAndReceive}. The sky must be that of the same atmosphere, because
 * light is taken away from it too. Views in parallel projection stay as they
 * are.</p>
 */
public class AirShadowTechnique extends RenderTechnique {

    private Atmosphere atmosphere;
    private float distance = 10f;
    private float seaLevel = Float.NEGATIVE_INFINITY;
    private AssetManager assetManager;
    /** A graph can serve several view ports. */
    private final Map<ViewPort, View> views = new WeakHashMap<>();

    private static class View {
        private AirShadow airShadow;
        private Material material;
        private boolean parallel;
    }

    /**
     * Creates the effect.
     *
     * @param atmosphere the atmosphere of the sky and the haze, for example
     *     {@link AtmosphereState#getAtmosphere()} (not null, alias created)
     */
    public AirShadowTechnique(Atmosphere atmosphere) {
        if (atmosphere == null) {
            throw new IllegalArgumentException("The atmosphere must not be null.");
        }
        this.atmosphere = atmosphere;
    }

    /**
     * For serialization only. Do not use.
     */
    protected AirShadowTechnique() {
    }

    /**
     * Returns the atmosphere. To connect a loaded effect to the sky, pass it to
     * {@link AtmosphereState#AtmosphereState(AssetManager, com.jme3.light.DirectionalLight, Atmosphere)}.
     *
     * @return the pre-existing instance (not null)
     */
    public Atmosphere getAtmosphere() {
        return atmosphere;
    }

    /**
     * Returns how far from the camera the scene shades the air.
     *
     * @return the distance (in kilometers)
     */
    public float getDistance() {
        return distance;
    }

    /**
     * Sets how far from the camera the scene shades the air. The larger the
     * distance, the less detail the shadows have.
     *
     * @param distance the desired distance (in kilometers, &gt;0, default=10)
     */
    public void setDistance(float distance) {
        if (!(distance > 0f) || Float.isInfinite(distance)) {
            throw new IllegalArgumentException("The distance must be positive: " + distance);
        }
        this.distance = distance;
    }

    /**
     * Returns the height of the water's surface.
     *
     * @return the Y coordinate (in world units), or negative infinity for no
     *     water
     */
    public float getSeaLevel() {
        return seaLevel;
    }

    /**
     * Sets the height of the water's surface, if there is water. Shadows end
     * there, and there are none while the camera is under water.
     *

     * @param height the desired Y coordinate (in world units), or negative
     *     infinity for no water (default)
     */
    public void setSeaLevel(float height) {
        if (Float.isNaN(height) || height == Float.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("The height must be a number: " + height);
        }
        seaLevel = height;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return Atmosphere.isSupported(renderer);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.assetManager = assetManager;
    }

    @Override
    protected void preFrame(ViewPort viewPort, float tpf) {
        View view = views.get(viewPort);
        if (view != null && view.parallel != viewPort.getCamera().isParallelProjection()) {
            invalidate();
        }
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        View view = views.computeIfAbsent(builder.getViewPort(), viewPort -> {
            View created = new View();
            created.airShadow = new AirShadow(assetManager, atmosphere);
            created.material = new Material(assetManager, "Common/MatDefs/Atmosphere/AirShadowComposite.j3md");
            return created;
        });
        view.parallel = builder.getViewPort().getCamera().isParallelProjection();
        if (view.parallel) {
            return;
        }
        Clouds clouds = builder.find(CloudsTechnique.CLOUDS);
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        // Without a target, so that it can render its own maps
        builder.addPass("Update air shadow").keep().execute(context -> {
            view.airShadow.update(context.getRenderManager(), context.getViewPort(), clouds, distance, seaLevel);
            ViewRays.applyDepthTo(view.material, context.getViewPort().getCamera());
        });
        FrameTexture shadow = builder.createTexture("AirShadow",
                TextureDesc.screen(Image.Format.RGBA16F, AirShadow.SCALE).withLinearFilter(false));
        FramePass findPass = builder.addPass("Find shadows in air").write(shadow)
                .fullscreen(view.airShadow.getMaterial())
                .texture("DepthTexture", depth);
        SunLightMap sunLightMap = builder.find(FrameKeys.SUN_LIGHT_MAP);
        if (sunLightMap != null) {
            sunLightMap.bind(findPass);
        }
        FrameTexture result = builder.createTexture("SceneWithAirShadow",
                TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Darken air").write(result).fullscreen(view.material)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .texture("DepthTexture", depth)
                .texture("AirShadow", shadow);
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        for (View view : views.values()) {
            view.airShadow.cleanup();
        }
        views.clear();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(atmosphere, "atmosphere", null);
        oc.write(distance, "distance", 10f);
        oc.write(seaLevel, "seaLevel", Float.NEGATIVE_INFINITY);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        atmosphere = (Atmosphere) ic.readSavable("atmosphere", null);
        distance = ic.readFloat("distance", 10f);
        seaLevel = ic.readFloat("seaLevel", Float.NEGATIVE_INFINITY);
    }
}
