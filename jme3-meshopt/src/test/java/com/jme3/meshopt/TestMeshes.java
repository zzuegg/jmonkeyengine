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

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * Meshes with the properties that are hard to simplify.
 */
final class TestMeshes {

    private TestMeshes() {
    }

    /**
     * A closed, bumpy ring. Vertices are doubled along two texture seams.
     */
    static Mesh bumpyTorus(int around, int across) {
        return grid(around, across, (u, v) -> {
            float a = u * FastMath.TWO_PI;
            float b = v * FastMath.TWO_PI;
            float r = 0.4f + 0.05f * FastMath.sin(5 * a) * FastMath.sin(3 * b)
                    + 0.01f * FastMath.sin(23 * a + 17 * b);
            float ring = 1f + r * FastMath.cos(b);
            return new Vector3f(ring * FastMath.cos(a), r * FastMath.sin(b),
                    -ring * FastMath.sin(a));
        }, true);
    }

    /**
     * Hills with an open border.
     */
    static Mesh hills(int size) {
        return grid(size, size, (u, v) -> new Vector3f(u * 4f - 2f,
                0.3f * FastMath.sin(u * 7f) * FastMath.cos(v * 9f)
                + 0.02f * FastMath.sin(u * 61f + v * 47f), 2f - v * 4f), false);
    }

    private interface Surface {
        Vector3f at(float u, float v);
    }

    /**
     * @param closed true if the last row and column lie exactly on the first
     */
    private static Mesh grid(int columns, int rows, Surface surface, boolean closed) {
        int count = (columns + 1) * (rows + 1);
        FloatBuffer positions = BufferUtils.createVector3Buffer(count);
        FloatBuffer normals = BufferUtils.createVector3Buffer(count);
        FloatBuffer texCoords = BufferUtils.createVector2Buffer(count);
        for (int y = 0; y <= rows; y++) {
            for (int x = 0; x <= columns; x++) {
                float u = (float) (closed ? x % columns : x) / columns;
                float v = (float) (closed ? y % rows : y) / rows;
                Vector3f p = surface.at(u, v);
                Vector3f du = surface.at(u + 1e-3f, v).subtractLocal(surface.at(u - 1e-3f, v));
                Vector3f dv = surface.at(u, v + 1e-3f).subtractLocal(surface.at(u, v - 1e-3f));
                Vector3f n = du.crossLocal(dv).normalizeLocal();
                positions.put(p.x).put(p.y).put(p.z);
                normals.put(n.x).put(n.y).put(n.z);
                texCoords.put((float) x / columns).put((float) y / rows);
            }
        }
        IntBuffer indices = BufferUtils.createIntBuffer(columns * rows * 6);
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < columns; x++) {
                int a = y * (columns + 1) + x;
                int c = a + columns + 1;
                indices.put(a).put(a + 1).put(c + 1);
                indices.put(a).put(c + 1).put(c);
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.setBuffer(Type.Normal, 3, normals);
        mesh.setBuffer(Type.TexCoord, 2, texCoords);
        if (count <= 65535) {
            short[] small = new short[indices.capacity()];
            for (int i = 0; i < small.length; i++) {
                small[i] = (short) indices.get(i);
            }
            mesh.setBuffer(Type.Index, 3, small);
        } else {
            mesh.setBuffer(Type.Index, 3, indices);
        }
        mesh.updateBound();
        return mesh;
    }

    /**
     * Gives every triangle its own three vertices with a flat normal, and
     * removes the index buffer.
     */
    static Mesh faceted(Mesh source) {
        int triangles = source.getTriangleCount();
        FloatBuffer positions = BufferUtils.createVector3Buffer(triangles * 3);
        FloatBuffer normals = BufferUtils.createVector3Buffer(triangles * 3);
        Vector3f[] corners = {new Vector3f(), new Vector3f(), new Vector3f()};
        for (int t = 0; t < triangles; t++) {
            source.getTriangle(t, corners[0], corners[1], corners[2]);
            Vector3f normal = corners[1].subtract(corners[0])
                    .crossLocal(corners[2].subtract(corners[0])).normalizeLocal();
            for (Vector3f corner : corners) {
                positions.put(corner.x).put(corner.y).put(corner.z);
                normals.put(normal.x).put(normal.y).put(normal.z);
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.setBuffer(Type.Normal, 3, normals);
        mesh.updateBound();
        return mesh;
    }
}
