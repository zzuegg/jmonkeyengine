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
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;

/**
 * Renders the light that the air between a camera and the scene adds and
 * removes, which makes distant objects fade into the sky.
 *
 * <p>The result is a small volume that covers the view of one camera. Any
 * material can use it: import AerialPerspective.glsllib and call
 * {@link #applyTo(Material)}. Most applications use
 * {@link AerialPerspectiveFilter} instead.</p>
 */
public class AerialPerspective {

    private static final int SLICE_SIZE = 32;
    private static final int SLICE_COUNT = 32;

    private final Atmosphere atmosphere;
    private final LutPass volume;
    private final Vector3f rayCorner = new Vector3f();
    private final Vector3f rayRight = new Vector3f();
    private final Vector3f rayUp = new Vector3f();
    private final Vector2f sliceRange = new Vector2f(0f, 96f);
    private float maxDistance = 96f;

    /**
     * Creates the volume for one camera.
     *
     * @param assetManager loads the shaders (not null)
     * @param atmosphere the atmosphere to use (not null, alias created)
     */
    public AerialPerspective(AssetManager assetManager, Atmosphere atmosphere) {
        this.atmosphere = atmosphere;
        volume = new LutPass(assetManager, "AerialPerspective", SLICE_SIZE * SLICE_COUNT, SLICE_SIZE);
        volume.getMaterial().setVector2("LutSize", new Vector2f(SLICE_SIZE, SLICE_COUNT));
        atmosphere.applyTablesTo(volume.getMaterial());
    }

    /**
     * Returns the distance after which the air gets no denser, for a camera
     * inside the atmosphere.
     *
     * @return the distance (in kilometers)
     */
    public float getMaxDistance() {
        return maxDistance;
    }

    /**
     * Sets the distance after which the air gets no denser. The volume is most
     * precise close to the camera, so there is little reason to lower it.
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
     * Renders the volume. This changes the current frame buffer and camera, so
     * call it from {@link com.jme3.post.SceneProcessor#preFrame(float)} or set
     * both again.
     *
     * @param renderManager the render manager (not null)
     * @param camera the camera that views the scene (not null, unaffected)
     */
    public void update(RenderManager renderManager, Camera camera) {
        atmosphere.updateTables(renderManager);

        float near = camera.getFrustumNear();
        boolean parallel = camera.isParallelProjection();
        float scale = parallel ? 0f : 1f / near;
        // Directions from the camera through the lower left corner of the view and along its edges.
        Vector3f right = camera.getLeft().negate();
        rayCorner.set(camera.getDirection());
        rayCorner.addLocal(right.mult(camera.getFrustumLeft() * scale));
        rayCorner.addLocal(camera.getUp().mult(camera.getFrustumBottom() * scale));
        rayRight.set(right).multLocal((camera.getFrustumRight() - camera.getFrustumLeft()) * scale);
        rayUp.set(camera.getUp()).multLocal((camera.getFrustumTop() - camera.getFrustumBottom()) * scale);

        Material material = volume.getMaterial();
        atmosphere.getParameters().applyTo(material);
        float altitude = atmosphere.toAltitude(camera.getLocation().y);
        float thickness = atmosphere.getParameters().getThickness();
        if (altitude > thickness) {
            // From space, spend the slices on the air: from its top to the horizon.
            float start = altitude - thickness;
            float radius = atmosphere.getParameters().getPlanetRadius();
            float horizon = (float) Math.sqrt(altitude * (2.0 * radius + altitude));
            sliceRange.set(start, Math.max(maxDistance, horizon - start));
        } else {
            sliceRange.set(0f, maxDistance);
        }
        atmosphere.applyViewTo(material, altitude);
        applyRaysTo(material);
        material.setVector2("SliceRange", sliceRange.clone());
        volume.render(renderManager);
    }

    /**
     * Passes the volume to a material that imports AerialPerspective.glsllib.
     *
     * @param material the material to modify (not null)
     */
    public void applyTo(Material material) {
        material.setTexture("AerialPerspectiveLut", volume.getTexture());
        material.setVector2("AerialPerspectiveSize", new Vector2f(SLICE_SIZE, SLICE_COUNT));
        material.setVector2("AerialPerspectiveRange", sliceRange.mult(atmosphere.getUnitsPerKilometer()));
        material.setVector3("SunIlluminance", atmosphere.illuminanceVector());
    }

    /**
     * Passes the view rays to a material that rebuilds positions from depth.
     */
    void applyRaysTo(Material material) {
        material.setVector3("RayCorner", rayCorner.clone());
        material.setVector3("RayRight", rayRight.clone());
        material.setVector3("RayUp", rayUp.clone());
    }

    /**
     * Frees the volume. The next update renders it again.
     */
    public void cleanup() {
        volume.cleanup();
    }
}
