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
import com.jme3.material.Material;
import com.jme3.math.Vector4f;
import com.jme3.post.Filter;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;

/**
 * Fades distant objects into the sky of an {@link Atmosphere}.
 *
 * <p>Add it before filters such as bloom and tone mapping, which work on the
 * finished scene.</p>
 */
public class AerialPerspectiveFilter extends Filter {

    private final Atmosphere atmosphere;
    private float maxDistance = 96f;
    private AerialPerspective aerialPerspective;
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
    }

    @Override
    protected void preFrame(float tpf) {
        Camera camera = viewPort.getCamera();
        aerialPerspective.setMaxDistance(maxDistance);
        aerialPerspective.update(renderManager, camera);
        aerialPerspective.applyTo(material);
        aerialPerspective.applyRaysTo(material);
        float near = camera.getFrustumNear();
        float far = camera.getFrustumFar();
        material.setVector4("DepthToView", camera.isParallelProjection()
                ? new Vector4f(near, far - near, 1f, 0f)
                : new Vector4f(near * far, 0f, far, near - far));
    }

    @Override
    protected void cleanUpFilter(Renderer r) {
        if (aerialPerspective != null) {
            aerialPerspective.cleanup();
            aerialPerspective = null;
        }
    }

    @Override
    protected Material getMaterial() {
        return material;
    }
}
