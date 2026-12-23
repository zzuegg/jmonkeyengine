/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer.visibility;

import com.jme3.bounding.BoundingSphere;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.scene.mesh.MeshletData;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * Splits meshes that come without {@link MeshletData} into meshlets, so that
 * they can be drawn. They have a single level of detail, and keep the order of
 * the triangles, so prepared meshes are culled better.
 */
final class SimpleMeshlets {

    private SimpleMeshlets() {
    }

    static MeshletData build(Mesh mesh) {
        IndexBuffer indices = mesh.getIndicesAsList();
        int triangleCount = indices.size() / 3;
        FloatBuffer positions = mesh.getFloatBuffer(VertexBuffer.Type.Position);

        // Every meshlet but the last has at least 21 triangles, because a triangle adds up to 3 vertices.
        int most = triangleCount / 21 + 1;
        ByteBuffer meshlets = create(most * MeshletData.MESHLET_STRIDE);
        ByteBuffer triangles = create(triangleCount * 4);
        ByteBuffer vertices = create(triangleCount * 12);

        int[] used = new int[MeshletData.MAX_VERTICES];
        int[] slot = new int[mesh.getVertexCount()];
        Arrays.fill(slot, -1);
        int vertexCount = 0;
        int firstTriangle = 0;
        for (int t = 0; t <= triangleCount; t++) {
            boolean end = t == triangleCount;
            if (!end) {
                int added = 0;
                for (int c = 0; c < 3; c++) {
                    added += slot[indices.get(t * 3 + c)] < 0 ? 1 : 0;
                }
                end = vertexCount + added > MeshletData.MAX_VERTICES
                        || t - firstTriangle == MeshletData.MAX_TRIANGLES;
            }
            if (end && t > firstTriangle) {
                writeMeshlet(meshlets, vertices, used, vertexCount, firstTriangle, t - firstTriangle, positions);
                for (int i = 0; i < vertexCount; i++) {
                    slot[used[i]] = -1;
                }
                vertexCount = 0;
                firstTriangle = t;
            }
            if (t < triangleCount) {
                int packed = 0;
                for (int c = 0; c < 3; c++) {
                    int vertex = indices.get(t * 3 + c);
                    if (slot[vertex] < 0) {
                        slot[vertex] = vertexCount;
                        used[vertexCount++] = vertex;
                    }
                    packed |= slot[vertex] << c * 8;
                }
                triangles.putInt(packed);
            }
        }
        meshlets.flip();
        triangles.flip();
        vertices.flip();
        return new MeshletData(vertices, triangles, meshlets, false);
    }

    private static ByteBuffer create(int size) {
        return BufferUtils.createByteBuffer(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static void writeMeshlet(ByteBuffer meshlets, ByteBuffer vertices, int[] used, int vertexCount,
            int firstTriangle, int triangleCount, FloatBuffer positions) {
        int base = meshlets.position();
        meshlets.putInt(vertices.position() / 4).putInt(firstTriangle)
                .putInt(vertexCount | triangleCount << 16).putInt(0);
        Vector3f[] points = new Vector3f[vertexCount];
        for (int i = 0; i < vertexCount; i++) {
            vertices.putInt(used[i]);
            points[i] = new Vector3f();
            BufferUtils.populateFromBuffer(points[i], positions, used[i]);
        }
        BoundingSphere sphere = new BoundingSphere();
        sphere.averagePoints(points);
        Vector3f center = sphere.getCenter();
        putSphere(meshlets, center, sphere.getRadius());
        meshlets.putFloat(0f).putFloat(0f).putFloat(1f).putFloat(1f); // the cone never culls
        putSphere(meshlets, center, sphere.getRadius());
        putSphere(meshlets, center, sphere.getRadius());
        meshlets.putFloat(0f).putFloat(Float.POSITIVE_INFINITY);
        while (meshlets.position() < base + MeshletData.MESHLET_STRIDE) {
            meshlets.putInt(0);
        }
    }

    private static void putSphere(ByteBuffer out, Vector3f center, float radius) {
        out.putFloat(center.x).putFloat(center.y).putFloat(center.z).putFloat(radius);
    }
}
