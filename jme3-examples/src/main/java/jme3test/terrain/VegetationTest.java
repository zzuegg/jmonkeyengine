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
package jme3test.terrain;

import com.jme3.app.SimpleApplication;
import com.jme3.atmosphere.AerialPerspectiveFilter;
import com.jme3.atmosphere.AtmosphereState;
import com.jme3.environment.EnvironmentProbeControl;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.ToneMapFilter;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.shape.Sphere;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.shadow.EdgeFilteringMode;
import com.jme3.terrain.streaming.NoiseTileSource;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.terrain.vegetation.GrassTuft;
import com.jme3.terrain.vegetation.Impostor;
import com.jme3.terrain.vegetation.ImpostorBaker;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.terrain.vegetation.VegetationType;
import com.jme3.texture.Texture;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;

/**
 * Demonstrates grass, reeds, rocks and a forest on an endless terrain. Trees turn into flat
 * images in the distance.
 */
public class VegetationTest extends SimpleApplication {

    private static final float DEGREES = FastMath.DEG_TO_RAD;

    private StreamingTerrain terrain;
    private Vegetation vegetation;

    public static void main(String[] args) {
        new VegetationTest().start();
    }

    @Override
    public void simpleInitApp() {
        flyCam.setMoveSpeed(20f);
        cam.setFrustumPerspective(60f, (float) cam.getWidth() / cam.getHeight(), 0.2f, 4000f);

        terrain = new StreamingTerrain("terrain", new NoiseTileSource(128, 5, 3, 900f, 160f));
        terrain.setMaterial(createGroundMaterial());
        terrain.setTextureRepeat(128f);
        terrain.setCamera(cam);
        terrain.setShadowMode(ShadowMode.CastAndReceive);
        rootNode.attachChild(terrain);

        vegetation = new Vegetation("vegetation", assetManager, terrain);
        vegetation.addType(createGrass());
        vegetation.addType(createReeds());
        vegetation.addType(createPines());
        vegetation.addType(createTrees());
        vegetation.addType(createRocks());
        vegetation.setCamera(cam);
        rootNode.attachChild(vegetation);

        DirectionalLight sun = new DirectionalLight();
        rootNode.addLight(sun);
        AtmosphereState sky = new AtmosphereState(assetManager, sun);
        EnvironmentProbeControl probe = new EnvironmentProbeControl(assetManager, 64);
        rootNode.addControl(probe);
        sky.setSkyProbe(probe);
        sky.setSunAngles(-60f * DEGREES, 32f * DEGREES);
        sky.getAtmosphere().getParameters().setHaze(4f);
        stateManager.attach(sky);

        DirectionalLightShadowRenderer shadows
                = new DirectionalLightShadowRenderer(assetManager, 2048, 4);
        shadows.setLight(sun);
        shadows.setShadowZExtend(300f);
        shadows.setShadowZFadeLength(50f);
        shadows.setShadowIntensity(0.65f);
        shadows.setEdgeFilteringMode(EdgeFilteringMode.PCF4);
        viewPort.addProcessor(shadows);

        FilterPostProcessor postProcessor = new FilterPostProcessor(assetManager);
        postProcessor.addFilter(new AerialPerspectiveFilter(sky.getAtmosphere()));
        postProcessor.addFilter(new ToneMapFilter(new Vector3f(11.2f, 11.2f, 11.2f)));
        viewPort.addProcessor(postProcessor);

        cam.setLocation(new Vector3f(0f, 60f, 0f));
        cam.lookAtDirection(new Vector3f(0.3f, -0.05f, 1f), Vector3f.UNIT_Y);
    }

    private Material createGroundMaterial() {
        Material material = new Material(assetManager, "Common/MatDefs/Terrain/PBRTerrain.j3md");
        Texture color = assetManager.loadTexture("Textures/Terrain/PBR/Ground037_1K_Color.png");
        color.setWrap(Texture.WrapMode.Repeat);
        color.setAnisotropicFilter(8);
        material.setTexture("AlbedoMap_0", color);
        material.setFloat("AlbedoMap_0_scale", 32f);
        Texture normals = assetManager.loadTexture("Textures/Terrain/PBR/Ground037_1K_Normal.png");
        normals.setWrap(Texture.WrapMode.Repeat);
        normals.setAnisotropicFilter(8);
        material.setTexture("NormalMap_0", normals);
        material.setBoolean("HideTiling", true);
        material.setFloat("Roughness_0", 1f);
        material.setFloat("Metallic_0", 0f);
        return material;
    }

    private VegetationType createGrass() {
        GrassTuft tuft = new GrassTuft();
        tuft.setNumBlades(48);
        tuft.setSize(0.45f, 0.42f, 0.016f);
        tuft.setColors(new ColorRGBA(0.1f, 0.11f, 0.03f, 1f),
                new ColorRGBA(0.27f, 0.29f, 0.07f, 1f));
        VegetationType grass = new VegetationType("grass");
        grass.addModel(tuft.create(assetManager, 3), 15f);
        grass.addModel(tuft.create(assetManager, 1), 90f);
        grass.setDensity(6f);
        grass.setAlignment(VegetationType.Alignment.Shear);
        grass.setSlopeRange(0f, 42f * DEGREES, 10f * DEGREES);
        grass.setThinningStart(0.12f);
        grass.setWindResponse(0.35f, 0f, 0f);
        grass.setScale(0.5f, 1.3f);
        grass.setShadowMode(ShadowMode.Receive);
        return grass;
    }

    private VegetationType createReeds() {
        GrassTuft tuft = new GrassTuft();
        tuft.setNumBlades(30);
        tuft.setSize(0.3f, 1.1f, 0.012f);
        tuft.setCurvature(0.35f);
        tuft.setColors(new ColorRGBA(0.06f, 0.07f, 0.02f, 1f),
                new ColorRGBA(0.5f, 0.38f, 0.18f, 1f));
        VegetationType reeds = new VegetationType("reeds");
        reeds.addModel(tuft.create(assetManager, 4), 20f);
        reeds.addModel(tuft.create(assetManager, 2), 110f);
        reeds.setDensity(1.2f);
        reeds.setPatches(14f, 0.25f);
        reeds.setAlignment(VegetationType.Alignment.Shear);
        reeds.setSlopeRange(0f, 30f * DEGREES, 5f * DEGREES);
        reeds.setThinningStart(0.2f);
        reeds.setWindResponse(0.3f, 0f, 0f);
        reeds.setShadowMode(ShadowMode.Receive);
        return reeds;
    }

    private VegetationType createPines() {
        Texture needles = PineFactory.createNeedles();
        Spatial pine = PineFactory.createPine(assetManager, needles, 170);
        VegetationType pines = new VegetationType("pines");
        pines.addModel(pine, 45f);
        pines.addModel(PineFactory.createPine(assetManager, needles, 90), 110f);
        // A game would load the finished impostor with the asset manager.
        pines.setImpostor(new ImpostorBaker(assetManager).bake(renderManager, pine), 2000f);
        pines.setDensity(0.04f);
        pines.setPatches(140f, 0.5f);
        pines.setSlopeRange(0f, 38f * DEGREES, 10f * DEGREES);
        pines.setScale(0.6f, 1.5f);
        pines.setWindResponse(0.04f, 0.4f, 0.3f);
        pines.setColorVariation(0.3f);
        return pines;
    }

    private VegetationType createTrees() {
        Spatial tree = assetManager.loadModel("Models/Tree/Tree.mesh.j3o");
        VegetationType trees = new VegetationType("trees");
        trees.addModel(tree, 80f);
        trees.setImpostor(new ImpostorBaker(assetManager).bake(renderManager, tree), 1200f);
        trees.setDensity(0.006f);
        trees.setPatches(90f, 0.4f);
        trees.setSlopeRange(0f, 30f * DEGREES, 10f * DEGREES);
        trees.setScale(0.8f, 1.6f);
        trees.setSinkDepth(0.1f);
        return trees;
    }

    private VegetationType createRocks() {
        VegetationType rocks = new VegetationType("rocks");
        rocks.addModel(createRock(24), 40f);
        rocks.addModel(createRock(8), 250f);
        rocks.setDensity(0.01f);
        rocks.setPatches(60f, 0.35f);
        rocks.setScale(0.3f, 1.6f);
        rocks.setSinkDepth(0.3f);
        rocks.setAlignment(VegetationType.Alignment.Tilt);
        rocks.setWindResponse(0f, 0f, 0f);
        return rocks;
    }

    /**
     * Creates a boulder by moving the vertices of a sphere.
     */
    private Spatial createRock(int samples) {
        Mesh mesh = new Sphere(samples, samples, 1f);
        FloatBuffer positions = mesh.getFloatBuffer(Type.Position);
        for (int i = 0; i < positions.limit(); i += 3) {
            Vector3f p = new Vector3f(positions.get(i), positions.get(i + 1), positions.get(i + 2));
            float size = 1f + 0.18f * FastMath.sin(2.3f * p.x + 1f) * FastMath.cos(2.9f * p.y)
                    + 0.12f * FastMath.sin(4.1f * p.z + 2f * p.x) + 0.05f * FastMath.sin(9f * p.y + 7f * p.z);
            positions.put(i, p.x * size);
            positions.put(i + 1, p.y * size * 0.75f);
            positions.put(i + 2, p.z * size * 1.2f);
        }
        // Take the normals from the shape before it was moved, corrected for its proportions.
        FloatBuffer normals = mesh.getFloatBuffer(Type.Normal);
        for (int i = 0; i < normals.limit(); i += 3) {
            Vector3f n = new Vector3f(normals.get(i), normals.get(i + 1) / 0.75f, normals.get(i + 2) / 1.2f);
            BufferUtils.setInBuffer(n.normalizeLocal(), normals, i / 3);
        }
        Geometry rock = new Geometry("rock", mesh);
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        Texture color = assetManager.loadTexture("Textures/Terrain/PBR/Gravel015_1K_Color.png");
        color.setWrap(Texture.WrapMode.Repeat);
        mesh.scaleTextureCoordinates(new Vector2f(4f, 2f));
        material.setTexture("BaseColorMap", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 1f);
        rock.setMaterial(material);
        return rock;
    }

    @Override
    public void simpleUpdate(float tpf) {
        // Keep the camera above the ground, once the first tiles have arrived.
        Vector3f location = cam.getLocation();
        float ground = terrain.getHeight(new Vector2f(location.x, location.z));
        if (!Float.isNaN(ground) && location.y < ground + 1.7f) {
            cam.setLocation(location.setY(ground + 1.7f));
        }
    }
}
