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

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class OceanWavesTest {

    private static OceanWaves createSmall() {
        OceanWaves waves = new OceanWaves();
        waves.setResolution(64);
        waves.setQueryPrecision(2, 64);
        return waves;
    }

    /**
     * Adds up the plane waves one by one, as the definition in OceanCascade
     * says, and returns the X displacement, height and Z displacement.
     */
    private static double[] sumWaves(OceanWaves waves, int cascadeCount, double x, double z) {
        double[] result = new double[3];
        for (int c = 0; c < cascadeCount; c++) {
            OceanCascade cascade = waves.getCascades()[c];
            double step = 2.0 * Math.PI / cascade.length;
            for (int row = 0; row < cascade.size; row++) {
                for (int column = 0; column < cascade.size; column++) {
                    int i = row * cascade.size + column;
                    double omega = 2.0 * Math.PI * cascade.cycles[i] / OceanCascade.PERIOD;
                    double kx = OceanCascade.signedIndex(column, cascade.size) * step;
                    double kz = OceanCascade.signedIndex(row, cascade.size) * step;
                    double k = Math.hypot(kx, kz);
                    if (k == 0.0) {
                        continue;
                    }
                    // Each wave and its mirror image add up to twice the real part.
                    double angle = kx * x + kz * z - omega * waves.getTime();
                    double re = cascade.amplitudes[4 * i];
                    double im = cascade.amplitudes[4 * i + 1];
                    double height = 2.0 * (re * Math.cos(angle) - im * Math.sin(angle));
                    double lateral = -2.0 * (re * Math.sin(angle) + im * Math.cos(angle));
                    result[0] += kx / k * lateral;
                    result[1] += height;
                    result[2] += kz / k * lateral;
                }
            }
        }
        return result;
    }

    /**
     * Water that rests at a point must be found at the place it moved to.
     */
    @Test
    public void queriesMatchTheSumOfAllWaves() {
        OceanWaves waves = new OceanWaves();
        waves.setSeaLevel(12f);
        waves.setTime(47.3);
        double worst = 0.0;
        for (int i = 0; i < 25; i++) {
            double x = i * 31.7 - 300.0;
            double z = 211.0 - i * 47.9;
            double[] moved = sumWaves(waves, 2, x, z);
            float height = waves.getHeight((float) (x + moved[0]), (float) (z + moved[2]));
            worst = Math.max(worst, Math.abs(height - 12.0 - moved[1]));
        }
        Assertions.assertTrue(worst < 0.01 * waves.getSignificantWaveHeight(), "worst error: " + worst);
    }

    @Test
    public void waveHeightFollowsTheSpectrum() {
        OceanWaves waves = new OceanWaves();
        double variance = 0.0;
        double sum = 0.0;
        int count = 0;
        for (int t = 0; t < 8; t++) {
            waves.setTime(t * 100.0);
            for (int i = 0; i < 40; i++) {
                for (int j = 0; j < 40; j++) {
                    double[] point = {i * 20.4, j * 20.4};
                    float height = waves.getHeight((float) point[0], (float) point[1]);
                    sum += height;
                    variance += height * height;
                    count++;
                }
            }
        }
        Assertions.assertEquals(0.0, sum / count, 0.1);
        double measured = 4.0 * Math.sqrt(variance / count);
        Assertions.assertEquals(1.0, measured / waves.getSignificantWaveHeight(), 0.15);

        // The closed-form approximation of the energy in a JONSWAP spectrum:
        double g = 9.81;
        double alpha = 0.076 * Math.pow(9.0 * 9.0 / (150_000.0 * g), 0.22);
        double peak = waves.getSpectrum().peakFrequency();
        double energy = alpha * g * g / (5.0 * Math.pow(peak, 4.0)) / (1.0 - 0.287 * Math.log(3.3));
        Assertions.assertEquals(4.0 * Math.sqrt(energy), waves.getSignificantWaveHeight(), 0.1);
    }

    @Test
    public void wavesTravelWithTheWind() {
        OceanWaves waves = createSmall();
        waves.getSpectrum().setWindDirection(new Vector2f(0f, 1f));
        waves.getSpectrum().setSwell(1f);
        float step = 0.5f;
        double along = 0.0;
        double against = 0.0;
        for (int i = 0; i < 200; i++) {
            float x = i * 13f;
            float z = i * 7f;
            waves.setTime(10.0);
            float before = waves.getHeight(x, z);
            waves.setTime(10.0 + 0.05);
            // Waves near the peak move at roughly 10 m/s.
            along += Math.abs(waves.getHeight(x, z + step) - before);
            against += Math.abs(waves.getHeight(x, z - step) - before);
        }
        Assertions.assertTrue(along < 0.5 * against, along + " vs " + against);
    }

    @Test
    public void wavesRepeatWithoutAJump() {
        OceanWaves waves = createSmall();
        waves.setTime(3.0);
        float first = waves.getHeight(5f, 9f);
        waves.setTime(3.0 + 1000.0 * OceanCascade.PERIOD);
        Assertions.assertEquals(first, waves.getHeight(5f, 9f), 1e-3f);
    }

    @Test
    public void largeWavesDoNotDependOnTheResolution() {
        OceanWaves coarse = new OceanWaves();
        coarse.setResolution(128);
        OceanWaves fine = new OceanWaves();
        fine.setResolution(256);
        Assertions.assertEquals(fine.getHeight(77f, -31f), coarse.getHeight(77f, -31f), 1e-3f);
    }

    @Test
    public void normalMatchesTheSlope() {
        OceanWaves waves = createSmall();
        Vector3f normal = new Vector3f();
        float e = 1f;
        for (int i = 0; i < 20; i++) {
            float x = i * 17f;
            float z = -i * 5f;
            waves.getSurface(x, z, normal);
            Assertions.assertEquals(1f, normal.length(), 1e-5f);
            float slopeX = (waves.getHeight(x + e, z) - waves.getHeight(x - e, z)) / (2f * e);
            float slopeZ = (waves.getHeight(x, z + e) - waves.getHeight(x, z - e)) / (2f * e);
            Assertions.assertEquals(slopeX, -normal.x / normal.y, 0.12f);
            Assertions.assertEquals(slopeZ, -normal.z / normal.y, 0.12f);
        }
    }

    @Test
    public void settingsTakeEffect() {
        OceanWaves waves = createSmall();
        float before = waves.getSignificantWaveHeight();
        waves.getSpectrum().setAmplitude(0.5f);
        Assertions.assertEquals(0.5f * before, waves.getSignificantWaveHeight(), 1e-3f * before);
        waves.getSpectrum().setAmplitude(0f);
        Assertions.assertEquals(0f, waves.getHeight(3f, 4f), 0f);
        waves.setSeaLevel(-4f);
        Assertions.assertEquals(-4f, waves.getHeight(3f, 4f), 0f);
    }

    @Test
    public void ripplesFillUpToTheMeasuredRoughness() {
        OceanWaves waves = createSmall();
        double simulated = 0.0;
        for (OceanCascade cascade : waves.getCascades()) {
            simulated += cascade.slopeVariance;
        }
        Assertions.assertEquals(0.049, simulated + waves.getRippleVariance(), 0.001);
        waves.getSpectrum().setAmplitude(0f);
        Assertions.assertTrue(waves.getRippleVariance() < 0.001f, "Calm water must be a mirror.");
    }

    @Test
    public void testSaveAndLoad() {
        OceanWaves waves = createSmall();
        waves.getSpectrum().setWindSpeed(14f);
        waves.getSpectrum().setChoppiness(0.8f);
        waves.setSeed(99L);
        waves.setSeaLevel(3f);
        waves.setTime(12.5);
        waves.setCascadeLengths(500f, 90f, 17f);

        AssetManager assetManager = new DesktopAssetManager();
        OceanWaves copy = BinaryExporter.saveAndLoad(assetManager, waves);
        Assertions.assertEquals(14f, copy.getSpectrum().getWindSpeed(), 0f);
        Assertions.assertArrayEquals(new float[]{500f, 90f, 17f}, copy.getCascadeLengths(), 0f);
        Assertions.assertEquals(waves.getHeight(8f, 9f), copy.getHeight(8f, 9f), 0f);
    }

    @Test
    public void rejectsMeaninglessValues() {
        OceanWaves waves = new OceanWaves();
        Assertions.assertThrows(IllegalArgumentException.class, () -> waves.setResolution(100));
        Assertions.assertThrows(IllegalArgumentException.class, () -> waves.setCascadeLengths());
        Assertions.assertThrows(IllegalArgumentException.class, () -> waves.setCascadeLengths(10f, 20f));
        Assertions.assertThrows(IllegalArgumentException.class, () -> waves.setQueryPrecision(5, 128));
        Assertions.assertThrows(IllegalArgumentException.class, () -> waves.setTime(Double.NaN));
    }
}
