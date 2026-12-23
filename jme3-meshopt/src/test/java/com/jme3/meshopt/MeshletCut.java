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
package com.jme3.meshopt;

import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.scene.mesh.MeshletData;
import java.util.Arrays;

/**
 * Picks the meshlets to draw the way a renderer does, but on the CPU.
 */
final class MeshletCut {

    private MeshletCut() {
    }

    /**
     * Tells whether a meshlet is drawn.
     *
     * @param eye the camera in mesh space
     * @param tolerance the accepted error at distance 1, in mesh units
     */
    static boolean isDrawn(MeshletData data, int meshlet, Vector3f eye, float tolerance) {
        return project(data.getLodSphere(meshlet, null), data.getLodError(meshlet), eye)
                <= tolerance
                && project(data.getParentLodSphere(meshlet, null),
                        data.getParentLodError(meshlet), eye) > tolerance;
    }

    static float project(Vector4f sphere, float error, Vector3f eye) {
        float distance = eye.distance(new Vector3f(sphere.x, sphere.y, sphere.z)) - sphere.w;
        return error / Math.max(distance, 0.01f);
    }

    /**
     * Returns the triangles to draw, as indices into the mesh's vertices.
     */
    static int[] select(MeshletData data, Vector3f eye, float tolerance) {
        int[] result = new int[data.getTriangles().limit() / 4 * 3];
        int count = 0;
        for (int m = 0; m < data.getNumMeshlets(); m++) {
            if (isDrawn(data, m, eye, tolerance)) {
                count = append(data, m, result, count);
            }
        }
        return Arrays.copyOf(result, count);
    }

    /**
     * Returns the triangles of one level.
     */
    static int[] selectLevel(MeshletData data, int level) {
        int[] result = new int[data.getTriangles().limit() / 4 * 3];
        int count = 0;
        for (int m = 0; m < data.getNumMeshlets(); m++) {
            if (data.getLodLevel(m) == level) {
                count = append(data, m, result, count);
            }
        }
        return Arrays.copyOf(result, count);
    }

    private static int append(MeshletData data, int meshlet, int[] target, int count) {
        int next = count;
        for (int t = 0; t < data.getTriangleCount(meshlet); t++) {
            for (int corner = 0; corner < 3; corner++) {
                target[next++] = data.getVertexIndex(meshlet, t, corner);
            }
        }
        return next;
    }
}
