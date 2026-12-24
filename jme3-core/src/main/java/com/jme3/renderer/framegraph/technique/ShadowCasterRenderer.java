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
package com.jme3.renderer.framegraph.technique;

import com.jme3.asset.AssetManager;
import com.jme3.light.LightList;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.material.Technique;
import com.jme3.material.TechniqueDef;
import com.jme3.math.Matrix4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.OpaqueComparator;
import com.jme3.scene.Geometry;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.texture.Texture;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Draws the depth of objects into parts of a shadow map. The view ports of the cameras
 * select which.
 */
final class ShadowCasterRenderer {

    static final String CASTER_TECHNIQUE = "PreShadow";

    private final RenderState casterState = new RenderState();
    private final LightList noLights = new LightList(new Geometry("Shadow casters"));
    private final Set<InstancedGeometry> instances = new HashSet<>();
    private final Material fillMaterial;
    /** For materials without a technique for shadow maps. */
    private final Material otherCasterMaterial;
    /** Draws objects together, or null if the hardware can't do it. */
    private final ShadowCasterBatches batches;
    /** The objects that need their own material. */
    private final GeometryList others = new GeometryList(new OpaqueComparator());
    private PassContext context;
    private RenderManager renderManager;
    private RenderState forcedState;

    ShadowCasterRenderer(AssetManager assetManager, Renderer renderer) {
        // Thin objects need both sides. The shaders compare with the plane of the surface,
        // so that no offset is needed.
        casterState.setFaceCullMode(RenderState.FaceCullMode.Off);
        casterState.setColorWrite(false);
        casterState.setDepthTest(true);
        casterState.setDepthWrite(true);
        otherCasterMaterial = new Material(assetManager, "Common/MatDefs/Shadow/PreShadow.j3md");
        batches = renderer.getCaps().contains(Caps.MeshInstancing)
                ? new ShadowCasterBatches(assetManager) : null;
        fillMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/ShadowMapFill.j3md");
        RenderState state = fillMaterial.getAdditionalRenderState();
        state.setColorWrite(false);
        state.setDepthTest(true);
        state.setDepthWrite(true);
        state.setDepthFunc(RenderState.TestFunction.Always);
    }

    /**
     * Starts drawing in a pass. Call {@link #end()} in any case.
     */
    void begin(PassContext context) {
        this.context = context;
        renderManager = context.getRenderManager();
        forcedState = renderManager.getForcedRenderState();
        if (batches != null) {
            batches.begin();
        }
    }

    /**
     * Replaces what is in the view port of a camera.
     *
     * @param background what to draw the objects on, or null for an empty map
     */
    void render(Camera camera, GeometryList casters, Texture background) {
        if (background != null) {
            fillMaterial.setTexture("Background", background);
        } else {
            fillMaterial.clearParam("Background");
        }
        renderManager.setCamera(camera, false);
        context.drawFullscreen(fillMaterial);
        renderManager.setForcedRenderState(casterState);
        renderCasters(casters, camera);
        renderManager.setForcedRenderState(forcedState);
    }

    void end() {
        renderManager.setForcedRenderState(forcedState);
        // The view shows other instances than the shadow maps.
        for (InstancedGeometry geometry : instances) {
            geometry.updateInstances(context.getViewPort().getCamera());
        }
        instances.clear();
        context = null;
    }

    /**
     * Draws the depth of objects. RenderManager.renderGeometry() can't be used, because it
     * prefers the render state of the PreShadow techniques. They push the depth back so far
     * that objects would lose the contact with their shadows.
     */
    private void renderCasters(GeometryList all, Camera camera) {
        Predicate<Geometry> filter = renderManager.getRenderFilter();
        GeometryList casters = others;
        casters.clear();
        for (int i = 0; i < all.size(); i++) {
            Geometry geometry = all.get(i);
            if ((filter == null || filter.test(geometry)) && (batches == null || !batches.add(geometry))) {
                casters.add(geometry);
            }
        }
        if (batches != null) {
            batches.draw(renderManager);
        }
        updateInstances(casters, camera);
        resetDistances(casters);
        casters.setCamera(camera);
        casters.sort();
        // The queues of the view sort by the distance to its own camera.
        resetDistances(casters);
        for (int i = 0; i < casters.size(); i++) {
            Geometry geometry = casters.get(i);
            renderManager.setWorldMatrix(geometry.isIgnoreTransform()
                    ? Matrix4f.IDENTITY : geometry.getWorldMatrix());
            Material material = geometry.getMaterial();
            noLights.clear();
            if (material.getMaterialDef().getTechniqueDefs(CASTER_TECHNIQUE) == null) {
                otherCasterMaterial.render(geometry, noLights, renderManager);
                continue;
            }
            Technique active = material.getActiveTechnique();
            String previous = active == null ? TechniqueDef.DEFAULT_TECHNIQUE_NAME : active.getDef().getName();
            material.selectTechnique(CASTER_TECHNIQUE, renderManager);
            try {
                material.render(geometry, noLights, renderManager);
            } finally {
                material.selectTechnique(previous, renderManager);
            }
        }
        casters.clear();
    }

    private static void resetDistances(GeometryList list) {
        for (int i = 0; i < list.size(); i++) {
            list.get(i).queueDistance = Float.NEGATIVE_INFINITY;
        }
    }

    /**
     * An InstancedNode keeps only the instances that a camera shows, so choose them again.
     * Without a culling function they still have to be updated if the view does not show
     * the node.
     */
    private void updateInstances(GeometryList casters, Camera camera) {
        for (int i = 0; i < casters.size(); i++) {
            Geometry geometry = casters.get(i);
            if (geometry instanceof InstancedGeometry && geometry.getParent() instanceof InstancedNode) {
                ((InstancedGeometry) geometry).updateInstances(camera);
                instances.add((InstancedGeometry) geometry);
            }
        }
    }
}
