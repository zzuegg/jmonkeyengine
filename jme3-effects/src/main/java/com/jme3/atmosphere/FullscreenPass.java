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
import com.jme3.material.TechniqueDef;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.FullscreenTriangle;
import com.jme3.texture.FrameBuffer;

/**
 * Runs a material once for every pixel of a frame buffer.
 */
final class FullscreenPass {

    private final String technique;
    private final Material material;
    private final Geometry triangle;
    private Camera camera;

    /**
     * @param assetManager loads the material (not null)
     * @param definition the asset path of the material definition
     * @param technique the technique to run, or null for the default one
     */
    FullscreenPass(AssetManager assetManager, String definition, String technique) {
        this.technique = technique == null ? TechniqueDef.DEFAULT_TECHNIQUE_NAME : technique;
        material = new Material(assetManager, definition);
        triangle = new Geometry(definition, new FullscreenTriangle());
        triangle.setMaterial(material);
        triangle.updateGeometricState();
    }

    Material getMaterial() {
        return material;
    }

    /**
     * Renders into a frame buffer. The caller must set the frame buffer and the
     * camera again before it renders anything else, which a view port does
     * after its processors' {@code preFrame()}.
     */
    void render(RenderManager renderManager, FrameBuffer target) {
        render(renderManager, target, null);
    }

    /**
     * Like {@link #render(RenderManager, FrameBuffer)}, for materials that read the depth
     * of a view.
     *
     * @param view the camera that has rendered the depth, or null if there is none
     */
    void render(RenderManager renderManager, FrameBuffer target, Camera view) {
        if (camera == null || camera.getWidth() != target.getWidth() || camera.getHeight() != target.getHeight()) {
            camera = new Camera(target.getWidth(), target.getHeight());
        }
        if (view != null) {
            // For the world parameter DepthToDistance
            camera.setParallelProjection(view.isParallelProjection());
            camera.setFrustum(view.getFrustumNear(), view.getFrustumFar(), view.getFrustumLeft(),
                    view.getFrustumRight(), view.getFrustumTop(), view.getFrustumBottom());
        }
        String forcedTechnique = renderManager.getForcedTechnique();
        Material forcedMaterial = renderManager.getForcedMaterial();
        renderManager.setForcedTechnique(null);
        renderManager.setForcedMaterial(null);
        renderManager.setCamera(camera, false);
        renderManager.getRenderer().setFrameBuffer(target);
        material.selectTechnique(technique, renderManager);
        renderManager.renderGeometry(triangle);
        renderManager.setForcedTechnique(forcedTechnique);
        renderManager.setForcedMaterial(forcedMaterial);
    }
}
