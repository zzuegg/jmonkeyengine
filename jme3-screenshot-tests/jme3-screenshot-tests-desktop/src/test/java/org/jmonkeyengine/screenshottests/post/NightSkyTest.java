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
package org.jmonkeyengine.screenshottests.post;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.NightSky;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * Tests the light of an {@link Atmosphere} with a {@link NightSky}.
 */
class NightSkyTest {

    private final AssetManager assetManager = new DesktopAssetManager(true);
    private final Atmosphere atmosphere = new Atmosphere(assetManager);

    private void setSunHeight(float sine) {
        atmosphere.setSunDirection(new Vector3f((float) Math.sqrt(1 - sine * sine), sine, 0));
    }

    @Test
    void withoutNightSkyTheSunStaysTheLight() {
        setSunHeight(-0.5f);
        assertFalse(atmosphere.isMoonlit());
        assertEquals(atmosphere.getSunDirection(null), atmosphere.getLightDirection(null));
        assertEquals(atmosphere.getSunLightColor(0, null), atmosphere.getLightColor(0, null));
    }

    @Test
    void theMoonFollowsTheSunWithoutAJump() {
        NightSky night = new NightSky();
        night.setMoonDirection(new Vector3f(-1, 0.6f, 0));
        atmosphere.setNightSky(night);
        float last = -1;
        for (float sine = 0.1f; sine > -0.5f; sine -= 0.002f) {
            setSunHeight(sine);
            ColorRGBA color = atmosphere.getLightColor(0, null);
            if (last >= 0) {
                assertTrue(Math.abs(color.g - last) < 0.5f, "from " + last + " to " + color.g + " at " + sine);
                assertTrue(sine > -0.05f || Math.abs(color.g - last) < 0.05f, "a jump at " + sine);
            }
            last = color.g;
        }
        assertTrue(atmosphere.isMoonlit());
        assertEquals(night.getMoonDirection(null), atmosphere.getLightDirection(null));
        assertTrue(last > 0.05f, "too dark: " + last);
    }

    @Test
    void aNewMoonGivesNoLight() {
        NightSky night = new NightSky();
        atmosphere.setNightSky(night);
        setSunHeight(-0.5f);
        night.setMoonDirection(atmosphere.getSunDirection(null));
        assertEquals(0, atmosphere.getLightColor(0, null).g, 1e-6f);
        night.setMoonBrightness(0);
        assertFalse(atmosphere.isMoonlit());
    }

    @Test
    void savesAndLoads() {
        assertNull(BinaryExporter.saveAndLoad(assetManager, atmosphere).getNightSky());
        NightSky night = new NightSky();
        night.setMoonDirection(new Vector3f(1, 2, 3));
        night.setStarRotation(new Quaternion().fromAngles(1, 2, 3));
        night.setMoonAngularRadius(0.02f);
        night.setMoonBrightness(0.3f);
        night.setStarBrightness(2);
        atmosphere.setNightSky(night);
        NightSky loaded = BinaryExporter.saveAndLoad(assetManager, atmosphere).getNightSky();
        assertEquals(night.getMoonDirection(null), loaded.getMoonDirection(null));
        assertEquals(night.getStarRotation(null), loaded.getStarRotation(null));
        assertEquals(0.02f, loaded.getMoonAngularRadius());
        assertEquals(0.3f, loaded.getMoonBrightness());
        assertEquals(2, loaded.getStarBrightness());
    }

    @Test
    void refusesWrongValues() {
        NightSky night = new NightSky();
        assertThrows(IllegalArgumentException.class, () -> night.setMoonDirection(new Vector3f()));
        assertThrows(IllegalArgumentException.class, () -> night.setMoonBrightness(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> night.setStarBrightness(-1));
        assertThrows(IllegalArgumentException.class, () -> night.setMoonAngularRadius(0));
        assertThrows(IllegalArgumentException.class, () -> night.setStarRotation(new Quaternion(0, 0, 0, 0)));
    }
}
