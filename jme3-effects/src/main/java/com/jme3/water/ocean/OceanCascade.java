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

/**
 * The waves of one band of wavelengths, as a sum of plane waves that repeats
 * after a certain length in X and Z.
 * <p>
 * The height at a point p is the real part of the sum, over all wave vectors k,
 * of h(k,t) * exp(i * dot(k,p)), where
 * h(k,t) = h0(k) * exp(-i * omega(k) * t) + conj(h0(-k)) * exp(i * omega(k) * t).
 */
final class OceanCascade {

    /**
     * The time after which all waves repeat (in seconds). Frequencies are
     * rounded to multiples of 2 * pi / PERIOD, so that the simulation stays
     * exact no matter how long it has been running.
     */
    static final double PERIOD = 1200.0;

    /**
     * the length after which the waves repeat (in m)
     */
    final float length;
    /**
     * the number of wave vectors along each axis
     */
    final int size;
    /**
     * h0(k) and conj(h0(-k)): 4 numbers per wave vector, row by row
     */
    final float[] amplitudes;
    /**
     * the number of oscillations per {@link #PERIOD}, row by row
     */
    final float[] cycles;
    /**
     * variance of the surface height
     */
    final double heightVariance;
    /**
     * variance of the surface slope, both axes added up
     */
    final double slopeVariance;

    /**
     * @param spectrum the energy distribution (not null, unaffected)
     * @param length the length after which the waves repeat (in m)
     * @param size the number of wave vectors along each axis
     * @param minWaveNumber the start of the band (in rad/m, inclusive)
     * @param maxWaveNumber the end of the band (in rad/m, exclusive)
     * @param seed selects one of many random seas with the same statistics
     */
    OceanCascade(OceanSpectrum spectrum, float length, int size, double minWaveNumber,
            double maxWaveNumber, long seed) {
        this.length = length;
        this.size = size;
        amplitudes = new float[4 * size * size];
        cycles = new float[size * size];

        double step = 2.0 * Math.PI / length;
        double heightSum = 0.0;
        double slopeSum = 0.0;
        for (int row = 0; row < size; row++) {
            int m = signedIndex(row, size);
            for (int column = 0; column < size; column++) {
                int n = signedIndex(column, size);
                // The highest frequency has no opposite, so it can't be real.
                if (2 * m == -size || 2 * n == -size) {
                    continue;
                }
                double kx = n * step;
                double kz = m * step;
                double k = Math.hypot(kx, kz);
                if (k == 0.0 || k < minWaveNumber || k >= maxWaveNumber) {
                    continue;
                }
                double energy = spectrum.waveVectorEnergy(kx, kz) * step * step;
                double scale = 0.5 * Math.sqrt(energy);
                int i = row * size + column;
                putAmplitude(4 * i, scale, seed, n, m, 1.0);

                int opposite = ((size - row) % size) * size + (size - column) % size;
                putAmplitude(4 * opposite + 2, scale, seed, n, m, -1.0);

                cycles[i] = Math.round(spectrum.frequency(k) * PERIOD / (2.0 * Math.PI));
                heightSum += energy;
                slopeSum += energy * k * k;
            }
        }
        heightVariance = heightSum;
        slopeVariance = slopeSum;
    }

    /**
     * Converts the position in a row or column to a number of waves per length.
     */
    static int signedIndex(int i, int size) {
        return i < size / 2 ? i : i - size;
    }

    /**
     * Draws a pair of normally distributed numbers that depends only on the
     * wave vector and the seed, so that the sea looks the same in any
     * resolution.
     */
    private void putAmplitude(int offset, double scale, long seed, int n, int m, double imaginarySign) {
        long hash = mix(seed ^ mix(((long) n << 32) ^ (m & 0xffffffffL)));
        double u = ((hash >>> 11) + 1) * 0x1.0p-53;
        double v = (mix(hash) >>> 11) * 0x1.0p-53;
        double radius = scale * Math.sqrt(-2.0 * Math.log(u));
        amplitudes[offset] = (float) (radius * Math.cos(2.0 * Math.PI * v));
        amplitudes[offset + 1] = (float) (imaginarySign * radius * Math.sin(2.0 * Math.PI * v));
    }

    /**
     * Scrambles the bits of a number (the finalizer of SplitMix64).
     */
    static long mix(long x) {
        x += 0x9e3779b97f4a7c15L;
        x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
        x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
        return x ^ (x >>> 31);
    }
}
