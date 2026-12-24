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
import com.jme3.renderer.framegraph.FrameKey;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import java.util.Map;
import java.util.WeakHashMap;
import java.io.IOException;

/**
 * Draws volumetric clouds, lit by the sun and the sky of an {@link Atmosphere}.
 * This is the {@link CloudsFilter} for a frame graph:
 *
 * <pre>
 * graph.setTechnique(RenderSlots.CLOUDS, new CloudsTechnique(sky.getAtmosphere()));
 * </pre>
 *
 * <p>In this slot, transparent objects and water are drawn over the clouds. That
 * is right for a camera below the clouds. If the camera flies above them, use
 * {@link com.jme3.renderer.framegraph.RenderSlots#VOLUMETRICS} instead, which
 * draws the clouds over everything that is not in front of them. The depth of
 * transparent objects is not known there, so clouds may cover those that are
 * closer.</p>
 */
public class CloudsTechnique extends RenderTechnique {

    /** The clouds of the view, for techniques that need to know what they hide. */
    static final FrameKey<Clouds> CLOUDS = FrameKey.of("Clouds", Clouds.class);

    private Atmosphere atmosphere;
    private CloudParameters parameters;
    /** 0 to choose it by the quality. */
    private float resolutionScale;
    private AssetManager assetManager;
    private CloudNoise noise;
    /** A graph can serve several view ports, and each needs its own previous frames. */
    private final Map<ViewPort, View> views = new WeakHashMap<>();

    private static class View {
        private Clouds clouds;
        private AerialPerspective aerialPerspective;
        private Material material;
        private long lastFrame = -1;
    }

    /**
     * Creates the clouds of a fair day.
     *
     * @param atmosphere the atmosphere to use, for example
     *     {@link AtmosphereState#getAtmosphere()} (not null, alias created)
     */
    public CloudsTechnique(Atmosphere atmosphere) {
        this(atmosphere, new CloudParameters());
    }

    /**
     * Creates any kind of clouds.
     *
     * @param atmosphere the atmosphere to use, for example
     *     {@link AtmosphereState#getAtmosphere()} (not null, alias created)
     * @param parameters describes the clouds (not null, alias created)
     */
    public CloudsTechnique(Atmosphere atmosphere, CloudParameters parameters) {
        if (atmosphere == null || parameters == null) {
            throw new IllegalArgumentException("The atmosphere and the parameters must not be null.");
        }
        this.atmosphere = atmosphere;
        this.parameters = parameters;
    }

    /**
     * For serialization only. Do not use.
     */
    protected CloudsTechnique() {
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
     * Returns the description of the clouds. Changes to it take effect in the
     * next frame.
     *
     * @return the pre-existing instance (not null)
     */
    public CloudParameters getParameters() {
        return parameters;
    }

    /**
     * Returns the size of the clouds' texture relative to the screen.
     *
     * @return the scale of the width and the height
     */
    public float getResolutionScale() {
        return resolutionScale > 0f ? resolutionScale : byQuality(0.35f, 0.5f, 0.7f, 1f);
    }

    /**
     * Sets the size of the clouds' texture relative to the screen. The cost
     * grows with the square of the scale.
     *
     * @param scale the desired scale of the width and the height (&gt;0,
     *     &le;1, default=0.5, or by the quality)
     */
    public void setResolutionScale(float scale) {
        if (!(scale > 0f && scale <= 1f)) {
            throw new IllegalArgumentException("The scale must be above 0 and at most 1: " + scale);
        }
        this.resolutionScale = scale;
    }

    /**
     * Forgets the previous frames. Call it when the camera jumps.
     */
    public void resetHistory() {
        for (View view : views.values()) {
            view.clouds.resetHistory();
        }
    }

    /**
     * Returns the noise that all views share. It is rendered when it is needed.
     */
    CloudNoise getNoise(AssetManager assetManager) {
        if (noise == null) {
            noise = new CloudNoise(assetManager);
        }
        return noise;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return Clouds.isSupported(renderer);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.assetManager = assetManager;
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        View view = views.computeIfAbsent(builder.getViewPort(), viewPort -> {
            View created = new View();
            created.clouds = new Clouds(assetManager, atmosphere, parameters, getNoise(assetManager));
            created.aerialPerspective = new AerialPerspective(assetManager, atmosphere);
            created.aerialPerspective.setMaxDistance(Clouds.MAX_DISTANCE);
            created.material = new Material(assetManager, "Common/MatDefs/Atmosphere/CloudsComposite.j3md");
            return created;
        });
        FrameTexture result = builder.createTexture("SceneWithClouds", TextureDesc.screen(builder.getColorFormat()));
        // Without a target, so that the clouds can render their own textures
        builder.addPass("Render clouds").keep().execute(context -> update(view, context));
        builder.addPass("Add clouds").write(result).fullscreen(view.material)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .texture("DepthTexture", builder.get(FrameKeys.SCENE_DEPTH));
        builder.publish(FrameKeys.SCENE_COLOR, result);
        builder.publish(CLOUDS, view.clouds);
    }

    private void update(View view, PassContext context) {
        // Not the camera of the pass: the clouds have their own sub-pixel jitter.
        Camera camera = context.getViewPort().getCamera();
        RenderManager renderManager = context.getRenderManager();
        if (context.getFrame() != view.lastFrame + 1) {
            // The clouds were turned off for a while.
            view.clouds.resetHistory();
        }
        view.lastFrame = context.getFrame();
        view.clouds.setResolutionScale(getResolutionScale());
        view.clouds.update(renderManager, camera, context.getWidth(), context.getHeight(), context.getTpf());
        view.clouds.applyTo(view.material);
        view.aerialPerspective.update(renderManager, camera);
        view.aerialPerspective.applyTo(view.material);
        view.aerialPerspective.applyRaysTo(view.material);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        for (View view : views.values()) {
            view.clouds.cleanup();
            view.aerialPerspective.cleanup();
        }
        views.clear();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(atmosphere, "atmosphere", null);
        oc.write(parameters, "parameters", null);
        oc.write(resolutionScale, "resolutionScale", 0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        atmosphere = (Atmosphere) ic.readSavable("atmosphere", null);
        parameters = (CloudParameters) ic.readSavable("parameters", null);
        resolutionScale = ic.readFloat("resolutionScale", 0f);
    }
}
