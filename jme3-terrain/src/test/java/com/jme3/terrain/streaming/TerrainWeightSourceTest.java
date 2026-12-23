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
package com.jme3.terrain.streaming;

import com.jme3.asset.AssetManager;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.system.JmeSystem;
import com.jme3.system.NullRenderer;
import com.jme3.terrain.collision.BaseAWTTest;
import com.jme3.terrain.vegetation.TerrainLayerMask;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.texture.image.ImageRaster;
import com.jme3.util.BufferUtils;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests alpha maps that are streamed together with a terrain.
 */
public class TerrainWeightSourceTest extends BaseAWTTest {

    private static final int TILE_SIZE = 16;
    private static final int WORLD_SIZE = 128;

    private static HeightMapTileSource createHeights() {
        return new HeightMapTileSource(new float[(WORLD_SIZE + 1) * (WORLD_SIZE + 1)], TILE_SIZE);
    }

    /** Red grows to the right, green to the top, and blue and alpha are the same everywhere. */
    private static Image createMap(int size, float blue) {
        Image image = new Image(Image.Format.RGBA8, size, size,
                BufferUtils.createByteBuffer(4 * size * size), ColorSpace.Linear);
        ImageRaster raster = ImageRaster.create(image);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                raster.setPixel(x, y, new ColorRGBA(
                        (x + 0.5f) / size, (y + 0.5f) / size, blue, 0.4f));
            }
        }
        return image;
    }

    private static Image createNoise(int size) {
        Image image = createMap(size, 0f);
        Random random = new Random(3);
        for (int i = 0; i < 4 * size * size; i++) {
            image.getData(0).put(i, (byte) random.nextInt(256));
        }
        return image;
    }

    private static byte[] load(TerrainWeightSource source, int level, int x, int z)
            throws IOException {
        byte[] weights = new byte[Tile.getNumWeights(source)];
        Assertions.assertTrue(source.loadWeights(level, x, z, weights));
        return weights;
    }

    private StreamingTerrain createTerrain(TerrainWeightSource source) {
        StreamingTerrain terrain = new StreamingTerrain("terrain", createHeights(), 8);
        terrain.setWeightSource(source);
        prepare(terrain);
        return terrain;
    }

    private void prepare(StreamingTerrain terrain) {
        prepare(terrain, new NullRenderer());
    }

    private void prepare(StreamingTerrain terrain, Renderer renderer) {
        terrain.setMaterial(new Material(getAssetManager(), "Common/MatDefs/Terrain/PBRTerrain.j3md"));
        terrain.setCamera(new Camera(640, 480));
        terrain.setExecutor(Runnable::run);
        RenderManager renderManager = new RenderManager(renderer);
        for (int i = 0; i < 1000 && !terrain.isFullyLoaded(); i++) {
            terrain.updateLogicalState(0.1f);
            terrain.updateGeometricState();
            terrain.runControlRender(renderManager, null);
        }
        Assertions.assertTrue(terrain.isFullyLoaded());
    }

    /**
     * The alpha maps can be larger than the heights, so they must respect the limit too.
     */
    @Test
    public void testSmallTextureLimit() {
        NullRenderer renderer = new NullRenderer();
        renderer.getLimits().put(Limits.TextureSize, 512);
        StreamingTerrain terrain = new StreamingTerrain("terrain", createHeights(), 8);
        // 67 texels per tile, so 7 tiles next to each other
        terrain.setWeightSource(new ImageWeightSource(
                createHeights(), createMap(4 * WORLD_SIZE, 0.2f)));
        prepare(terrain, renderer);
        int width = 0;
        for (MatParamOverride override : terrain.getChild("Terrain patches").getLocalMatParamOverrides()) {
            if (override.getName().equals("AlphaMap")) {
                width = ((Texture) override.getValue()).getImage().getWidth();
            }
        }
        Assertions.assertTrue(width > 67 && width <= 512, "width " + width);
    }

    /**
     * A map that the source doesn't have must not be read at the places of tiles.
     */
    @Test
    public void testMaterialWithMoreMaps() {
        StreamingTerrain terrain = createTerrain(
                new ImageWeightSource(createHeights(), createMap(WORLD_SIZE, 0.2f)));
        terrain.getMaterial().setTexture("AlphaMap_2", new Texture2D(createMap(8, 1f)));
        terrain.updateLogicalState(0.1f);
        int found = 0;
        for (MatParamOverride override : terrain.getChild("Terrain patches").getLocalMatParamOverrides()) {
            if (override.getName().equals("AlphaMap_1")) {
                Assertions.assertFalse(override.isEnabled());
                found++;
            } else if (override.getName().equals("AlphaMap_2")) {
                Assertions.assertTrue(override.isEnabled());
                Assertions.assertEquals(1, ((Texture) override.getValue()).getImage().getWidth());
                found++;
            }
        }
        Assertions.assertEquals(2, found);
    }

    /**
     * All samples that two neighbors have in common must be identical.
     */
    @Test
    public void testNeighborsMatch() throws IOException {
        // also a map that is finer than the heights
        for (int size : new int[]{WORLD_SIZE, 2 * WORLD_SIZE}) {
            ImageWeightSource source
                    = new ImageWeightSource(createHeights(), createNoise(size), createNoise(size));
            Assertions.assertEquals(size / WORLD_SIZE, source.getSamplesPerCell());
            Assertions.assertEquals(2, source.getNumMaps());
            int samples = TILE_SIZE * source.getSamplesPerCell();
            int stride = samples + 3;
            for (int level = 0; level < 3; level++) {
                byte[] tile = load(source, level, -1, -1);
                byte[] right = load(source, level, 0, -1);
                byte[] below = load(source, level, -1, 0);
                for (int i = 0; i < 8 * stride; i++) {
                    int map = i / 4 / stride;
                    int across = i / 4 % stride;
                    for (int shared = 0; shared < 3; shared++) {
                        Assertions.assertEquals(
                                tile[4 * ((map * stride + across) * stride + samples + shared) + i % 4],
                                right[4 * ((map * stride + across) * stride + shared) + i % 4]);
                        Assertions.assertEquals(
                                tile[4 * ((map * stride + samples + shared) * stride + across) + i % 4],
                                below[4 * ((map * stride + shared) * stride + across) + i % 4]);
                    }
                }
            }
            Assertions.assertFalse(source.loadWeights(
                    0, 4, 0, new byte[Tile.getNumWeights(source)]));
        }
    }

    @Test
    public void testAssetTiles(@TempDir Path directory) throws IOException {
        HeightMapTileSource heights = createHeights();
        ImageWeightSource original = new ImageWeightSource(heights, createNoise(WORLD_SIZE));
        File folder = directory.resolve("Terrains/Test").toFile();
        // Both can share a folder.
        AssetTileSource.save(heights, folder, 0.01f);
        AssetWeightSource.save(original, heights, folder);
        Files.delete(folder.toPath().resolve("0/weights_1_1.j3o"));

        AssetManager assetManager
                = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        assetManager.registerLocator(directory.toString(), FileLocator.class);
        AssetWeightSource source = BinaryExporter.saveAndLoad(
                assetManager, new AssetWeightSource(assetManager, "Terrains/Test/"));
        Assertions.assertEquals(TILE_SIZE, source.getTileSize());
        Assertions.assertEquals(1, source.getNumMaps());
        Assertions.assertEquals(1, source.getSamplesPerCell());
        Assertions.assertArrayEquals(load(original, 0, -2, 1), load(source, 0, -2, 1));
        Assertions.assertArrayEquals(load(original, 2, -1, 0), load(source, 2, -1, 0));
        Assertions.assertFalse(
                source.loadWeights(0, 1, 1, new byte[Tile.getNumWeights(source)]));
        Assertions.assertTrue(new AssetTileSource(assetManager, "Terrains/Test")
                .loadTile(0, 1, 1, new float[(TILE_SIZE + 3) * (TILE_SIZE + 3)]));
    }

    private static void assertGradient(StreamingTerrain terrain, float x, float z) {
        ColorRGBA weights = terrain.getLayerWeights(new Vector2f(x, z), 0);
        Assertions.assertEquals(0.5f + x / WORLD_SIZE, weights.r, 0.005f);
        Assertions.assertEquals(0.5f - z / WORLD_SIZE, weights.g, 0.005f);
        Assertions.assertEquals(0.2f, weights.b, 0.003f);
        Assertions.assertEquals(0.4f, weights.a, 0.003f);
        Assertions.assertEquals(
                0.8f, terrain.getLayerWeights(new Vector2f(x, z), 1).b, 0.003f);
    }

    @Test
    public void testRead() throws IOException {
        for (int size : new int[]{WORLD_SIZE / 2, WORLD_SIZE, 4 * WORLD_SIZE}) {
            StreamingTerrain terrain = createTerrain(new ImageWeightSource(
                    createHeights(), createMap(size, 0.2f), createMap(size, 0.8f)));
            assertGradient(terrain, 0f, 0f);
            assertGradient(terrain, 13.4f, -27.8f);
            assertGradient(terrain, -61.3f, 47.1f);

            TerrainLayerMask red = new TerrainLayerMask(terrain, 0);
            TerrainLayerMask blue = new TerrainLayerMask(terrain, 6);
            Assertions.assertEquals(0.5f + 13.4f / WORLD_SIZE, red.getDensity(13.4f, -27.8f), 0.005f);
            Assertions.assertEquals(0.8f, blue.getDensity(-61.3f, 47.1f), 0.003f);
            Assertions.assertEquals(0.8f, blue.getDensity(64f, 64f), 0.003f);
            Assertions.assertEquals(0f, blue.getDensity(65f, 0f), 0f);
        }
    }

    /**
     * The heights of a tile must not get lost if it has no weights, nor the other way round.
     */
    @Test
    public void testMissingTiles() throws IOException {
        ImageWeightSource complete = new ImageWeightSource(
                createHeights(), createMap(WORLD_SIZE, 0.2f), createMap(WORLD_SIZE, 0.8f));
        for (boolean heightsMissing : new boolean[]{false, true}) {
            StreamingTerrain terrain = new StreamingTerrain("terrain",
                    new HeightMapTileSource(new float[129 * 129], TILE_SIZE) {
                @Override
                public boolean loadTile(int level, int x, int z, float[] heights) {
                    java.util.Arrays.fill(heights, level == 0 ? 5f : 3f);
                    return level > 0 || !heightsMissing;
                }
            }, 8);
            terrain.setWeightSource(new ImageWeightSource() {
                @Override
                public int getTileSize() {
                    return complete.getTileSize();
                }

                @Override
                public int getNumMaps() {
                    return complete.getNumMaps();
                }

                @Override
                public int getSamplesPerCell() {
                    return complete.getSamplesPerCell();
                }

                @Override
                public boolean loadWeights(int level, int x, int z, byte[] weights) {
                    return level > 1 && complete.loadWeights(level, x, z, weights);
                }
            });
            terrain.setHeight(new Vector2f(4f, 4f), 9f);
            prepare(terrain);
            Assertions.assertEquals(heightsMissing ? 3f : 5f,
                    terrain.getHeight(new Vector2f(10f, 10f)), 1e-4f);
            Assertions.assertEquals(9f, terrain.getHeight(new Vector2f(4f, 4f)), 1e-4f);
            assertGradient(terrain, 13.4f, -27.8f);
            Assertions.assertEquals(0.5f + 13.4f / WORLD_SIZE,
                    new TerrainLayerMask(terrain, 0).getDensity(13.4f, -27.8f), 0.005f);
        }
    }

    @Test
    public void testSaveAndClone() throws IOException {
        StreamingTerrain terrain = createTerrain(
                new ImageWeightSource(createHeights(), createMap(WORLD_SIZE, 0.2f),
                        createMap(WORLD_SIZE, 0.8f)));
        for (StreamingTerrain other : new StreamingTerrain[]{
            BinaryExporter.saveAndLoad(getAssetManager(), terrain),
            (StreamingTerrain) terrain.clone()}) {
            prepare(other);
            assertGradient(other, 13.4f, -27.8f);
        }
        terrain.setWeightSource(null);
        Assertions.assertThrows(IllegalStateException.class,
                () -> terrain.getLayerWeights(new Vector2f(), 0));
    }
}
