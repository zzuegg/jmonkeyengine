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

import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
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
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.shape.Box;
import com.jme3.system.NullRenderer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the shadow of an animated model moves while the model itself is
 * outside the view.
 */
public class AnimatedShadowTest {

    @Test
    public void testAnimationOutsideView() {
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

        // The shadow of the model falls into the view.
        Mesh mesh = new Box(0.5f, 0.5f, 0.5f);
        int vertices = mesh.getVertexCount();
        float[] weights = new float[4 * vertices];
        for (int i = 0; i < vertices; i++) {
            weights[4 * i] = 1f;
        }
        mesh.setBuffer(Type.BoneIndex, 4, new byte[4 * vertices]);
        mesh.setBuffer(Type.BoneWeight, 4, weights);
        mesh.setMaxNumWeights(1);
        mesh.generateBindPose();
        Geometry body = new Geometry("body", mesh);
        body.setMaterial(material.clone());
        Joint joint = new Joint("joint");
        Armature armature = new Armature(new Joint[]{joint});
        armature.saveBindPose();
        SkinningControl skinning = new SkinningControl(armature);
        skinning.setHardwareSkinningPreferred(false);
        Node model = new Node("model");
        model.attachChild(body);
        model.addControl(skinning);
        model.setLocalTranslation(10f, 10f, 0f);
        model.setShadowMode(ShadowMode.Cast);
        root.attachChild(model);

        DirectionalLightShadowRenderer shadows = new DirectionalLightShadowRenderer(assetManager, 64, 1);
        shadows.setLight(new DirectionalLight(new Vector3f(-1f, -1f, 0f).normalizeLocal()));
        ViewPort viewPort = renderManager.createMainView("view", camera);
        viewPort.attachScene(root);
        viewPort.addProcessor(shadows);

        float before = mesh.getFloatBuffer(Type.Position).get(0);
        joint.setLocalTranslation(new Vector3f(0.25f, 0f, 0f));
        root.updateLogicalState(0f);
        root.updateGeometricState();
        renderManager.renderViewPort(viewPort, 0f);

        Assertions.assertEquals(before + 0.25f, mesh.getFloatBuffer(Type.Position).get(0), 1e-5f);
    }
}
