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
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.system.JmeSystem;
import com.jme3.terrain.collision.BaseAWTTest;
import com.jme3.texture.Image;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests terrain that is made from many images.
 */
public class ImageGridTest extends BaseAWTTest {

    private static final int TILE_SIZE = 16;
    private static final float MIN = -20f;
    private static final float MAX = 480f;
    /** The step between two heights with 16 bits. */
    private static final float STEP = (MAX - MIN) / 65535f;

    @TempDir
    Path folder;
    private AssetManager assetManager;

    @BeforeEach
    public void setUp() {
        assetManager = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        assetManager.registerLocator(folder.toString(), FileLocator.class);
    }

    private static int[] createNoise(int width, int height, int bits) {
        Random random = new Random(5);
        int[] result = new int[width * height];
        for (int i = 0; i < result.length; i++) {
            result[i] = random.nextInt() >>> (32 - bits);
        }
        return result;
    }

    /** Writes a part of a height map. Coordinates outside of it repeat the edge. */
    private void writeHeights(String name, int[] map, int width, int startX, int startY, int size)
            throws IOException {
        int height = map.length / width;
        ByteBuffer raw = ByteBuffer.allocate(2 * size * size).order(ByteOrder.LITTLE_ENDIAN);
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_USHORT_GRAY);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int value = map[Math.min(startY + y, height - 1) * width + Math.min(startX + x, width - 1)];
                raw.putShort((short) value);
                image.getRaster().setSample(x, y, 0, value);
            }
        }
        File file = folder.resolve(name).toFile();
        if (name.endsWith(".png")) {
            ImageIO.write(image, "png", file);
        } else {
            Files.write(file.toPath(), raw.array());
        }
    }

    private void writeHeightGrid(String pattern, int[] map, int width, int step, int size) throws IOException {
        int height = map.length / width;
        for (int row = 0; row < height / step; row++) {
            for (int column = 0; column < width / step; column++) {
                writeHeights(String.format(pattern, column, row), map, width, column * step, row * step, size);
            }
        }
    }

    private static float[] load(TerrainTileSource source, int level, int x, int z) throws IOException {
        float[] heights = new float[(TILE_SIZE + 3) * (TILE_SIZE + 3)];
        Assertions.assertTrue(source.loadTile(level, x, z, heights));
        return heights;
    }

    private void checkSameHeights(String pattern, int imageSize) throws IOException {
        // Noise has other values right next to each seam.
        int samples = imageSize % 2 == 0 ? 128 : 129;
        int[] map = createNoise(samples, samples, 16);
        int step = imageSize & ~1;
        writeHeightGrid(pattern, map, samples, step, imageSize);
        float[] heights = new float[map.length];
        for (int i = 0; i < map.length; i++) {
            heights[i] = MIN + STEP * map[i];
        }
        TerrainTileSource expected = new HeightMapTileSource(heights, TILE_SIZE);
        TerrainTileSource actual = new ImageGridTileSource(assetManager, new ImageGrid(pattern, 128 / step, 128 / step),
                TILE_SIZE, MIN, MAX);
        Assertions.assertEquals(expected.getWorldSize(), actual.getWorldSize());
        Assertions.assertEquals(expected.getNumLevels(), actual.getNumLevels());
        for (int level = 0; level < expected.getNumLevels(); level++) {
            int end = 64 / (TILE_SIZE << level);
            for (int z = -end; z < end; z++) {
                for (int x = -end; x < end; x++) {
                    // Each level is rounded again.
                    Assertions.assertArrayEquals(load(expected, level, x, z), load(actual, level, x, z),
                            level * STEP + 0.0002f, "level " + level + ", tile " + x + ", " + z);
                }
            }
            Assertions.assertFalse(actual.loadTile(level, end, 0, new float[19 * 19]));
        }
    }

    @Test
    public void testSameAsOneHeightMap() throws IOException {
        checkSameHeights("raw_%d_%d.r16", 32);
        checkSameHeights("shared_%d_%d.raw", 33);
        checkSameHeights("image_%d_%d.png", 32);
        checkSameHeights("small_%d_%d.png", 8);
        checkSameHeights("sharedImage_%d_%d.png", 33);
    }

    /**
     * Files may only be visible to the class loader of the thread that saves them. Each image must be
     * loaded only once for the finest level and once for the others, also if tiles are larger.
     */
    @Test
    public void testSaving() throws IOException {
        int[] map = createNoise(128, 128, 16);
        writeHeightGrid("save_%d_%d.r16", map, 128, 8, 8);
        AtomicInteger numLoaded = new AtomicInteger();
        ClassLoader loader = new URLClassLoader(new URL[]{folder.toUri().toURL()}, null) {
            @Override
            public URL findResource(String name) {
                if (name.startsWith("save_")) {
                    numLoaded.incrementAndGet();
                }
                return super.findResource(name);
            }
        };
        AssetManager classpath = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        classpath.registerLocator("/", ClasspathLocator.class);
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(loader);
        TerrainTileSource source;
        try {
            source = new ImageGridTileSource(classpath, new ImageGrid("save_%d_%d.r16", 16, 16), TILE_SIZE, MIN, MAX);
            AssetTileSource.save(source, folder.resolve("saved").toFile(), 0.01f);
        } finally {
            Thread.currentThread().setContextClassLoader(previous);
        }
        Assertions.assertTrue(numLoaded.get() <= 2 * 256, "loaded " + numLoaded.get() + " images");
        TerrainTileSource saved = new AssetTileSource(assetManager, "saved");
        for (int level = 0; level < source.getNumLevels(); level++) {
            int end = 64 / (TILE_SIZE << level);
            for (int z = -end; z < end; z++) {
                for (int x = -end; x < end; x++) {
                    float[] heights = load(saved, level, x, z);
                    if (level == 0) {
                        int value = map[(z * 16 + 64) * 128 + x * 16 + 64];
                        Assertions.assertEquals(MIN + STEP * value, heights[19 + 1], 0.006f);
                    }
                }
            }
        }
    }

    /**
     * Images that don't fill a square are in the middle of flat ground, and so are missing ones.
     */
    @Test
    public void testIncompleteGrid() throws IOException {
        int[] map = new int[96 * 32];
        Arrays.fill(map, 65535);
        for (int column = 0; column < 3; column += 2) {
            // Names start with the row, which is counted from the bottom, starting with 1.
            writeHeights(String.format("part_02_%02d.r16", column + 1), map, 96, 0, 0, 32);
        }
        ImageGrid images = new ImageGrid("part_%2$02d_%1$02d.r16", 3, 2);
        images.setFirstNumber(1);
        images.setNumberedFromBottom(true);
        ImageGridTileSource source = BinaryExporter.saveAndLoad(assetManager,
                new ImageGridTileSource(assetManager, images, TILE_SIZE, MIN, MAX));
        Assertions.assertEquals(128, source.getWorldSize());
        Assertions.assertEquals(MAX, source.getMaxHeight());
        for (int tileZ = -4; tileZ < 4; tileZ++) {
            for (int tileX = -4; tileX < 4; tileX++) {
                float[] heights = load(source, 0, tileX, tileZ);
                int x = 16 * tileX + 8;
                int z = 16 * tileZ + 8;
                // 96 x 64 around the center. Only the upper row has images, on the left and on the right.
                boolean high = z > -32 && z < 0 && Math.abs(x) < 48 && Math.abs(x) > 16;
                Assertions.assertEquals(high ? MAX : MIN, heights[9 * 19 + 9], 0.001f, x + ", " + z);
            }
        }
    }

    @Test
    public void testWrongImages() throws IOException {
        int[] map = createNoise(64, 64, 16);
        ImageGrid images = new ImageGrid("wrong_%d_%d.r16", 2, 1);
        Assertions.assertThrows(AssetNotFoundException.class,
                () -> new ImageGridTileSource(assetManager, images, TILE_SIZE, MIN, MAX));
        writeHeights("wrong_0_0.r16", map, 64, 0, 0, 31);
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new ImageGridTileSource(assetManager, images, TILE_SIZE, MIN, MAX));
        writeHeights("wrong_0_0.r16", map, 64, 0, 0, 32);
        writeHeights("wrong_1_0.r16", map, 64, 0, 0, 16);
        TerrainTileSource source = new ImageGridTileSource(assetManager, images, TILE_SIZE, MIN, MAX);
        IOException exception = Assertions.assertThrows(IOException.class,
                () -> source.loadTile(0, 1, 0, new float[19 * 19]));
        Assertions.assertTrue(exception.getMessage().contains("wrong_1_0.r16"), exception.getMessage());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ImageGrid("same.png", 2, 2));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ImageGrid("column_%d.png", 4, 4));
        new ImageGrid("column_%d.png", 4, 1);
    }

    /**
     * Compares the tiles with those of one large image.
     */
    @Test
    public void testAlphaMaps() throws IOException {
        writeHeightGrid("flat_%d_%d.r16", new int[128 * 128], 128, 32, 32);
        ImageGridTileSource heights = new ImageGridTileSource(assetManager,
                new ImageGrid("flat_%d_%d.r16", 4, 4), TILE_SIZE, MIN, MAX);
        for (int mapSize : new int[]{64, 128, 256}) {
            int[] colors = createNoise(mapSize, mapSize, 32);
            Image large = new Image(Image.Format.RGBA8, mapSize, mapSize,
                    BufferUtils.createByteBuffer(4 * mapSize * mapSize), ColorSpace.Linear);
            int step = mapSize / 4;
            BufferedImage[] parts = new BufferedImage[16];
            for (int i = 0; i < 16; i++) {
                parts[i] = new BufferedImage(step, step, BufferedImage.TYPE_INT_ARGB);
            }
            for (int y = 0; y < mapSize; y++) {
                for (int x = 0; x < mapSize; x++) {
                    // Without alpha, a decoder may drop the color.
                    int argb = colors[y * mapSize + x] | 0x80000000;
                    parts[y / step * 4 + x / step].setRGB(x % step, y % step, argb);
                    large.getData(0).putInt(4 * ((mapSize - 1 - y) * mapSize + x),
                            Integer.reverseBytes(Integer.rotateLeft(argb, 8)));
                }
            }
            large.getData(0).order(ByteOrder.nativeOrder());
            String pattern = "paint" + mapSize + "_%d_%d.png";
            for (int i = 0; i < 16; i++) {
                ImageIO.write(parts[i], "png", folder.resolve(String.format(pattern, i % 4, i / 4)).toFile());
            }

            ImageGrid grid = new ImageGrid(pattern, 4, 4);
            TerrainWeightSource actual = BinaryExporter.saveAndLoad(assetManager,
                    new ImageGridWeightSource(heights, grid, grid));
            TerrainWeightSource expected = new ImageWeightSource(heights, large, large);
            Assertions.assertEquals(expected.getSamplesPerCell(), actual.getSamplesPerCell());
            Assertions.assertEquals(2, actual.getNumMaps());
            for (int level = 0; level < heights.getNumLevels(); level++) {
                int end = 64 / (TILE_SIZE << level);
                for (int z = -end; z < end; z++) {
                    for (int x = -end; x < end; x++) {
                        byte[] expectedWeights = new byte[Tile.getNumWeights(expected)];
                        byte[] weights = new byte[expectedWeights.length];
                        Assertions.assertTrue(expected.loadWeights(level, x, z, expectedWeights));
                        Assertions.assertTrue(actual.loadWeights(level, x, z, weights));
                        Assertions.assertArrayEquals(expectedWeights, weights,
                                "map " + mapSize + ", level " + level + ", tile " + x + ", " + z);
                    }
                }
            }
        }
    }

    /**
     * Alpha maps with common pixels at their edges, where some of them are missing.
     */
    @Test
    public void testMissingAlphaMaps() throws IOException {
        writeHeightGrid("land_%d_%d.r16", new int[64 * 32], 64, 32, 32);
        ImageGridTileSource heights = new ImageGridTileSource(assetManager,
                new ImageGrid("land_%d_%d.r16", 2, 1), TILE_SIZE, MIN, MAX);
        BufferedImage image = new BufferedImage(33, 33, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 33 * 33; i++) {
            image.setRGB(i % 33, i / 33, 0xFF0000FF);
        }
        ImageIO.write(image, "png", folder.resolve("blue_1_0.png").toFile());
        TerrainWeightSource source = new ImageGridWeightSource(heights, new ImageGrid("blue_%d_%d.png", 2, 1));
        Assertions.assertEquals(1, source.getSamplesPerCell());
        byte[] weights = new byte[Tile.getNumWeights(source)];
        int center = 4 * (9 * 19 + 9);
        Assertions.assertTrue(source.loadWeights(0, -1, 0, weights));
        Assertions.assertArrayEquals(new byte[]{-1, 0, 0, 0}, Arrays.copyOfRange(weights, center, center + 4));
        Assertions.assertTrue(source.loadWeights(0, 0, 0, weights));
        Assertions.assertArrayEquals(new byte[]{0, 0, -1, -1}, Arrays.copyOfRange(weights, center, center + 4));
    }

    /**
     * Every kind of image has the same heights and the same painted layers.
     */
    @Test
    public void testImageFormats() throws IOException {
        int[] types = {BufferedImage.TYPE_BYTE_GRAY, BufferedImage.TYPE_USHORT_GRAY, BufferedImage.TYPE_INT_RGB,
            BufferedImage.TYPE_INT_ARGB};
        for (int type : types) {
            BufferedImage image = new BufferedImage(32, 32, type);
            for (int i = 0; i < 32 * 32; i++) {
                int value = i / 32 * 8;
                if (type == BufferedImage.TYPE_USHORT_GRAY) {
                    image.getRaster().setSample(i % 32, i / 32, 0, 257 * value);
                } else if (type == BufferedImage.TYPE_BYTE_GRAY) {
                    image.getRaster().setSample(i % 32, i / 32, 0, value);
                } else {
                    image.setRGB(i % 32, i / 32, 0xFF000000 | value * 0x010101);
                }
            }
            ImageGrid grid = new ImageGrid("type" + type + ".png", 1, 1);
            ImageIO.write(image, "png", folder.resolve(grid.getAssetName(0, 0)).toFile());
            ImageGridTileSource source = new ImageGridTileSource(assetManager, grid, TILE_SIZE, 0f, 255f);
            float[] heights = load(source, 0, -1, 0);
            byte[] weights = new byte[4 * heights.length];
            Assertions.assertTrue(new ImageGridWeightSource(source, grid).loadWeights(0, -1, 0, weights));
            for (int z = 0; z < 15; z++) {
                int index = (z + 1) * 19 + 5;
                Assertions.assertEquals(8 * (16 + z), heights[index], 0.01f, "type " + type);
                // Corners are between two pixels.
                Assertions.assertEquals(8 * (16 + z) - 4, weights[4 * index] & 0xFF, "type " + type);
                Assertions.assertEquals(8 * (16 + z) - 4, weights[4 * index + 2] & 0xFF, "type " + type);
                Assertions.assertEquals(255, weights[4 * index + 3] & 0xFF, "type " + type);
            }
        }
    }
}
