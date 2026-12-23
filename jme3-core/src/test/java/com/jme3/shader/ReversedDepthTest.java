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
package com.jme3.shader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Matrix4f;
import com.jme3.math.Plane;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import org.junit.jupiter.api.Test;

class ReversedDepthTest {

    private static final float NEAR = 1f;
    private static final float FAR = 60000f;

    private final Camera camera = new Camera(640, 480);

    private Matrix4f reversed() {
        Matrix4f result = camera.getProjectionMatrix().clone();
        ReversedDepth.convertProjection(camera, result);
        return result;
    }

    /** What the depth buffer holds, in the precision of a graphics card. */
    private static float depth(Matrix4f projection, float distance) {
        Vector4f clip = projection.mult(new Vector4f(0f, 0f, -distance, 1f));
        return clip.z / clip.w;
    }

    private float distance(float depth, boolean reversed) {
        Vector4f v = new Vector4f();
        ReversedDepth.getDepthToDistance(camera, camera.getProjectionMatrix(), reversed, v);
        assertEquals(reversed, v.y < v.w);
        return (v.x + v.y * depth) / (v.z + v.w * depth);
    }

    private void assertRoundTrip(float[] distances, float relativeError) {
        Matrix4f projection = reversed();
        for (float expected : distances) {
            float actual = distance(depth(projection, expected), true);
            assertEquals(expected, actual, expected * relativeError, "at " + expected);
        }
    }

    @Test
    void perspectiveStaysPreciseInTheDistance() {
        camera.setFrustumPerspective(45f, 1.33f, NEAR, FAR);
        assertEquals(1f, depth(reversed(), NEAR), 1e-6f);
        assertEquals(0f, depth(reversed(), FAR), 1e-9f);
        assertRoundTrip(new float[]{1f, 10f, 1000f, 10000f, 59000f}, 1e-6f);
    }

    @Test
    void onlyTheDepthRowChanges() {
        camera.setFrustumPerspective(45f, 1.33f, NEAR, FAR);
        // Like the jitter of temporal anti-aliasing
        Matrix4f jittered = camera.getProjectionMatrix().clone();
        jittered.m02 += 0.001f;
        jittered.m12 -= 0.002f;
        camera.setProjectionMatrix(jittered);
        Matrix4f result = reversed();
        for (int row : new int[]{0, 1, 3}) {
            for (int column = 0; column < 4; column++) {
                assertEquals(jittered.get(row, column), result.get(row, column));
            }
        }
        assertRoundTrip(new float[]{1f, 10000f, 59000f}, 1e-6f);
    }

    @Test
    void parallelProjection() {
        camera.setParallelProjection(true);
        camera.setFrustum(-100f, 1000f, -10f, 10f, 10f, -10f);
        assertEquals(1f, depth(reversed(), -100f), 1e-6f);
        assertEquals(0f, depth(reversed(), 1000f), 1e-6f);
        assertRoundTrip(new float[]{1f, 100f, 900f}, 1e-3f);
    }

    @Test
    void unknownProjectionIsConverted() {
        camera.setFrustumPerspective(45f, 1.33f, 1f, 100f);
        // The projection of another near plane than the one of the camera
        Matrix4f other = new Matrix4f();
        other.fromFrustum(2f, 50f, -1f, 1f, 1f, -1f, false);
        camera.setProjectionMatrix(other);
        assertEquals(1f, depth(reversed(), 2f), 1e-5f);
        assertEquals(0f, depth(reversed(), 50f), 1e-5f);
        assertRoundTrip(new float[]{2f, 10f, 45f}, 1e-3f);
        assertEquals(10f, distance(depth(other, 10f) * 0.5f + 0.5f, false), 0.01f);
    }

    @Test
    void obliqueClipPlaneIsKept() {
        camera.setLocation(new Vector3f(0f, 5f, 0f));
        camera.setFrustumPerspective(60f, 1.33f, 1f, 1000f);
        camera.setClipPlane(new Plane(Vector3f.UNIT_Y, 0f));
        Matrix4f ordinary = camera.getProjectionMatrix();
        Matrix4f result = reversed();
        for (Vector3f point : new Vector3f[]{new Vector3f(1f, 2f, -20f), new Vector3f(-3f, -4f, -9f)}) {
            Vector4f a = ordinary.mult(new Vector4f(point.x, point.y, point.z, 1f));
            Vector4f b = result.mult(new Vector4f(point.x, point.y, point.z, 1f));
            assertEquals(1f - (a.z / a.w * 0.5f + 0.5f), b.z / b.w, 1e-5f);
        }
    }

    @Test
    void ordinaryDepthIsConverted() {
        camera.setFrustumPerspective(45f, 1.33f, 1f, 1000f);
        for (float expected : new float[]{1f, 5f, 50f}) {
            float depth = depth(camera.getProjectionMatrix(), expected) * 0.5f + 0.5f;
            assertEquals(expected, distance(depth, false), expected * 1e-3f);
        }
        assertTrue(distance(1f, false) > 990f);
    }
}
