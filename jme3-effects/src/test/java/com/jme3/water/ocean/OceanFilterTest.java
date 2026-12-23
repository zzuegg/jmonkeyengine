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

public class OceanFilterTest {

    @Test
    public void testSaveAndLoad() {
        OceanFilter filter = new OceanFilter();
        verify(filter, new OceanFilter());

        filter.getWaves().getSpectrum().setWindSpeed(13f);
        filter.getWaves().setSeaLevel(4f);
        filter.setWaterType(WaterType.Coastal);
        filter.setSpeed(0.5f);
        filter.setFoamAmount(2f);
        filter.setFoamLifetime(9f);
        filter.setShoreFoamDepth(1.5f);
        filter.setRefractionStrength(0.6f);
        filter.setHazeDistance(3000f);
        filter.setCausticsStrength(0.2f);
        filter.setReflectObjects(false);
        filter.setReflectionScale(0.25f);
        filter.setEnabled(false);
        verify(filter, BinaryExporter.saveAndLoad(new DesktopAssetManager(), filter));
    }

    private static void verify(OceanFilter expected, OceanFilter actual) {
        Assertions.assertEquals("OceanFilter", actual.getName());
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
        Assertions.assertEquals(expected.isEnabled(), actual.isEnabled());
    }

    @Test
    public void rejectsMeaninglessValues() {
        OceanFilter filter = new OceanFilter();
        Assertions.assertThrows(IllegalArgumentException.class, () -> filter.setAbsorption(new Vector3f()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> filter.setFoamLifetime(0f));
        Assertions.assertThrows(IllegalArgumentException.class, () -> filter.setReflectionScale(2f));
        Assertions.assertThrows(IllegalArgumentException.class, () -> filter.setSpeed(-1f));
    }
}
