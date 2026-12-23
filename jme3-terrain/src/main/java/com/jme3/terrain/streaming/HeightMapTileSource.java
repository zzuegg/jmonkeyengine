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
import com.jme3.math.FastMath;
import com.jme3.terrain.heightmap.HeightMap;
import java.io.IOException;

/**
 * Cuts a heightmap that is held in memory into tiles, and filters it down for the coarser
 * levels of detail.
 */
public class HeightMapTileSource implements TerrainTileSource {

    private int tileSize;
    private float[][] levels;
    private float maxHeight;

    /**
     * For serialization only. Do not use.
     */
    protected HeightMapTileSource() {
    }

    /**
     * Creates a source for a square heightmap.
     *
     * @param heightMap the heights, row by row, such as from {@link HeightMap#getHeightMap()}.
     *     The number of samples along an edge must be tileSize * 2<sup>n</sup> + 1 with
     *     n&ge;1, or tileSize * 2<sup>n</sup>, in which case the last row and column are
     *     repeated. Not copied for the former, so don't modify it afterwards.
     * @param tileSize the number of cells along the edge of a tile (a power of two)
     */
    public HeightMapTileSource(float[] heightMap, int tileSize) {
        if (tileSize < 2 || !FastMath.isPowerOfTwo(tileSize)) {
            throw new IllegalArgumentException("The tile size must be a power of two: " + tileSize);
        }
        int samples = (int) Math.round(Math.sqrt(heightMap.length));
        if (samples * samples != heightMap.length) {
            throw new IllegalArgumentException("The heightmap must be square.");
        }
        if (FastMath.isPowerOfTwo(samples)) {
            heightMap = repeatEdge(heightMap, samples);
            samples++;
        }
        int size = samples - 1;
        if (!FastMath.isPowerOfTwo(size) || size < 2 * tileSize) {
            throw new IllegalArgumentException("The heightmap must have tileSize * 2^n + 1 samples"
                    + " along each edge, with n >= 1, but has " + samples + ".");
        }

        this.tileSize = tileSize;
        createLevels(heightMap, size);
    }

    private static float[] repeatEdge(float[] heightMap, int samples) {
        int newSamples = samples + 1;
        float[] result = new float[newSamples * newSamples];
        for (int z = 0; z < newSamples; z++) {
            int row = Math.min(z, samples - 1) * samples;
            System.arraycopy(heightMap, row, result, z * newSamples, samples);
            result[z * newSamples + samples] = heightMap[row + samples - 1];
        }
        return result;
    }

    private void createLevels(float[] heightMap, int size) {
        // The coarsest level has 2x2 tiles that meet at the center of the terrain.
        int numLevels = Integer.numberOfTrailingZeros(size / tileSize);
        levels = new float[numLevels][];
        levels[0] = heightMap;
        for (int level = 1; level < numLevels; level++) {
            levels[level] = reduce(levels[level - 1], size >> (level - 1));
        }

        maxHeight = Float.NEGATIVE_INFINITY;
        for (float height : heightMap) {
            maxHeight = Math.max(maxHeight, height);
        }
    }

    private static float[] reduce(float[] fine, int fineSize) {
        int size = fineSize / 2;
        float[] coarse = new float[(size + 1) * (size + 1)];
        for (int z = 0; z <= size; z++) {
            int row1 = 2 * z * (fineSize + 1);
            int row0 = z == 0 ? row1 : row1 - (fineSize + 1);
            int row2 = z == size ? row1 : row1 + (fineSize + 1);
            for (int x = 0; x <= size; x++) {
                int column1 = 2 * x;
                int column0 = Math.max(column1 - 1, 0);
                int column2 = Math.min(column1 + 1, fineSize);
                float sum0 = fine[row0 + column0] + 2f * fine[row0 + column1] + fine[row0 + column2];
                float sum1 = fine[row1 + column0] + 2f * fine[row1 + column1] + fine[row1 + column2];
                float sum2 = fine[row2 + column0] + 2f * fine[row2 + column1] + fine[row2 + column2];
                coarse[z * (size + 1) + x] = (sum0 + 2f * sum1 + sum2) / 16f;
            }
        }
        return coarse;
    }

    @Override
    public int getTileSize() {
        return tileSize;
    }

    @Override
    public int getNumLevels() {
        return levels.length;
    }

    @Override
    public int getWorldSize() {
        return tileSize << levels.length;
    }

    @Override
    public float getMaxHeight() {
        return maxHeight;
    }

    @Override
    public boolean loadTile(int level, int x, int z, float[] heights) {
        int size = getWorldSize() >> level;
        int startX = x * tileSize + size / 2;
        int startZ = z * tileSize + size / 2;
        if (startX < 0 || startZ < 0 || startX >= size || startZ >= size) {
            return false;
        }

        float[] map = levels[level];
        int stride = tileSize + 3;
        for (int row = 0; row < stride; row++) {
            int mapRow = Math.max(0, Math.min(startZ + row - 1, size)) * (size + 1);
            for (int column = 0; column < stride; column++) {
                int mapColumn = Math.max(0, Math.min(startX + column - 1, size));
                heights[row * stride + column] = map[mapRow + mapColumn];
            }
        }
        return true;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(tileSize, "tileSize", 0);
        capsule.write(levels[0], "heightMap", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        tileSize = capsule.readInt("tileSize", 0);
        float[] heightMap = capsule.readFloatArray("heightMap", null);
        createLevels(heightMap, (int) Math.round(Math.sqrt(heightMap.length)) - 1);
    }
}
