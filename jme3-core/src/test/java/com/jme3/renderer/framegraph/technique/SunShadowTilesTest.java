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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

/**
 * Tests {@link SunShadowTiles}.
 */
class SunShadowTilesTest {

    private static final float DISTANCE = 1000f;
    private static final float PIXEL_SLOPE = 0.001f;

    private final Random random = new Random(7);
    private final SunShadowTiles tiles = new SunShadowTiles();
    private final ShadowCascades cascades = new ShadowCascades();
    private final Camera view = new Camera(1920, 1080);
    private final Vector3f sun = new Vector3f(-1f, -1.3f, -0.4f).normalizeLocal();
    private final Texture map = new Texture2D(SunShadowTiles.MAP_SIZE, SunShadowTiles.MAP_SIZE, Format.Depth32F);
    private final Geometry box = new Geometry("box", new Box(1f, 1f, 1f));
    private final Vector3f boxPlace = new Vector3f(0f, 1f, -10f);
    private long boxState;
    private final ShadowCasterRenderer renderer = Mockito.mock(ShadowCasterRenderer.class);
    /** The places of the tiles that were rendered in the last frame, and those with the box. */
    private final List<Camera> rendered = new ArrayList<>();
    private int withBox;

    SunShadowTilesTest() {
        view.setFrustumPerspective(60f, 16f / 9f, 0.1f, 5000f);
        view.setLocation(new Vector3f(0f, 3f, 0f));
        // As if it was on the GPU already.
        map.getImage().setId(1);
        Mockito.doAnswer(call -> {
            rendered.add(((Camera) call.getArgument(0)).clone());
            withBox += ((GeometryList) call.getArgument(1)).size();
            return null;
        }).when(renderer).render(ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any());
    }

    /** Points on the ground, more of them far away, as on a screen. */
    private Vector3f randomPoint() {
        float distance = 4f / (random.nextFloat() + 0.005f);
        float angle = (random.nextFloat() - 0.5f) * FastMath.HALF_PI;
        return new Vector3f(FastMath.sin(angle) * distance, 0f, -FastMath.cos(angle) * distance)
                .addLocal(view.getLocation().x, 0f, view.getLocation().z);
    }

    private void renderFrame() {
        VisiblePoints.Reader reader = Mockito.mock(VisiblePoints.Reader.class,
                Mockito.withSettings().stubOnly().defaultAnswer(call -> {
                    if (call.getMethod().getName().equals("getPoint")) {
                        ((Vector3f) call.getArgument(2)).set(randomPoint());
                        return true;
                    }
                    return null;
                }));
        cascades.update(view, sun, 4, 2048, DISTANCE, 0.85f, false);
        tiles.beginFrame(view, cascades, PIXEL_SLOPE, 0f, DISTANCE);
        tiles.require(reader);
        tiles.addCaster(box, ShadowCascades.dot(cascades.right, boxPlace.x, boxPlace.y, boxPlace.z),
                ShadowCascades.dot(cascades.up, boxPlace.x, boxPlace.y, boxPlace.z), 2f, 2f, boxState);
        cascades.setDepthRange(Double.POSITIVE_INFINITY);
        tiles.endFrame();
        rendered.clear();
        withBox = 0;
        int planned = tiles.getPlannedCount();
        tiles.render(map, renderer);
        assertEquals(planned, rendered.size());
    }

    private void renderFrames(int count) {
        for (int i = 0; i < count; i++) {
            renderFrame();
        }
    }

    /** Looks for the finest tile as SunShadowTiles.glsllib does. Returns the texel in the map, or null. */
    private float[] findTexel(Vector3f point) {
        Vector3f fromCamera = point.subtract(view.getLocation());
        float x = cascades.right.dot(fromCamera);
        float y = cascades.up.dot(fromCamera);
        for (int level = 0; level < 16; level++) {
            float size = 106f * FastMath.pow(2f, level - 10);
            Vector4f data = tiles.data[level];
            float u = x / size + data.x;
            float v = y / size + data.y;
            int column = (int) FastMath.floor(u);
            int row = (int) FastMath.floor(v);
            if (Math.max(Math.abs(column), Math.abs(row)) >= 32) {
                continue;
            }
            column = (column + (int) data.z + 64) % 64;
            row = (row + (int) data.w + 64) % 64;
            int place = (int) tiles.table.data[column + (row + level * 64) * 64] - 1;
            if (place >= 0) {
                return new float[]{place % 32 * 128 + (u - FastMath.floor(u)) * 106f + 11f,
                    place / 32 * 128 + (v - FastMath.floor(v)) * 106f + 11f, level};
            }
        }
        return null;
    }

    /** The cameras must draw objects where the shader looks for them, also far from the origin. */
    @Test
    void camerasMatchTheShader() {
        for (float away : new float[]{0f, 3000f}) {
            view.setLocation(new Vector3f(away, 3f, -away * 0.7f));
            List<Camera> cameras = new ArrayList<>();
            for (int i = 0; i < 90; i++) {
                renderFrame();
                cameras.addAll(rendered);
            }
            int found = 0;
            for (int i = 0; i < 500; i++) {
                Vector3f point = randomPoint();
                float[] texel = findTexel(point);
                if (texel == null) {
                    continue;
                }
                found++;
                Camera last = null;
                for (Camera camera : cameras) {
                    if ((int) (camera.getViewPortLeft() * 32f) == (int) (texel[0] / 128f)
                            && (int) (camera.getViewPortBottom() * 32f) == (int) (texel[1] / 128f)) {
                        last = camera;
                    }
                }
                assertTrue(last != null, "never rendered");
                Vector3f screen = last.getScreenCoordinates(point);
                // Numbers of the camera have a limited precision far away.
                float tolerance = 0.05f + away * 1e-6f / FastMath.pow(2f, texel[2] - 10f);
                assertEquals(texel[0], screen.x, tolerance, "x of " + point);
                assertEquals(texel[1], screen.y, tolerance, "y of " + point);
                assertTrue(screen.z > 0f && screen.z < 1f, "depth " + screen.z);
            }
            assertTrue(found > 400, "only " + found + " points have tiles");
        }
    }

    @Test
    void aStillPictureNeedsNoNewTiles() {
        renderFrames(150);
        assertTrue(tiles.getPlacedCount() > 200, "tiles: " + tiles.getPlacedCount());
        int count = 0;
        for (int i = 0; i < 50; i++) {
            renderFrame();
            count += rendered.size();
        }
        // Points are random, so a few places are seen for the first time.
        assertTrue(count < 50, "still rendering: " + count);
    }

    /** Only the tiles around an object change with it. */
    @Test
    void movedObjectsChangeOnlyTheirTiles() {
        renderFrames(150);
        int all = tiles.getPlacedCount();
        boxPlace.x += 0.5f;
        boxState++;
        renderFrame();
        assertTrue(withBox > 0, "the box is missing");
        assertTrue(rendered.size() < all / 2, "rendered " + rendered.size() + " of " + all);
    }

    /** All tiles must be there at once after a step, and none while the sun moves all the time. */
    @Test
    void onlyASunThatStandsStillHasTiles() {
        renderFrames(150);
        int all = tiles.getPlacedCount();
        sun.addLocal(0.01f, 0f, 0f).normalizeLocal();
        renderFrame();
        assertTrue(rendered.size() > Math.min(all, 256) * 0.8f, "rendered " + rendered.size() + " of " + all);
        assertNotEquals(0f, tiles.data[16].x);
        for (int i = 0; i < 100; i++) {
            sun.addLocal(0.001f, 0f, 0f).normalizeLocal();
            renderFrame();
            assertEquals(0, tiles.getPlacedCount(), "frame " + i);
            assertEquals(0f, tiles.data[16].x);
        }
        renderFrames(100);
        assertTrue(tiles.getPlacedCount() > all / 2, "tiles: " + tiles.getPlacedCount());
    }
}
