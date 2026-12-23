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
package com.jme3.renderer.framegraph.technique;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.SunShadows;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Tests where the shadow maps of the sun are.
 */
class ShadowCascadesTest {
    private static final int MAP_SIZE = 1024;

    private final Random random = new Random(7);
    private final Vector4f[] data = new Vector4f[SunShadows.DATA_LENGTH];

    ShadowCascadesTest() {
        for (int i = 0; i < data.length; i++) {
            data[i] = new Vector4f(0f, 0f, 0f, 0f);
        }
    }

    private Vector3f randomVector(float size) {
        return new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f)
                .multLocal(2f * size);
    }

    private Camera randomCamera(int i, float farAway) {
        Camera camera = new Camera(640, 360);
        if (i % 4 == 0) {
            camera.setParallelProjection(true);
            camera.setFrustum(-10f, 300f, -16f, 16f, 9f, -9f);
        } else {
            camera.setFrustumPerspective(20f + random.nextFloat() * 90f, 16f / 9f, 0.1f, 300f);
        }
        camera.setLocation(randomVector(farAway));
        camera.lookAtDirection(randomVector(1f).normalizeLocal(), Vector3f.UNIT_Y);
        return camera;
    }

    private ShadowCascades place(Camera camera, Vector3f direction, int count, boolean coarse) {
        ShadowCascades cascades = new ShadowCascades();
        cascades.update(camera, direction, count, MAP_SIZE, 100f, 0.8f, coarse);
        cascades.setDepthRange(Double.POSITIVE_INFINITY);
        cascades.write(data);
        data[3].set(count, 100f, 0.1f, MAP_SIZE);
        return cascades;
    }

    /** Computes coordinates in a cascade the way the shader does. */
    private Vector3f transform(int cascade, Vector3f fromCamera) {
        Vector4f c = data[4 + cascade];
        return new Vector3f(dot(data[0], fromCamera) * c.x + c.y, dot(data[1], fromCamera) * c.x + c.z,
                dot(data[2], fromCamera) * data[1].w + data[2].w);
    }

    private static float dot(Vector4f axis, Vector3f v) {
        return axis.x * v.x + axis.y * v.y + axis.z * v.z;
    }

    @Test
    void cascadesCoverTheWholeView() {
        for (int i = 0; i < 400; i++) {
            Camera camera = randomCamera(i, i % 2 == 0 ? 100f : 100000f);
            int count = i % 4 + 1;
            ShadowCascades cascades = place(camera, randomVector(1f), count, i % 3 == 0);
            float border = 12f / MAP_SIZE;
            for (int k = 0; k < 50; k++) {
                float distance = random.nextFloat() * 100f;
                float x = random.nextFloat() * 2f - 1f;
                float y = random.nextFloat() * 2f - 1f;
                float scale = camera.isParallelProjection() ? 1f : distance / camera.getFrustumNear();
                Vector3f point = camera.getDirection().mult(distance)
                        .add(camera.getLeft().mult(-x * camera.getFrustumRight() * scale))
                        .add(camera.getUp().mult(y * camera.getFrustumTop() * scale));
                Vector3f coordinates = transform(count - 1, point);
                String message = "view " + i + ": " + coordinates;
                assertTrue(coordinates.x > border && coordinates.x < 1f - border, message);
                assertTrue(coordinates.y > border && coordinates.y < 1f - border, message);
                assertTrue(coordinates.z > 0f && coordinates.z < 1f, message);
            }
            for (int k = 1; k < count; k++) {
                assertTrue(cascades.texelSize[k] > cascades.texelSize[k - 1], "cascades must get coarser");
            }
        }
    }

    /** Shadows would crawl if the texels moved with the camera. */
    @Test
    void texelsStayInPlaceWhenTheCameraMoves() {
        for (boolean coarse : new boolean[]{false, true}) {
            Camera camera = randomCamera(1, 3000f);
            Vector3f direction = randomVector(1f);
            ShadowCascades first = place(camera, direction, 4, coarse);
            int changes = 0;
            for (int i = 0; i < 200; i++) {
                camera.setLocation(camera.getLocation().add(randomVector(0.05f)));
                camera.lookAtDirection(camera.getDirection().add(randomVector(0.03f)), Vector3f.UNIT_Y);
                ShadowCascades next = place(camera, direction, 4, coarse);
                for (int k = 0; k < 4; k++) {
                    assertEquals(first.halfSize[k], next.halfSize[k]);
                    double step = first.texelSize[k] * (coarse ? ShadowCascades.CACHE_STEP : 1);
                    double steps = (next.centerX[k] - first.centerX[k]) / step;
                    assertEquals(Math.rint(steps), steps, 1e-6);
                    steps = (next.centerY[k] - first.centerY[k]) / step;
                    assertEquals(Math.rint(steps), steps, 1e-6);
                    changes += steps != 0 ? 1 : 0;
                }
            }
            assertTrue(coarse ? changes < 750 : changes > 100, "changes: " + changes);
        }
    }

    /** The camera that renders a map, the shader and the published matrix must agree. */
    @Test
    void matricesMatchWhatIsRendered() {
        for (int i = 0; i < 100; i++) {
            int count = i % 4 + 1;
            Camera camera = randomCamera(i, 50f);
            ShadowCascades cascades = place(camera, randomVector(1f), count, false);
            SunShadows shadows = new SunShadows(new DirectionalLight(), Mockito.mock(FrameTexture.class), data);
            for (int k = 0; k < count; k++) {
                Vector3f fromCamera = randomVector((float) cascades.halfSize[k] * 0.3f);
                Vector3f point = camera.getLocation().add(fromCamera);
                Vector3f expected = cascades.cameras[k].getScreenCoordinates(point);
                expected.x /= cascades.cameras[k].getWidth();
                expected.y /= cascades.cameras[k].getHeight();
                Vector3f actual = shadows.getMatrix(k, new Matrix4f()).mult(point, null);
                assertEquals(0f, expected.distance(actual), 3e-4f, expected + " " + actual);
                Vector3f shader = transform(k, fromCamera);
                assertEquals(actual.x * ShadowCascades.getColumns(count), shader.x + k % 2, 3e-4f);
                assertEquals(actual.y * ShadowCascades.getRows(count), shader.y + k / 2, 3e-4f);
                assertEquals(actual.z, shader.z, 3e-4f);
            }
        }
    }

    @Test
    void settingsAreSaved() {
        CascadedSunShadows shadows = new CascadedSunShadows(new DirectionalLight(
                new Vector3f(0f, 0f, -1f), ColorRGBA.Red));
        shadows.setMapSize(1024);
        shadows.setCascadeCount(3);
        shadows.setDistance(70f);
        shadows.setSplitLambda(0.6f);
        shadows.setSunAngle(2f);
        shadows.setMaxSoftness(0.3f);
        shadows.setContactShadowLength(0.1f);
        shadows.setCachingStaticObjects(true);
        shadows.setCreatingMask(false);
        shadows.setTiled(true);
        CascadedSunShadows loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(), shadows);
        assertEquals(ColorRGBA.Red, loaded.getLight().getColor());
        assertEquals(1024, loaded.getMapSize());
        assertEquals(3, loaded.getCascadeCount());
        assertEquals(70f, loaded.getDistance());
        assertEquals(0.6f, loaded.getSplitLambda());
        assertEquals(2f, loaded.getSunAngle());
        assertEquals(0.3f, loaded.getMaxSoftness());
        assertEquals(0.1f, loaded.getContactShadowLength());
        assertTrue(loaded.isCachingStaticObjects());
        assertEquals(false, loaded.isCreatingMask());
        assertTrue(loaded.isTiled());
    }
}
