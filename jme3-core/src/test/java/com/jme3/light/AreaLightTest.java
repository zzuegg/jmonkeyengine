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
package com.jme3.light;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.AreaLight.Shape;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.control.LightControl;
import com.jme3.util.TempVars;
import org.junit.jupiter.api.Test;

public class AreaLightTest {

    private static void assertClose(Vector3f expected, Vector3f actual) {
        assertTrue(expected.distance(actual) < 1e-5f, "expected " + expected + " but was " + actual);
    }

    private static AreaLight createLight() {
        AreaLight light = new AreaLight(Shape.Tube, 3f, 0.2f, new Vector3f(1f, 2f, 3f), ColorRGBA.Orange);
        light.setDirection(new Vector3f(1f, -1f, 0f), Vector3f.UNIT_Y);
        light.setRange(7f);
        light.setTwoSided(true);
        light.setName("tube");
        return light;
    }

    private static void check(AreaLight light) {
        AreaLight expected = createLight();
        assertEquals(expected.getShape(), light.getShape());
        assertEquals(3f, light.getWidth());
        assertEquals(0.2f, light.getHeight());
        assertEquals(7f, light.getRange());
        assertTrue(light.isTwoSided());
        assertEquals("tube", light.getName());
        assertEquals(ColorRGBA.Orange, light.getColor());
        assertEquals(expected.getPosition(), light.getPosition());
        assertEquals(expected.getRotation(), light.getRotation());
    }

    @Test
    public void canBeSavedAndCloned() {
        AreaLight light = createLight();
        check(BinaryExporter.saveAndLoad(new DesktopAssetManager(true), light));
        AreaLight copy = light.clone();
        check(copy);
        copy.getPosition().set(0f, 0f, 0f);
        copy.setRotation(Quaternion.IDENTITY);
        check(light);
    }

    @Test
    public void shinesInItsDirection() {
        AreaLight light = createLight();
        Vector3f right = light.getHalfWidth(new Vector3f());
        Vector3f up = light.getHalfHeight(new Vector3f());
        assertEquals(1.5f, right.length(), 1e-5f);
        assertEquals(0.1f, up.length(), 1e-5f);
        assertClose(new Vector3f(1f, -1f, 0f).normalizeLocal(), right.cross(up).normalizeLocal());
    }

    @Test
    public void keepsItsSizeInAllDirections() {
        AreaLight light = new AreaLight(Shape.Rectangle, 2f, 4f);
        Vector3f[] axes = {Vector3f.UNIT_X, Vector3f.UNIT_Y, Vector3f.UNIT_Z, new Vector3f(1f, 2f, -3f).normalizeLocal()};
        for (Vector3f direction : axes) {
            for (Vector3f up : axes) {
                for (float sign : new float[]{1f, -3f}) {
                    light.setDirection(direction.mult(sign), up);
                    Vector3f x = light.getHalfWidth(new Vector3f());
                    Vector3f y = light.getHalfHeight(new Vector3f());
                    assertEquals(1f, x.length(), 1e-5f);
                    assertEquals(2f, y.length(), 1e-5f);
                    assertClose(direction.mult(Math.signum(sign)), x.cross(y).normalizeLocal());
                }
            }
        }
    }

    @Test
    public void rangeLimitsWhatIsLit() {
        TempVars vars = TempVars.get();
        try {
            AreaLight light = createLight();
            assertTrue(light.intersectsBox(new BoundingBox(new Vector3f(1f, 2f, 9f), 1f, 1f, 1f), vars));
            assertFalse(light.intersectsBox(new BoundingBox(new Vector3f(1f, 2f, 30f), 1f, 1f, 1f), vars));
            assertFalse(light.intersectsSphere(new BoundingSphere(1f, new Vector3f(1f, 2f, 30f)), vars));
            light.setRange(0f);
            assertTrue(light.intersectsBox(new BoundingBox(new Vector3f(1f, 2f, 30f), 1f, 1f, 1f), vars));
            assertTrue(light.intersectsSphere(new BoundingSphere(1f, new Vector3f(1f, 2f, 30f)), vars));
        } finally {
            vars.release();
        }
    }

    @Test
    public void rejectsWrongSizes() {
        assertThrows(IllegalArgumentException.class, () -> new AreaLight(Shape.Disk, -1f, 1f));
        assertThrows(IllegalArgumentException.class, () -> createLight().setRange(-1f));
    }

    @Test
    public void followsSpatial() {
        Node parent = new Node("parent");
        parent.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_Y));
        Node lamp = new Node("lamp");
        lamp.setLocalTranslation(0f, 1f, 2f);
        parent.attachChild(lamp);
        AreaLight light = new AreaLight(Shape.Rectangle, 1f, 1f);
        LightControl control = new LightControl(light);
        lamp.addControl(control);
        parent.updateLogicalState(0f);
        assertClose(new Vector3f(2f, 1f, 0f), light.getPosition());
        assertClose(Vector3f.UNIT_X, light.getRotation().mult(Vector3f.UNIT_Z));

        light.setPosition(new Vector3f(5f, 0f, 0f));
        light.setRotation(Quaternion.IDENTITY);
        control.setControlDir(LightControl.ControlDirection.LightToSpatial);
        parent.updateLogicalState(0f);
        assertClose(new Vector3f(5f, 0f, 0f), lamp.getWorldTranslation());
        assertClose(Vector3f.UNIT_Z, lamp.getWorldRotation().mult(Vector3f.UNIT_Z));
    }
}
