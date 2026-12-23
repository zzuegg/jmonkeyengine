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
package com.jme3.anim.crowd;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.mesh.IndexBuffer;
import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * For each joint, a box around the bind-pose vertices that follow the joint.
 *
 * <p>From these boxes and the skinning matrices of a pose, {@link #computeBound}
 * derives a box that contains the deformed mesh, without looking at the
 * vertices. The box is conservative: it can be larger than the mesh, but as
 * long as the weights of each vertex add up to 1 it is never smaller.
 */
public final class JointBounds {

    /**
     * The joints that have vertices.
     */
    private final int[] joints;
    /**
     * Center and half extent of each box, 6 floats for each entry of joints.
     */
    private final float[] boxes;
    /**
     * Center and half extent of the vertices that follow no joint, or null.
     */
    private final float[] fixedBox;

    /**
     * Returns how much skinning matrices enlarge a mesh at most.
     *
     * @param matrices the skinning matrices (not null, unaffected)
     * @return the largest scale of all joints and axes, or 1 if there are no matrices
     */
    public static float getMaxScale(Matrix4f[] matrices) {
        float square = 0f;
        for (Matrix4f m : matrices) {
            if (m != null) {
                square = Math.max(square, m.m00 * m.m00 + m.m10 * m.m10 + m.m20 * m.m20);
                square = Math.max(square, m.m01 * m.m01 + m.m11 * m.m11 + m.m21 * m.m21);
                square = Math.max(square, m.m02 * m.m02 + m.m12 * m.m12 + m.m22 * m.m22);
            }
        }
        return square == 0f ? 1f : FastMath.sqrt(square);
    }

    /**
     * Analyzes a mesh.
     *
     * @param mesh a mesh with bone indices and weights
     */
    public JointBounds(Mesh mesh) {
        VertexBuffer positionBuffer = mesh.getBuffer(Type.BindPosePosition);
        if (positionBuffer == null) {
            positionBuffer = mesh.getBuffer(Type.Position);
        }
        FloatBuffer positions = (FloatBuffer) positionBuffer.getData();
        VertexBuffer indexBuffer = findBuffer(mesh, Type.BoneIndex, Type.HWBoneIndex);
        IndexBuffer indices = IndexBuffer.wrapIndexBuffer(indexBuffer.getData());
        FloatBuffer weights = (FloatBuffer) findBuffer(mesh, Type.BoneWeight, Type.HWBoneWeight).getData();

        float[][] minMax = new float[0][];
        float[] fixed = null;
        int numVertices = positions.limit() / 3;
        for (int v = 0; v < numVertices; v++) {
            float x = positions.get(v * 3);
            float y = positions.get(v * 3 + 1);
            float z = positions.get(v * 3 + 2);
            // Same rule as in the shaders: no first weight means no skinning.
            if (weights.get(v * 4) == 0f) {
                fixed = extend(fixed, x, y, z);
                continue;
            }
            for (int w = 0; w < 4; w++) {
                if (weights.get(v * 4 + w) == 0f) {
                    continue;
                }
                int joint = indices.get(v * 4 + w);
                if (joint >= minMax.length) {
                    minMax = Arrays.copyOf(minMax, joint + 1);
                }
                minMax[joint] = extend(minMax[joint], x, y, z);
            }
        }

        int count = 0;
        for (float[] box : minMax) {
            if (box != null) {
                count++;
            }
        }
        joints = new int[count];
        boxes = new float[count * 6];
        int n = 0;
        for (int joint = 0; joint < minMax.length; joint++) {
            if (minMax[joint] != null) {
                joints[n] = joint;
                System.arraycopy(toCenterExtent(minMax[joint]), 0, boxes, n * 6, 6);
                n++;
            }
        }
        fixedBox = fixed == null ? null : toCenterExtent(fixed);
    }

    private static VertexBuffer findBuffer(Mesh mesh, Type type, Type alternative) {
        VertexBuffer buffer = mesh.getBuffer(type);
        if (buffer == null || buffer.getData() == null) {
            buffer = mesh.getBuffer(alternative);
        }
        if (buffer == null || buffer.getData() == null) {
            throw new IllegalArgumentException("The mesh has no " + type + " buffer");
        }
        return buffer;
    }

    private static float[] extend(float[] box, float x, float y, float z) {
        if (box == null) {
            return new float[]{x, y, z, x, y, z};
        }
        box[0] = Math.min(box[0], x);
        box[1] = Math.min(box[1], y);
        box[2] = Math.min(box[2], z);
        box[3] = Math.max(box[3], x);
        box[4] = Math.max(box[4], y);
        box[5] = Math.max(box[5], z);
        return box;
    }

    private static float[] toCenterExtent(float[] box) {
        float[] result = new float[6];
        for (int i = 0; i < 3; i++) {
            result[i] = (box[i + 3] + box[i]) * 0.5f;
            result[i + 3] = (box[i + 3] - box[i]) * 0.5f;
        }
        return result;
    }

    /**
     * @return the number of joints that move at least one vertex
     */
    public int getNumUsedJoints() {
        return joints.length;
    }

    /**
     * Reads the bind-pose box of a joint.
     *
     * @param joint the index of the joint in its armature
     * @param store storage for the result, or null to create a new box
     * @return the box, or null if the joint moves no vertices
     */
    public BoundingBox getJointBound(int joint, BoundingBox store) {
        int i = Arrays.binarySearch(joints, joint);
        if (i < 0) {
            return null;
        }
        if (store == null) {
            store = new BoundingBox();
        }
        store.setCenter(boxes[i * 6], boxes[i * 6 + 1], boxes[i * 6 + 2]);
        store.setXExtent(boxes[i * 6 + 3]);
        store.setYExtent(boxes[i * 6 + 4]);
        store.setZExtent(boxes[i * 6 + 5]);
        return store;
    }

    /**
     * Computes a box that contains the deformed mesh.
     *
     * @param skinningMatrices the pose, from
     * {@link com.jme3.anim.Armature#computeSkinningMatrices()}
     * @param store storage for the result, or null to create a new box
     * @return the box in the space of the mesh, in store if that is not null
     */
    public BoundingBox computeBound(Matrix4f[] skinningMatrices, BoundingBox store) {
        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float minZ = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        float maxZ = Float.NEGATIVE_INFINITY;

        if (fixedBox != null) {
            minX = fixedBox[0] - fixedBox[3];
            minY = fixedBox[1] - fixedBox[4];
            minZ = fixedBox[2] - fixedBox[5];
            maxX = fixedBox[0] + fixedBox[3];
            maxY = fixedBox[1] + fixedBox[4];
            maxZ = fixedBox[2] + fixedBox[5];
        }
        int i = 0;
        for (int joint : joints) {
            Matrix4f m = skinningMatrices[joint];
            float cx = boxes[i++];
            float cy = boxes[i++];
            float cz = boxes[i++];
            float ex = boxes[i++];
            float ey = boxes[i++];
            float ez = boxes[i++];

            float center = m.m00 * cx + m.m01 * cy + m.m02 * cz + m.m03;
            float extent = Math.abs(m.m00) * ex + Math.abs(m.m01) * ey + Math.abs(m.m02) * ez;
            minX = Math.min(minX, center - extent);
            maxX = Math.max(maxX, center + extent);

            center = m.m10 * cx + m.m11 * cy + m.m12 * cz + m.m13;
            extent = Math.abs(m.m10) * ex + Math.abs(m.m11) * ey + Math.abs(m.m12) * ez;
            minY = Math.min(minY, center - extent);
            maxY = Math.max(maxY, center + extent);

            center = m.m20 * cx + m.m21 * cy + m.m22 * cz + m.m23;
            extent = Math.abs(m.m20) * ex + Math.abs(m.m21) * ey + Math.abs(m.m22) * ez;
            minZ = Math.min(minZ, center - extent);
            maxZ = Math.max(maxZ, center + extent);
        }

        if (store == null) {
            store = new BoundingBox();
        }
        if (minX > maxX) {
            // The mesh has no vertices.
            store.setCenter(Vector3f.ZERO);
            store.setXExtent(0f);
            store.setYExtent(0f);
            store.setZExtent(0f);
            return store;
        }
        store.setCenter((minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f);
        store.setXExtent((maxX - minX) * 0.5f);
        store.setYExtent((maxY - minY) * 0.5f);
        store.setZExtent((maxZ - minZ) * 0.5f);
        return store;
    }
}
