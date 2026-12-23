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
package org.jmonkeyengine.screenshottests.framegraph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.shader.VarType;
import com.jme3.terrain.streaming.HeightMapTileSource;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.terrain.vegetation.GrassTuft;
import com.jme3.terrain.vegetation.ImpostorBaker;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.terrain.vegetation.VegetationGround;
import com.jme3.terrain.vegetation.VegetationType;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.TextureArray;
import com.jme3.texture.image.ColorSpace;
import com.jme3.texture.image.ImageRaster;
import com.jme3.util.BufferUtils;
import com.jme3.util.SkyFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.testframework.ShaderLanguage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Terrain and plants must look the same with deferred lighting as with forward lighting. There
 * are no reference images.
 */
@Tag("integration")
class TestDeferredTerrain {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    private static final int COLUMNS = 6;

    private FrameGraph graph;
    private AssetManager assets;
    private Node root;
    private int tiles;
    /** Shows three layers next to each other, with soft edges. */
    private Texture2D layers;

    /** Tells which objects go into the G-buffer. */
    private static class Acceptance extends GBufferObjects {
        Acceptance(SimpleApplication app) {
            update(app.getViewPort(), app.getRenderManager());
        }

        @Override
        protected boolean accepts(Geometry geometry) {
            return super.accepts(geometry);
        }
    }

    private void addLights(SimpleApplication app) {
        assets = app.getAssetManager();
        root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-1f, -1f, -1.5f).normalizeLocal(), ColorRGBA.White.mult(1.5f)));
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.6f)));
        root.addLight(((Node) assets.loadModel("Scenes/defaultProbe.j3o")).getLocalLightList().get(0));
        root.addLight(new PointLight(new Vector3f(-3f, 1.5f, 1f), new ColorRGBA(20f, 4f, 2f, 1f), 5f));
        root.addLight(new PointLight(new Vector3f(3f, 1f, -1f), new ColorRGBA(2f, 5f, 20f, 1f), 4f));
        root.addLight(new SpotLight(new Vector3f(0f, 4f, 2f), new Vector3f(0.2f, -1f, -0.3f).normalizeLocal(), 9f,
                new ColorRGBA(3f, 28f, 10f, 1f), 0.2f, 0.45f));
        root.attachChild(SkyFactory.createSky(assets, "Textures/Sky/Path.hdr", SkyFactory.EnvMapType.EquirectMap));
        Image image = new Image(Image.Format.RGBA8, 64, 64, BufferUtils.createByteBuffer(64 * 64 * 4), null,
                ColorSpace.Linear);
        ImageRaster raster = ImageRaster.create(image);
        ColorRGBA[] colors = {ColorRGBA.Red, ColorRGBA.Green, ColorRGBA.Blue};
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                float layer = FastMath.clamp(x / 16f - 1f, 0f, 2f);
                int first = Math.min((int) layer, 1);
                raster.setPixel(x, y, new ColorRGBA().interpolateLocal(colors[first], colors[first + 1], layer - first));
            }
        }
        layers = new Texture2D(image);
        graph = new FrameGraph(assets);
        app.getViewPort().setPipeline(graph);
        app.getRenderManager().setSinglePassLightBatchSize(16);
        app.getCamera().setLocation(new Vector3f(0f, 5f, 5.5f));
        app.getCamera().lookAt(new Vector3f(0f, 0f, 0.4f), Vector3f.UNIT_Y);
    }

    private Texture load(String name) {
        Texture texture = assets.loadTexture(name);
        texture.setWrap(Texture.WrapMode.Repeat);
        texture.setMinFilter(Texture.MinFilter.Trilinear);
        return texture;
    }

    private TextureArray loadArray(String... names) {
        List<Image> images = new ArrayList<>();
        for (String name : names) {
            images.add(load("Textures/Terrain/PBR/" + name + ".png").getImage());
        }
        TextureArray array = new TextureArray(images);
        array.setWrap(Texture.WrapMode.Repeat);
        array.setMinFilter(Texture.MinFilter.Trilinear);
        return array;
    }

    /** Adds a tilted piece of ground with a new material. */
    private Material addTile(String definition) {
        Material material = new Material(assets, "Common/MatDefs/Terrain/" + definition + ".j3md");
        material.setTexture("AlphaMap", layers);
        // Deferred lighting also smooths the reflections of light probes.
        material.setBoolean("UseSpecularAA", false);
        Geometry tile = new Geometry("Tile", new Box(0.7f, 0.1f, 0.7f));
        tile.setMaterial(material);
        tile.rotate(0.2f * (tiles % 3 - 1), 0f, 0.15f * (tiles % 2));
        TestDeferredLighting.place(root, tile, tiles % COLUMNS * 1.5f - 3.75f, 0f, tiles / COLUMNS * 1.5f - 1.5f);
        tiles++;
        return material;
    }

    private Material addPbrTile() {
        Material material = addTile("PBRTerrain");
        setLayers(material);
        return material;
    }

    private void setLayers(Material material) {
        String[] names = {"Rock2/rock", "splat/grass", "BrickWall/BrickWall"};
        for (int i = 0; i < names.length; i++) {
            material.setTexture("AlbedoMap_" + i, load("Textures/Terrain/" + names[i] + ".jpg"));
            material.setFloat("AlbedoMap_" + i + "_scale", 1f + 0.5f * i);
            material.setFloat("Roughness_" + i, 0.3f + 0.2f * i);
            material.setFloat("Metallic_" + i, 0.3f * i);
        }
        material.setTexture("NormalMap_2", load("Textures/Terrain/BrickWall/BrickWall_normal.jpg"));
    }

    private Material addAdvancedTile() {
        Material material = addTile("AdvancedPBRTerrain");
        material.setParam("AlbedoTextureArray", VarType.TextureArray,
                loadArray("Rock035_1K_Color", "Tiles083_1K_Color", "Gravel015_1K_Color"));
        material.setParam("NormalParallaxTextureArray", VarType.TextureArray,
                loadArray("Rock035_1K_Normal", "Tiles083_1K_Normal", "Gravel015_1K_Normal"));
        material.setParam("MetallicRoughnessAoEiTextureArray", VarType.TextureArray,
                loadArray("Rock035_PackedMetallicRoughnessMap", "Tiles083_PackedMetallicRoughnessMap",
                        "Gravel_015_PackedMetallicRoughnessMap"));
        for (int i = 0; i < 3; i++) {
            material.setInt("AlbedoMap_" + i, i);
            material.setInt("NormalMap_" + i, i);
            material.setInt("MetallicRoughnessMap_" + i, i);
            material.setFloat("Roughness_" + i, 0.8f);
            material.setFloat("Metallic_" + i, 0.2f);
        }
        return material;
    }

    private void addTiles() {
        addPbrTile();
        addPbrTile().setBoolean("useTriPlanarMapping", true);
        addPbrTile().setBoolean("HideTiling", true);
        addPbrTile().setColor("EmissiveColor_1", new ColorRGBA(0.1f, 0.4f, 0.8f, 0.5f));
        addPbrTile().setBoolean("UseFirstLayerAsTransparency", true);
        Material splat = addPbrTile();
        splat.setTexture("AfflictionAlphaMap", load("Textures/Terrain/splat/alpha1.png"));
        splat.setInt("AfflictionSplatScale", 1);
        splat.setTexture("SplatAlbedoMap", load("Textures/Terrain/BrickWall/BrickWall.jpg"));
        splat.setTexture("SplatNormalMap", load("Textures/Terrain/BrickWall/BrickWall_normal.jpg"));
        splat.setTexture("SplatEmissiveMap", load("Textures/Terrain/splat/grass.jpg"));
        splat.setColor("AfflictionEmissiveColor", new ColorRGBA(0.3f, 0.1f, 0.4f, 1));
        splat.setFloat("SplatNoiseVar", 0.8f);

        addAdvancedTile();
        addAdvancedTile().setBoolean("useTriPlanarMapping", true);
        addAdvancedTile().setBoolean("UseFirstLayerAsTransparency", true);
        addAdvancedTile().setColor("EmissiveColor_1", new ColorRGBA(0.1f, 0.4f, 0.8f, 0.7f));
    }

    /** Terrain that the G-buffer cannot hold. */
    private List<Material> addForwardTiles() {
        List<Material> materials = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Material fog = i == 0 ? addPbrTile() : addAdvancedTile();
            fog.setBoolean("UseFog", true);
            fog.setColor("FogColor", ColorRGBA.White);
            fog.setVector2("LinearFog", new Vector2f(1f, 20f));
            Material indoors = i == 0 ? addPbrTile() : addAdvancedTile();
            indoors.setFloat("StaticSunExposure", 0.2f);
            materials.add(fog);
            materials.add(indoors);
        }
        return materials;
    }

    private void compare(String name, boolean slang, Consumer<SimpleApplication> scene,
            Consumer<SimpleApplication> check) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        // It takes some frames until streamed terrain is there.
        for (int i = 0; i < 5; i++) {
            steps.add(app -> graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting()));
        }
        steps.add(app -> {
            check.accept(app);
            graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        });
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            if (!slang) {
                ShaderLanguage.useGlsl(app);
            } else {
                Assumptions.assumeTrue(ShaderLanguage.hasSlang(app));
            }
            addLights(app);
            scene.accept(app);
        }, steps);
        String picture = name + (slang ? "-slang" : "-glsl");
        frames.get(4).save("lighting-" + picture + "-forward", 0.6f);
        frames.get(5).save("lighting-" + picture + "-deferred", 0.6f);
        StringBuilder problems = new StringBuilder();
        TestDeferredLighting.compare(picture, frames.get(4), frames.get(5), 0.005, problems);
        assertTrue(problems.length() == 0, problems.toString());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void terrainLooksLikeForwardLighting(boolean slang) throws Exception {
        List<Material> forward = new ArrayList<>();
        compare("terrain", slang, app -> {
            addTiles();
            forward.addAll(addForwardTiles());
        }, app -> {
            Acceptance acceptance = new Acceptance(app);
            for (Spatial spatial : root.getChildren()) {
                if (spatial.getName().equals("Tile")) {
                    Geometry tile = (Geometry) spatial;
                    assertEquals(!forward.contains(tile.getMaterial()), acceptance.accepts(tile));
                }
            }
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void streamedTerrainLooksLikeForwardLighting(boolean slang) throws Exception {
        compare("streamed-terrain", slang, app -> {
            int size = 129;
            float[] heights = new float[size * size];
            for (int i = 0; i < heights.length; i++) {
                heights[i] = (float) (2 * Math.sin(i % size * 0.2) * Math.cos(i / size * 0.15));
            }
            StreamingTerrain terrain = new StreamingTerrain("Terrain", new HeightMapTileSource(heights, 32));
            terrain.setExecutor(Runnable::run);
            terrain.setMaxUploadsPerFrame(1000);
            terrain.setLodFadeTime(0f);
            terrain.setCamera(app.getCamera());
            Material material = new Material(assets, "Common/MatDefs/Terrain/PBRTerrain.j3md");
            material.setTexture("AlphaMap", layers);
            material.setBoolean("UseSpecularAA", false);
            setLayers(material);
            for (int i = 0; i < 3; i++) {
                material.setFloat("AlbedoMap_" + i + "_scale", 16f);
            }
            terrain.setMaterial(material);
            root.attachChild(terrain);
        }, app -> {
            Acceptance acceptance = new Acceptance(app);
            root.getChild("Terrain").depthFirstTraversal(spatial ->
                    assertTrue(!(spatial instanceof Geometry) || acceptance.accepts((Geometry) spatial)));
        });
    }

    /** Rocks, leaves, grass and flat trees. */
    private Vegetation createPlants(SimpleApplication app, ColorRGBA translucency) {
        Vegetation vegetation = new Vegetation("Plants", assets, new VegetationGround() {
            @Override
            public float getSampleDistance() {
                return 0.5f;
            }

            @Override
            public Reader createReader() {
                return (x, z) -> Math.abs(x) < 4 && Math.abs(z) < 3 ? 0f : Float.NaN;
            }
        });
        Geometry rock = TestDeferredLighting.pbr(assets, TestDeferredLighting.ball(),
                new ColorRGBA(0.5f, 0.45f, 0.4f, 1f), 0f, 0.6f);
        Geometry leaf = TestDeferredLighting.pbr(assets, new Geometry("Leaf", new Quad(0.9f, 0.9f)),
                ColorRGBA.White, 0f, 0.6f);
        leaf.getMaterial().setTexture("BaseColorMap", assets.loadTexture("Interface/Logo/Monkey.png"));
        leaf.getMaterial().setFloat("AlphaDiscardThreshold", 0.5f);
        leaf.rotate(-0.4f, 0f, 0f);
        Node bush = new Node("Bush");
        bush.attachChild(leaf);
        Node metalBush = (Node) bush.deepClone();
        metalBush.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                ((Geometry) spatial).getMaterial().setFloat("Metallic", 1f);
            }
        });
        Spatial tree = assets.loadModel("Models/Tree/Tree.mesh.j3o");
        tree.setLocalScale(0.4f);
        ImpostorBaker baker = new ImpostorBaker(assets);
        List<VegetationType> types = List.of(new VegetationType("Rocks"), new VegetationType("Bushes"),
                new VegetationType("Grass"), new VegetationType("Trees"), new VegetationType("Metal"));
        types.get(0).addModel(rock, 50f);
        types.get(1).addModel(bush, 50f);
        types.get(2).addModel(new GrassTuft().create(assets, 3), 50f);
        types.get(3).setImpostor(baker.bake(app.getRenderManager(), tree), 50f);
        types.get(4).addModel(metalBush, 50f);
        types.get(4).setDensity(1f);
        types.get(0).setDensity(1f);
        types.get(1).setDensity(1f);
        types.get(2).setDensity(20f);
        types.get(3).setDensity(0.15f);
        for (VegetationType type : types) {
            type.setTranslucency(translucency);
            type.setColorVariation(0.3f);
            // They must not move between two pictures.
            type.setWindResponse(0f, 0f, 0f);
            vegetation.addType(type);
        }
        vegetation.setCamera(app.getCamera());
        vegetation.setExecutor(Runnable::run);
        vegetation.setFadeTime(0f);
        root.attachChild(vegetation);
        root.updateGeometricState();
        vegetation.updateLogicalState(0f);
        vegetation.loadNow();
        TestDeferredLighting.smoothHighlights(vegetation, false);
        return vegetation;
    }

    /** Light that shines through leaves does not fit into the G-buffer. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void plantsLookLikeForwardLighting(boolean translucent) throws Exception {
        compare(translucent ? "translucent-plants" : "plants", false, app -> {
            Geometry floor = TestDeferredLighting.pbr(assets, new Geometry("Floor", new Box(8f, 0.1f, 6f)),
                    ColorRGBA.Gray, 0f, 0.6f);
            floor.getMaterial().setBoolean("UseSpecularAA", false);
            TestDeferredLighting.place(root, floor, 0f, -0.1f, 0f);
            createPlants(app, translucent ? new ColorRGBA(0.8f, 1f, 0.35f, 1f) : ColorRGBA.BlackNoAlpha);
        }, app -> {
            Acceptance acceptance = new Acceptance(app);
            List<String> deferred = new ArrayList<>();
            root.getChild("Plants").depthFirstTraversal(spatial -> {
                if (spatial instanceof Geometry && acceptance.accepts((Geometry) spatial)) {
                    String type = spatial.getParent().getName();
                    if (!deferred.contains(type)) {
                        deferred.add(type);
                    }
                }
            });
            deferred.sort(null);
            assertEquals(translucent ? List.of("Rocks") : List.of("Bushes", "Grass", "Metal", "Rocks", "Trees"), deferred);
        });
    }
}
