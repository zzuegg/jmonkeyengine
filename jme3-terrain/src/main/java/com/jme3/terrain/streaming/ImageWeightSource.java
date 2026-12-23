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

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.texture.Image;
import com.jme3.texture.image.ImageRaster;
import java.io.IOException;

/**
 * Cuts alpha maps that are held in memory into tiles, and filters them down for the coarser
 * levels of detail. Mostly useful for tools, which can save the tiles with
 * {@link AssetWeightSource#save(TerrainWeightSource, TerrainTileSource, java.io.File)}.
 */
public class ImageWeightSource implements TerrainWeightSource {

    private int tileSize;
    private int worldSize;
    private int numMaps;
    private int samplesPerCell;
    /** For each level, all maps with (size + 1)<sup>2</sup> samples. */
    private byte[][] levels;

    /**
     * For serialization only. Do not use.
     */
    protected ImageWeightSource() {
    }

    /**
     * Creates a source for alpha maps that cover a bounded terrain, laid out as for the
     * AlphaMap, AlphaMap_1 and AlphaMap_2 of a material.
     *
     * @param heights the heights of the terrain, which must be bounded (unaffected)
     * @param maps 1 to 3 square images of the same size (unaffected). They must not be compressed.
     */
    public ImageWeightSource(TerrainTileSource heights, Image... maps) {
        if (heights.getWorldSize() <= 0) {
            throw new IllegalArgumentException("Images can't cover a terrain without bounds.");
        }
        if (maps.length < 1 || maps.length > 3) {
            throw new IllegalArgumentException(
                    "There must be between 1 and 3 maps, but there are " + maps.length + ".");
        }
        int imageSize = maps[0].getWidth();
        for (Image map : maps) {
            if (map.getWidth() != imageSize || map.getHeight() != imageSize) {
                throw new IllegalArgumentException("All maps must be square and have the same size.");
            }
        }
        this.tileSize = heights.getTileSize();
        this.worldSize = heights.getWorldSize();
        this.numMaps = maps.length;
        this.samplesPerCell = 1;
        while (samplesPerCell * worldSize < imageSize) {
            samplesPerCell *= 2;
        }

        int size = worldSize * samplesPerCell;
        byte[] finest = new byte[Math.multiplyExact(4 * numMaps, Math.multiplyExact(size + 1, size + 1))];
        for (int map = 0; map < numMaps; map++) {
            resample(readPixels(maps[map]), imageSize, finest, map, size);
        }
        createLevels(finest);
    }

    private static byte[] readPixels(Image image) {
        int size = image.getWidth();
        byte[] result = new byte[Math.multiplyExact(4, size * size)];
        ImageRaster raster = ImageRaster.create(image, 0, 0, false);
        ColorRGBA color = new ColorRGBA();
        int index = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                raster.getPixel(x, y, color);
                result[index++] = toByte(color.r);
                result[index++] = toByte(color.g);
                result[index++] = toByte(color.b);
                result[index++] = toByte(color.a);
            }
        }
        return result;
    }

    private static byte toByte(float value) {
        return (byte) Math.round(255f * FastMath.saturate(value));
    }

    /**
     * Moves the samples from the centers of pixels to the corners of cells.
     */
    private static void resample(byte[] pixels, int imageSize, byte[] target, int map, int size) {
        int index = 4 * map * (size + 1) * (size + 1);
        for (int z = 0; z <= size; z++) {
            // The V axis is flipped.
            float v = FastMath.clamp((size - z) * (float) imageSize / size - 0.5f, 0f, imageSize - 1f);
            int row0 = (int) v;
            int row1 = Math.min(row0 + 1, imageSize - 1);
            float fv = v - row0;
            for (int x = 0; x <= size; x++) {
                float u = FastMath.clamp(x * (float) imageSize / size - 0.5f, 0f, imageSize - 1f);
                int column0 = (int) u;
                int column1 = Math.min(column0 + 1, imageSize - 1);
                float fu = u - column0;
                for (int channel = 0; channel < 4; channel++) {
                    float value0 = FastMath.interpolateLinear(fu,
                            pixels[4 * (row0 * imageSize + column0) + channel] & 0xFF,
                            pixels[4 * (row0 * imageSize + column1) + channel] & 0xFF);
                    float value1 = FastMath.interpolateLinear(fu,
                            pixels[4 * (row1 * imageSize + column0) + channel] & 0xFF,
                            pixels[4 * (row1 * imageSize + column1) + channel] & 0xFF);
                    target[index++] = (byte) Math.round(
                            FastMath.interpolateLinear(fv, value0, value1));
                }
            }
        }
    }

    private void createLevels(byte[] finest) {
        // as in HeightMapTileSource
        int numLevels = Integer.numberOfTrailingZeros(worldSize / tileSize);
        levels = new byte[numLevels][];
        levels[0] = finest;
        for (int level = 1; level < numLevels; level++) {
            levels[level] = reduce(levels[level - 1], (worldSize * samplesPerCell) >> (level - 1));
        }
    }

    private byte[] reduce(byte[] fine, int fineSize) {
        int size = fineSize / 2;
        int fineWidth = fineSize + 1;
        byte[] coarse = new byte[4 * numMaps * (size + 1) * (size + 1)];
        int index = 0;
        for (int map = 0; map < numMaps; map++) {
            for (int z = 0; z <= size; z++) {
                for (int x = 0; x <= size; x++) {
                    for (int channel = 0; channel < 4; channel++) {
                        int sum = 0;
                        for (int dz = -1; dz <= 1; dz++) {
                            int row = map * fineWidth + Math.max(0, Math.min(2 * z + dz, fineSize));
                            for (int dx = -1; dx <= 1; dx++) {
                                int column = Math.max(0, Math.min(2 * x + dx, fineSize));
                                int weight = (dz == 0 ? 2 : 1) * (dx == 0 ? 2 : 1);
                                sum += weight * (fine[4 * (row * fineWidth + column) + channel] & 0xFF);
                            }
                        }
                        coarse[index++] = (byte) ((sum + 8) / 16);
                    }
                }
            }
        }
        return coarse;
    }

    @Override
    public int getTileSize() {
        return tileSize;
    }

    @Override
    public int getNumMaps() {
        return numMaps;
    }

    @Override
    public int getSamplesPerCell() {
        return samplesPerCell;
    }

    @Override
    public boolean loadWeights(int level, int x, int z, byte[] weights) {
        if (level >= levels.length) {
            return false;
        }
        int size = (worldSize * samplesPerCell) >> level;
        int tileSamples = tileSize * samplesPerCell;
        int startX = x * tileSamples + size / 2;
        int startZ = z * tileSamples + size / 2;
        if (startX < 0 || startZ < 0 || startX >= size || startZ >= size) {
            return false;
        }

        byte[] source = levels[level];
        int stride = tileSamples + 3;
        for (int map = 0; map < numMaps; map++) {
            for (int row = 0; row < stride; row++) {
                int sourceRow = map * (size + 1) + Math.max(0, Math.min(startZ + row - 1, size));
                for (int column = 0; column < stride; column++) {
                    int sourceColumn = Math.max(0, Math.min(startX + column - 1, size));
                    System.arraycopy(source, 4 * (sourceRow * (size + 1) + sourceColumn),
                            weights, 4 * ((map * stride + row) * stride + column), 4);
                }
            }
        }
        return true;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(tileSize, "tileSize", 0);
        capsule.write(worldSize, "worldSize", 0);
        capsule.write(numMaps, "numMaps", 0);
        capsule.write(samplesPerCell, "samplesPerCell", 1);
        capsule.write(levels[0], "weights", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        tileSize = capsule.readInt("tileSize", 0);
        worldSize = capsule.readInt("worldSize", 0);
        numMaps = capsule.readInt("numMaps", 0);
        samplesPerCell = capsule.readInt("samplesPerCell", 1);
        createLevels(capsule.readByteArray("weights", null));
    }
}
