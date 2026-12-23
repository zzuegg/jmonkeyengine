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

import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.Vector2f;
import org.junit.jupiter.api.Test;

public class CloudParametersTest {

    @Test
    public void testParametersSurviveSavingAndCloning() {
        CloudParameters parameters = new CloudParameters();
        parameters.setCoverage(0f);
        parameters.setDevelopment(0.1f);
        parameters.setDensity(20f);
        parameters.setDetail(0.3f);
        parameters.setBaseAltitude(4f);
        parameters.setThickness(5f);
        parameters.setScale(0.6f);
        parameters.setWind(new Vector2f(7f, 8f));
        CloudParameters clone = parameters.clone();
        CloudParameters loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(), parameters);
        parameters.setWind(new Vector2f());
        for (CloudParameters copy : new CloudParameters[]{clone, loaded}) {
            assertEquals(0f, copy.getCoverage());
            assertEquals(0.1f, copy.getDevelopment());
            assertEquals(20f, copy.getDensity());
            assertEquals(0.3f, copy.getDetail());
            assertEquals(4f, copy.getBaseAltitude());
            assertEquals(5f, copy.getThickness());
            assertEquals(0.6f, copy.getScale());
            assertEquals(new Vector2f(7f, 8f), copy.getWind(null));
        }
    }

    @Test
    public void testInvalidParametersAreRejected() {
        CloudParameters parameters = new CloudParameters();
        assertThrows(IllegalArgumentException.class, () -> parameters.setCoverage(1.1f));
        assertThrows(IllegalArgumentException.class, () -> parameters.setDetail(-0.1f));
        assertThrows(IllegalArgumentException.class, () -> parameters.setDensity(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> parameters.setThickness(0f));
        assertThrows(IllegalArgumentException.class, () -> parameters.setWind(new Vector2f(Float.NaN, 0f)));
    }

    @Test
    public void testViewsShareTheWind() {
        CloudParameters parameters = new CloudParameters();
        parameters.setWind(new Vector2f(10f, 0f));
        double first = Double.NaN;
        for (int i = 0; i < 100; i++) {
            first = parameters.advance(first, 0.1f);
        }
        assertEquals(0.1, parameters.getDriftX(), 1e-6);

        // A second view joins, in turns with the first one.
        double second = Double.NaN;
        for (int i = 0; i < 100; i++) {
            first = parameters.advance(first, 0.1f);
            second = parameters.advance(second, 0.1f);
        }
        assertEquals(0.2, parameters.getDriftX(), 1e-6);

        // The first view pauses, comes back, and stays alone.
        for (int i = 0; i < 100; i++) {
            second = parameters.advance(second, 0.1f);
        }
        assertEquals(0.3, parameters.getDriftX(), 1e-6);
        for (int i = 0; i < 101; i++) {
            first = parameters.advance(first, 0.1f);
        }
        assertEquals(0.4, parameters.getDriftX(), 1e-6);
    }
}
