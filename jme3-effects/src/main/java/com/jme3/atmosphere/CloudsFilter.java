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
import java.io.IOException;

/**
 * Draws volumetric clouds, lit by the sun and the sky of an {@link Atmosphere}.
 *
 * <p>Add it after the {@link AerialPerspectiveFilter} and before filters such
 * as bloom and tone mapping. It needs a perspective projection, and OpenGL 3.3
 * or OpenGL ES 3.0, see {@link Clouds#isSupported(Renderer)}.</p>
 */
public class CloudsFilter extends Filter {

    private Atmosphere atmosphere;
    private CloudParameters parameters;
    private float resolutionScale = 0.5f;
    private Clouds clouds;
    private AerialPerspective aerialPerspective;
    private RenderManager renderManager;
    private ViewPort viewPort;
    private int width;
    private int height;

    /**
     * Creates the clouds of a fair day.
     *
     * @param atmosphere the atmosphere to use, for example
     *     {@link AtmosphereState#getAtmosphere()} (not null, alias created)
     */
    public CloudsFilter(Atmosphere atmosphere) {
        this(atmosphere, new CloudParameters());
    }

    /**
     * Creates any kind of clouds.
     *
     * @param atmosphere the atmosphere to use, for example
     *     {@link AtmosphereState#getAtmosphere()} (not null, alias created)
     * @param parameters describes the clouds (not null, alias created)
     */
    public CloudsFilter(Atmosphere atmosphere, CloudParameters parameters) {
        super("Clouds");
        if (atmosphere == null || parameters == null) {
            throw new IllegalArgumentException("The atmosphere and the parameters must not be null.");
        }
        this.atmosphere = atmosphere;
        this.parameters = parameters;
    }

    /**
     * For serialization only. Do not use.
     */
    protected CloudsFilter() {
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
     * Returns the rendered clouds, or null before the filter is initialized.
     */
    Clouds getClouds() {
        return clouds;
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
     * Sets the size of the clouds' texture relative to the screen. The cost
     * grows with the square of the scale.
     *
     * @param scale the desired scale of the width and the height (&gt;0,
     *     &le;1, default=0.5)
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
        if (clouds != null) {
            clouds.resetHistory();
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (enabled && !isEnabled()) {
            resetHistory();
        }
        super.setEnabled(enabled);
    }

    @Override
    protected boolean isRequiresDepthTexture() {
        return true;
    }

    @Override
    protected void initFilter(AssetManager manager, RenderManager renderManager, ViewPort vp, int w, int h) {
        this.renderManager = renderManager;
        this.viewPort = vp;
        width = w;
        height = h;
        clouds = new Clouds(manager, atmosphere, parameters);
        aerialPerspective = new AerialPerspective(manager, atmosphere);
        aerialPerspective.setMaxDistance(Clouds.MAX_DISTANCE);
        material = new Material(manager, "Common/MatDefs/Atmosphere/CloudsComposite.j3md");
    }

    @Override
    protected void preFrame(float tpf) {
        Camera camera = viewPort.getCamera();
        clouds.setResolutionScale(resolutionScale);
        clouds.update(renderManager, camera, width, height, tpf);
        clouds.applyTo(material);
        aerialPerspective.update(renderManager, camera);
        aerialPerspective.applyTo(material);
        aerialPerspective.applyRaysTo(material);
        ViewRays.applyDepthTo(material, camera);
    }

    @Override
    protected void cleanUpFilter(Renderer r) {
        if (clouds != null) {
            clouds.cleanup();
            clouds = null;
            aerialPerspective.cleanup();
            aerialPerspective = null;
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
        oc.write(parameters, "parameters", null);
        oc.write(resolutionScale, "resolutionScale", 0.5f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        atmosphere = (Atmosphere) ic.readSavable("atmosphere", null);
        parameters = (CloudParameters) ic.readSavable("parameters", null);
        resolutionScale = ic.readFloat("resolutionScale", 0.5f);
    }
}
