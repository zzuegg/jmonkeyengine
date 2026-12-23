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
import com.jme3.post.Filter;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import java.io.IOException;

/**
 * Fades distant objects into the sky of an {@link Atmosphere}.
 *
 * <p>Add it before filters such as bloom and tone mapping, which work on the
 * finished scene.</p>
 */
public class AerialPerspectiveFilter extends Filter {

    private Atmosphere atmosphere;
    private float maxDistance = 96f;
    private float shadowDistance = 10f;
    private AerialPerspective aerialPerspective;
    private AirShadow airShadow;
    private FrameBuffer shadowBuffer;
    private Texture2D shadowTexture;
    private RenderManager renderManager;
    private ViewPort viewPort;

    /**
     * Creates a filter.
     *
     * @param atmosphere the atmosphere to use, for example
     *     {@link AtmosphereState#getAtmosphere()} (not null, alias created)
     */
    public AerialPerspectiveFilter(Atmosphere atmosphere) {
        super("Aerial Perspective");
        if (atmosphere == null) {
            throw new IllegalArgumentException("The atmosphere must not be null.");
        }
        this.atmosphere = atmosphere;
    }

    /**
     * For serialization only. Do not use.
     */
    protected AerialPerspectiveFilter() {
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
        this.shadowDistance = distance;
    }

    @Override
    protected boolean isRequiresDepthTexture() {
        return true;
    }

    @Override
    protected void initFilter(AssetManager manager, RenderManager renderManager, ViewPort vp, int w, int h) {
        this.renderManager = renderManager;
        this.viewPort = vp;
        aerialPerspective = new AerialPerspective(manager, atmosphere);
        material = new Material(manager, "Common/MatDefs/Atmosphere/AerialPerspective.j3md");
        aerialPerspective.applyTo(material);

        airShadow = new AirShadow(manager, atmosphere);
        int shadowWidth = Math.max(1, Math.round(w * AirShadow.SCALE));
        int shadowHeight = Math.max(1, Math.round(h * AirShadow.SCALE));
        shadowTexture = new Texture2D(shadowWidth, shadowHeight, Image.Format.RGBA16F);
        shadowTexture.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        shadowTexture.setMagFilter(Texture.MagFilter.Nearest);
        shadowBuffer = new FrameBuffer(shadowWidth, shadowHeight, 1);
        shadowBuffer.setName("Air shadow");
        shadowBuffer.addColorTarget(FrameBufferTarget.newTarget(shadowTexture));
    }

    @Override
    protected void preFrame(float tpf) {
        Camera camera = viewPort.getCamera();
        aerialPerspective.setMaxDistance(maxDistance);
        aerialPerspective.update(renderManager, camera);
        aerialPerspective.applyTo(material);
        aerialPerspective.applyRaysTo(material);
        ViewRays.applyDepthTo(material, camera);
    }

    @Override
    protected void postFrame(RenderManager renderManager, ViewPort viewPort, FrameBuffer prevFilterBuffer,
            FrameBuffer sceneBuffer) {
        if (shadowDistance <= 0f) {
            material.clearParam("AirShadow");
            return;
        }
        airShadow.update(renderManager, viewPort, shadowDistance);
        Texture depth = material.getParamValue("DepthTexture");
        Material shadowMaterial = airShadow.getMaterial();
        shadowMaterial.setTexture("DepthTexture", depth);
        if (depth.getImage().getMultiSamples() > 1) {
            shadowMaterial.setInt("NumSamplesDepth", depth.getImage().getMultiSamples());
        } else {
            shadowMaterial.clearParam("NumSamplesDepth");
        }
        airShadow.render(renderManager, shadowBuffer);
        material.setTexture("AirShadow", shadowTexture);
    }

    @Override
    protected void cleanUpFilter(Renderer r) {
        if (aerialPerspective != null) {
            aerialPerspective.cleanup();
            aerialPerspective = null;
            airShadow.cleanup();
            shadowBuffer.dispose();
            shadowTexture.getImage().dispose();
        }
    }

    @Override
    protected Material getMaterial() {
        return material;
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
