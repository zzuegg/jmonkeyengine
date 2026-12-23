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
import com.jme3.math.ColorRGBA;
import com.jme3.post.Filter;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.RendererException;
import com.jme3.renderer.ViewPort;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import java.io.IOException;

/**
 * Draws an ocean with moving waves, seen from above or below, into a scene.
 * <p>
 * Add it to a {@link com.jme3.post.FilterPostProcessor} before all other
 * filters:
 * <pre>
 * OceanFilter filter = new OceanFilter();
 * filter.getOcean().getWaves().getSpectrum().setWindSpeed(12f);
 * filterPostProcessor.addFilter(filter);
 * </pre>
 * The waves of the ocean also tell the height of the surface for floating
 * objects. The sun is the first directional light in the scene, and the sea
 * reflects whatever is in the sky bucket.
 * <p>
 * This needs {@link OceanWaveTextures#isSupported(Renderer) OpenGL 3.3 or
 * OpenGL ES 3.0 with floating-point color buffers} and a camera in perspective
 * projection. In a frame graph, use {@link OceanTechnique} instead.
 */
public class OceanFilter extends Filter {

    private Ocean ocean;
    private OceanRenderer oceanRenderer;
    private ViewPort viewPort;
    private FrameBuffer surfaceBuffer;
    private Texture2D surfaceTexture;
    private Texture2D distanceTexture;

    /**
     * Instantiates a filter for a new ocean with moderate waves at height 0.
     */
    public OceanFilter() {
        this(new Ocean());
    }

    /**
     * Instantiates a filter for the specified ocean.
     *
     * @param ocean the ocean to draw (not null, alias created)
     */
    public OceanFilter(Ocean ocean) {
        super("OceanFilter");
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
    protected void initFilter(AssetManager manager, RenderManager renderManager, ViewPort vp, int w, int h) {
        if (!OceanWaveTextures.isSupported(renderManager.getRenderer())) {
            throw new RendererException("The ocean needs OpenGL 3.3, or OpenGL ES 3.0 "
                    + "with floating-point color buffers.");
        }
        viewPort = vp;
        oceanRenderer = new OceanRenderer(manager, renderManager, ocean);
        material = oceanRenderer.getShadingMaterial();

        surfaceTexture = createTarget(w, h, OceanRenderer.SURFACE_FORMAT);
        distanceTexture = createTarget(w, h, OceanRenderer.DISTANCE_FORMAT);
        surfaceBuffer = new FrameBuffer(w, h, 1);
        surfaceBuffer.setName("ocean surface");
        surfaceBuffer.setMultiTarget(true);
        surfaceBuffer.addColorTarget(FrameBufferTarget.newTarget(surfaceTexture));
        surfaceBuffer.addColorTarget(FrameBufferTarget.newTarget(distanceTexture));
        surfaceBuffer.setDepthTarget(FrameBufferTarget.newTarget(OceanRenderer.DEPTH_FORMAT));
        material.setTexture("Surface", surfaceTexture);
        material.setTexture("SurfaceDistance", distanceTexture);
    }

    private static Texture2D createTarget(int width, int height, Format format) {
        Texture2D texture = new Texture2D(width, height, format);
        texture.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        texture.setMagFilter(Texture.MagFilter.Nearest);
        return texture;
    }

    @Override
    protected void cleanUpFilter(Renderer r) {
        if (oceanRenderer != null) {
            oceanRenderer.cleanup();
            oceanRenderer = null;
            surfaceBuffer.dispose();
            surfaceTexture.getImage().dispose();
            distanceTexture.getImage().dispose();
        }
    }

    @Override
    protected boolean isRequiresDepthTexture() {
        return true;
    }

    @Override
    protected boolean isRequiresBilinear() {
        return true;
    }

    @Override
    protected Material getMaterial() {
        return material;
    }

    @Override
    protected void preFrame(float tpf) {
        oceanRenderer.prepare(viewPort, tpf);
    }

    @Override
    protected void postFrame(RenderManager renderManager, ViewPort viewPort, FrameBuffer prevFilterBuffer,
            FrameBuffer sceneBuffer) {
        Renderer renderer = renderManager.getRenderer();
        renderer.setFrameBuffer(surfaceBuffer);
        renderer.setBackgroundColor(ColorRGBA.BlackNoAlpha);
        renderer.clearBuffers(true, true, true);
        oceanRenderer.renderSurface(viewPort.getCamera(), surfaceBuffer.getWidth(), surfaceBuffer.getHeight());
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
