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
package com.jme3.atmosphere;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * Checks the atmosphere's light against what is known about the real sky.
 */
public class AtmosphereModelTest {

    private static Vector3f elevation(float degrees) {
        float angle = degrees * FastMath.DEG_TO_RAD;
        return new Vector3f(FastMath.cos(angle), FastMath.sin(angle), 0f);
    }

    private static float luminance(ColorRGBA color) {
        return 0.2126f * color.r + 0.7152f * color.g + 0.0722f * color.b;
    }

    @Test
    public void testZenithTransmittanceMatchesOpticalDepth() {
        ColorRGBA light = new AtmosphereModel(new AtmosphereParameters()).getSunTransmittance(0f, 1f, null);
        // Coefficient times scale height for the gas and the haze, and times the half width for the ozone.
        assertEquals(Math.exp(-(5.802e-3 * 8 + 4.436e-3 * 1.2 + 0.650e-3 * 15)), light.r, 2e-3);
        assertEquals(Math.exp(-(13.558e-3 * 8 + 4.436e-3 * 1.2 + 1.881e-3 * 15)), light.g, 2e-3);
        assertEquals(Math.exp(-(33.1e-3 * 8 + 4.436e-3 * 1.2 + 0.085e-3 * 15)), light.b, 2e-3);
    }

    @Test
    public void testSunReddensAndDisappearsAtTheHorizon() {
        AtmosphereModel model = new AtmosphereModel(new AtmosphereParameters());
        ColorRGBA noon = model.getSunTransmittance(0f, 1f, null);
        ColorRGBA sunset = model.getSunTransmittance(0f, FastMath.sin(2f * FastMath.DEG_TO_RAD), null);
        ColorRGBA night = model.getSunTransmittance(0f, FastMath.sin(-2f * FastMath.DEG_TO_RAD), null);
        assertTrue(noon.b / noon.r > 0.7f, "noon " + noon);
        assertTrue(sunset.b / sunset.r < 0.1f, "sunset " + sunset);
        assertEquals(0f, luminance(night));
        // From a mountain the sun is still visible below the horizontal.
        assertTrue(luminance(model.getSunTransmittance(4f, FastMath.sin(-1f * FastMath.DEG_TO_RAD), null)) > 0f);
    }

    @Test
    public void testClearSkyIsBlueAndMuchDimmerThanTheSun() {
        AtmosphereModel model = new AtmosphereModel(new AtmosphereParameters());
        ColorRGBA zenith = model.getSkyRadiance(0f, Vector3f.UNIT_Y, elevation(45f), null);
        assertTrue(zenith.b > 2f * zenith.r, "zenith " + zenith);
        ColorRGBA irradiance = model.getSkyIrradiance(0f, elevation(45f), null);
        float share = luminance(irradiance) / (FastMath.sin(FastMath.QUARTER_PI)
                * luminance(model.getSunTransmittance(0f, FastMath.sin(FastMath.QUARTER_PI), null)));
        // Measured clear skies deliver about a tenth to a fifth of the direct light.
        assertTrue(share > 0.05f && share < 0.3f, "share " + share);
    }

    @Test
    public void testTwilightFadesSmoothly() {
        AtmosphereModel model = new AtmosphereModel(new AtmosphereParameters());
        float previous = Float.MAX_VALUE;
        for (float degrees = 5f; degrees >= -18f; degrees -= 0.5f) {
            float light = luminance(model.getSkyIrradiance(0f, elevation(degrees), null));
            assertTrue(light >= 0f && light < previous, "at " + degrees + " degrees: " + light + " after " + previous);
            previous = light;
        }
        assertTrue(previous < 1e-5f, "astronomical night " + previous);
    }

    @Test
    public void testAirlessPlanetHasBlackSky() {
        AtmosphereParameters parameters = new AtmosphereParameters();
        parameters.setHaze(0f);
        parameters.setRayleighScattering(Vector3f.ZERO);
        parameters.setOzoneAbsorption(Vector3f.ZERO);
        AtmosphereModel model = new AtmosphereModel(parameters);
        assertEquals(0f, luminance(model.getSkyRadiance(0f, Vector3f.UNIT_Y, elevation(45f), null)));
        assertEquals(1f, luminance(model.getSunTransmittance(0f, 1f, null)), 1e-5f);
    }

    @Test
    public void testChangedParametersTakeEffect() {
        AtmosphereParameters parameters = new AtmosphereParameters();
        AtmosphereModel model = new AtmosphereModel(parameters);
        float clear = luminance(model.getSunTransmittance(0f, 0.5f, null));
        parameters.setHaze(10f);
        assertTrue(luminance(model.getSunTransmittance(0f, 0.5f, null)) < 0.95f * clear);
    }

    @Test
    public void testOutsideTheAtmosphere() {
        AtmosphereModel model = new AtmosphereModel(new AtmosphereParameters());
        ColorRGBA space = model.getSunTransmittance(400f, 1f, null);
        assertEquals(1f, luminance(space), 1e-5f);
        assertEquals(0f, luminance(model.getSkyRadiance(400f, Vector3f.UNIT_Y, elevation(45f), null)));
        assertTrue(luminance(model.getSkyRadiance(400f, new Vector3f(0f, -1f, 0f), elevation(45f), null)) > 0f);
    }

    @Test
    public void testParametersSurviveSavingAndCloning() {
        AtmosphereParameters parameters = new AtmosphereParameters();
        parameters.setPlanetRadius(3390f);
        parameters.setMieScattering(new Vector3f(0.1f, 0.2f, 0f));
        parameters.setMieAnisotropy(0f);
        parameters.setOzoneLayer(0f, 5f);
        AtmosphereParameters loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(), parameters);
        for (AtmosphereParameters copy : new AtmosphereParameters[]{loaded, parameters.clone()}) {
            assertEquals(3390f, copy.getPlanetRadius());
            assertEquals(new Vector3f(0.1f, 0.2f, 0f), copy.getMieScattering(null));
            assertEquals(0f, copy.getMieAnisotropy());
            assertEquals(0f, copy.getOzoneAltitude());
            assertEquals(5f, copy.getOzoneHalfWidth());
            assertEquals(parameters.getRayleighScattering(null), copy.getRayleighScattering(null));
        }
        parameters.clone().setMieScattering(Vector3f.ZERO);
        assertEquals(0.1f, parameters.getMieScattering(null).x);
    }

    @Test
    public void testInvalidParametersAreRejected() {
        AtmosphereParameters parameters = new AtmosphereParameters();
        assertThrows(IllegalArgumentException.class, () -> parameters.setHaze(-1f));
        assertThrows(IllegalArgumentException.class, () -> parameters.setThickness(0f));
        assertThrows(IllegalArgumentException.class, () -> parameters.setMieAnisotropy(1f));
        assertThrows(IllegalArgumentException.class, () -> parameters.setPlanetRadius(Float.NaN));
    }
}
