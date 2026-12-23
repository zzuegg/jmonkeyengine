/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.bullet.collision.shapes;

import com.github.stephengold.joltjni.Jolt;
import com.github.stephengold.joltjni.MeshShapeSettings;
import com.github.stephengold.joltjni.ShapeRefC;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/**
 * The indexed triangles of a mesh, in the layout that jMonkeyEngine has always
 * used for saved collision shapes.
 */
final class TriangleData {

    static final int STRIDE = 12;

    private TriangleData() {
    }

    static ByteBuffer copyVertices(Mesh mesh) {
        FloatBuffer positions = mesh.getFloatBuffer(Type.Position);
        int numFloats = mesh.getVertexCount() * 3;
        ByteBuffer result = ByteBuffer.allocate(numFloats * 4);
        for (int i = 0; i < numFloats; ++i) {
            result.putFloat(positions.get(i));
        }
        return result;
    }

    static ByteBuffer copyIndices(Mesh mesh) {
        IndexBuffer indices = mesh.getIndicesAsList();
        int numIndices = mesh.getTriangleCount() * 3;
        ByteBuffer result = ByteBuffer.allocate(numIndices * 4);
        for (int i = 0; i < numIndices; ++i) {
            result.putInt(indices.get(i));
        }
        return result;
    }

    static Mesh toMesh(ByteBuffer vertices, int vertexStride, int numVertices,
            ByteBuffer indices, int indexStride, int numTriangles) {
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Index, 3, BufferUtils.createIntBuffer(
                indices(indices, indexStride, numTriangles)));
        mesh.setBuffer(Type.Position, 3, BufferUtils.createFloatBuffer(
                locations(vertices, vertexStride, numVertices)));
        mesh.updateCounts();
        mesh.updateBound();
        return mesh;
    }

    static float[] locations(ByteBuffer vertices, int stride, int numVertices) {
        float[] result = new float[3 * numVertices];
        for (int i = 0; i < numVertices; ++i) {
            for (int j = 0; j < 3; ++j) {
                result[3 * i + j] = vertices.getFloat(i * stride + 4 * j);
            }
        }
        return result;
    }

    static int[] indices(ByteBuffer indices, int stride, int numTriangles) {
        int[] result = new int[3 * numTriangles];
        for (int i = 0; i < numTriangles; ++i) {
            for (int j = 0; j < 3; ++j) {
                result[3 * i + j] = indices.getInt(i * stride + 4 * j);
            }
        }
        return result;
    }

    static ShapeRefC createMeshShape(float[] locations, int[] indices) {
        FloatBuffer corners = Jolt.newDirectFloatBuffer(3 * indices.length);
        for (int index : indices) {
            corners.put(locations, 3 * index, 3);
        }
        return CollisionShape.build(new MeshShapeSettings(corners));
    }
}
