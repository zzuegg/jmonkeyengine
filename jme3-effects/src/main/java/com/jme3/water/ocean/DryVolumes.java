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
import com.jme3.bounding.BoundingVolume;
import com.jme3.collision.CollisionResults;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.material.RenderState.StencilOperation;
import com.jme3.material.RenderState.TestFunction;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.FullscreenTriangle;
import java.util.ArrayList;
import java.util.List;

/**
 * Removes the surface of the water inside of closed volumes.
 * <p>
 * This counts how many sides of the volumes are behind each visible spot of the
 * surface. A spot outside sees as many front sides as back sides, so what
 * remains is inside. That works for any closed shape, for overlapping volumes,
 * and for an eye inside a volume.
 */
class DryVolumes {

    private final Material countMaterial;
    private final Material removeMaterial;
    private final Geometry fullscreen = new Geometry("ocean dry volumes", new FullscreenTriangle());
    private final List<Geometry> visible = new ArrayList<>();
    private boolean eyeInside;

    /**
     * @param assetManager for loading the material (not null)
     * @param renderManager for choosing the shaders (not null)
     */
    DryVolumes(AssetManager assetManager, RenderManager renderManager) {
        countMaterial = new Material(assetManager, "Common/MatDefs/Water/Ocean/OceanDry.j3md");
        RenderState count = countMaterial.getAdditionalRenderState();
        count.setFaceCullMode(RenderState.FaceCullMode.Off);
        count.setColorWrite(false);
        count.setDepthWrite(false);
        count.setDepthFunc(TestFunction.Less);
        count.setStencil(true,
                StencilOperation.Keep, StencilOperation.DecrementWrap, StencilOperation.Keep,
                StencilOperation.Keep, StencilOperation.IncrementWrap, StencilOperation.Keep,
                TestFunction.Always, TestFunction.Always);

        removeMaterial = new Material(assetManager, "Common/MatDefs/Water/Ocean/OceanDry.j3md");
        removeMaterial.selectTechnique("Remove", renderManager);
        RenderState remove = removeMaterial.getAdditionalRenderState();
        remove.setDepthTest(false);
        remove.setDepthWrite(false);
        remove.setStencil(true,
                StencilOperation.Keep, StencilOperation.Keep, StencilOperation.Keep,
                StencilOperation.Keep, StencilOperation.Keep, StencilOperation.Keep,
                TestFunction.NotEqual, TestFunction.NotEqual);
        fullscreen.setMaterial(removeMaterial);
        fullscreen.updateGeometricState();
    }

    /**
     * Finds the volumes that belong to a view.
     *
     * @param volumes all volumes (not null, unaffected)
     * @param viewPort the view (not null, unaffected)
     */
    void prepare(List<Geometry> volumes, ViewPort viewPort) {
        visible.clear();
        eyeInside = false;
        Vector3f eye = viewPort.getCamera().getLocation();
        for (Geometry volume : volumes) {
            Spatial root = volume;
            while (root.getParent() != null) {
                root = root.getParent();
            }
            if (viewPort.getScenes().contains(root)) {
                visible.add(volume);
                eyeInside |= contains(volume, eye);
            }
        }
    }

    /**
     * @return true if the eye is in a volume of the view
     */
    boolean isEyeInside() {
        return eyeInside;
    }

    private static boolean contains(Geometry volume, Vector3f point) {
        BoundingVolume bound = volume.getWorldBound();
        if (bound == null || !bound.contains(point)) {
            return false;
        }
        // The closest side is seen from behind if the point is inside.
        Ray ray = new Ray(point, new Vector3f(0.0123f, -1f, 0.0317f).normalizeLocal());
        CollisionResults results = new CollisionResults();
        volume.collideWith(ray, results);
        return results.size() > 0
                && results.getClosestCollision().getContactNormal().dot(ray.getDirection()) > 0f;
    }

    /**
     * Removes the water from the current framebuffer, which needs a stencil
     * buffer.
     *
     * @param renderManager for rendering (not null)
     * @param camera the camera that the surface was drawn with (not null)
     */
    void remove(RenderManager renderManager, Camera camera) {
        boolean cleared = false;
        for (Geometry volume : visible) {
            int planeState = camera.getPlaneState();
            camera.setPlaneState(0);
            boolean inView = camera.contains(volume.getWorldBound()) != Camera.FrustumIntersect.Outside;
            camera.setPlaneState(planeState);
            if (inView) {
                if (!cleared) {
                    renderManager.getRenderer().clearBuffers(false, false, true);
                    cleared = true;
                }
                renderManager.setWorldMatrix(volume.getWorldMatrix());
                countMaterial.render(volume, renderManager);
            }
        }
        if (cleared) {
            removeMaterial.render(fullscreen, renderManager);
        }
    }
}
