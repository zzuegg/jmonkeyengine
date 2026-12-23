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
package org.jmonkeyengine.quality;

import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.vegetation.GrassTuft;
import com.jme3.terrain.vegetation.ImpostorBaker;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.terrain.vegetation.VegetationType;
import com.jme3.texture.Texture;

/**
 * Grass and trees on a TerrainQuad, seen by a camera that walks through them and turns, so that the
 * plants change between all of their levels of detail. It is not in the list of {@link Scenes}
 * because the released engine cannot draw it: select it by the name of its class.
 */
public class VegetationScene implements QualityScene {

    private Vegetation vegetation;

    @Override
    public void init(SceneContext context) {
        AssetManager assetManager = context.getAssetManager();
        Camera camera = context.getCamera();
        camera.setFrustumPerspective(60f, camera.getWidth() / (float) camera.getHeight(), 0.2f, 1000f);
        context.getViewPort().setBackgroundColor(new ColorRGBA(0.35f, 0.55f, 0.85f, 1f));

        Node scene = context.getRootNode();
        TerrainQuad terrain = createTerrain(assetManager);
        scene.attachChild(terrain);
        DirectionalLight sun = new DirectionalLight(
                new Vector3f(-0.7f, -0.55f, 0.45f).normalizeLocal(), new ColorRGBA(3f, 2.8f, 2.4f, 1f));
        scene.addLight(sun);
        Spatial sky = assetManager.loadModel("Scenes/defaultProbe.j3o");
        LightProbe probe = (LightProbe) sky.getLocalLightList().get(0);
        probe.getArea().setRadius(10000f);
        scene.addLight(probe);
        scene.addLight(new AmbientLight(new ColorRGBA(0.4f, 0.4f, 0.4f, 1f)));
        FrameGraph graph = new FrameGraph(assetManager);
        CascadedSunShadows shadows = new CascadedSunShadows(sun);
        shadows.setDistance(150f);
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        context.getViewPort().setPipeline(graph);

        vegetation = new Vegetation("vegetation", assetManager, terrain);
        GrassTuft tuft = new GrassTuft();
        VegetationType grass = new VegetationType("grass");
        grass.addModel(tuft.create(assetManager, 3), 12f);
        grass.addModel(tuft.create(assetManager, 1), 50f);
        grass.setDensity(5f);
        grass.setAlignment(VegetationType.Alignment.Shear);
        grass.setShadowMode(ShadowMode.Receive);
        vegetation.addType(grass);

        Spatial tree = assetManager.loadModel("Models/Tree/Tree.mesh.j3o");
        VegetationType trees = new VegetationType("trees");
        trees.addModel(tree, 35f);
        trees.setImpostor(new ImpostorBaker(assetManager).bake(context.getApplication().getRenderManager(), tree), 400f);
        trees.setDensity(0.012f);
        vegetation.addType(trees);
        vegetation.setCamera(camera);
        // The tools draw the same moment in several ways, so nothing may take time to appear.
        vegetation.setExecutor(Runnable::run);
        vegetation.setFadeTime(0f);
        scene.attachChild(vegetation);
        scene.updateGeometricState();
        update(context, 0f);
        vegetation.loadNow();
    }

    private static TerrainQuad createTerrain(AssetManager assetManager) {
        int size = 257;
        float[] heights = new float[size * size];
        for (int i = 0; i < heights.length; i++) {
            int x = i % size - size / 2;
            int z = i / size - size / 2;
            heights[i] = 4f * FastMath.sin(0.03f * x) * FastMath.cos(0.025f * z) + 0.0004f * (x * x + z * z);
        }
        TerrainQuad terrain = new TerrainQuad("terrain", 65, size, heights);
        Material material = new Material(assetManager, "Common/MatDefs/Terrain/PBRTerrain.j3md");
        Texture ground = assetManager.loadTexture("Textures/Terrain/PBR/Ground037_1K_Color.png");
        ground.setWrap(Texture.WrapMode.Repeat);
        ground.setAnisotropicFilter(8);
        material.setTexture("AlbedoMap_0", ground);
        material.setFloat("AlbedoMap_0_scale", 64f);
        material.setFloat("Roughness_0", 1f);
        material.setFloat("Metallic_0", 0f);
        terrain.setMaterial(material);
        terrain.setLocalScale(2f, 1f, 2f);
        terrain.setShadowMode(ShadowMode.CastAndReceive);
        return terrain;
    }

    @Override
    public void update(SceneContext context, float time) {
        // The speed of a runner
        float x = -4f * time;
        float z = 6f * time;
        float height = 1.8f + 4f * FastMath.sin(0.015f * x) * FastMath.cos(0.0125f * z)
                + 0.0001f * (x * x + z * z);
        context.getCamera().setLocation(new Vector3f(x, height, z));
        context.getCamera().setRotation(new Quaternion().fromAngles(0.05f, -0.6f + 0.2f * time, 0f));
    }
}
