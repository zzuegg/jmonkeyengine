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
        // Any resolution is better than that.
        tiles.choose(map, 1f);
        tiles.update(frame, space, space);
        map.visibleFrame = frame;
        int count = 0;
        for (ShadowTiles.Tile tile : tiles.placeMissing(frame, 100000, () -> false)) {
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

    /** Requests tiles for the same 200 points in each frame. */
    private void requireAll(LampShadowMap map, float resolution, long frame) {
        Random points = new Random(5);
        for (int i = 0; i < 200; i++) {
            tiles.require(map, 256, 1f, points.nextFloat() - 0.5f, points.nextFloat() - 0.5f, resolution, frame);
        }
    }

    @Test
    void onlyLampsWithCoarseMapsHaveTiles() {
        LampShadowMap[] maps = new LampShadowMap[3];
        for (int i = 0; i < 3; i++) {
            maps[i] = createMap(new PointLight(new Vector3f(), ColorRGBA.White, 30f), 2);
        }
        for (int frame = 1; frame < 100; frame++) {
            // 1.2 times as fine as a whole map with 800 texels, 3 times, and then only a third.
            requireAll(maps[0], 480f, frame);
            requireAll(maps[1], 1200f, frame);
            requireAll(maps[2], frame < 30 ? 1200f : 130f, frame);
            tiles.update(frame, 1000, 1000);
            for (LampShadowMap map : maps) {
                map.visibleFrame = frame;
                tiles.choose(map, 800f);
            }
            assertFalse(tiles.isActive(maps[0]), "frame " + frame);
            assertTrue(frame < 3 || tiles.isActive(maps[1]), "frame " + frame);
            tiles.selectBusy(frame, 0);
            tiles.placeMissing(frame, 1000, () -> false).forEach(tile -> tile.valid = true);
            if (frame == 20) {
                assertTrue(tiles.isActive(maps[2]) && tiles.hasTiles(maps[2]));
            }
        }
        assertFalse(tiles.isActive(maps[2]));
        assertFalse(tiles.hasTiles(maps[0]));
        assertTrue(tiles.hasTiles(maps[1]));
        assertFalse(tiles.hasTiles(maps[2]));
    }

    /** Where something changes in every frame, only the most important tiles stay. */
    @Test
    void fewTilesStayWhereThingsChangeAllTheTime() {
        LampShadowMap map = createMap(new PointLight(new Vector3f(), ColorRGBA.White, 30f), 2);
        int before = 0;
        for (int frame = 1; frame < 200; frame++) {
            requireAll(map, 1500f, frame);
            boolean moving = frame > 20 && frame < 100;
            tiles.update(frame, 1000, 1000);
            tiles.choose(map, 1f);
            map.visibleFrame = frame;
            tiles.getTracked().forEach(tile -> tile.updateChanges(moving));
            tiles.selectBusy(frame, 3);
            int placed = tiles.placeMissing(frame, 1000, () -> false).size();
            if (frame == 20) {
                before = tiles.getPlaced().size();
                assertTrue(before > 10, "tiles " + before);
            } else if (frame > 50 && frame < 100) {
                assertEquals(3, tiles.getPlaced().size(), "frame " + frame);
                assertEquals(0, placed, "tiles take turns in frame " + frame);
            }
        }
        assertEquals(before, tiles.getPlaced().size(), "tiles do not come back");
    }

    @Test
    void mapsOutOfViewMakeRoomFirst() {
        LampShadowMap map = createMap(new PointLight(new Vector3f(), ColorRGBA.White, 30f), 2);
        LampShadowMap hidden = new LampShadowMap(new PointLight(new Vector3f(), ColorRGBA.White, 30f));
        hidden.placement.set(hidden.light, 0.1f);
        int level = 4;
        while (!hidden.allocate(allocator, level)) {
            level--;
        }
        while (allocator.allocate(tiles.unitLevel) >= 0) {
            // Fills the rest.
        }
        requireAll(map, 1500f, 1);
        tiles.update(1, 1000, 1000);
        tiles.choose(map, 1f);
        map.visibleFrame = 1;
        assertTrue(tiles.placeMissing(1, 1000, () -> false).isEmpty());
        int count = tiles.placeMissing(1, 1000, () -> {
            boolean found = hidden.isAllocated();
            hidden.release(allocator);
            return found;
        }).size();
        assertTrue(count > 10, "tiles " + count);
    }

    private void setValid(int level, boolean valid) {
        tiles.getPlaced().stream().filter(tile -> tile.level == level).forEach(tile -> tile.valid = valid);
    }

    /** Whole maps can only get small if the tiles that replace them are there. */
    @Test
    void countsMissingTiles() {
        LampShadowMap map = createMap(new PointLight(new Vector3f(), ColorRGBA.White, 30f), 2);
        assertFalse(tiles.isCovered(map, 2, 1));
        requireAll(map, 1500f, 1);
        placeAll(map, 1, 1000);
        assertTrue(tiles.isCovered(map, 2, 1));
        assertTrue(tiles.isCovered(map, 4, 1));
        setValid(2, false);
        assertFalse(tiles.isCovered(map, 2, 1));
        assertTrue(tiles.isCovered(map, 4, 1));
    }

    /** Shaders find a tile only through the coarser one around it, so it can't show more than that. */
    @Test
    void tilesBlendInWithTheCoarserOneAroundThem() {
        LampShadowMap map = createMap(new PointLight(new Vector3f(), ColorRGBA.White, 30f), 2);
        for (int frame = 1; frame <= 100; frame++) {
            tiles.require(map, 256, 1f, 0.1f, 0.2f, 1000f, frame);
            placeAll(map, frame, 1000);
            tiles.selectBusy(frame, 0);
            // The coarsest tile is away for some time.
            setValid(2, frame < 40 || frame >= 50);
            tiles.updateWeights(map, 2);
            tiles.updateTable();
            float limit = 0f;
            for (float place : tiles.getRoots(map, 2) == null ? new float[0] : tiles.getRoots(map, 2)) {
                limit = Math.max(limit, place % 1f);
            }
            int[] finer = {0};
            for (ShadowTiles.Tile tile : tiles.getPlaced()) {
                int place = (tile.position % 64 >> tiles.unitLevel)
                        + (tile.position / 64 >> tiles.unitLevel) * tiles.columns;
                for (int i = 0; i < 4; i++) {
                    float child = tiles.table[place * 4 + i];
                    finer[0] += child > 0f ? 1 : 0;
                    assertTrue(child % 1f <= limit + 1e-3f, "frame " + frame + ": " + child % 1f + " of " + limit);
                    assertTrue(frame != 50 && frame != 40 || child % 1f < 0.07f, "starts with " + child % 1f);
                    assertTrue(frame != 39 && frame != 100 || child == 0f || child % 1f > 0.95f, "ends with " + child);
                }
            }
            assertTrue(finer[0] > 0);
        }
    }
}
