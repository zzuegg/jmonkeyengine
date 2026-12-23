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

import com.jme3.math.Matrix4f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;

/**
 * The math for depth buffers that are 1 at the near plane and 0 at the far plane.
 */
final class ReversedDepth {

    private static final float TOLERANCE = 1e-5f;

    private ReversedDepth() {
    }

    /**
     * Changes the third row of a projection matrix, so that the depth in clip space goes
     * from w at the near plane to 0 at the far plane, instead of from -w to w.
     *
     * @param camera the camera the matrix belongs to (not null)
     * @param projection the matrix to change (not null, modified)
     */
    static void convertProjection(Camera camera, Matrix4f projection) {
        double near = camera.getFrustumNear();
        double far = camera.getFrustumFar();
        if (isPerspective(near, far, projection)) {
            // The far plane is lost in the rounding of the ordinary matrix.
            projection.m22 = (float) (near / (far - near));
            projection.m23 = (float) (far * near / (far - near));
        } else if (isParallel(near, far, projection)) {
            projection.m22 = (float) (1.0 / (far - near));
            projection.m23 = (float) (far / (far - near));
        } else {
            projection.m20 = (float) (((double) projection.m30 - projection.m20) * 0.5);
            projection.m21 = (float) (((double) projection.m31 - projection.m21) * 0.5);
            projection.m22 = (float) (((double) projection.m32 - projection.m22) * 0.5);
            projection.m23 = (float) (((double) projection.m33 - projection.m23) * 0.5);
        }
    }

    /**
     * Calculates how the depth buffer relates to the distance.
     *
     * @param camera the camera that has rendered the depth buffer (not null)
     * @param projection its ordinary projection matrix (not null, unaffected)
     * @param reversed true if the depth buffer is reversed
     * @param store for the result, see {@link UniformBinding#DepthToDistance}. Y minus W
     *     is negative if and only if the depth buffer is reversed. (not null, modified)
     */
    static void getDepthToDistance(Camera camera, Matrix4f projection, boolean reversed, Vector4f store) {
        double near = camera.getFrustumNear();
        double far = camera.getFrustumFar();
        double x;
        double y;
        double z;
        double w;
        if (isPerspective(near, far, projection)) {
            x = 1.0;
            y = 0.0;
            z = reversed ? 1.0 / far : 1.0 / near;
            w = reversed ? 1.0 / near - 1.0 / far : 1.0 / far - 1.0 / near;
        } else if (isParallel(near, far, projection)) {
            x = reversed ? far : near;
            y = reversed ? near - far : far - near;
            z = 1.0;
            w = 0.0;
        } else {
            // Solves depth = (m22 * -distance + m23) / (m32 * -distance + m33) for the
            // distance. A tilted near plane also depends on the pixel, which is ignored.
            double scale = reversed ? -2.0 : 2.0;
            double offset = reversed ? 1.0 : -1.0;
            x = projection.m23 - offset * projection.m33;
            y = -scale * projection.m33;
            z = projection.m22 - offset * projection.m32;
            w = -scale * projection.m32;
            if ((y - w < 0.0) != reversed) {
                x = -x;
                y = -y;
                z = -z;
                w = -w;
            }
        }
        store.set((float) x, (float) y, (float) z, (float) w);
    }

    private static boolean isPerspective(double near, double far, Matrix4f m) {
        return m.m20 == 0f && m.m21 == 0f && m.m30 == 0f && m.m31 == 0f && m.m32 == -1f && m.m33 == 0f
                && isClose(m.m22, -(far + near) / (far - near)) && isClose(m.m23, -2.0 * far * near / (far - near));
    }

    private static boolean isParallel(double near, double far, Matrix4f m) {
        return m.m20 == 0f && m.m21 == 0f && m.m30 == 0f && m.m31 == 0f && m.m32 == 0f && m.m33 == 1f
                && isClose(m.m22, -2.0 / (far - near))
                && Math.abs(m.m23 + (far + near) / (far - near)) <= TOLERANCE;
    }

    private static boolean isClose(float value, double expected) {
        return Math.abs(value - expected) <= TOLERANCE * Math.abs(expected);
    }
}
