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
package org.jmonkeyengine.screenshottests.framegraph;

import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.decal.Decal;
import com.jme3.decal.DecalFilter;
import com.jme3.decal.DecalLayers;
import com.jme3.decal.DecalTechnique;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.shader.VarType;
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
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks decals against what can be calculated, so there are no reference images. Most tests look
 * straight down on a floor, where one unit is 32 pixels.
 */
@Tag("integration")
class TestDecals {

    private static final int SIZE = 256;
    private static final float UNIT = SIZE / 8f;
    private static final String EXAMPLE_ASSETS = "../../jme3-examples/src/main/resources";

    /** The ways to draw decals. */
    enum Path {
        DEFERRED, FORWARD,
        /** Something fills the G-buffer, but the lighting does not use it. */
        FORWARD_WITH_G_BUFFER,
        FILTER, FILTER_MSAA;

        void apply(SimpleApplication app, boolean decals) {
            AssetManager assets = app.getAssetManager();
            if (this == FILTER || this == FILTER_MSAA) {
                FilterPostProcessor processor = new FilterPostProcessor(assets);
                if (this == FILTER_MSAA) {
                    processor.setNumSamples(4);
                }
                processor.setFrameBufferFormat(Image.Format.RGBA16F);
                if (decals) {
                    processor.addFilter(new DecalFilter());
                }
                app.getViewPort().addProcessor(processor);
                return;
            }
            FrameGraph graph = new FrameGraph(assets);
            if (this == DEFERRED || this == FORWARD_WITH_G_BUFFER) {
                graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
            }
            if (this == DEFERRED) {
                graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
            } else {
                graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
            }
            if (decals) {
                graph.setTechnique(RenderSlots.DECALS, new DecalTechnique());
            }
            app.getViewPort().setPipeline(graph);
        }
    }

    private Node root;
    private Geometry floor;

    /** A floor from -4 to 4, seen from above, with negative Z at the top of the picture. */
    private Consumer<SimpleApplication> floor(Path path) {
        return app -> {
            root = app.getRootNode();
            root.addLight(new DirectionalLight(new Vector3f(0f, -1f, 0f), ColorRGBA.White.mult(3f)));
            floor = new Geometry("Floor", new Box(4f, 0.5f, 4f));
            floor.setMaterial(pbr(app.getAssetManager(), new ColorRGBA(0.5f, 0.5f, 0.5f, 1f), 0.9f));
            floor.setLocalTranslation(0f, -0.5f, 0f);
            root.attachChild(floor);
            app.getCamera().setParallelProjection(true);
            app.getCamera().setFrustum(1f, 20f, -4f, 4f, 4f, -4f);
            app.getCamera().setLocation(new Vector3f(0f, 10f, 0f));
            app.getCamera().lookAtDirection(new Vector3f(0f, -1f, 0f), new Vector3f(0f, 0f, -1f));
            path.apply(app, true);
        };
    }

    private static Material pbr(AssetManager assets, ColorRGBA color, float roughness) {
        Material material = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", roughness);
        return material;
    }

    private static Decal onFloor(Material material, float size, float x, float z) {
        Decal decal = new Decal("Decal", material, size, size, 1f);
        decal.placeOn(new Vector3f(x, 0f, z), Vector3f.UNIT_Y, 0f);
        return decal;
    }

    private static Texture2D texture(int width, int height, ColorRGBA... upperLeftFirst) {
        Image image = new Image(Image.Format.RGBA8, width, height,
                BufferUtils.createByteBuffer(width * height * 4), null, ColorSpace.Linear);
        ImageRaster raster = ImageRaster.create(image);
        int columns = upperLeftFirst.length > 1 ? 2 : 1;
        int rows = upperLeftFirst.length / columns;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                raster.setPixel(x, y, upperLeftFirst[(rows - 1 - y * rows / height) * columns + x * columns / width]);
            }
        }
        Texture2D texture = new Texture2D(image);
        texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        texture.setMagFilter(Texture.MagFilter.Bilinear);
        return texture;
    }

    /** Returns the color at a point of the floor. */
    private static ColorRGBA at(HdrRenderer.Frame frame, float x, float z) {
        int column = Math.round(SIZE / 2f + x * UNIT);
        int row = Math.round(SIZE / 2f - z * UNIT);
        return new ColorRGBA(frame.get(column, row, 0), frame.get(column, row, 1), frame.get(column, row, 2), 1f);
    }

    private static void assertColor(String message, ColorRGBA expected, ColorRGBA actual, float tolerance) {
        boolean same = Math.abs(expected.r - actual.r) <= tolerance && Math.abs(expected.g - actual.g) <= tolerance
                && Math.abs(expected.b - actual.b) <= tolerance;
        assertTrue(same, message + ": expected " + expected + " but was " + actual);
    }

    private static float largestDifference(HdrRenderer.Frame a, HdrRenderer.Frame b) {
        float largest = 0f;
        for (int i = 0; i < a.rgba.length; i++) {
            if (i % 4 != 3) {
                largest = Math.max(largest, Math.abs(a.rgba[i] - b.rgba[i]));
            }
        }
        return largest;
    }

    @ParameterizedTest
    @EnumSource(Path.class)
    void showsTheRightPartOfTheAtlas(Path path) throws Exception {
        ColorRGBA[] colors = {ColorRGBA.Red, ColorRGBA.Green, ColorRGBA.Blue, ColorRGBA.White};
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, floor(path), List.of(
                app -> { },
                app -> {
                    Material material = new Material(app.getAssetManager(), Decal.MATERIAL);
                    material.setTexture("ColorMap", texture(64, 64, colors));
                    // Four decals with one tile each, and one with the whole picture
                    for (int i = 0; i < 4; i++) {
                        Decal decal = onFloor(material, 1f, i * 1.5f - 2.25f, 2f);
                        decal.setAtlasTile(2, 2, i);
                        root.attachChild(decal);
                    }
                    root.attachChild(onFloor(material, 2f, 0f, -1f));
                    // Turned to the left by a quarter
                    Decal turned = onFloor(material, 2f, 2.5f, -1f);
                    turned.placeOn(new Vector3f(2.5f, 0f, -1f), Vector3f.UNIT_Y, (float) Math.PI / 2);
                    root.attachChild(turned);
                    // Mirrored
                    Decal mirrored = onFloor(material, 2f, -2.5f, -1f);
                    mirrored.setAtlasRect(1f, 0f, -1f, 1f);
                    root.attachChild(mirrored);
                }));
        HdrRenderer.Frame frame = frames.get(1);
        frame.save("decals-atlas-" + path, 1f);
        ColorRGBA surface = at(frames.get(0), 0f, 0f);
        assertTrue(surface.r > 0.2f, "the floor is not lit");
        assertColor("next to the decals", surface, at(frame, 0f, 1f), 0.002f);
        for (int i = 0; i < 4; i++) {
            for (float offset : new float[]{-0.45f, 0f, 0.45f}) {
                assertLit("tile " + i, colors[i], surface, at(frame, i * 1.5f - 2.25f + offset, 2f + offset));
            }
        }
        int[][] order = {{0, 1, 2, 3}, {1, 3, 0, 2}, {1, 0, 3, 2}};
        float[] centers = {0f, 2.5f, -2.5f};
        for (int k = 0; k < 3; k++) {
            for (int i = 0; i < 4; i++) {
                float x = centers[k] + (i % 2 == 0 ? -0.5f : 0.5f);
                float z = -1f + (i < 2 ? -0.5f : 0.5f);
                assertLit("picture " + k + ", part " + i, colors[order[k][i]], surface, at(frame, x, z));
            }
        }
    }

    /** The floor reflects half of the light, plus a small highlight. */
    private static void assertLit(String message, ColorRGBA color, ColorRGBA surface, ColorRGBA actual) {
        ColorRGBA expected = new ColorRGBA(color.r, color.g, color.b, 1f).multLocal(surface.r * 2f);
        assertColor(message, expected, actual, surface.r * 0.12f);
    }

    @ParameterizedTest
    @EnumSource(Path.class)
    void blendsAndFades(Path path) throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, floor(path), List.of(
                app -> { },
                app -> {
                    Material material = new Material(app.getAssetManager(), Decal.MATERIAL);
                    material.setColor("Color", ColorRGBA.Black);
                    Decal half = onFloor(material, 1f, -2f, 0f);
                    half.getColor().a = 0.5f;
                    root.attachChild(half);
                    // Two of them let a quarter through.
                    root.attachChild(half.clone().move(2f, 0f, 0f));
                    root.attachChild(half.clone().move(2f, 0f, 0f));
                    // Seen from the side it is projected along, so it must be invisible.
                    Decal side = new Decal("Side", material, 1f, 1f, 1f);
                    side.placeOn(new Vector3f(2f, 0f, 0f), Vector3f.UNIT_X, 0f);
                    root.attachChild(side);
                    Decal old = onFloor(material, 1f, 0f, 2f);
                    // It ages while shaders are compiled, so that must not matter.
                    old.setLifetime(10000f, 1000f);
                    old.setAge(9500f);
                    root.attachChild(old);
                    Decal far = onFloor(material, 1f, 2f, 2f);
                    far.setMaxDistance(10f);
                    root.attachChild(far);
                    Decal below = onFloor(material, 1f, -2f, 2f);
                    below.move(0f, -0.6f, 0f);
                    root.attachChild(below);
                }));
        HdrRenderer.Frame frame = frames.get(1);
        frame.save("decals-fade-" + path, 1f);
        float surface = at(frames.get(0), 0f, 0f).r;
        // Black still has a small highlight.
        float shine = 0.06f * surface;
        assertEquals(surface * 0.5f, at(frame, -2f, 0f).r, shine, "half opacity");
        assertEquals(surface * 0.25f, at(frame, 0f, 0f).r, shine, "twice half opacity");
        assertEquals(surface, at(frame, 2f, 0f).r, 0.002f, "seen from the side");
        assertEquals(surface * 0.5f, at(frame, 0f, 2f).r, shine, "in the middle of fading");
        assertEquals(surface, at(frame, 2f, 2f).r, 0.002f, "too far away");
        assertEquals(surface, at(frame, -2f, 2f).r, 0.002f, "surface outside of the box");
    }

    @ParameterizedTest
    @EnumSource(Path.class)
    void reachesOnlyChosenObjects(Path path) throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, floor(path), List.of(
                app -> {
                    for (int i = 0; i < 2; i++) {
                        Geometry box = new Geometry("Box", new Box(1f, 0.1f, 1f));
                        box.setMaterial(floor.getMaterial());
                        box.setLocalTranslation(i * 4f - 2f, 0.1f, 0f);
                        root.attachChild(box);
                    }
                },
                app -> {
                    DecalLayers.receive(root, 0, 1, 2);
                    DecalLayers.receiveNone(root.getChild(1));
                    DecalLayers.receive(root.getChild(2), 3);
                    Material material = new Material(app.getAssetManager(), Decal.MATERIAL);
                    material.setColor("Color", ColorRGBA.Black);
                    Decal world = new Decal("World", material, 7f, 1f, 1f);
                    world.placeOn(new Vector3f(0f, 0f, -0.5f), Vector3f.UNIT_Y, 0f);
                    root.attachChild(world);
                    Decal special = new Decal("Special", material, 7f, 1f, 1f);
                    special.setLayer(3);
                    special.placeOn(new Vector3f(0f, 0f, 0.6f), Vector3f.UNIT_Y, 0f);
                    root.attachChild(special);
                }));
        HdrRenderer.Frame frame = frames.get(1);
        frame.save("decals-layers-" + path, 1f);
        float surface = at(frames.get(0), 0f, 0f).r;
        assertTrue(at(frame, 0f, -0.5f).r < 0.1f * surface, "the floor gets normal decals");
        assertEquals(surface, at(frame, 0f, 0.6f).r, 0.002f, "the floor does not get special decals");
        assertEquals(surface, at(frame, -2f, -0.5f).r, 0.002f, "the first box gets no normal decals");
        assertEquals(surface, at(frame, -2f, 0.6f).r, 0.002f, "the first box gets no special decals");
        assertEquals(surface, at(frame, 2f, -0.5f).r, 0.002f, "the second box gets no normal decals");
        assertTrue(at(frame, 2f, 0.6f).r < 0.1f * surface, "the second box gets special decals");
    }

    @ParameterizedTest
    @EnumSource(Path.class)
    void reachesOnlyChosenTerrainAndPlants(Path path) throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, floor(path).andThen(app -> {
            AssetManager assets = app.getAssetManager();
            Texture2D white = texture(64, 64, ColorRGBA.White);
            // Red is the first layer, which can be a hole.
            Texture2D halfRed = texture(64, 64, ColorRGBA.Green, ColorRGBA.Red, ColorRGBA.Green, ColorRGBA.Red);
            for (int i = 0; i < 6; i++) {
                boolean isPbr = i % 2 == 0;
                Material material = new Material(assets,
                        "Common/MatDefs/Terrain/" + (isPbr ? "" : "Advanced") + "PBRTerrain.j3md");
                if (isPbr) {
                    material.setTexture("AlbedoMap_0", white);
                    material.setTexture("AlbedoMap_1", white);
                } else {
                    material.setTexture("AlbedoTextureArray",
                            new TextureArray(List.of(white.getImage(), white.getImage())));
                    material.setInt("AlbedoMap_0", 0);
                    material.setInt("AlbedoMap_1", 1);
                }
                for (int layer = 0; layer < 2; layer++) {
                    material.setFloat("Roughness_" + layer, 0.9f);
                    material.setFloat("Metallic_" + layer, 0f);
                }
                material.setTexture("AlphaMap", halfRed);
                material.setBoolean("UseFirstLayerAsTransparency", i >= 4);
                Geometry quad = quad(material, i - 3f, 0f, false);
                if (i < 2) {
                    DecalLayers.reset(quad);
                }
            }
            // Red plants, in the lower part of the picture
            Vegetation plants = new Vegetation("Plants", assets, new VegetationGround() {
                @Override
                public float getSampleDistance() {
                    return 0.5f;
                }

                @Override
                public Reader createReader() {
                    return (x, z) -> Math.abs(x) < 3.5 && z > 1.5 && z < 3.5 ? 0f : Float.NaN;
                }
            });
            Material red = pbr(assets, ColorRGBA.Red, 0.9f);
            VegetationType rocks = new VegetationType("Rocks");
            Geometry rock = new Geometry("Rock", new Box(0.2f, 0.1f, 0.2f));
            rock.setMaterial(red);
            rocks.addModel(rock, 100f);
            rocks.setDensity(2f);
            Geometry leaf = new Geometry("Leaf", new Quad(0.6f, 0.6f));
            Material leaves = red.clone();
            leaves.setTexture("BaseColorMap", texture(64, 64, ColorRGBA.White, ColorRGBA.BlackNoAlpha,
                    ColorRGBA.BlackNoAlpha, ColorRGBA.White));
            leaves.setFloat("AlphaDiscardThreshold", 0.5f);
            leaf.setMaterial(leaves);
            leaf.rotate(-(float) Math.PI / 2, 0f, 0f);
            leaf.setLocalTranslation(0f, 0.15f, 0f);
            VegetationType bushes = new VegetationType("Bushes");
            bushes.addModel(leaf, 100f);
            bushes.setDensity(2f);
            VegetationType trees = new VegetationType("Trees");
            Geometry tree = new Geometry("Tree", new Sphere(16, 16, 0.35f));
            tree.setMaterial(red);
            trees.setImpostor(new ImpostorBaker(assets).bake(app.getRenderManager(), tree), 100f);
            trees.setDensity(1f);
            trees.setTranslucency(ColorRGBA.BlackNoAlpha);
            trees.setWindResponse(0f, 0f, 0f);
            plants.addType(trees);
            // They must not move between two pictures.
            rocks.setWindResponse(0f, 0f, 0f);
            bushes.setWindResponse(0f, 0f, 0f);
            bushes.setTranslucency(ColorRGBA.BlackNoAlpha);
            plants.addType(rocks);
            plants.addType(bushes);
            plants.setCamera(app.getCamera());
            plants.setExecutor(Runnable::run);
            plants.setFadeTime(0f);
            DecalLayers.receiveNone(plants);
            root.attachChild(plants);
            root.updateGeometricState();
            plants.updateLogicalState(0f);
            plants.loadNow();
        }), List.of(app -> { }, app -> {
            Material material = new Material(app.getAssetManager(), Decal.MATERIAL);
            material.setColor("Color", ColorRGBA.Black);
            root.attachChild(onFloor(material, 7.5f, 0f, 0f));
        }));
        HdrRenderer.Frame before = frames.get(0);
        HdrRenderer.Frame after = frames.get(1);
        before.save("decals-terrain-before-" + path, 1f);
        after.save("decals-terrain-" + path, 1f);
        float surface = at(before, 0f, -2f).r;
        for (int i = 0; i < 6; i++) {
            float left = i - 2.8f;
            float right = i - 2.4f;
            String name = "terrain " + i;
            if (i < 2) {
                assertTrue(at(after, left, 0.4f).r < 0.2f * at(before, left, 0.4f).r, name + " gets decals");
            } else {
                assertColor(name, at(before, left, 0.4f), at(after, left, 0.4f), 0.002f);
            }
            if (i >= 4) {
                assertEquals(surface, at(before, right, 0.4f).r, 0.002f, "no hole in " + name);
                assertTrue(at(after, right, 0.4f).r < 0.1f * surface, "no decal in the hole of " + name);
            }
        }
        int plants = 0;
        for (int y = 1; y < SIZE - 1; y++) {
            for (int x = 1; x < SIZE - 1; x++) {
                // With several samples, edges are not exact, also those between plants.
                if (before.get(x, y, 1) < 0.3f * before.get(x, y, 0) && isEven(before, x, y)) {
                    plants++;
                    assertEquals(before.get(x, y, 0), after.get(x, y, 0), 0.002f, "plant at " + x + ", " + y);
                }
            }
        }
        assertTrue(plants > 1000, "too few plants: " + plants);
        assertTrue(at(after, 0f, 1.2f).r < 0.1f * surface, "the floor gets decals");
    }

    /** Tests whether the neighbors of a pixel have about the same color. */
    private static boolean isEven(HdrRenderer.Frame frame, int x, int y) {
        float red = frame.get(x, y, 0);
        return Math.abs(frame.get(x - 1, y, 0) - red) < 0.01f && Math.abs(frame.get(x + 1, y, 0) - red) < 0.01f
                && Math.abs(frame.get(x, y - 1, 0) - red) < 0.01f && Math.abs(frame.get(x, y + 1, 0) - red) < 0.01f;
    }

    /** Pixels that an object does not draw must not keep decals away from what is behind it. */
    @ParameterizedTest
    @EnumSource(Path.class)
    void holesInObjectsDoNotHideDecals(Path path) throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, floor(path).andThen(app -> {
            AssetManager assets = app.getAssetManager();
            ColorRGBA thin = new ColorRGBA(1f, 1f, 1f, 0.3f);
            Texture2D half = texture(64, 64, ColorRGBA.White, thin, ColorRGBA.White, thin);
            Texture2D red = texture(64, 64, ColorRGBA.White, ColorRGBA.Black, ColorRGBA.White, ColorRGBA.Black);

            Material pbrColor = pbr(assets, thin, 0.9f);
            Material pbrMap = pbr(assets, ColorRGBA.White, 0.9f);
            pbrMap.setTexture("BaseColorMap", half);
            Material lightingMap = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
            lightingMap.setTexture("AlphaMap", red);
            Material lightingColor = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
            lightingColor.setBoolean("UseMaterialColors", true);
            lightingColor.setColor("Diffuse", thin);
            Material unshadedColor = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
            unshadedColor.setColor("Color", thin);
            Material vertexColor = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
            vertexColor.setBoolean("VertexColor", true);
            Material[] materials = {pbrColor, pbrMap, lightingMap, lightingColor, unshadedColor, vertexColor};
            for (int i = 0; i < materials.length; i++) {
                materials[i].setFloat("AlphaDiscardThreshold", 0.5f);
                Geometry quad = quad(materials[i], i - 3f, 0f, false);
                quad.getMesh().setBuffer(VertexBuffer.Type.Color, 4, new float[]{
                    1f, 1f, 1f, 0.3f, 1f, 1f, 1f, 0.3f, 1f, 1f, 1f, 0.3f, 1f, 1f, 1f, 0.3f});
            }
            // The same picture as pbrMap, mirrored by the material.
            Material moved = pbr(assets, ColorRGBA.White, 0.9f);
            moved.setTexture("BaseColorMap", half);
            moved.setFloat("AlphaDiscardThreshold", 0.5f);
            moved.setBoolean("UseTextureTransforms", true);
            moved.setParam("BaseColorMapTransform", VarType.Matrix3, new Matrix3f(-1, 0, 1, 0, 1, 0, 0, 0, 1));
            quad(moved, -3f, 2f, false);
            // Seen from behind
            quad(pbr(assets, ColorRGBA.White, 0.9f), -1f, 2f, true);
            Material twoSided = pbr(assets, ColorRGBA.White, 0.9f);
            twoSided.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
            quad(twoSided, 1f, 2f, true);
        }), List.of(app -> { }, app -> {
            Material material = new Material(app.getAssetManager(), Decal.MATERIAL);
            material.setColor("Color", ColorRGBA.Black);
            root.attachChild(onFloor(material, 7.5f, 0f, 0f));
        }));
        HdrRenderer.Frame before = frames.get(0);
        HdrRenderer.Frame after = frames.get(1);
        after.save("decals-holes-" + path, 1f);
        float surface = at(before, 0f, -2f).r;
        for (float x : new float[]{-2.6f, 0.4f, 1.4f, 2.4f, -1.3f, -0.3f}) {
            assertEquals(surface, at(before, x, 0.4f).r, 0.002f, "a hole at " + x);
            assertTrue(at(after, x, 0.4f).r < 0.1f * surface, "no decal in the hole at " + x);
        }
        // The other halves are there, and receive nothing.
        for (float x : new float[]{-1.7f, -0.7f}) {
            assertColor("the object at " + x, at(before, x, 0.4f), at(after, x, 0.4f), 0.002f);
        }
        assertEquals(surface, at(before, -2.7f, 2.4f).r, 0.002f, "a hole moved by the material");
        assertTrue(at(after, -2.7f, 2.4f).r < 0.1f * surface, "no decal in the moved hole");
        assertColor("the moved half", at(before, -2.3f, 2.4f), at(after, -2.3f, 2.4f), 0.002f);
        assertTrue(at(after, -0.6f, 2.4f).r < 0.1f * surface, "no decal behind a hidden back face");
        assertColor("a visible back face", at(before, 1.4f, 2.4f), at(after, 1.4f, 2.4f), 0.002f);
    }

    /** Attaches a small surface above the floor that receives no decals. X and z are its smallest coordinates. */
    private Geometry quad(Material material, float x, float z, boolean facesDown) {
        Geometry quad = new Geometry("Quad", new Quad(0.8f, 0.8f));
        quad.setMaterial(material);
        quad.rotate((facesDown ? 1f : -1f) * (float) Math.PI / 2, 0f, 0f);
        quad.setLocalTranslation(x, 0.1f, facesDown ? z : z + 0.8f);
        DecalLayers.receiveNone(quad);
        root.attachChild(quad);
        return quad;
    }

    /** Many lights are drawn in several passes, which must add up. */
    @ParameterizedTest
    @EnumSource(Path.class)
    void allLightsCount(Path path) throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, floor(path).andThen(app -> {
            for (int i = 0; i < 6; i++) {
                root.addLight(new DirectionalLight(new Vector3f(i * 0.1f, -1f, 0.2f).normalizeLocal(),
                        new ColorRGBA(i % 3, (i + 1) % 3, (i + 2) % 3, 1f)));
            }
            Material material = new Material(app.getAssetManager(), Decal.MATERIAL);
            material.setColor("Color", new ColorRGBA(0.5f, 0.5f, 0.5f, 1f));
            root.attachChild(onFloor(material, 2f, -2f, 0f));
            root.attachChild(onFloor(bumps(app, texture(64, 64, new ColorRGBA(0.75f, 0.5f, 0.933f, 1f))), 2f, 2f, 0f));
            app.getRenderManager().setSinglePassLightBatchSize(16);
        }), List.of(app -> { }, app -> app.getRenderManager().setSinglePassLightBatchSize(2)));
        frames.get(1).save("decals-lights-" + path, 0.3f);
        assertTrue(at(frames.get(0), -2f, 0f).r > 1f, "too dark");
        assertEquals(0f, largestDifference(frames.get(0), frames.get(1)), 0.01f);
        // The decal has the color of the floor.
        assertColor("decal", at(frames.get(1), 0f, 0f), at(frames.get(1), -2f, 0f), 0.1f);
    }

    @ParameterizedTest
    @EnumSource(Path.class)
    void bumpsPointTheRightWay(Path path) throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, floor(path).andThen(app -> {
            root.getLocalLightList().clear();
            // From the right
            root.addLight(new DirectionalLight(new Vector3f(-1f, -1f, 0f).normalizeLocal(), ColorRGBA.White));
        }), List.of(
                app -> { },
                app -> {
                    // Halves that lean to the right and to the left, and to the top and to the bottom
                    ColorRGBA right = new ColorRGBA(0.75f, 0.5f, 0.933f, 1f);
                    ColorRGBA left = new ColorRGBA(0.25f, 0.5f, 0.933f, 1f);
                    ColorRGBA up = new ColorRGBA(0.5f, 0.75f, 0.933f, 1f);
                    ColorRGBA down = new ColorRGBA(0.5f, 0.25f, 0.933f, 1f);
                    root.attachChild(onFloor(bumps(app, texture(64, 64, right, left)), 2f, -2f, 0f));
                    Decal turned = onFloor(bumps(app, texture(64, 64, up, down)), 2f, 2f, 0f);
                    // The top now points to the left.
                    turned.placeOn(new Vector3f(2f, 0f, 0f), Vector3f.UNIT_Y, (float) Math.PI / 2);
                    root.attachChild(turned);
                    root.attachChild(onFloor(bumps(app, texture(64, 64, new ColorRGBA(0.5f, 0.5f, 1f, 1f))), 2f, 0f, 3f));
                }));
        HdrRenderer.Frame frame = frames.get(1);
        frame.save("decals-bumps-" + path, 1.5f);
        float surface = at(frames.get(0), 0f, 0f).r;
        // 30 degrees towards the light, and away from it
        float brighter = (float) (Math.cos(Math.toRadians(15)) / Math.cos(Math.toRadians(45)));
        float darker = (float) (Math.cos(Math.toRadians(75)) / Math.cos(Math.toRadians(45)));
        assertEquals(brighter, at(frame, -2.5f, 0f).r / surface, 0.12f, "to the right");
        assertEquals(darker, at(frame, -1.5f, 0f).r / surface, 0.12f, "to the left");
        assertEquals(darker, at(frame, 2f, 0.5f).r / surface, 0.12f, "up, turned to the left");
        assertEquals(brighter, at(frame, 2f, -0.5f).r / surface, 0.12f, "down, turned to the right");
        assertEquals(surface, at(frame, 0f, 3f).r, surface * 0.03f, "flat");
    }

    private static Material bumps(SimpleApplication app, Texture2D normals) {
        Material material = new Material(app.getAssetManager(), Decal.MATERIAL);
        material.setTexture("NormalMap", normals);
        material.setFloat("NormalType", 1f);
        material.setFloat("ColorOpacity", 0f);
        return material;
    }

    @Test
    void roughnessChangesReflections() throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, floor(Path.DEFERRED), List.of(
                app -> { },
                app -> {
                    Material wet = new Material(app.getAssetManager(), Decal.MATERIAL);
                    wet.setFloat("ColorOpacity", 0f);
                    wet.setFloat("Roughness", 0.3f);
                    root.attachChild(onFloor(wet, 2f, 0f, 0f));
                }));
        float before = at(frames.get(0), 0f, 0f).r;
        // The light is reflected straight into the camera.
        assertTrue(at(frames.get(1), 0f, 0f).r > before * 2f, "no highlight");
        assertEquals(before, at(frames.get(1), 2f, 0f).r, 0.002f);
    }

    /**
     * A decal must be as sharp and as calm in motion as the same picture on the surface itself. That
     * depends on the mipmaps, which decals have to choose on their own.
     */
    @Test
    void looksLikeATextureOfTheSurface() throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(480, 270, app -> {
            floor(Path.DEFERRED).accept(app);
            Texture picture = app.getAssetManager().loadTexture("Textures/Terrain/Pond/Pond.jpg");
            root.detachChild(floor);
            Geometry quad = new Geometry("Floor", new Quad(8f, 8f));
            quad.setMaterial(floor.getMaterial());
            quad.rotate(-(float) Math.PI / 2, 0f, 0f);
            quad.setLocalTranslation(-4f, 0f, 4f);
            root.attachChild(quad);
            floor = quad;
            floor.getMaterial().setColor("BaseColor", ColorRGBA.White);
            floor.getMaterial().setTexture("BaseColorMap", picture);
            app.getCamera().setParallelProjection(false);
            app.getCamera().setFrustumPerspective(45f, 16f / 9f, 0.1f, 100f);
            app.getCamera().setLocation(new Vector3f(0f, 0.7f, 5f));
            app.getCamera().lookAt(new Vector3f(0f, 0f, 1f), Vector3f.UNIT_Y);
        }, List.of(app -> { }, app -> {
            Material material = new Material(app.getAssetManager(), Decal.MATERIAL);
            material.setTexture("ColorMap", floor.getMaterial().getTextureParam("BaseColorMap").getTextureValue());
            floor.getMaterial().clearParam("BaseColorMap");
            root.attachChild(onFloor(material, 8f, 0f, 0f));
        }));
        frames.get(0).save("decals-texture-expected", 1f);
        frames.get(1).save("decals-texture-actual", 1f);
        double sum = 0;
        for (int i = 0; i < frames.get(0).rgba.length; i++) {
            sum += i % 4 == 3 ? 0 : Math.abs(frames.get(0).rgba[i] - frames.get(1).rgba[i]);
        }
        double mean = sum / (480 * 270 * 3);
        System.out.printf("A decal differs from a texture by %.5f%n", mean);
        assertTrue(mean < 0.002, "differs by " + mean);
    }

    /** Decals that are not visible must not change anything. */
    @ParameterizedTest
    @EnumSource(Path.class)
    void noDecalsNoChange(Path path) throws Exception {
        Consumer<SimpleApplication> without = app -> {
            floor(path).accept(app);
            app.getViewPort().setPipeline(null);
            app.getViewPort().clearProcessors();
            path.apply(app, false);
        };
        HdrRenderer.Frame expected = HdrRenderer.render(SIZE, SIZE, without, List.of(app -> { })).get(0);
        HdrRenderer.Frame actual = HdrRenderer.render(SIZE, SIZE, floor(path), List.of(app -> { })).get(0);
        // One more half float texture rounds the colors once more.
        assertEquals(0f, largestDifference(expected, actual), 5e-4f);
    }

    /** A room to look at, with everything that decals are made for. */
    private void room(SimpleApplication app) {
        AssetManager assets = app.getAssetManager();
        assets.registerLocator(EXAMPLE_ASSETS, FileLocator.class);
        root = app.getRootNode();
        root.addLight(((Node) assets.loadModel("Scenes/defaultProbe.j3o")).getLocalLightList().get(0));
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.7f)));
        root.addLight(new DirectionalLight(new Vector3f(-0.6f, -1f, -0.8f).normalizeLocal(), ColorRGBA.White.mult(2.2f)));
        root.addLight(new PointLight(new Vector3f(2.5f, 1.5f, 1f), new ColorRGBA(14f, 8f, 3f, 1f), 6f));

        Material brick = pbr(assets, ColorRGBA.White, 0.85f);
        brick.setTexture("BaseColorMap", repeat(assets.loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg")));
        brick.setTexture("NormalMap", repeat(assets.loadTexture("Textures/Terrain/BrickWall/BrickWall_normal.jpg")));
        Material concrete = pbr(assets, new ColorRGBA(0.42f, 0.41f, 0.39f, 1f), 0.75f);
        box("Wall", brick, 0f, 2f, -2.1f, 5f, 2f, 0.1f, new Vector2f(5f, 2f));
        box("Floor", concrete, 0f, -0.1f, 1f, 5f, 0.1f, 3f, new Vector2f(1f, 1f));
        box("Crate", concrete, -2.2f, 0.5f, -0.4f, 0.5f, 0.5f, 0.5f, new Vector2f(1f, 1f)).rotate(0f, 0.5f, 0f);
        Geometry ball = new Geometry("Ball", new Sphere(48, 64, 0.6f));
        ball.setMaterial(pbr(assets, new ColorRGBA(0.75f, 0.75f, 0.72f, 1f), 0.4f));
        ball.setLocalTranslation(1.7f, 0.6f, -0.2f);
        root.attachChild(ball);

        Material atlas = new Material(assets, Decal.MATERIAL);
        atlas.setTexture("ColorMap", assets.loadTexture("Textures/Decals/DecalAtlas.png"));
        atlas.setTexture("NormalMap", assets.loadTexture("Textures/Decals/DecalAtlasNormal.png"));
        atlas.setFloat("NormalType", 1f);
        Material wet = atlas.clone();
        wet.setFloat("Roughness", 0.08f);
        Material plate = atlas.clone();
        plate.setFloat("SurfaceBumps", 0f);
        plate.setFloat("Roughness", 0.4f);

        for (int i = 0; i < 9; i++) {
            tile(atlas, 0, 0.35f, 0.3f, -0.6f + i * 0.22f, 1.35f + (i * 7 % 5) * 0.2f, -2f, Vector3f.UNIT_Z, i);
        }
        tile(atlas, 1, 1.6f, 0.3f, 2.9f, 2.3f, -2f, Vector3f.UNIT_Z, 0.4f);
        tile(plate, 5, 1.2f, 0.3f, -2.4f, 2.5f, -2f, Vector3f.UNIT_Z, 0f);
        tile(atlas, 7, 1.5f, 0.3f, 1.8f, 2.2f, -2f, Vector3f.UNIT_Z, 0.3f);
        tile(atlas, 2, 2.4f, 2.4f, -2.2f, 0.4f, 0.1f, new Vector3f(0.2f, 1f, 0.4f), 1f);
        tile(atlas, 7, 0.9f, 0.7f, 1.55f, 0.95f, 0.3f, new Vector3f(-0.2f, 0.6f, 1f), 0f);
        tile(atlas, 6, 1.8f, 0.3f, 0f, 0f, -1.1f, Vector3f.UNIT_Y, 0f);
        tile(atlas, 6, 1.8f, 0.3f, 1.8f, 0f, -1.1f, Vector3f.UNIT_Y, 0f);
        tile(wet, 3, 2.2f, 0.3f, 0.3f, 0f, 1.2f, Vector3f.UNIT_Y, 0.5f);
        for (int i = 0; i < 6; i++) {
            Decal step = tile(atlas, 4, 0.45f, 0.2f, -1.6f + i * 0.45f, 0f, 2.3f - i * 0.45f + (i % 2) * 0.22f, Vector3f.UNIT_Y, -0.8f);
            if (i % 2 == 1) {
                step.setAtlasRect(0.25f, 0f, -0.25f, 0.5f);
            }
        }
        app.getCamera().setFrustumPerspective(45f, 16f / 9f, 0.1f, 200f);
        app.getCamera().setLocation(new Vector3f(0f, 2.3f, 5.2f));
        app.getCamera().lookAt(new Vector3f(0f, 0.95f, -1f), Vector3f.UNIT_Y);
        app.getRenderManager().setSinglePassLightBatchSize(4);
    }

    private static Texture repeat(Texture texture) {
        texture.setWrap(Texture.WrapMode.Repeat);
        return texture;
    }

    private Geometry box(String name, Material material, float x, float y, float z, float width, float height,
            float depth, Vector2f textureScale) {
        Box box = new Box(width, height, depth);
        box.scaleTextureCoordinates(textureScale);
        MikktspaceTangentGenerator.generate(new Geometry(name, box));
        Geometry geometry = new Geometry(name, box);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        root.attachChild(geometry);
        return geometry;
    }

    private Decal tile(Material material, int tile, float size, float depth, float x, float y, float z,
            Vector3f normal, float angle) {
        Decal decal = new Decal("Decal " + tile, material, size, size, depth);
        decal.setAtlasTile(4, 2, tile);
        decal.placeOn(new Vector3f(x, y, z), normal, angle);
        root.attachChild(decal);
        return decal;
    }

    /** Saves pictures for a review, and checks that all ways to draw decals look alike. */
    @Test
    void roomLooksAlike() throws Exception {
        int width = 960;
        int height = 540;
        List<HdrRenderer.Frame> images = new ArrayList<>();
        for (Path path : Path.values()) {
            List<HdrRenderer.Frame> frames = HdrRenderer.render(width, height, app -> {
                room(app);
                path.apply(app, true);
            }, List.of(app -> { }, app -> {
                app.getCamera().setLocation(new Vector3f(-0.4f, 1.8f, 0.2f));
                app.getCamera().lookAt(new Vector3f(0.6f, 1.55f, -2f), Vector3f.UNIT_Y);
            }));
            frames.get(0).save("decals-room-" + path, 1f);
            frames.get(1).save("decals-close-" + path, 1f);
            images.add(frames.get(0));
        }
        for (int i = 1; i < images.size(); i++) {
            double sum = 0;
            for (int k = 0; k < images.get(0).rgba.length; k++) {
                if (k % 4 != 3) {
                    sum += Math.abs(Math.min(images.get(0).rgba[k], 1f) - Math.min(images.get(i).rgba[k], 1f));
                }
            }
            double mean = sum / (width * height * 3);
            System.out.printf("%s differs from deferred by %.4f%n", Path.values()[i], mean);
            assertTrue(mean < 0.02, Path.values()[i] + " differs by " + mean);
        }
    }
}
