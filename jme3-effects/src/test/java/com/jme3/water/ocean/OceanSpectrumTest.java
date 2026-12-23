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

import com.jme3.math.Vector2f;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class OceanSpectrumTest {

    @Test
    public void logGammaMatchesFactorials() {
        Assertions.assertEquals(0.0, OceanSpectrum.logGamma(1.0), 1e-9);
        Assertions.assertEquals(Math.log(24.0), OceanSpectrum.logGamma(5.0), 1e-9);
        Assertions.assertEquals(0.5 * Math.log(Math.PI), OceanSpectrum.logGamma(0.5), 1e-9);
    }

    /**
     * Turning energy per frequency into energy per wave vector must not create
     * or lose energy.
     */
    @Test
    public void wavesCarryTheEnergyOfTheFrequencies() {
        OceanSpectrum spectrum = new OceanSpectrum();
        spectrum.setShortestWave(1e-6f);
        double low = 0.02;
        double high = 5.0;

        double perFrequency = 0.0;
        double start = spectrum.frequency(low);
        double end = spectrum.frequency(high);
        int steps = 20000;
        for (int i = 0; i < steps; i++) {
            double omega = start + (end - start) * (i + 0.5) / steps;
            perFrequency += spectrum.energy(omega) * (end - start) / steps;
        }

        double perVector = 0.0;
        int radii = 1500;
        int angles = 240;
        double ratio = Math.log(high / low) / radii;
        for (int i = 0; i < radii; i++) {
            double k = low * Math.exp(ratio * (i + 0.5));
            for (int j = 0; j < angles; j++) {
                double angle = 2.0 * Math.PI * j / angles;
                perVector += spectrum.waveVectorEnergy(k * Math.cos(angle), k * Math.sin(angle))
                        * k * k * ratio * 2.0 * Math.PI / angles;
            }
        }
        Assertions.assertEquals(1.0, perVector / perFrequency, 0.01);
    }

    @Test
    public void wavesFollowTheWind() {
        OceanSpectrum spectrum = new OceanSpectrum();
        spectrum.setWindDirection(new Vector2f(0f, -3f));
        double downwind = spectrum.waveVectorEnergy(0.0, -0.15);
        Assertions.assertTrue(downwind > 5.0 * spectrum.waveVectorEnergy(0.15, 0.0));
        Assertions.assertTrue(downwind > 100.0 * spectrum.waveVectorEnergy(0.0, 0.15));
    }

    @Test
    public void rejectsMeaninglessValues() {
        OceanSpectrum spectrum = new OceanSpectrum();
        Assertions.assertThrows(IllegalArgumentException.class, () -> spectrum.setWindSpeed(0f));
        Assertions.assertThrows(IllegalArgumentException.class, () -> spectrum.setWindSpeed(Float.NaN));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> spectrum.setWindDirection(new Vector2f()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> spectrum.setSwell(1.5f));
    }
}
