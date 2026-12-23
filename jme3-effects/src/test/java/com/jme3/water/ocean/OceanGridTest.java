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

import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.VertexBuffer.Type;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class OceanGridTest {

    private static final float SMALLEST = 8f;

    private static List<double[]> selectTiles(Vector3f eye, Vector3f direction, float extent) {
        Camera camera = new Camera(1600, 900);
        camera.setFrustumPerspective(60f, 16f / 9f, 0.5f, 3f * extent);
        camera.setLocation(eye);
        camera.lookAtDirection(direction, Vector3f.UNIT_Y);
        OceanGrid grid = new OceanGrid(32, SMALLEST);
        int count = grid.update(camera, 0.0, 0.0, 0f, 3f, extent);
        FloatBuffer data = (FloatBuffer) grid.getMesh().getBuffer(Type.InstanceData).getData();
        List<double[]> tiles = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            tiles.add(new double[]{data.get(4 * i), data.get(4 * i + 1), data.get(4 * i + 2)});
        }
        return tiles;
    }

    /**
     * Every visible point of the sea must be covered exactly once.
     */
    @Test
    public void tilesCoverTheViewOnce() {
        Vector3f eye = new Vector3f(123f, 6f, -77f);
        List<double[]> tiles = selectTiles(eye, new Vector3f(0.3f, -0.1f, -1f), 20_000f);
        for (float distance = 20f; distance < 19_000f; distance *= 1.3f) {
            Vector3f ahead = new Vector3f(0.3f, 0f, -1f).normalizeLocal().multLocal(distance).addLocal(eye);
            int covering = 0;
            for (double[] tile : tiles) {
                if (ahead.x >= tile[0] && ahead.x < tile[0] + tile[2]
                        && ahead.z >= tile[1] && ahead.z < tile[1] + tile[2]) {
                    covering++;
                }
            }
            Assertions.assertEquals(1, covering, "at distance " + distance);
        }
    }

    /**
     * Merging vertices only hides the seam between two sizes, so neighbors must
     * not differ by more, and the smaller tile must be fully merged there.
     */
    @Test
    public void neighborsMeetWithoutCracks() {
        for (float height : new float[]{2f, 90f, 1500f}) {
            Vector3f eye = new Vector3f(-31f, height, 512f);
            List<double[]> tiles = selectTiles(eye, new Vector3f(0.5f, -0.4f, 1f), 20_000f);
            int seams = 0;
            for (double[] a : tiles) {
                for (double[] b : tiles) {
                    if (a[2] >= b[2] || !touch(a, b)) {
                        continue;
                    }
                    seams++;
                    Assertions.assertEquals(2.0, b[2] / a[2], 0.0);
                    double x = Math.max(a[0], b[0]);
                    double x2 = Math.min(a[0] + a[2], b[0] + b[2]);
                    double z = Math.max(a[1], b[1]);
                    double z2 = Math.min(a[1] + a[2], b[1] + b[2]);
                    double dx = Math.max(0.0, Math.max(x - eye.x, eye.x - x2));
                    double dz = Math.max(0.0, Math.max(z - eye.z, eye.z - z2));
                    double nearest = Math.sqrt(dx * dx + dz * dz + height * height);
                    Assertions.assertTrue(nearest >= OceanGrid.DETAIL_RANGE * a[2] * 0.9999);

                    double fx = Math.max(Math.abs(x - eye.x), Math.abs(x2 - eye.x));
                    double fz = Math.max(Math.abs(z - eye.z), Math.abs(z2 - eye.z));
                    double farthest = Math.sqrt(fx * fx + fz * fz + height * height);
                    Assertions.assertTrue(farthest <= 0.8 * OceanGrid.DETAIL_RANGE * b[2] * 1.0001);
                }
            }
            Assertions.assertTrue(seams > 10);
        }
    }

    /**
     * Tells whether two tiles share more than a corner.
     */
    private static boolean touch(double[] a, double[] b) {
        double overlapX = Math.min(a[0] + a[2], b[0] + b[2]) - Math.max(a[0], b[0]);
        double overlapZ = Math.min(a[1] + a[2], b[1] + b[2]) - Math.max(a[1], b[1]);
        return overlapX >= 0.0 && overlapZ >= 0.0 && overlapX + overlapZ > 0.0;
    }
}
