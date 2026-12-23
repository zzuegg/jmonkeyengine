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

import com.jme3.light.AmbientLight;
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.OrientedBoxProbeArea;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.LampShadowMaps;
import com.jme3.renderer.framegraph.ReflectionProbes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Tests which lights end up in which part of the view.
 */
class LightClustersTest {

    private final Random random = new Random(42);

    private float between(float min, float max) {
        return min + random.nextFloat() * (max - min);
    }

    private Vector3f direction() {
        return new Vector3f(between(-1f, 1f), between(-1f, 1f), between(-1f, 1f)).normalizeLocal();
    }

    private Camera randomCamera(int i) {
        Camera camera = new Camera(640, 360);
        if (i % 3 == 0) {
            camera.setParallelProjection(true);
            camera.setFrustum(-20f, 60f, -16f, 12f, 9f, -7f);
        } else if (i % 3 == 1) {
            camera.setFrustumPerspective(between(20f, 110f), 16f / 9f, 0.05f, between(50f, 2000f));
        } else {
            // Not symmetric, as for a part of a screen or for virtual reality.
            camera.setFrustum(0.5f, 100f, -0.2f, 0.9f, 0.6f, -0.1f);
        }
        camera.setLocation(new Vector3f(between(-10f, 10f), between(-10f, 10f), between(-10f, 10f)));
        camera.lookAtDirection(direction(), Vector3f.UNIT_Y);
        return camera;
    }

    private Light randomLight(int i) {
        Vector3f position = new Vector3f(between(-25f, 25f), between(-25f, 25f), between(-25f, 25f));
        if (i % 2 == 0) {
            return new PointLight(position, ColorRGBA.White, between(0.2f, 12f));
        }
        if (i % 10 == 1) {
            // Wider than it says, because the angles are the same.
            float angle = between(0.01f, 0.1f);
            return new SpotLight(position, direction(), 200f, ColorRGBA.White, angle, angle);
        }
        if (i % 10 == 3) {
            AreaLight area = new AreaLight(AreaLight.Shape.Rectangle, between(0.1f, 3f), 1f, position, ColorRGBA.White);
            area.setRange(between(0.2f, 12f));
            return area;
        }
        float outer = between(0.1f, FastMath.HALF_PI);
        return new SpotLight(position, direction(), between(0.2f, 20f), ColorRGBA.White, outer * 0.5f, outer);
    }

    /** Returns whether a light reaches a point, the same way as the shader. */
    private static boolean reaches(Light light, Vector3f point) {
        if (light instanceof PointLight) {
            return ((PointLight) light).getPosition().distance(point) < ((PointLight) light).getRadius();
        }
        if (light instanceof AreaLight) {
            return ((AreaLight) light).getPosition().distance(point) < ((AreaLight) light).getRange();
        }
        SpotLight spot = (SpotLight) light;
        Vector3f toPoint = point.subtract(spot.getPosition());
        return toPoint.length() < spot.getSpotRange()
                && toPoint.normalize().dot(spot.getDirection()) > spot.getPackedAngleCos() % 1f;
    }

    @Test
    void findsEveryLightThatReachesAPoint() {
        LightClusters clusters = new LightClusters();
        int reached = 0;
        int listed = 0;
        for (int view = 0; view < 30; view++) {
            Camera camera = randomCamera(view);
            List<Light> lights = new ArrayList<>();
            for (int i = 0; i < 150; i++) {
                lights.add(randomLight(i));
            }
            if (view % 5 == 4) {
                Matrix4f mirrored = new Matrix4f();
                mirrored.m00 = -1f;
                camera.setProjectionMatrix(mirrored.mult(camera.getProjectionMatrix()));
            }
            clusters.update(camera, lights, null, null);
            // Only lights that reach most of the view are not listed.
            assertTrue(clusters.getGlobalCount() < 10, clusters.getGlobalCount() + " are global");
            // Lights out of sight are left out, so the positions are compared.
            float[] positions = clusters.getLightData();
            for (int i = 0; i < 2000; i++) {
                float x = random.nextFloat();
                float y = random.nextFloat();
                Vector3f point = camera.getWorldCoordinates(new Vector2f(x * 640, y * 360),
                        (float) Math.pow(random.nextFloat(), 0.2));
                float distance = -camera.getViewMatrix().mult(point).z;
                if (distance > 60f) {
                    continue;
                }
                int[] found = clusters.getLights((int) Math.min(x * LightClusters.COLUMNS, LightClusters.COLUMNS - 1),
                        (int) Math.min(y * LightClusters.ROWS, LightClusters.ROWS - 1), clusters.getSlice(distance));
                listed += found.length;
                for (Light light : lights) {
                    if (!reaches(light, point)) {
                        continue;
                    }
                    reached++;
                    Vector3f position = light instanceof PointLight ? ((PointLight) light).getPosition()
                            : light instanceof AreaLight ? ((AreaLight) light).getPosition() : ((SpotLight) light).getPosition();
                    boolean isListed = false;
                    for (int index = 0; index < clusters.getGlobalCount(); index++) {
                        isListed |= positions[index * 12 + 4] == position.x && positions[index * 12 + 5] == position.y;
                    }
                    for (int index : found) {
                        isListed |= positions[index * 12 + 4] == position.x && positions[index * 12 + 5] == position.y;
                    }
                    assertTrue(isListed, "view " + view + ": " + light + " does not reach " + point
                            + " at a distance of " + distance);
                }
            }
        }
        assertTrue(reached > 1000, "only " + reached + " points are lit");
        // The lists should not hold many more lights than needed.
        assertTrue(listed < reached * 2, listed + " lights are listed for " + reached);
    }

    @Test
    void rotatedPicturesUseAllLights() {
        LightClusters clusters = new LightClusters();
        Camera camera = new Camera(640, 360);
        camera.setFrustumPerspective(45f, 16f / 9f, 0.1f, 100f);
        Matrix4f rotation = new Matrix4f();
        rotation.fromAngleAxis(1f, Vector3f.UNIT_Z);
        camera.setProjectionMatrix(rotation.mult(camera.getProjectionMatrix()));
        clusters.update(camera, List.of(new PointLight(camera.getDirection().mult(5f), ColorRGBA.White, 1f)), null, null);
        assertEquals(1, clusters.getGlobalCount());
    }

    @Test
    void lightsThatDoNotFitIntoTheListsAreGlobal() {
        LightClusters clusters = new LightClusters();
        Camera camera = new Camera(640, 360);
        camera.setFrustumPerspective(60f, 16f / 9f, 0.1f, 100f);
        List<Light> lights = new ArrayList<>();
        for (int i = 0; i < 8000; i++) {
            lights.add(new PointLight(camera.getDirection().mult(5f), ColorRGBA.White, 3.2f));
        }
        clusters.update(camera, lights, null, null);
        int listed = clusters.getLights(LightClusters.COLUMNS / 2, LightClusters.ROWS / 2, clusters.getSlice(5f)).length;
        assertTrue(clusters.getGlobalCount() > 0);
        assertEquals(8000, listed + clusters.getGlobalCount());
    }

    @Test
    void lightsWithoutRangeComeFirst() {
        LightClusters clusters = new LightClusters();
        Camera camera = new Camera(640, 360);
        camera.setFrustumPerspective(45f, 16f / 9f, 0.1f, 100f);
        camera.lookAtDirection(new Vector3f(0f, 0f, -1f), Vector3f.UNIT_Y);
        PointLight near = new PointLight(new Vector3f(0f, 0f, -5f), ColorRGBA.White, 1f);
        PointLight behind = new PointLight(new Vector3f(0f, 0f, 5f), ColorRGBA.White, 1f);
        PointLight unlimited = new PointLight(new Vector3f(1f, 2f, 3f), ColorRGBA.White, 0f);
        DirectionalLight sun = new DirectionalLight(new Vector3f(0f, -1f, 0f));
        clusters.update(camera, List.of(near, behind, unlimited, new AmbientLight(), sun), new Light[]{near, sun}, null);
        assertEquals(2, clusters.getGlobalCount());
        assertEquals(3, clusters.getLightCount());
        float[] data = clusters.getLightData();
        assertEquals(Light.Type.Point.getId(), data[3]);
        assertEquals(Light.Type.Directional.getId() + 20, data[12 + 3]);
        assertEquals(Light.Type.Point.getId() + 10, data[24 + 3]);
    }

    @Test
    void lightsThatReachEverythingAreNotListed() {
        LightClusters clusters = new LightClusters();
        Camera camera = new Camera(640, 360);
        camera.setFrustumPerspective(60f, 16f / 9f, 0.1f, 100f);
        clusters.update(camera, List.of(new PointLight(camera.getDirection().mult(5f), ColorRGBA.White, 3f),
                new PointLight(new Vector3f(), ColorRGBA.White, 300f)), null, null);
        assertEquals(1, clusters.getGlobalCount());
        assertEquals(2, clusters.getLightCount());
        assertEquals(1f / 300f, clusters.getLightData()[7], 1e-6f);
    }

    @Test
    void growsWithTheNumberOfLights() {
        LightClusters clusters = new LightClusters();
        Camera camera = new Camera(640, 360);
        camera.setFrustumPerspective(60f, 16f / 9f, 0.1f, 100f);
        for (int count : new int[]{1, 3000, 0, 600}) {
            List<Light> lights = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                lights.add(new PointLight(camera.getDirection().mult(5f), ColorRGBA.White, 3f));
            }
            clusters.update(camera, lights, null, null);
            assertEquals(count, clusters.getLightCount());
            int[] found = clusters.getLights(LightClusters.COLUMNS / 2, LightClusters.ROWS / 2, clusters.getSlice(5f));
            assertEquals(count, found.length);
            for (int i = 0; i < count; i++) {
                assertEquals(i, found[i]);
            }
        }
    }

    @Test
    void findsEveryProbeThatReachesAPoint() {
        LightClusters clusters = new LightClusters();
        float margin = 0.3f;
        int reached = 0;
        int listed = 0;
        for (int view = 0; view < 30; view++) {
            Camera camera = randomCamera(view);
            if (view % 5 == 4) {
                Matrix4f rotation = new Matrix4f();
                rotation.fromAngleAxis(1f, Vector3f.UNIT_Z);
                camera.setProjectionMatrix(rotation.mult(camera.getProjectionMatrix()));
            }
            List<LightProbe> probes = new ArrayList<>();
            List<float[]> records = new ArrayList<>();
            for (int i = 0; i < 30; i++) {
                LightProbe probe = new LightProbe();
                probe.setPosition(new Vector3f(between(-25f, 25f), between(-25f, 25f), between(-25f, 25f)));
                if (i % 3 == 0) {
                    probe.getArea().setRadius(between(1f, 8f));
                } else {
                    probe.setAreaType(LightProbe.AreaType.OrientedBox);
                    OrientedBoxProbeArea box = (OrientedBoxProbeArea) probe.getArea();
                    box.setExtent(new Vector3f(between(0.5f, 9f), between(0.5f, 3f), between(0.5f, 9f)));
                    box.setRotation(new Quaternion().fromAngleAxis(between(0f, 6f), direction()));
                }
                probes.add(probe);
                float[] record = new float[ReflectionProbes.RECORD_LENGTH];
                record[0] = i;
                records.add(record);
            }
            ReflectionProbes reflections = new ReflectionProbes(Mockito.mock(FrameTexture.class), probes, records);
            reflections.setBlendDistance(margin);
            clusters.update(camera, List.of(new PointLight(camera.getDirection().mult(5f), ColorRGBA.White, 3f)),
                    null, null, reflections);
            assertEquals(29f, clusters.probeInfo.y);
            for (int i = 0; i < 30; i++) {
                assertEquals(i, clusters.getLightData()[(int) clusters.probeInfo.x * 12 + i * ReflectionProbes.RECORD_LENGTH]);
            }
            for (int i = 0; i < 2000; i++) {
                float x = random.nextFloat();
                float y = random.nextFloat();
                Vector3f point = camera.getWorldCoordinates(new Vector2f(x * 640, y * 360),
                        (float) Math.pow(random.nextFloat(), 0.2));
                float distance = -camera.getViewMatrix().mult(point).z;
                if (distance > 60f) {
                    continue;
                }
                int[] found = clusters.getProbes((int) Math.min(x * LightClusters.COLUMNS, LightClusters.COLUMNS - 1),
                        (int) Math.min(y * LightClusters.ROWS, LightClusters.ROWS - 1), clusters.getSlice(distance));
                listed += view % 5 == 4 ? 0 : found.length;
                for (int j = 1; j < found.length; j++) {
                    assertTrue(found[j] > found[j - 1], "not in order");
                }
                for (int j = 0; j < 29; j++) {
                    int index = j;
                    if (getDistance(probes.get(j), point) < margin) {
                        reached += view % 5 == 4 ? 0 : 1;
                        assertTrue(Arrays.stream(found).anyMatch(k -> k == index), "view " + view + ": probe " + j
                                + " does not reach " + point + " at a distance of " + distance);
                    }
                }
            }
        }
        assertTrue(reached > 1000, "only " + reached + " points are in areas");
        assertTrue(listed < reached * 2.5, listed + " probes are listed for " + reached);
    }

    private static float getDistance(LightProbe probe, Vector3f point) {
        Vector3f local = point.subtract(probe.getPosition());
        if (!(probe.getArea() instanceof OrientedBoxProbeArea)) {
            return local.length() - probe.getArea().getRadius();
        }
        OrientedBoxProbeArea box = (OrientedBoxProbeArea) probe.getArea();
        box.getRotation().inverse().multLocal(local);
        return new Vector3f(Math.max(0f, Math.abs(local.x) - box.getExtent().x),
                Math.max(0f, Math.abs(local.y) - box.getExtent().y),
                Math.max(0f, Math.abs(local.z) - box.getExtent().z)).length();
    }

    /** Shadows and area lights have records behind the lights, which the lights point to. */
    @Test
    void lightsPointToTheirOtherRecords() {
        LightClusters clusters = new LightClusters();
        Camera camera = new Camera(640, 360);
        camera.setFrustumPerspective(60f, 16f / 9f, 0.1f, 100f);
        for (int count : new int[]{3, 2000}) {
            List<Light> lights = new ArrayList<>();
            Map<Light, float[]> shadows = new IdentityHashMap<>();
            for (int i = 0; i < count; i++) {
                Vector3f position = camera.getDirection().mult(5f);
                if (i % 3 == 0) {
                    AreaLight area = new AreaLight(AreaLight.Shape.Disk, 1f, 2f * (i + 1), position, ColorRGBA.White);
                    area.setRange(3f);
                    lights.add(area);
                } else {
                    Light light = new PointLight(position, ColorRGBA.White, 3f);
                    lights.add(light);
                    if (i % 3 == 1) {
                        float[] record = new float[LampShadowMaps.RECORD_LENGTH];
                        record[0] = i;
                        shadows.put(light, record);
                    }
                }
            }
            clusters.update(camera, lights, null, new LampShadowMaps(Mockito.mock(FrameTexture.class), shadows, Set.of()));
            assertEquals(count, clusters.getLightCount());
            float[] data = clusters.lightTexture.data;
            for (int i = 0; i < count; i++) {
                int type = (int) data[i * 12 + 3];
                int record = type / 100 - 1;
                assertEquals(i % 3 == 0 ? 5 : 1, type % 100);
                if (i % 3 == 2) {
                    assertEquals(-1, record);
                    continue;
                }
                assertTrue(record >= count, "record " + record);
                if (i % 3 == 1) {
                    assertEquals(i, data[record * 12]);
                } else {
                    float length = new Vector3f(data[record * 12], data[record * 12 + 1], data[record * 12 + 2]).length();
                    assertEquals(i + 1f, length, 1e-3f * length);
                }
            }
        }
    }
}
