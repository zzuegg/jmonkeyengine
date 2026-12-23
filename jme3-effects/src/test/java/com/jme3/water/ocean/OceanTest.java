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

import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.Vector3f;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class OceanTest {

    @Test
    public void testSaveAndLoad() {
        Ocean ocean = new Ocean();
        verify(ocean, new Ocean());

        ocean.getWaves().getSpectrum().setWindSpeed(13f);
        ocean.getWaves().setSeaLevel(4f);
        ocean.setWaterType(WaterType.Coastal);
        ocean.setSpeed(0.5f);
        ocean.setFoamAmount(2f);
        ocean.setFoamLifetime(9f);
        ocean.setShoreFoamDepth(1.5f);
        ocean.setRefractionStrength(0.6f);
        ocean.setHazeDistance(3000f);
        ocean.setCausticsStrength(0.2f);
        ocean.setReflectObjects(false);
        ocean.setReflectionScale(0.25f);
        ocean.setShadowDistance(250f);
        ocean.setShadowMapSize(512);
        verify(ocean, BinaryExporter.saveAndLoad(new DesktopAssetManager(), ocean));
    }

    private static void verify(Ocean expected, Ocean actual) {
        Assertions.assertEquals(expected.getWaves().getSpectrum().getWindSpeed(),
                actual.getWaves().getSpectrum().getWindSpeed(), 0f);
        Assertions.assertEquals(expected.getWaves().getSeaLevel(), actual.getWaves().getSeaLevel(), 0f);
        Assertions.assertEquals(expected.getAbsorption(), actual.getAbsorption());
        Assertions.assertEquals(expected.getScattering(), actual.getScattering());
        Assertions.assertEquals(expected.getSpeed(), actual.getSpeed(), 0f);
        Assertions.assertEquals(expected.getFoamAmount(), actual.getFoamAmount(), 0f);
        Assertions.assertEquals(expected.getFoamLifetime(), actual.getFoamLifetime(), 0f);
        Assertions.assertEquals(expected.getShoreFoamDepth(), actual.getShoreFoamDepth(), 0f);
        Assertions.assertEquals(expected.getRefractionStrength(), actual.getRefractionStrength(), 0f);
        Assertions.assertEquals(expected.getHazeDistance(), actual.getHazeDistance(), 0f);
        Assertions.assertEquals(expected.getCausticsStrength(), actual.getCausticsStrength(), 0f);
        Assertions.assertEquals(expected.isReflectObjects(), actual.isReflectObjects());
        Assertions.assertEquals(expected.getReflectionScale(), actual.getReflectionScale(), 0f);
        Assertions.assertEquals(expected.getShadowDistance(), actual.getShadowDistance(), 0f);
        Assertions.assertEquals(expected.getShadowMapSize(), actual.getShadowMapSize());
    }

    @Test
    public void rejectsMeaninglessValues() {
        Ocean ocean = new Ocean();
        Assertions.assertThrows(IllegalArgumentException.class, () -> ocean.setAbsorption(new Vector3f()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ocean.setFoamLifetime(0f));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ocean.setReflectionScale(2f));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ocean.setSpeed(-1f));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ocean.setShadowDistance(Float.NaN));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ocean.setShadowMapSize(1000));
    }

    @Test
    public void severalViewsMoveTimeOncePerFrame() {
        Ocean ocean = new Ocean();
        ocean.setSpeed(2f);
        Object left = new Object();
        Object right = new Object();
        for (int frame = 1; frame <= 3; frame++) {
            ocean.advance(left, 0.5f);
            ocean.advance(right, 0.5f);
            Assertions.assertEquals(frame, ocean.getWaves().getTime(), 1e-6);
        }
        // The left view is gone.
        for (int frame = 4; frame <= 6; frame++) {
            ocean.advance(right, 0.5f);
            Assertions.assertEquals(frame, ocean.getWaves().getTime(), 1e-6);
        }
    }
}
