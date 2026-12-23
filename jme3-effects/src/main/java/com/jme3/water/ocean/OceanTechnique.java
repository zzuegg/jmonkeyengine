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
package com.jme3.water.ocean;

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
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
import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Draws an ocean with moving waves, seen from above or below, in a frame graph.
 * <pre>
 * Ocean ocean = new Ocean();
 * ocean.getWaves().getSpectrum().setWindSpeed(12f);
 * graph.setTechnique(RenderSlots.WATER, new OceanTechnique(ocean));
 * </pre>
 * The sun is the first directional light in the scene, and the sea reflects
 * whatever is in the sky bucket.
 * <p>
 * This publishes a new {@link FrameKeys#SCENE_COLOR}, and a new
 * {@link FrameKeys#SCENE_DEPTH} that includes the surface of the water, so that
 * later techniques treat the water like any other object.
 * <p>
 * Views in parallel projection, such as the one of the GUI, show no water.
 */
public class OceanTechnique extends RenderTechnique {

    private Ocean ocean;
    private AssetManager assetManager;
    private RenderManager renderManager;
    private Material depthMaterial;
    private final Map<ViewPort, OceanRenderer> renderers = new WeakHashMap<>();

    /**
     * Instantiates a technique for a new ocean with moderate waves at height 0.
     */
    public OceanTechnique() {
        this(new Ocean());
    }

    /**
     * Instantiates a technique for the specified ocean.
     *
     * @param ocean the ocean to draw (not null, alias created)
     */
    public OceanTechnique(Ocean ocean) {
        if (ocean == null) {
            throw new IllegalArgumentException("ocean cannot be null.");
        }
        this.ocean = ocean;
    }

    /**
     * Returns the ocean, which holds all settings.
     *
     * @return the pre-existing instance (not null)
     */
    public Ocean getOcean() {
        return ocean;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return OceanWaveTextures.isSupported(renderer);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.assetManager = assetManager;
        this.renderManager = renderManager;
        depthMaterial = new Material(assetManager, "Common/MatDefs/Water/Ocean/OceanDepth.j3md");
        RenderState state = depthMaterial.getAdditionalRenderState();
        state.setDepthFunc(RenderState.TestFunction.Always);
        state.setColorWrite(false);
    }

    @Override
    protected void preFrame(ViewPort viewPort, float tpf) {
        OceanRenderer oceanRenderer = renderers.get(viewPort);
        boolean visible = !viewPort.getCamera().isParallelProjection();
        if (visible && oceanRenderer == null) {
            oceanRenderer = new OceanRenderer(assetManager, renderManager, ocean);
            renderers.put(viewPort, oceanRenderer);
            invalidate();
        } else if (!visible && oceanRenderer != null) {
            renderers.remove(viewPort);
            oceanRenderer.cleanup();
            invalidate();
        }
        if (visible) {
            oceanRenderer.prepare(viewPort, tpf);
        }
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        OceanRenderer oceanRenderer = renderers.get(builder.getViewPort());
        if (oceanRenderer == null) {
            return;
        }
        FrameTexture sceneColor = builder.get(FrameKeys.SCENE_COLOR);
        FrameTexture sceneDepth = builder.get(FrameKeys.SCENE_DEPTH);

        FrameTexture surface = builder.createTexture("OceanSurface",
                TextureDesc.screen(OceanRenderer.SURFACE_FORMAT).withLinearFilter(false));
        FrameTexture distance = builder.createTexture("OceanDistance",
                TextureDesc.screen(OceanRenderer.DISTANCE_FORMAT).withLinearFilter(false));
        FrameTexture surfaceDepth = builder.createTexture("OceanSurfaceDepth",
                TextureDesc.screen(OceanRenderer.DEPTH_FORMAT));
        builder.addPass("Ocean surface")
                .write(surface, ColorRGBA.BlackNoAlpha)
                .write(distance, ColorRGBA.BlackNoAlpha)
                .clearDepth(surfaceDepth)
                .execute(context -> oceanRenderer.renderSurface(context.getCamera(),
                        context.getWidth(), context.getHeight()));

        FrameTexture color = builder.createTexture("OceanColor", TextureDesc.screen(builder.getColorFormat()));
        FramePass shading = builder.addPass("Ocean shading")
                .write(color)
                .fullscreen(oceanRenderer.getShadingMaterial())
                .texture("Texture", sceneColor)
                .texture("DepthTexture", sceneDepth)
                .texture("Surface", surface)
                .texture("SurfaceDistance", distance);
        SunLightMap sunLightMap = builder.find(FrameKeys.SUN_LIGHT_MAP);
        if (sunLightMap != null) {
            sunLightMap.bind(shading);
        }
        builder.publish(FrameKeys.SCENE_COLOR, color);

        // The graph skips this if nothing uses the depth.
        FrameTexture depth = builder.createTexture("OceanDepth", TextureDesc.screen(builder.getDepthFormat()));
        builder.addPass("Ocean depth")
                .read(sceneDepth)
                .read(distance)
                .write(depth)
                .execute(context -> {
                    depthMaterial.setTexture("SceneDepth", context.getTexture(sceneDepth));
                    depthMaterial.setTexture("SurfaceDistance", context.getTexture(distance));
                    oceanRenderer.applyViewTo(depthMaterial);
                    context.drawFullscreen(depthMaterial);
                });
        builder.publish(FrameKeys.SCENE_DEPTH, depth);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        for (OceanRenderer oceanRenderer : renderers.values()) {
            oceanRenderer.cleanup();
        }
        renderers.clear();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(ocean, "ocean", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        ocean = (Ocean) ic.readSavable("ocean", new Ocean());
    }
}
