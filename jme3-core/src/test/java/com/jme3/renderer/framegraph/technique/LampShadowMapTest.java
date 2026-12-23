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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Tests the places of {@link LampShadowMap} and {@link TileAllocator}.
 */
public class LampShadowMapTest {

    private static final int MAP_SIZE = 4096;
    private final Random random = new Random(5);

    private Vector3f direction() {
        return new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f)
                .normalizeLocal();
    }

    private static LampShadowMap createMap(Light light, TileAllocator allocator, int level) {
        LampShadowMap map = new LampShadowMap(light);
        map.placement.set(light, 0.1f);
        assertTrue(map.allocate(allocator, level));
        map.planAll();
        map.wantedSize = 50f;
        map.updateRecord(MAP_SIZE, 0f);
        return map;
    }

    /** The cameras must draw objects where LampShadows.glsllib looks for them. */
    @Test
    void camerasMatchTheShader() {
        TileAllocator allocator = new TileAllocator();
        allocator.allocate(3);
        for (int i = 0; i < 40; i++) {
            Vector3f position = direction().multLocal(20f);
            boolean cone = i % 2 == 0;
            Vector3f axis = direction();
            float angle = 0.2f + random.nextFloat() * 0.7f;
            Light light = cone ? new SpotLight(position, axis, 30f, ColorRGBA.White, angle * 0.5f, angle)
                    : new PointLight(position, ColorRGBA.White, 30f);
            int level = 1 + i % 3;
            LampShadowMap map = createMap(light, allocator, level);
            Camera camera = new Camera(1, 1);
            for (int k = 0; k < 50; k++) {
                Vector3f offset = direction();
                if (cone && offset.dot(axis) < FastMath.cos(angle)) {
                    continue;
                }
                offset.multLocal(1f + random.nextFloat() * 20f);
                float[] expected = findTexel(map.record, offset);
                map.setCamera(camera, (int) expected[3], MAP_SIZE);
                Vector3f screen = camera.getScreenCoordinates(position.add(offset));
                assertEquals(expected[0], screen.x, 0.05f, "x of light " + i);
                assertEquals(expected[1], screen.y, 0.05f, "y of light " + i);
                assertEquals(expected[2], (1f - screen.z * 65535f / 65536f) / 0.1f, 1e-4f, "depth of light " + i);
                // Inside of the face.
                assertTrue(expected[4] > 10.99f, "too close to the border: " + expected[4]);
            }
            map.release(allocator);
        }
    }

    /** Until the map is rendered again, the shader must look for the same places as before. */
    @Test
    void movedLightsReadTheOldMap() {
        for (int i = 0; i < 40; i++) {
            Vector3f old = direction().multLocal(20f);
            PointLight light = new PointLight(old, ColorRGBA.White, 30f);
            LampShadowMap map = createMap(light, new TileAllocator(), 2);
            Vector3f point = direction().multLocal(9f).addLocal(old);
            float[] expected = findTexel(map.record, point.subtract(old));
            light.setPosition(direction().addLocal(old));
            map.placement.set(light, 0.1f);
            assertTrue(map.hasMoved());
            map.updateRecord(MAP_SIZE, 0f);
            assertArrayEquals(expected, findTexel(map.record, point.subtract(light.getPosition())), 0.05f);
        }
    }

    /** Does the same as the shader. Returns x, y, 1 / distance, the face, and the space around. */
    private static float[] findTexel(float[] record, Vector3f p) {
        Vector3f cone = new Vector3f(record[8], record[9], record[10]);
        float tangent = cone.x < 2f ? cone.length() : 0f;
        p = p.add(record[0], record[1], record[2]);
        Vector3f position = new Vector3f();
        int face = 0;
        if (tangent > 0f) {
            Vector3f direction = cone.divide(tangent);
            Vector3f right = direction.cross(new Vector3f(0.381966f, 0.618034f, 1f)).normalizeLocal();
            position.set(p.dot(right), p.dot(right.cross(direction)), p.dot(direction));
        } else {
            tangent = 1f;
            float[] q = {(21f * p.x - 6f * p.y + 22f * p.z) / 31f, (14f * p.x + 27f * p.y - 6f * p.z) / 31f,
                (-18f * p.x + 14f * p.y + 21f * p.z) / 31f};
            int axis = Math.abs(q[0]) >= Math.abs(q[1]) && Math.abs(q[0]) >= Math.abs(q[2]) ? 0
                    : Math.abs(q[1]) >= Math.abs(q[2]) ? 1 : 2;
            float side = q[axis] < 0f ? -1f : 1f;
            face = axis * 2 + (side < 0f ? 1 : 0);
            position.set(-side * q[(axis + 1) % 3], q[(axis + 2) % 3], side * q[axis]);
        }
        int size = 1 << (int) record[7] % 16;
        int tiles = (int) record[4 + face / 2];
        int tile = face % 2 == 0 ? tiles % 4096 : tiles / 4096;
        float texelSize = 2f * tangent / (size - 2f * Math.max(11f, size / 32f));
        float x = position.x / (position.z * texelSize) + size * 0.5f;
        float y = position.y / (position.z * texelSize) + size * 0.5f;
        return new float[]{x + tile % 64 * 64, y + tile / 64 * 64, 1f / position.z, face,
            Math.min(Math.min(x, size - x), Math.min(y, size - y))};
    }

    @Test
    void wideConesOnlyUseTheFacesTheyReach() {
        SpotLight light = new SpotLight(Vector3f.ZERO, direction(), 10f, ColorRGBA.White, 1f, 1.2f);
        LampShadowMap map = createMap(light, new TileAllocator(), 2);
        Camera camera = new Camera(1, 1);
        boolean[] needed = new boolean[LampShadowMap.FACES];
        for (int i = 0; i < 5000; i++) {
            Vector3f offset = direction();
            if (offset.dot(light.getDirection()) > FastMath.cos(1.2f)) {
                needed[(int) findTexel(map.record, offset)[3]] = true;
            }
        }
        int unused = 0;
        for (int i = 0; i < needed.length; i++) {
            assertTrue(!needed[i] || map.planned[i], "face " + i + " is missing");
            unused += map.planned[i] ? 0 : 1;
            assertEquals(map.planned[i] ? 0 : 1, ((int) map.record[8] - 2 >> i) & 1, "missing face " + i);
        }
        assertTrue(unused > 0, "all faces are used");
    }

    @Test
    void tilesDoNotOverlap() {
        TileAllocator allocator = new TileAllocator();
        BitSet used = new BitSet();
        List<int[]> tiles = new ArrayList<>();
        int failed = 0;
        for (int i = 0; i < 20000; i++) {
            if (random.nextInt(100) < 52) {
                int level = random.nextInt(5);
                int position = allocator.allocate(level);
                if (position < 0) {
                    failed++;
                } else {
                    tiles.add(new int[]{position, level});
                    mark(used, position, level, true);
                }
            } else if (!tiles.isEmpty()) {
                int[] tile = tiles.remove(random.nextInt(tiles.size()));
                allocator.release(tile[0], tile[1]);
                mark(used, tile[0], tile[1], false);
            }
        }
        assertTrue(failed > 0, "never full");
        for (int[] tile : tiles) {
            allocator.release(tile[0], tile[1]);
        }
        // Everything has joined again.
        assertEquals(0, allocator.allocate(TileAllocator.LEVELS - 1));
        assertEquals(-1, allocator.allocate(0));
    }

    private static void mark(BitSet used, int position, int level, boolean value) {
        for (int y = 0; y < 1 << level; y++) {
            for (int x = 0; x < 1 << level; x++) {
                int unit = position + x + y * TileAllocator.UNITS;
                assertTrue(position % TileAllocator.UNITS + x < TileAllocator.UNITS && unit < 4096, "outside");
                assertEquals(!value, used.get(unit));
                used.set(unit, value);
            }
        }
    }

    @Test
    void failedAllocationsChangeNothing() {
        TileAllocator allocator = new TileAllocator();
        LampShadowMap map = createMap(new PointLight(Vector3f.ZERO, ColorRGBA.White, 5f), allocator, 3);
        assertFalse(map.allocate(allocator, 5));
        assertEquals(3, map.getLevel());
        map.release(allocator);
        assertEquals(0, allocator.allocate(TileAllocator.LEVELS - 1));
    }
}
