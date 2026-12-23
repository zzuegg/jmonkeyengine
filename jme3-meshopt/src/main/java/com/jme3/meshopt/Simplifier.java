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

import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_SimplifyErrorAbsolute;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_SimplifyPermissive;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_SimplifyPrune;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_SimplifyRegularize;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_SimplifySparse;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_SimplifyVertex_Lock;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_SimplifyVertex_Protect;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_generatePositionRemap;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_simplifyWithAttributes;

import com.jme3.math.Vector3f;
import com.jme3.scene.VertexBuffer.Type;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Reduces the triangles of one mesh, watching its shape, normals, colors and
 * texture coordinates. The result always uses existing vertices.
 */
final class Simplifier implements AutoCloseable {

    /**
     * Weights of a normal and a color, as recommended by meshoptimizer.
     */
    private static final float NORMAL_WEIGHT = 0.5f;
    private static final float COLOR_WEIGHT = 1f;
    /**
     * A texture that slides along the surface is harder to see than a surface
     * that moves.
     */
    private static final float TEXTURE_WEIGHT = 0.25f;
    /**
     * How far above the target a result still counts as having reached it.
     */
    private static final float TARGET_TOLERANCE = 1.2f;
    /**
     * Raises the error where seams were crossed, because the measured error
     * doesn't include everything that changes there.
     */
    private static final float SEAM_ERROR_FACTOR = 1.5f;

    private final NativeArena arena = new NativeArena();
    private final int vertexCount;
    private final boolean deformed;
    private final float[] positionValues;
    private final FloatBuffer positions;
    /**
     * For each vertex, the first vertex at the same position.
     */
    private final int[] positionRemap;
    /**
     * Seams and borders that no simplification may touch.
     */
    private final byte[] fixedLocks;
    private final boolean hasLockedVertices;
    private final FloatBuffer attributes;
    private final int attributeCount;
    /**
     * Weights for a piece of size 1.
     */
    private final float[] weights;
    /**
     * Tells which weights depend on the size of the piece.
     */
    private final boolean[] weightPerSize;

    /**
     * Prepares a mesh.
     *
     * @param mesh the welded mesh
     * @param lockedPositions positions that must stay in every level of
     * detail, because another mesh continues there
     */
    Simplifier(TriangleMesh mesh, Set<Vector3f> lockedPositions) {
        vertexCount = mesh.getVertexCount();
        deformed = mesh.isDeformed();
        positionValues = mesh.getPositions();
        positions = arena.floats(positionValues);

        IntBuffer remap = arena.ints(vertexCount);
        meshopt_generatePositionRemap(remap, positions, vertexCount, 3 * Float.BYTES);
        positionRemap = new int[vertexCount];
        remap.duplicate().get(positionRemap);

        fixedLocks = new byte[vertexCount];
        boolean anyLocked = false;
        Vector3f position = new Vector3f();
        for (int v = 0; v < vertexCount; v++) {
            int first = positionRemap[v];
            if (first != v && mesh.isSeam(first, v)) {
                fixedLocks[v] |= meshopt_SimplifyVertex_Protect;
            }
            if (!lockedPositions.isEmpty()
                    && lockedPositions.contains(getPosition(positionValues, v, position))) {
                fixedLocks[v] |= meshopt_SimplifyVertex_Lock;
                anyLocked = true;
            }
        }
        hasLockedVertices = anyLocked;

        List<float[]> streams = new ArrayList<>();
        List<Float> streamWeights = new ArrayList<>();
        List<Boolean> streamPerSize = new ArrayList<>();
        float[] normals = mesh.getValues(Type.BindPoseNormal, 3);
        if (normals == null) {
            normals = mesh.getValues(Type.Normal, 3);
        }
        if (normals != null) {
            streams.add(normals);
            streamWeights.add(NORMAL_WEIGHT);
            streamPerSize.add(false);
        }
        float[] colors = mesh.getValues(Type.Color, 4);
        if (colors != null) {
            streams.add(colors);
            streamWeights.add(COLOR_WEIGHT);
            streamPerSize.add(false);
        }
        for (Type type : new Type[]{Type.TexCoord, Type.TexCoord2}) {
            float[] coordinates = mesh.getValues(type, 2);
            if (coordinates != null) {
                float density = getDensity(mesh.getIndices(), coordinates);
                if (density > 0f) {
                    streams.add(coordinates);
                    streamWeights.add(TEXTURE_WEIGHT / density);
                    streamPerSize.add(true);
                }
            }
        }

        int count = 0;
        for (float[] stream : streams) {
            count += stream.length / vertexCount;
        }
        attributeCount = count;
        attributes = arena.floats(Math.multiplyExact(vertexCount, attributeCount));
        weights = new float[attributeCount];
        weightPerSize = new boolean[attributeCount];
        int offset = 0;
        for (int s = 0; s < streams.size(); s++) {
            float[] stream = streams.get(s);
            int components = stream.length / vertexCount;
            for (int c = 0; c < components; c++) {
                weights[offset + c] = streamWeights.get(s);
                weightPerSize[offset + c] = streamPerSize.get(s);
                for (int v = 0; v < vertexCount; v++) {
                    float value = stream[v * components + c];
                    attributes.put(v * attributeCount + offset + c,
                            Float.isNaN(value) || Float.isInfinite(value) ? 0f : value);
                }
            }
            offset += components;
        }
    }

    static Vector3f getPosition(float[] positions, int vertex, Vector3f store) {
        // Adding 0 turns -0 into 0, which would not be equal otherwise.
        return store.set(positions[vertex * 3] + 0f, positions[vertex * 3 + 1] + 0f,
                positions[vertex * 3 + 2] + 0f);
    }

    /**
     * Returns how far texture coordinates move per unit of mesh space. Dividing
     * by it turns a texture coordinate error into a sliding distance.
     */
    private float getDensity(int[] indices, float[] coordinates) {
        double surface = 0;
        double texture = 0;
        Vector3f a = new Vector3f();
        Vector3f b = new Vector3f();
        Vector3f c = new Vector3f();
        for (int i = 0; i < indices.length; i += 3) {
            getPosition(positionValues, indices[i], a);
            getPosition(positionValues, indices[i + 1], b).subtractLocal(a);
            getPosition(positionValues, indices[i + 2], c).subtractLocal(a);
            surface += b.crossLocal(c).length();

            int ta = indices[i] * 2;
            int tb = indices[i + 1] * 2;
            int tc = indices[i + 2] * 2;
            double area = (double) (coordinates[tb] - coordinates[ta])
                    * (coordinates[tc + 1] - coordinates[ta + 1])
                    - (double) (coordinates[tb + 1] - coordinates[ta + 1])
                    * (coordinates[tc] - coordinates[ta]);
            texture += Math.abs(area);
        }
        double density = Math.sqrt(texture / surface);
        return density > 0 && density < Float.MAX_VALUE ? (float) density : 0f;
    }

    int getVertexCount() {
        return vertexCount;
    }

    FloatBuffer getPositions() {
        return positions;
    }

    int[] getPositionRemap() {
        return positionRemap;
    }

    byte[] getFixedLocks() {
        return fixedLocks;
    }

    /**
     * Simplifies the whole mesh.
     *
     * @param indices the triangles
     * @param targetIndexCount how many indices to aim for
     * @param maxError the largest accepted error, in mesh space
     * @return the remaining triangles, at least as many as asked for
     */
    int[] simplify(int[] indices, int targetIndexCount, float maxError) {
        try (NativeArena temp = new NativeArena()) {
            ByteBuffer locks = temp.bytes(vertexCount);
            locks.put(fixedLocks).flip();
            FloatBuffer usedWeights = temp.floats(getWeights(getSize(indices)));
            // Pruning removes small loose parts, even if they are locked.
            int options = hasLockedVertices ? 0 : meshopt_SimplifyPrune;
            return simplifyAcrossSeams(indices, locks, usedWeights, targetIndexCount, maxError,
                    options, new float[1]);
        }
    }

    /**
     * Simplifies a small piece of the mesh, however large the error gets.
     *
     * @param indices the triangles of the piece
     * @param locks lock flags for each vertex of the mesh
     * @param targetIndexCount how many indices to aim for
     * @param error receives the error in mesh space
     * @return the remaining triangles, at least as many as asked for
     */
    int[] simplifyPiece(int[] indices, ByteBuffer locks, int targetIndexCount, float[] error) {
        try (NativeArena temp = new NativeArena()) {
            FloatBuffer usedWeights = temp.floats(getWeights(getSize(indices)));
            return simplifyAcrossSeams(indices, locks, usedWeights, targetIndexCount,
                    Float.MAX_VALUE, meshopt_SimplifySparse, error);
        }
    }

    /**
     * Returns the attribute weights for a piece of the mesh.
     *
     * @param size the longest side of the box around the piece
     */
    private float[] getWeights(float size) {
        float[] result = new float[attributeCount];
        for (int i = 0; i < attributeCount; i++) {
            result[i] = weightPerSize[i] && size > 0f ? weights[i] / size : weights[i];
        }
        return result;
    }

    /**
     * Simplifies with and without protecting seams, and returns the better
     * result. Meshes with many small texture islands can't get far otherwise.
     */
    private int[] simplifyAcrossSeams(int[] indices, ByteBuffer locks, FloatBuffer usedWeights,
            int targetIndexCount, float maxError, int options, float[] error) {
        int[] result = simplify(indices, locks, usedWeights, targetIndexCount, maxError, options,
                error);
        try (NativeArena temp = new NativeArena()) {
            ByteBuffer weakLocks = temp.bytes(vertexCount);
            for (int v = 0; v < vertexCount; v++) {
                weakLocks.put(v, (byte) (locks.get(v) & ~meshopt_SimplifyVertex_Protect));
            }
            float[] crossedError = new float[1];
            int[] crossed = simplify(indices, weakLocks, usedWeights, targetIndexCount,
                    maxError / SEAM_ERROR_FACTOR, options, crossedError);
            crossedError[0] *= SEAM_ERROR_FACTOR;

            boolean better;
            if (result.length <= targetIndexCount * TARGET_TOLERANCE) {
                better = crossed.length <= targetIndexCount * TARGET_TOLERANCE
                        && crossedError[0] < error[0];
            } else {
                better = crossed.length < result.length;
            }
            if (better) {
                error[0] = crossedError[0];
                return crossed;
            }
            return result;
        }
    }

    private int[] simplify(int[] indices, ByteBuffer locks, FloatBuffer usedWeights,
            int targetIndexCount, float maxError, int options, float[] error) {
        int flags = options | meshopt_SimplifyErrorAbsolute | meshopt_SimplifyPermissive;
        if (deformed) {
            // Evenly sized triangles bend better.
            flags |= meshopt_SimplifyRegularize;
        }
        try (NativeArena temp = new NativeArena()) {
            IntBuffer result = temp.ints(indices.length);
            FloatBuffer resultError = temp.floats(1);
            int count = (int) meshopt_simplifyWithAttributes(result, temp.ints(indices), positions,
                    vertexCount, 3 * Float.BYTES, attributes, attributeCount * Float.BYTES,
                    usedWeights, locks, targetIndexCount, maxError, flags, resultError);
            error[0] = resultError.get(0);
            int[] simplified = new int[count];
            result.duplicate().get(simplified);
            return simplified;
        }
    }

    /**
     * Returns the longest side of the box around some triangles.
     */
    float getSize(int[] indices) {
        float[] min = new float[3];
        float[] max = new float[3];
        Arrays.fill(min, Float.POSITIVE_INFINITY);
        Arrays.fill(max, Float.NEGATIVE_INFINITY);
        for (int index : indices) {
            for (int axis = 0; axis < 3; axis++) {
                float value = positionValues[index * 3 + axis];
                min[axis] = Math.min(min[axis], value);
                max[axis] = Math.max(max[axis], value);
            }
        }
        return Math.max(max[0] - min[0], Math.max(max[1] - min[1], max[2] - min[2]));
    }

    @Override
    public void close() {
        arena.close();
    }
}
