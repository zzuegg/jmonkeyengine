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
import com.jme3.asset.AssetNotFoundException;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.system.JmeSystem;
import com.jme3.terrain.collision.BaseAWTTest;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests the sources of terrain tiles.
 */
public class TerrainTileSourceTest extends BaseAWTTest {

    private static final int TILE_SIZE = 16;
    private static final int STRIDE = TILE_SIZE + 3;

    private static float[] createHeightMap(int samples) {
        Random random = new Random(1);
        float[] result = new float[samples * samples];
        for (int i = 0; i < result.length; i++) {
            result[i] = random.nextFloat() * 100f - 50f;
        }
        return result;
    }

    private static float[] load(TerrainTileSource source, int level, int x, int z)
            throws IOException {
        float[] heights = new float[STRIDE * STRIDE];
        Assertions.assertTrue(source.loadTile(level, x, z, heights));
        return heights;
    }

    private static float get(float[] heights, int x, int z) {
        return heights[(z + 1) * STRIDE + x + 1];
    }

    /**
     * All samples that two neighbors have in common must be identical.
     */
    private static void assertNeighborsMatch(TerrainTileSource source, int level, int x, int z)
            throws IOException {
        float[] tile = load(source, level, x, z);
        float[] right = load(source, level, x + 1, z);
        float[] below = load(source, level, x, z + 1);
        for (int i = -1; i <= TILE_SIZE + 1; i++) {
            for (int shared = -1; shared <= 1; shared++) {
                Assertions.assertEquals(
                        get(tile, TILE_SIZE + shared, i), get(right, shared, i), 0f);
                Assertions.assertEquals(
                        get(tile, i, TILE_SIZE + shared), get(below, i, shared), 0f);
            }
        }
    }

    @Test
    public void testHeightMapTiles() throws IOException {
        int size = 64;
        float[] map = createHeightMap(size + 1);
        HeightMapTileSource source = new HeightMapTileSource(map, TILE_SIZE);

        Assertions.assertEquals(2, source.getNumLevels());
        Assertions.assertEquals(size, source.getWorldSize());
        // The terrain is centered, so the first tile has negative coordinates.
        float[] first = load(source, 0, -2, -2);
        Assertions.assertEquals(map[3 * (size + 1) + 5], get(first, 5, 3), 0f);
        float[] center = load(source, 0, 0, 0);
        Assertions.assertEquals(map[32 * (size + 1) + 32], get(center, 0, 0), 0f);
        Assertions.assertEquals(map[31 * (size + 1) + 31], get(center, -1, -1), 0f);

        // the center of the coarser level, filtered with weights of 1, 2 and 1
        float expected = 0f;
        for (int z = -1; z <= 1; z++) {
            for (int x = -1; x <= 1; x++) {
                expected += map[(32 + z) * (size + 1) + 32 + x] * (2 - Math.abs(x)) * (2 - Math.abs(z)) / 16f;
            }
        }
        Assertions.assertEquals(expected, get(load(source, 1, 0, 0), 0, 0), 1e-4f);

        assertNeighborsMatch(source, 0, -1, 0);
        assertNeighborsMatch(source, 1, -1, -1);
        Assertions.assertFalse(source.loadTile(0, 2, 0, new float[STRIDE * STRIDE]));
        Assertions.assertFalse(source.loadTile(1, -2, 0, new float[STRIDE * STRIDE]));
    }

    @Test
    public void testHeightMapSizes() {
        // The last row and column are repeated if the size is a power of two.
        Assertions.assertEquals(64,
                new HeightMapTileSource(createHeightMap(64), TILE_SIZE).getWorldSize());
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new HeightMapTileSource(createHeightMap(50), TILE_SIZE));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new HeightMapTileSource(createHeightMap(17), TILE_SIZE));
    }

    @Test
    public void testNoiseTiles() throws IOException {
        NoiseTileSource source = new NoiseTileSource(TILE_SIZE, 6, 42, 300f, 80f);
        for (int level = 0; level < 6; level++) {
            assertNeighborsMatch(source, level, -1, -1);
            assertNeighborsMatch(source, level, 100000, -70000);
            for (float height : load(source, level, 3, -5)) {
                Assertions.assertTrue(Math.abs(height) <= source.getMaxHeight());
            }
        }

        NoiseTileSource copy = BinaryExporter.saveAndLoad(getAssetManager(), source);
        Assertions.assertArrayEquals(load(source, 1, 7, 9), load(copy, 1, 7, 9), 0f);
    }

    @Test
    public void testTileCompression() throws IOException {
        float[] heights = createHeightMap(STRIDE);
        heights[7] = 8000f;
        heights[8] = -8000f;
        TerrainTile tile = new TerrainTile(heights, TILE_SIZE, 0.01f);
        TerrainTile copy = BinaryExporter.saveAndLoad(getAssetManager(), tile);

        Assertions.assertEquals(TILE_SIZE, copy.getTileSize());
        float[] result = new float[heights.length];
        copy.getHeights(result);
        Assertions.assertArrayEquals(heights, result, 0.0055f);

        heights[0] = Float.NaN;
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new TerrainTile(heights, TILE_SIZE, 0.01f));
    }

    @Test
    public void testAssetTiles(@TempDir Path directory) throws IOException {
        HeightMapTileSource original = new HeightMapTileSource(createHeightMap(65), TILE_SIZE);
        File folder = directory.resolve("Terrains/Test").toFile();
        AssetTileSource.save(original, folder, 0.01f);
        Files.delete(folder.toPath().resolve("0/1_1.j3o"));

        AssetManager assetManager
                = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        assetManager.registerLocator(directory.toString(), FileLocator.class);
        AssetTileSource source = new AssetTileSource(assetManager, "Terrains/Test/");
        // The path must survive being saved as part of a scene.
        source = BinaryExporter.saveAndLoad(assetManager, source);

        Assertions.assertEquals(original.getTileSize(), source.getTileSize());
        Assertions.assertEquals(original.getNumLevels(), source.getNumLevels());
        Assertions.assertEquals(original.getWorldSize(), source.getWorldSize());
        Assertions.assertTrue(source.getMaxHeight() >= original.getMaxHeight());
        Assertions.assertArrayEquals(
                load(original, 0, -2, 1), load(source, 0, -2, 1), 0.0055f);
        assertNeighborsMatch(source, 0, -1, -1);
        assertNeighborsMatch(source, 1, -1, -1);
        Assertions.assertFalse(source.loadTile(0, 1, 1, new float[STRIDE * STRIDE]));

        Assertions.assertThrows(AssetNotFoundException.class,
                () -> new AssetTileSource(assetManager, "Terrains/Missing"));
    }
}
