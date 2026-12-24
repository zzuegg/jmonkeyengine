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
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.texture.FrameBuffer;

/**
 * Finds out how much light is missing in the air because the scene keeps the
 * sun from it.
 */
final class AirShadow {

    /** The size of the result relative to the screen. */
    static final float SCALE = 0.5f;

    private final Atmosphere atmosphere;
    private final SunOcclusion occlusion;
    private final AerialPerspective sunlight;
    private final FullscreenPass pass;

    AirShadow(AssetManager assetManager, Atmosphere atmosphere) {
        this.atmosphere = atmosphere;
        occlusion = new SunOcclusion(assetManager);
        sunlight = new AerialPerspective(assetManager, atmosphere, true);
        pass = new FullscreenPass(assetManager, "Common/MatDefs/Atmosphere/AirShadow.j3md", null);
    }

    /**
     * Returns the material of the pass, which needs a "DepthTexture". It writes
     * a texture with 4 half-precision channels.
     */
    Material getMaterial() {
        return pass.getMaterial();
    }

    /**
     * Prepares the pass for a view. This changes the current frame buffer and
     * camera, so set both again afterwards.
     *
     * @param clouds the clouds that hide the air behind them, or null for none
     * @param distance how far the shadows reach (in kilometers, &gt;0)
     * @param seaLevel the height of the water, or negative infinity for none
     */
    void update(RenderManager renderManager, ViewPort viewPort, Clouds clouds, float distance,
            float seaLevel) {
        Camera camera = viewPort.getCamera();
        occlusion.update(renderManager, viewPort, atmosphere.getLightDirection(null),
                distance * atmosphere.getUnitsPerKilometer());
        // Up to the corners of the map
        sunlight.setMaxDistance(1.5f * distance);
        sunlight.update(renderManager, camera);

        Material material = pass.getMaterial();
        occlusion.applyTo(material);
        sunlight.applyTo(material);
        sunlight.applyRaysTo(material);
        material.setVector3("CameraPosition", new Vector3f(camera.getLocation()));
        material.setFloat("CameraHeight", camera.getLocation().y - atmosphere.getGroundHeight());
        material.setFloat("SeaDistance", Math.min(camera.getLocation().y - seaLevel, 1e30f));
        if (clouds == null) {
            material.clearParam("CloudColor");
        } else {
            clouds.applyTo(material);
        }
    }

    /**
     * Renders the material for a filter.
     *
     * @param view the camera that has rendered the depth (not null)
     */
    void render(RenderManager renderManager, FrameBuffer target, Camera view) {
        pass.render(renderManager, target, view);
    }

    void cleanup() {
        occlusion.cleanup();
        sunlight.cleanup();
    }
}
