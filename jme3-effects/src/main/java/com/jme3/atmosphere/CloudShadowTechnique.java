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
package com.jme3.atmosphere;

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.SunLightMap;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Lets the clouds of a {@link CloudsTechnique} keep the sun from the scene.
 * Put it in front of the shadows of the sun:
 *
 * <pre>
 * CloudsTechnique clouds = new CloudsTechnique(sky.getAtmosphere());
 * graph.setTechnique(RenderSlots.SHADOWS, new CloudShadowTechnique(clouds));
 * graph.addTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
 * graph.setTechnique(RenderSlots.CLOUDS, clouds);
 * </pre>
 *
 * <p>This publishes {@link FrameKeys#SUN_LIGHT_MAP}. Objects read it together
 * with the shadows of {@link com.jme3.renderer.framegraph.technique.CascadedSunShadows},
 * so they only have shadows of clouds if the graph contains that technique too.
 * {@link com.jme3.water.ocean.OceanTechnique} and {@link AirShadowTechnique}
 * read it by themselves.</p>
 *
 * <p>The shadows cover the ground up to about 13 kilometers from the camera.
 * Farther away, the light has the average brightness. Points within the layer of
 * the clouds get brighter with their height, which is only roughly right.</p>
 */
public class CloudShadowTechnique extends RenderTechnique {

    private CloudsTechnique clouds;
    private AssetManager assetManager;
    private Image.Format format;
    private boolean cloudsEnabled;
    private final Map<ViewPort, View> views = new WeakHashMap<>();

    private static class View {
        private CloudShadow shadow;
        /** Where the map was rendered to. */
        private Texture texture;
        private double time = Double.NaN;
    }

    /**
     * Creates the shadows of clouds.
     *
     * @param clouds draws the clouds. While it is disabled, there are no shadows.
     *     If the graph does not contain it, there are shadows of clouds that are
     *     not visible. (not null, alias created)
     */
    public CloudShadowTechnique(CloudsTechnique clouds) {
        if (clouds == null) {
            throw new IllegalArgumentException("The clouds must not be null.");
        }
        this.clouds = clouds;
    }

    /**
     * For serialization only. Do not use.
     */
    protected CloudShadowTechnique() {
    }

    /**
     * Returns the technique that draws the clouds.
     *
     * @return the pre-existing instance (not null)
     */
    public CloudsTechnique getClouds() {
        return clouds;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return clouds.isSupported(renderer);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.assetManager = assetManager;
        format = renderManager.getRenderer().getCaps().contains(Caps.HalfFloatColorBufferR)
                ? Image.Format.R16F : Image.Format.RGBA16F;
    }

    @Override
    protected void preFrame(ViewPort viewPort, float tpf) {
        if (clouds.isEnabled() != cloudsEnabled) {
            invalidate();
        }
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        cloudsEnabled = clouds.isEnabled();
        if (!cloudsEnabled) {
            return;
        }
        View view = views.computeIfAbsent(builder.getViewPort(), viewPort -> {
            View created = new View();
            created.shadow = new CloudShadow(assetManager);
            return created;
        });
        CloudShadow shadow = view.shadow;
        FrameTexture map = builder.createPersistentTexture("Cloud shadow",
                TextureDesc.fixed(format, CloudShadow.SIZE, CloudShadow.SIZE).withMipMaps(true));
        // Without a target, so that it can render the noise
        builder.addPass("Prepare cloud shadow").keep().execute(context -> prepare(view, context));
        builder.addPass("Cloud shadow").write(map)
                .onlyIf(() -> shadow.isOutdated(clouds.getParameters()))
                .execute(context -> {
                    view.texture = context.getFrameBuffer().getColorTarget(0).getTexture();
                    shadow.prepare(clouds.getNoise(assetManager), clouds.getParameters());
                    context.drawFullscreen(shadow.getMaterial());
                });
        builder.publish(FrameKeys.SUN_LIGHT_MAP, new SunLightMap(map, shadow.getData()));
    }

    private void prepare(View view, PassContext context) {
        if (clouds.getNoise(assetManager).update(context.getRenderManager()) || Clouds.isLost(view.texture)) {
            view.shadow.invalidate();
        }
        // The clouds are drawn later in this frame, at the same time.
        view.time = clouds.getParameters().advance(view.time, context.getTpf());
        view.shadow.update(clouds.getAtmosphere(), clouds.getParameters(),
                context.getViewPort().getCamera().getLocation());
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        views.clear();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(clouds, "clouds", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        clouds = (CloudsTechnique) ic.readSavable("clouds", null);
    }
}
