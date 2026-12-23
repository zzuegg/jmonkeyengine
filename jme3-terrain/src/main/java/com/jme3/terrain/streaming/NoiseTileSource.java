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
import java.io.IOException;

/**
 * Generates an endless landscape from gradient noise. Octaves too fine for a level of
 * detail fade out before they reach it, so distant terrain doesn't shimmer.
 */
public class NoiseTileSource implements TerrainTileSource {

    private static final int MAX_OCTAVES = 16;

    private int tileSize;
    private int numLevels;
    private long seed;
    private float featureSize;
    private float heightScale;

    /**
     * For serialization only. Do not use.
     */
    protected NoiseTileSource() {
    }

    /**
     * Creates a noise source.
     *
     * @param tileSize the number of cells along the edge of a tile (a power of two)
     * @param numLevels the number of levels of detail. Each level doubles the view distance.
     * @param seed selects the landscape
     * @param featureSize the approximate distance between the largest mountains, in local units
     * @param heightScale the greatest height above and below zero, in local units
     */
    public NoiseTileSource(int tileSize, int numLevels, long seed, float featureSize,
            float heightScale) {
        if (tileSize < 2 || !FastMath.isPowerOfTwo(tileSize)) {
            throw new IllegalArgumentException("The tile size must be a power of two: " + tileSize);
        }
        if (numLevels < 1) {
            throw new IllegalArgumentException("At least one level is needed.");
        }
        this.tileSize = tileSize;
        this.numLevels = numLevels;
        this.seed = seed;
        this.featureSize = featureSize;
        this.heightScale = heightScale;
    }

    @Override
    public int getTileSize() {
        return tileSize;
    }

    @Override
    public int getNumLevels() {
        return numLevels;
    }

    @Override
    public int getWorldSize() {
        return 0;
    }

    @Override
    public float getMaxHeight() {
        return heightScale;
    }

    @Override
    public boolean loadTile(int level, int x, int z, float[] heights) {
        double spacing = 1L << level;
        double startX = (double) x * tileSize - 1;
        double startZ = (double) z * tileSize - 1;
        int stride = tileSize + 3;
        for (int row = 0; row < stride; row++) {
            for (int column = 0; column < stride; column++) {
                heights[row * stride + column] = computeHeight(
                        (startX + column) * spacing, (startZ + row) * spacing, spacing);
            }
        }
        return true;
    }

    private float computeHeight(double x, double z, double spacing) {
        double height = 0;
        double amplitude = 0.5;
        double slopeX = 0;
        double slopeZ = 0;
        double wavelength = featureSize;
        for (int octave = 0; octave < MAX_OCTAVES; octave++) {
            // Below two samples per wave an octave can't be represented.
            double fade = Math.min(wavelength / (2 * spacing) - 1, 1);
            if (fade <= 0) {
                break;
            }

            double sampleX = x / wavelength;
            double sampleZ = z / wavelength;
            double floorX = Math.floor(sampleX);
            double floorZ = Math.floor(sampleZ);
            long cellX = (long) floorX;
            long cellZ = (long) floorZ;
            double fx = sampleX - floorX;
            double fz = sampleZ - floorZ;

            long hash00 = hash(cellX, cellZ, octave);
            long hash10 = hash(cellX + 1, cellZ, octave);
            long hash01 = hash(cellX, cellZ + 1, octave);
            long hash11 = hash(cellX + 1, cellZ + 1, octave);
            double gx00 = gradientX(hash00);
            double gz00 = gradientZ(hash00);
            double gx10 = gradientX(hash10);
            double gz10 = gradientZ(hash10);
            double gx01 = gradientX(hash01);
            double gz01 = gradientZ(hash01);
            double gx11 = gradientX(hash11);
            double gz11 = gradientZ(hash11);

            double v00 = gx00 * fx + gz00 * fz;
            double v10 = gx10 * (fx - 1) + gz10 * fz;
            double v01 = gx01 * fx + gz01 * (fz - 1);
            double v11 = gx11 * (fx - 1) + gz11 * (fz - 1);

            double ux = fx * fx * fx * (fx * (fx * 6 - 15) + 10);
            double uz = fz * fz * fz * (fz * (fz * 6 - 15) + 10);
            double dux = 30 * fx * fx * (fx * (fx - 2) + 1);
            double duz = 30 * fz * fz * (fz * (fz - 2) + 1);
            double cross = v00 - v10 - v01 + v11;

            double value = v00 + ux * (v10 - v00) + uz * (v01 - v00) + ux * uz * cross;
            double dx = gx00 + ux * (gx10 - gx00) + uz * (gx01 - gx00)
                    + ux * uz * (gx00 - gx10 - gx01 + gx11) + dux * (v10 - v00 + uz * cross);
            double dz = gz00 + ux * (gz10 - gz00) + uz * (gz01 - gz00)
                    + ux * uz * (gz00 - gz10 - gz01 + gz11) + duz * (v01 - v00 + ux * cross);

            // Steep slopes receive less detail, which looks like erosion.
            slopeX += dx * fade;
            slopeZ += dz * fade;
            height += amplitude * fade * value / (1 + slopeX * slopeX + slopeZ * slopeZ);

            amplitude *= 0.5;
            wavelength *= 0.5;
        }

        // Each octave stays within +-1/sqrt(2), so the sum stays within +-1.
        return (float) (height * FastMath.sqrt(2) * heightScale);
    }

    private long hash(long x, long z, int octave) {
        long h = seed + octave * 0x9E3779B97F4A7C15L;
        h = mix(h ^ x * 0xBF58476D1CE4E5B9L);
        return mix(h ^ z * 0x94D049BB133111EBL);
    }

    private static long mix(long h) {
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    private static final double[] GRADIENTS_X = new double[256];
    private static final double[] GRADIENTS_Z = new double[256];

    static {
        for (int i = 0; i < 256; i++) {
            double angle = (i + 0.5) * Math.PI / 128;
            GRADIENTS_X[i] = Math.cos(angle);
            GRADIENTS_Z[i] = Math.sin(angle);
        }
    }

    private static double gradientX(long hash) {
        return GRADIENTS_X[(int) hash & 255];
    }

    private static double gradientZ(long hash) {
        return GRADIENTS_Z[(int) hash & 255];
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(tileSize, "tileSize", 0);
        capsule.write(numLevels, "numLevels", 0);
        capsule.write(seed, "seed", 0L);
        capsule.write(featureSize, "featureSize", 0f);
        capsule.write(heightScale, "heightScale", 0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        tileSize = capsule.readInt("tileSize", 0);
        numLevels = capsule.readInt("numLevels", 0);
        seed = capsule.readLong("seed", 0L);
        featureSize = capsule.readFloat("featureSize", 0f);
        heightScale = capsule.readFloat("heightScale", 0f);
    }
}
