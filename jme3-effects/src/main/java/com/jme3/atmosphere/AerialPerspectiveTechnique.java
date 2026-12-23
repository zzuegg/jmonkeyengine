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
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image;
import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Fades distant objects into the sky of an {@link Atmosphere}. This is the
 * {@link AerialPerspectiveFilter} for a frame graph:
 *
 * <pre>
 * graph.setTechnique(RenderSlots.ATMOSPHERE, new AerialPerspectiveTechnique(sky.getAtmosphere()));
 * </pre>
 */
public class AerialPerspectiveTechnique extends RenderTechnique {

    private Atmosphere atmosphere;
    private float maxDistance = 96f;
    private float shadowDistance = 10f;
    private AssetManager assetManager;
    /** A graph can serve several view ports. */
    private final Map<ViewPort, View> views = new WeakHashMap<>();

    private static class View {
        private AerialPerspective aerialPerspective;
        private AirShadow airShadow;
        private Material material;
    }

    /**
     * Creates a technique.
     *
     * @param atmosphere the atmosphere to use, for example
     *     {@link AtmosphereState#getAtmosphere()} (not null, alias created)
     */
    public AerialPerspectiveTechnique(Atmosphere atmosphere) {
        if (atmosphere == null) {
            throw new IllegalArgumentException("The atmosphere must not be null.");
        }
        this.atmosphere = atmosphere;
    }

    /**
     * For serialization only. Do not use.
     */
    protected AerialPerspectiveTechnique() {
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
     * Returns the distance after which the air gets no denser.
     *
     * @return the distance (in kilometers)
     */
    public float getMaxDistance() {
        return maxDistance;
    }

    /**
     * Sets the distance after which the air gets no denser.
     *
     * @param distance the desired distance (in kilometers, &gt;0, default=96)
     */
    public void setMaxDistance(float distance) {
        if (!(distance > 0f)) {
            throw new IllegalArgumentException("The distance must be positive: " + distance);
        }
        this.maxDistance = distance;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return Atmosphere.isSupported(renderer);
    }

    /**
     * Returns how far from the camera the scene darkens the air behind it.
     *
     * @return the distance (in kilometers), or 0 if the air is lit everywhere
     */
    public float getShadowDistance() {
        return shadowDistance;
    }

    /**
     * Sets how far from the camera the scene darkens the air behind it, seen
     * from the sun. This makes shafts of light and keeps the glow of the sun from
     * shining through mountains. Objects cast such shadows if their shadow mode
     * is {@link com.jme3.renderer.queue.RenderQueue.ShadowMode#Cast} or
     * {@code CastAndReceive}. The larger the distance, the less detail the
     * shadows have.
     *
     * @param distance the desired distance (in kilometers, &ge;0, 0 to turn the
     *     shadows off, default=10)
     */
    public void setShadowDistance(float distance) {
        if (!(distance >= 0f) || Float.isInfinite(distance)) {
            throw new IllegalArgumentException("Not a distance: " + distance);
        }
        if ((distance > 0f) != (shadowDistance > 0f)) {
            invalidate();
        }
        this.shadowDistance = distance;
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.assetManager = assetManager;
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        View view = views.computeIfAbsent(builder.getViewPort(), viewPort -> {
            View created = new View();
            created.aerialPerspective = new AerialPerspective(assetManager, atmosphere);
            created.airShadow = new AirShadow(assetManager, atmosphere);
            created.material = new Material(assetManager, "Common/MatDefs/Atmosphere/AerialPerspective.j3md");
            return created;
        });
        FrameTexture result = builder.createTexture("SceneWithAir", TextureDesc.screen(builder.getColorFormat()));
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        // Without a target, so that it can render its own small textures
        builder.addPass("Update air").keep().execute(context -> update(view, context));
        FrameTexture shadow = null;
        if (shadowDistance > 0f) {
            shadow = builder.createTexture("AirShadow",
                    TextureDesc.screen(Image.Format.RGBA16F, AirShadow.SCALE).withLinearFilter(false));
            builder.addPass("Find shadows in air").write(shadow).fullscreen(view.airShadow.getMaterial())
                    .texture("DepthTexture", depth);
        }
        FramePass addAir = builder.addPass("Add air").write(result).fullscreen(view.material)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .texture("DepthTexture", depth);
        if (shadowDistance > 0f) {
            addAir.texture("AirShadow", shadow);
        }
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    private void update(View view, PassContext context) {
        Camera camera = context.getViewPort().getCamera();
        view.aerialPerspective.setMaxDistance(maxDistance);
        view.aerialPerspective.update(context.getRenderManager(), camera);
        view.aerialPerspective.applyTo(view.material);
        view.aerialPerspective.applyRaysTo(view.material);
        ViewRays.applyDepthTo(view.material, camera);
        if (shadowDistance > 0f) {
            view.airShadow.update(context.getRenderManager(), context.getViewPort(), shadowDistance);
        }
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        for (View view : views.values()) {
            view.aerialPerspective.cleanup();
            view.airShadow.cleanup();
        }
        views.clear();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(atmosphere, "atmosphere", null);
        oc.write(maxDistance, "maxDistance", 96f);
        oc.write(shadowDistance, "shadowDistance", 10f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        atmosphere = (Atmosphere) ic.readSavable("atmosphere", null);
        maxDistance = ic.readFloat("maxDistance", 96f);
        shadowDistance = ic.readFloat("shadowDistance", 10f);
    }
}
