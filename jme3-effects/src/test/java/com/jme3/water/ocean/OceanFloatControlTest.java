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
import com.jme3.scene.Node;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class OceanFloatControlTest {

    private static OceanWaves createWaves() {
        OceanWaves waves = new OceanWaves();
        waves.setResolution(64);
        waves.setQueryPrecision(1, 64);
        waves.setSeaLevel(5f);
        waves.setTime(8.0);
        return waves;
    }

    @Test
    public void smallObjectLiesOnTheSurface() {
        OceanWaves waves = createWaves();
        for (int i = 0; i < 10; i++) {
            Node parent = new Node();
            parent.setLocalTranslation(100f, -7f, 0f);
            Node buoy = new Node();
            buoy.setLocalTranslation(i * 30f, 0f, 11f);
            parent.attachChild(buoy);
            OceanFloatControl control = new OceanFloatControl(waves, 0.5f, 0.5f);
            control.setHeading(i);
            buoy.addControl(control);
            buoy.updateLogicalState(0.02f);

            Vector3f normal = new Vector3f();
            float height = waves.getSurface(100f + i * 30f, 11f, normal);
            Assertions.assertEquals(height, buoy.getWorldTranslation().y, 0.01f);
            Vector3f up = buoy.getWorldRotation().mult(Vector3f.UNIT_Y);
            Assertions.assertTrue(up.dot(normal) > 0.999f, up + " vs " + normal);
            Vector3f front = buoy.getWorldRotation().mult(Vector3f.UNIT_Z);
            Vector3f expected = new Vector3f((float) Math.sin(i), 0f, (float) Math.cos(i));
            Assertions.assertTrue(front.dot(expected) > 0.95f, front + " vs " + expected);
        }
    }

    @Test
    public void heavyObjectFollowsSlowly() {
        OceanWaves waves = createWaves();
        waves.getSpectrum().setAmplitude(0f);
        Node raft = new Node();
        OceanFloatControl control = new OceanFloatControl(waves, 4f, 4f);
        control.setResponseTime(1f);
        raft.addControl(control);
        raft.updateLogicalState(0.02f);
        Assertions.assertEquals(5f, raft.getLocalTranslation().y, 1e-4f);

        waves.setSeaLevel(6f);
        raft.updateLogicalState(1f);
        Assertions.assertEquals(6f - Math.exp(-1.0), raft.getLocalTranslation().y, 1e-3f);
    }

    @Test
    public void testSaveAndLoad() {
        OceanFloatControl control = new OceanFloatControl(createWaves(), 6f, 2f);
        control.setHeading(1.5f);
        control.setHeightOffset(-0.4f);
        control.setResponseTime(0.7f);
        Node boat = new Node();
        boat.addControl(control);

        Node copy = BinaryExporter.saveAndLoad(new DesktopAssetManager(), boat);
        OceanFloatControl loaded = copy.getControl(OceanFloatControl.class);
        Assertions.assertEquals(1.5f, loaded.getHeading(), 0f);
        Assertions.assertEquals(-0.4f, loaded.getHeightOffset(), 0f);
        Assertions.assertEquals(0.7f, loaded.getResponseTime(), 0f);
        boat.updateLogicalState(0.1f);
        copy.updateLogicalState(0.1f);
        Assertions.assertEquals(boat.getLocalTranslation(), copy.getLocalTranslation());
    }
}
