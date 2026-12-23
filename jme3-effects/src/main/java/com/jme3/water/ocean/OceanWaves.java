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
package com.jme3.water.ocean;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.Vector3f;
import java.io.IOException;
import java.util.Arrays;

/**
 * The moving surface of an ocean, independent of how it is drawn.
 * <p>
 * The waves are split into cascades, bands of wavelengths that each repeat
 * after a different length, so that the sum shows no visible repetition.
 * The same object drives the picture drawn by {@link OceanFilter} and answers
 * questions about the surface, so floating objects match what is on screen. It
 * needs no graphics, so a game server can use it as well: two instances with
 * equal settings, seed and time have the same waves.
 * <p>
 * Queries may come from any thread. Settings and time should be changed from
 * one thread only. The first query after a change of time calculates the waves
 * for that time, which costs around a millisecond. Without queries there is no cost.
 */
public class OceanWaves implements Savable {

    /**
     * Waves with fewer periods per cascade length are left to the next larger
     * cascade, because their repetition would be visible.
     */
    private static final double MIN_PERIODS = 6.0;
    private static final float[] DEFAULT_LENGTHS = {817f, 151f, 27.7f, 5.3f};
    /**
     * Iterations used to find the water that has moved to a point.
     */
    private static final int SEARCH_STEPS = 6;

    private OceanSpectrum spectrum = new OceanSpectrum();
    private float[] cascadeLengths = DEFAULT_LENGTHS.clone();
    private int resolution = 256;
    private int queryResolution = 128;
    private int queryCascades = 2;
    private long seed = 1L;
    private float seaLevel = 0f;
    private volatile double time = 0.0;

    private int revision = 0;
    private int cascadesRevision = -1;
    private int spectrumRevision = -1;
    private OceanCascade[] cascades;

    private final Object queryLock = new Object();
    private volatile Snapshot snapshot;
    private final Snapshot[] pool = new Snapshot[3];
    private int nextInPool = 0;
    private InverseFft2D fft;

    /**
     * Instantiates a moderate sea at height 0.
     */
    public OceanWaves() {
    }

    /**
     * Instantiates a sea with the specified waves at height 0.
     *
     * @param spectrum the wave energy (not null, alias created)
     */
    public OceanWaves(OceanSpectrum spectrum) {
        setSpectrum(spectrum);
    }

    /**
     * Returns the distribution of wave energy. Changes to it take effect
     * without further calls. Recalculating the waves takes some tens of
     * milliseconds, so change it in steps rather than on every frame.
     *
     * @return the pre-existing instance (not null)
     */
    public OceanSpectrum getSpectrum() {
        return spectrum;
    }

    /**
     * Replaces the distribution of wave energy.
     *
     * @param spectrum the desired distribution (not null, alias created)
     */
    public final void setSpectrum(OceanSpectrum spectrum) {
        if (spectrum == null) {
            throw new IllegalArgumentException("spectrum cannot be null.");
        }
        this.spectrum = spectrum;
        revision++;
    }

    /**
     * @return the height of the surface without waves (in world units)
     */
    public float getSeaLevel() {
        return seaLevel;
    }

    /**
     * Sets the height of the surface without waves.
     *
     * @param seaLevel the Y coordinate (in world units, default=0)
     */
    public void setSeaLevel(float seaLevel) {
        this.seaLevel = seaLevel;
    }

    /**
     * @return the time since the start of the simulation (in seconds)
     */
    public double getTime() {
        return time;
    }

    /**
     * Sets the time to simulate. All waves repeat after 20 minutes, so there is
     * no loss of precision at large values.
     *
     * @param time the time since the start of the simulation (in seconds)
     */
    public void setTime(double time) {
        if (Double.isNaN(time) || Double.isInfinite(time)) {
            throw new IllegalArgumentException("time must be finite: " + time);
        }
        this.time = time;
    }

    /**
     * Returns the lengths after which each cascade repeats.
     *
     * @return a new array (in world units, largest first)
     */
    public float[] getCascadeLengths() {
        return cascadeLengths.clone();
    }

    /**
     * Sets the lengths after which each cascade repeats. The first limits the
     * longest wave. Neighbors should differ by a factor of 4 to 8 that is not a
     * whole number.
     *
     * @param lengths 1 to 4 lengths (in world units, largest first, unaffected)
     */
    public void setCascadeLengths(float... lengths) {
        if (lengths.length < 1 || lengths.length > 4) {
            throw new IllegalArgumentException("There must be 1 to 4 cascades, not " + lengths.length);
        }
        for (int i = 0; i < lengths.length; i++) {
            if (!(lengths[i] > 0f) || Float.isInfinite(lengths[i]) || (i > 0 && lengths[i] >= lengths[i - 1])) {
                throw new IllegalArgumentException(
                        "Cascade lengths must be positive and decreasing: " + Arrays.toString(lengths));
            }
        }
        cascadeLengths = lengths.clone();
        queryCascades = Math.min(queryCascades, lengths.length);
        revision++;
    }

    /**
     * @return the number of grid points along each side of a cascade
     */
    public int getResolution() {
        return resolution;
    }

    /**
     * Sets the number of grid points along each side of a cascade. The large
     * waves are the same in any resolution.
     *
     * @param resolution a power of two between 32 and 1024 (default=256)
     */
    public void setResolution(int resolution) {
        checkResolution(resolution);
        this.resolution = resolution;
        revision++;
    }

    /**
     * Sets the precision of the queries.
     *
     * @param cascades how many cascades to include, starting at the largest
     * waves (&ge;1, default=2). The default covers waves longer than about
     * 5 m, which is enough for anything the size of a boat.
     * @param resolution the number of grid points along each side of a cascade
     * (a power of two between 32 and 1024, default=128)
     */
    public void setQueryPrecision(int cascades, int resolution) {
        if (cascades < 1 || cascades > cascadeLengths.length) {
            throw new IllegalArgumentException("There are " + cascadeLengths.length + " cascades, not " + cascades);
        }
        checkResolution(resolution);
        queryCascades = cascades;
        queryResolution = resolution;
        revision++;
    }

    /**
     * @return the number that selects one of many seas with equal statistics
     */
    public long getSeed() {
        return seed;
    }

    /**
     * Selects one of many random seas with equal statistics.
     *
     * @param seed any number (default=1)
     */
    public void setSeed(long seed) {
        this.seed = seed;
        revision++;
    }

    /**
     * Returns the average height of the highest third of the waves, from trough
     * to crest, which is what sailors and forecasts call the wave height.
     *
     * @return the height (in world units, &ge;0)
     */
    public float getSignificantWaveHeight() {
        double variance = 0.0;
        for (OceanCascade cascade : getCascades()) {
            variance += cascade.heightVariance;
        }
        return (float) (4.0 * Math.sqrt(variance));
    }

    /**
     * Returns the variance of the slope of ripples that are too short for the
     * cascades, so that the sea is as rough in total as Cox and Munk (1954)
     * measured for the wind speed.
     */
    float getRippleVariance() {
        double simulated = 0.0;
        for (OceanCascade cascade : getCascades()) {
            simulated += cascade.slopeVariance;
        }
        double scale = spectrum.getAmplitude() * (double) spectrum.getAmplitude();
        double measured = (0.003 + 0.00512 * spectrum.getWindSpeed()) * scale;
        return (float) Math.max(measured - simulated, 0.0003);
    }

    /**
     * Returns the height of the surface above or below a point, including the
     * sea level.
     *
     * @param x the X coordinate of the point (in world units)
     * @param z the Z coordinate of the point (in world units)
     * @return the Y coordinate of the surface (in world units)
     */
    public float getHeight(float x, float z) {
        Snapshot now = currentSnapshot();
        double[] point = new double[5];
        now.find(x, z, point);
        return (float) (seaLevel + point[3]);
    }

    /**
     * Returns the position and slope of the surface above or below a point.
     *
     * @param x the X coordinate of the point (in world units)
     * @param z the Z coordinate of the point (in world units)
     * @param storeNormal storage for the direction away from the water, with
     * length 1 (modified if not null)
     * @return the Y coordinate of the surface (in world units)
     */
    public float getSurface(float x, float z, Vector3f storeNormal) {
        Snapshot now = currentSnapshot();
        double[] point = new double[5];
        now.find(x, z, point);
        if (storeNormal != null) {
            now.normal(point[0], point[1], storeNormal);
        }
        return (float) (seaLevel + point[3]);
    }

    /**
     * Counts the changes that make the waves different.
     */
    int getRevision() {
        getCascades();
        return cascadesRevision;
    }

    /**
     * Returns the current waves, recalculating them if any setting changed.
     */
    OceanCascade[] getCascades() {
        synchronized (queryLock) {
            if (spectrumRevision != spectrum.getRevision()) {
                spectrumRevision = spectrum.getRevision();
                revision++;
            }
            if (cascadesRevision != revision) {
                cascades = createCascades();
                cascadesRevision = revision;
                snapshot = null;
            }
            return cascades;
        }
    }

    private OceanCascade[] createCascades() {
        OceanCascade[] result = new OceanCascade[cascadeLengths.length];
        double start = 0.0;
        for (int i = 0; i < result.length; i++) {
            double end = Double.POSITIVE_INFINITY;
            if (i + 1 < result.length) {
                end = MIN_PERIODS * 2.0 * Math.PI / cascadeLengths[i + 1];
            }
            result[i] = new OceanCascade(spectrum, cascadeLengths[i], resolution, start, end,
                    OceanCascade.mix(seed + i));
            start = end;
        }
        return result;
    }

    private Snapshot currentSnapshot() {
        double wanted = time;
        Snapshot latest = snapshot;
        if (latest != null && latest.time == wanted && cascadesRevision == revision
                && spectrumRevision == spectrum.getRevision()) {
            return latest;
        }
        synchronized (queryLock) {
            OceanCascade[] waves = getCascades();
            latest = snapshot;
            if (latest == null || latest.time != wanted) {
                int size = Math.min(queryResolution, resolution);
                if (fft == null || pool[0] == null || pool[0].size != size
                        || pool[0].lengths.length != queryCascades) {
                    fft = new InverseFft2D(size);
                    for (int i = 0; i < pool.length; i++) {
                        pool[i] = new Snapshot(size, queryCascades);
                    }
                }
                latest = pool[nextInPool];
                nextInPool = (nextInPool + 1) % pool.length;
                latest.calculate(waves, wanted, spectrum.getChoppiness(), fft);
                snapshot = latest;
            }
            return latest;
        }
    }

    private static void checkResolution(int resolution) {
        if (resolution < 32 || resolution > 1024 || Integer.bitCount(resolution) != 1) {
            throw new IllegalArgumentException(
                    "resolution must be a power of two between 32 and 1024: " + resolution);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(spectrum, "spectrum", null);
        oc.write(cascadeLengths, "cascadeLengths", null);
        oc.write(resolution, "resolution", 256);
        oc.write(queryResolution, "queryResolution", 128);
        oc.write(queryCascades, "queryCascades", 2);
        oc.write(seed, "seed", 1L);
        oc.write(seaLevel, "seaLevel", 0f);
        oc.write(time, "time", 0.0);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        spectrum = (OceanSpectrum) ic.readSavable("spectrum", new OceanSpectrum());
        cascadeLengths = ic.readFloatArray("cascadeLengths", DEFAULT_LENGTHS.clone());
        resolution = ic.readInt("resolution", 256);
        queryResolution = ic.readInt("queryResolution", 128);
        queryCascades = ic.readInt("queryCascades", 2);
        seed = ic.readLong("seed", 1L);
        seaLevel = ic.readFloat("seaLevel", 0f);
        time = ic.readDouble("time", 0.0);
        revision++;
    }

    /**
     * The surface at one moment, sampled on a grid per cascade.
     */
    private static final class Snapshot {

        final int size;
        final float[] lengths;
        /**
         * the surface on the grid of each cascade, row by row
         */
        private final float[][] displacementX;
        private final float[][] height;
        private final float[][] displacementZ;
        private final float[] unused;
        double time = Double.NaN;

        Snapshot(int size, int cascadeCount) {
            this.size = size;
            lengths = new float[cascadeCount];
            displacementX = new float[cascadeCount][size * size];
            height = new float[cascadeCount][size * size];
            displacementZ = new float[cascadeCount][size * size];
            unused = new float[size * size];
        }

        void calculate(OceanCascade[] cascades, double newTime, float choppiness, InverseFft2D fft) {
            for (int c = 0; c < lengths.length; c++) {
                lengths[c] = cascades[c].length;
                evolve(cascades[c], newTime, choppiness, displacementX[c], height[c], displacementZ[c]);
                fft.transform(displacementX[c], height[c]);
                fft.transform(displacementZ[c], unused);
            }
            time = newTime;
        }

        /**
         * Fills in the Fourier coefficients. Two real quantities A and B share
         * one transform by passing A + i * B: they come back as the real and
         * the imaginary part.
         */
        private void evolve(OceanCascade cascade, double newTime, float choppiness,
                float[] dx, float[] h, float[] dz) {
            double turns = newTime / OceanCascade.PERIOD;
            turns -= Math.floor(turns);
            for (int row = 0; row < size; row++) {
                int m = OceanCascade.signedIndex(row, size);
                int sourceRow = m & (cascade.size - 1);
                for (int column = 0; column < size; column++) {
                    int n = OceanCascade.signedIndex(column, size);
                    int source = sourceRow * cascade.size + (n & (cascade.size - 1));
                    int i = row * size + column;
                    float[] a = cascade.amplitudes;
                    float cycles = cascade.cycles[source];
                    if (cycles == 0f || 2 * m == -size || 2 * n == -size) {
                        dx[i] = 0f;
                        h[i] = 0f;
                        dz[i] = 0f;
                        unused[i] = 0f;
                        continue;
                    }
                    double phase = cycles * turns;
                    phase = 2.0 * Math.PI * (phase - Math.floor(phase));
                    float cos = (float) Math.cos(phase);
                    float sin = (float) Math.sin(phase);
                    int s = 4 * source;
                    float re = (a[s] + a[s + 2]) * cos + (a[s + 1] - a[s + 3]) * sin;
                    float im = (a[s + 1] + a[s + 3]) * cos + (a[s + 2] - a[s]) * sin;

                    // The displacement is i * k / |k| times the height.
                    float scale = choppiness / (float) Math.sqrt((double) n * n + (double) m * m);
                    float dxRe = -im * n * scale;
                    float dxIm = re * n * scale;
                    dx[i] = dxRe - im;
                    h[i] = dxIm + re;
                    dz[i] = -im * m * scale;
                    unused[i] = re * m * scale;
                }
            }
        }

        /**
         * Finds the water that has moved to a point.
         *
         * @param x the X coordinate of the point
         * @param z the Z coordinate of the point
         * @param store storage for: its X and Z coordinate at rest, its X
         * displacement, its height, and its Z displacement
         */
        void find(double x, double z, double[] store) {
            double restX = x;
            double restZ = z;
            for (int i = 0; i < SEARCH_STEPS; i++) {
                sample(restX, restZ, store);
                restX = x - store[2];
                restZ = z - store[4];
            }
            sample(restX, restZ, store);
        }

        void sample(double restX, double restZ, double[] store) {
            store[0] = restX;
            store[1] = restZ;
            store[2] = 0.0;
            store[3] = 0.0;
            store[4] = 0.0;
            for (int c = 0; c < lengths.length; c++) {
                double column = restX / lengths[c] * size;
                double row = restZ / lengths[c] * size;
                double column0 = Math.floor(column);
                double row0 = Math.floor(row);
                double u = column - column0;
                double v = row - row0;
                int mask = size - 1;
                for (int j = -1; j <= 2; j++) {
                    int line = (int) (((long) row0 + j) & mask) * size;
                    double rowWeight = cubicWeight(j - v);
                    for (int i = -1; i <= 2; i++) {
                        int cell = line + (int) (((long) column0 + i) & mask);
                        double weight = rowWeight * cubicWeight(i - u);
                        store[2] += weight * displacementX[c][cell];
                        store[3] += weight * height[c][cell];
                        store[4] += weight * displacementZ[c][cell];
                    }
                }
            }
        }

        /**
         * The influence of a grid point at a distance, in Catmull-Rom
         * interpolation. It keeps the slope of the surface continuous.
         */
        private static double cubicWeight(double distance) {
            double d = Math.abs(distance);
            if (d >= 2.0) {
                return 0.0;
            } else if (d >= 1.0) {
                return ((-0.5 * d + 2.5) * d - 4.0) * d + 2.0;
            } else {
                return (1.5 * d - 2.5) * d * d + 1.0;
            }
        }

        void normal(double restX, double restZ, Vector3f store) {
            double step = lengths[lengths.length - 1] / size;
            double[] low = new double[5];
            double[] high = new double[5];
            sample(restX - step, restZ, low);
            sample(restX + step, restZ, high);
            double tangentX = 2.0 * step + high[2] - low[2];
            double tangentY = high[3] - low[3];
            double tangentZ = high[4] - low[4];
            sample(restX, restZ - step, low);
            sample(restX, restZ + step, high);
            double bitangentX = high[2] - low[2];
            double bitangentY = high[3] - low[3];
            double bitangentZ = 2.0 * step + high[4] - low[4];
            store.set((float) (bitangentY * tangentZ - bitangentZ * tangentY),
                    (float) (bitangentZ * tangentX - bitangentX * tangentZ),
                    (float) (bitangentX * tangentY - bitangentY * tangentX));
            if (store.y < 0f) {
                store.negateLocal();
            }
            store.normalizeLocal();
        }
    }
}
