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
package com.jme3.shadow;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.system.NullRenderer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that instances outside the view are drawn into the shadow maps.
 */
public class InstancedShadowTest {

    @Test
    public void testInstanceOutsideViewCastsShadow() {
        AssetManager assetManager = new DesktopAssetManager(true);
        RenderManager renderManager = new RenderManager(new NullRenderer());
        Camera camera = new Camera(64, 64);
        camera.setFrustumPerspective(45f, 1f, 1f, 50f);
        camera.setLocation(new Vector3f(0f, 2f, 10f));
        camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);

        Node root = new Node("root");
        Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        Geometry ground = new Geometry("ground", new Box(30f, 0.1f, 30f));
        ground.setMaterial(material);
        ground.setShadowMode(ShadowMode.Receive);
        root.attachChild(ground);

        Material instancedMaterial = material.clone();
        instancedMaterial.setBoolean("UseInstancing", true);
        InstancedNode instancedNode = new InstancedNode("casters");
        Box box = new Box(0.5f, 0.5f, 0.5f);
        // The first box is in the view. The shadow of the second one falls into
        // the view. The last one is far away from both.
        for (float x : new float[]{0f, 10f, 500f}) {
            Geometry caster = new Geometry("caster", box);
            caster.setMaterial(instancedMaterial);
            caster.setLocalTranslation(x, x == 0f ? 0.5f : 10f, 0f);
            instancedNode.attachChild(caster);
        }
        instancedNode.instance();
        instancedNode.setShadowMode(ShadowMode.Cast);
        root.attachChild(instancedNode);

        InstancedGeometry instances = null;
        for (Spatial child : instancedNode.getChildren()) {
            if (child instanceof InstancedGeometry) {
                instances = (InstancedGeometry) child;
            }
        }
        Assertions.assertNotNull(instances);

        int[] visible = new int[1];
        InstancedGeometry finalInstances = instances;
        DirectionalLightShadowRenderer shadows = new DirectionalLightShadowRenderer(assetManager, 64, 1) {
            @Override
            protected void renderShadowMap(int shadowMapIndex) {
                super.renderShadowMap(shadowMapIndex);
                visible[0] = finalInstances.getNumVisibleInstances();
            }
        };
        shadows.setLight(new DirectionalLight(new Vector3f(-1f, -1f, 0f).normalizeLocal()));

        ViewPort viewPort = renderManager.createMainView("view", camera);
        viewPort.attachScene(root);
        viewPort.addProcessor(shadows);
        root.updateLogicalState(0f);
        root.updateGeometricState();
        renderManager.renderViewPort(viewPort, 0f);

        Assertions.assertEquals(2, visible[0]);
        Assertions.assertEquals(1, instances.getNumVisibleInstances());
    }
}
