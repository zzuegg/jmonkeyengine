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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link ShadowTiles}.
 */
public class ShadowTilesTest {

    private static final int MAP_SIZE = 4096;
    private static final int UNITS = TileAllocator.UNITS * TileAllocator.UNITS;
    private final Random random = new Random(7);
    private final TileAllocator allocator = new TileAllocator();
    private final ShadowTiles tiles = new ShadowTiles(allocator, MAP_SIZE);

    private Vector3f direction() {
        return new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f)
                .normalizeLocal();
    }

    private LampShadowMap createMap(Light light, int level) {
        LampShadowMap map = new LampShadowMap(light);
        map.placement.set(light, 0.1f);
        assertTrue(map.allocate(allocator, level));
        map.planAll();
        return map;
    }

    /** Places all that is missing, as if there were no limit per frame. */
    private int placeAll(LampShadowMap map, long frame, int space) {
        tiles.update(frame, space);
        map.visibleFrame = frame;
        int count = 0;
        for (ShadowTiles.Tile tile : tiles.placeMissing(frame, 100000)) {
            tile.valid = true;
            count++;
        }
        return count;
    }

    /** Walks down the tiles as LampShadows.glsllib does. Returns the place, level and point. */
    private float[] findTexel(LampShadowMap map, int faceSize, Vector3f offset, float wanted) {
        int face = 0;
        if (!map.placement.isCone()) {
            float best = 0f;
            for (int i = 0; i < 6; i++) {
                map.setAxes(i);
                if (map.direction.dot(offset) > best) {
                    best = map.direction.dot(offset);
                    face = i;
                }
            }
        }
        map.setAxes(face);
        float width = 2f * map.direction.dot(offset) * map.placement.getTangent();
        float u = map.right.dot(offset) / width + 0.5f;
        float v = map.up.dot(offset) / width + 0.5f;
        int level = tiles.getFirstLevel(faceSize);
        float[] roots = tiles.getRoots(map, level);
        int count = 1 << level;
        int next = (int) roots[(face * count + (int) (v * count)) * count + (int) (u * count)];
        int place = -1;
        int found = level;
        while (next > 0 && (place < 0 || tiles.getInnerSize() << level - 1 < wanted)) {
            place = next - 1;
            found = level++;
            next = (int) tiles.table[place * 4 + (int) (u * (1 << level)) % 2 + (int) (v * (1 << level)) % 2 * 2];
        }
        float column = u * (1 << found) % 1f * tiles.getInnerSize() + ShadowTiles.BORDER;
        float row = v * (1 << found) % 1f * tiles.getInnerSize() + ShadowTiles.BORDER;
        return new float[]{place, found, place % tiles.columns * tiles.size + column,
            place / tiles.columns * tiles.size + row};
    }

    /** The cameras must draw objects where LampShadows.glsllib looks for them. */
    @Test
    void camerasMatchTheShader() {
        for (int i = 0; i < 20; i++) {
            Vector3f position = direction().multLocal(20f);
            boolean cone = i % 2 == 0;
            Vector3f axis = direction();
            Light light = cone ? new SpotLight(position, axis, 30f, ColorRGBA.White, 0.3f, 0.6f)
                    : new PointLight(position, ColorRGBA.White, 30f);
            int level = i % 3;
            int faceSize = 64 << level;
            LampShadowMap map = createMap(light, level);
            Vector3f[] points = new Vector3f[60];
            float resolution = 600f;
            for (int k = 0; k < points.length; k++) {
                points[k] = cone ? axis.add(direction().multLocal(0.3f)) : direction();
                points[k].multLocal(1f + random.nextFloat() * 20f);
                tiles.require(map, faceSize, points[k].x, points[k].y, points[k].z, resolution / points[k].length(), i);
            }
            assertTrue(placeAll(map, i, 100000) > 50);
            tiles.updateTable();
            Camera camera = new Camera(1, 1);
            for (Vector3f point : points) {
                float[] texel = findTexel(map, faceSize, point, resolution * 0.5f);
                assertTrue(texel[1] >= 2, "level " + texel[1]);
                for (ShadowTiles.Tile tile : tiles.getPlaced()) {
                    int step = 1 << tiles.unitLevel;
                    int place = tile.position % 64 / step + tile.position / 64 / step * tiles.columns;
                    if (place == (int) texel[0]) {
                        assertEquals(tile.level, (int) texel[1]);
                        map.setCamera(camera, tile, tiles, MAP_SIZE);
                    }
                }
                Vector3f screen = camera.getScreenCoordinates(position.add(point));
                assertEquals(texel[2], screen.x, 0.1f, "x of light " + i);
                assertEquals(texel[3], screen.y, 0.1f, "y of light " + i);
            }
            tiles.remove(map);
            map.release(allocator);
            assertEquals(UNITS, allocator.getFreeArea(0, 6), "lost space");
        }
    }

    /** With too little space, all visible places get a lower resolution instead of a few. */
    @Test
    void lowersTheResolutionUntilAllFits() {
        LampShadowMap map = createMap(new PointLight(new Vector3f(), ColorRGBA.White, 30f), 2);
        int space = UNITS * 9 / 10 - map.getArea() >> 2 * tiles.unitLevel;
        for (int frame = 1; frame < 60; frame++) {
            Random points = new Random(3);
            for (int i = 0; i < 20000; i++) {
                float angle = points.nextFloat() * FastMath.TWO_PI;
                float height = points.nextFloat() * 2f - 1f;
                float side = FastMath.sqrt(1f - height * height);
                tiles.require(map, 256, side * FastMath.cos(angle), height, side * FastMath.sin(angle), 3000f, frame);
            }
            int placed = placeAll(map, frame, space);
            assertTrue(frame < 3 || placed == 0, "changes in frame " + frame + ": " + placed);
        }
        assertTrue(tiles.detail < 0.6f && tiles.detail > 0.1f, "detail " + tiles.detail);
        assertTrue(tiles.getPlaced().size() > space / 3 && tiles.getPlaced().size() <= space,
                "tiles " + tiles.getPlaced().size() + " of " + space);
        tiles.updateTable();
        for (int i = 0; i < 100; i++) {
            assertTrue(findTexel(map, 256, direction(), 3000f)[0] >= 0f, "a place without a tile");
        }
    }

    @Test
    void forgetsWhatIsNotVisible() {
        LampShadowMap map = createMap(new PointLight(new Vector3f(), ColorRGBA.White, 30f), 2);
        tiles.require(map, 256, 1f, 0.1f, 0.2f, 1000f, 1);
        // About 1900 texels are needed. The levels have 424, 848, 1696 and 3392.
        assertEquals(4, placeAll(map, 1, 1000));
        assertEquals(0, placeAll(map, 50, 1000));
        assertEquals(4, tiles.getPlaced().size());
        placeAll(map, 100, 1000);
        assertEquals(0, tiles.getPlaced().size());
        assertNull(tiles.getRoots(map, 2));
        // Outside of a face with enough texels, nothing is needed.
        tiles.require(map, 256, 1f, 0.1f, 0.2f, 50f, 101);
        assertEquals(0, placeAll(map, 101, 1000));
    }

    @Test
    void makesRoomForWholeMaps() {
        LampShadowMap map = createMap(new PointLight(new Vector3f(), ColorRGBA.White, 30f), 2);
        for (int i = 0; i < 20000; i++) {
            Vector3f point = direction();
            tiles.require(map, 256, point.x, point.y, point.z, 4000f, 1);
        }
        placeAll(map, 1, 100000);
        assertEquals(-1, allocator.allocate(tiles.unitLevel), "there is still space");
        int before = tiles.getPlaced().size();
        assertTrue(tiles.releaseSquare(3, 1));
        assertEquals(before - (64 >> 2 * tiles.unitLevel), tiles.getPlaced().size());
        assertTrue(allocator.allocate(3) >= 0);
        // All tiles still have their own place.
        Set<Integer> places = new HashSet<>();
        for (ShadowTiles.Tile tile : tiles.getPlaced()) {
            assertTrue(places.add(tile.position));
        }
        assertFalse(tiles.releaseSquare(6, 1), "the whole maps are in the way");
    }
}
