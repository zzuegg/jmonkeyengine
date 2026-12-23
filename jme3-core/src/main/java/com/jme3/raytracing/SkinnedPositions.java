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
package com.jme3.raytracing;

import com.jme3.asset.AssetManager;
import com.jme3.math.Matrix4f;
import com.jme3.renderer.Renderer;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderType;
import com.jme3.shader.ShaderBufferBlock.BufferType;
import com.jme3.shader.VarType;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.shader.slang.SlangKey;
import com.jme3.shader.slang.SlangPrograms;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.Collections;

/**
 * The positions of a mesh after hardware skinning. The vertex shader only passes
 * them on to the rasterizer, so a compute shader does the same work again for rays.
 */
final class SkinnedPositions {

    private static final int GROUP_SIZE = 64;
    private static final int VERTEX_SIZE = 32;
    private static final int FLOATS_PER_BONE = 12;

    /** The compute shader, which all meshes share. */
    static final class Program {
        private final Shader shader;
        private final SkinnedNormals normals;

        /**
         * @param normals where to write the normals, or null to leave them out
         */
        Program(AssetManager assetManager, Renderer renderer, SkinnedNormals normals) {
            this.normals = normals;
            SlangKey key = new SlangKey(
                    Collections.singletonMap(ShaderType.Compute, "Common/MatDefs/RayTracing/SkinPositions.slang"),
                    normals == null ? "" : "#define NORMALS 1\n", SlangKey.chooseTargetLanguage(renderer.getCaps()));
            shader = SlangPrograms.load(assetManager, key).createShader();
        }

        boolean hasNormals() {
            return normals != null;
        }

        void dispose() {
            shader.dispose();
        }
    }

    private final int vertexCount;
    private final BufferObject bindPose;
    private final BufferObject boneData = new BufferObject();
    private final BufferObject positions = new BufferObject();
    private final RayTracingMesh mesh;
    private float[] currentBones = new float[0];
    private float[] nextBones = new float[0];
    private SkinnedNormals normals;
    private int firstNormal = -1;
    private int normalsVersion;

    SkinnedPositions(Mesh source) {
        vertexCount = source.getVertexCount();
        bindPose = readBindPose(source);
        positions.initializeEmpty(vertexCount * RayTracingMesh.POSITION_STRIDE);
        boneData.setAccessHint(BufferObject.AccessHint.Stream);
        mesh = new RayTracingMesh(source);
        mesh.setPositions(positions);
    }

    static boolean isSupported(Mesh mesh) {
        return isAvailable(mesh.getBuffer(Type.HWBoneIndex)) && isAvailable(mesh.getBuffer(Type.HWBoneWeight));
    }

    private static boolean isAvailable(VertexBuffer buffer) {
        return buffer != null && buffer.getUsage() != VertexBuffer.Usage.CpuOnly && buffer.getData() != null
                && buffer.getNumComponents() == 4;
    }

    /** Packs each vertex as position (3 floats), normal (4 bytes), 4 bone indices and 4 weights
     * (16 bits each). */
    private static BufferObject readBindPose(Mesh source) {
        VertexBuffer position = source.getBuffer(Type.Position);
        VertexBuffer index = source.getBuffer(Type.HWBoneIndex);
        VertexBuffer weight = source.getBuffer(Type.HWBoneWeight);
        int count = source.getVertexCount();
        BufferObject result = new BufferObject();
        result.setAccessHint(BufferObject.AccessHint.Static);
        result.initializeEmpty(count * VERTEX_SIZE);
        ByteBuffer data = result.getData();
        for (int i = 0; i < count; i++) {
            int start = i * VERTEX_SIZE;
            for (int c = 0; c < 3; c++) {
                data.putFloat(start + c * 4, (Float) position.getElementComponent(i, c));
            }
            data.putInt(start + 12, HitSurfaces.readNormal(source.getBuffer(Type.Normal), i));
            for (int c = 0; c < 4; c++) {
                int bone = ((Number) index.getElementComponent(i, c)).intValue();
                if (index.getFormat() == VertexBuffer.Format.UnsignedByte) {
                    bone &= 0xff;
                }
                data.putShort(start + 16 + c * 2, (short) bone);
                data.putShort(start + 24 + c * 2, (short) Math.round(readWeight(weight, i, c) * 65535f));
            }
        }
        return result;
    }

    private static float readWeight(VertexBuffer weights, int vertex, int component) {
        Number value = (Number) weights.getElementComponent(vertex, component);
        return weights.getFormat() == VertexBuffer.Format.UnsignedByte ? (value.intValue() & 0xff) / 255f
                : value.floatValue();
    }

    RayTracingMesh getMesh() {
        return mesh;
    }

    /** Returns where the deformed normals start in the buffer of all, or -1 for none. */
    int getFirstNormal() {
        return firstNormal;
    }

    /** Finds a place for the normals if there is none. */
    private boolean placeNormals(SkinnedNormals target) {
        if (normals == target && (target == null || normalsVersion == target.getVersion())) {
            return false;
        }
        releaseNormals();
        normals = target;
        if (target != null) {
            firstNormal = target.allocate(vertexCount);
            normalsVersion = target.getVersion();
        }
        return true;
    }

    private void releaseNormals() {
        if (normals != null && normalsVersion == normals.getVersion()) {
            normals.release(firstNormal, vertexCount);
        }
        normals = null;
        firstNormal = -1;
    }

    /**
     * Deforms the mesh if the bones have moved.
     *
     * @return true if the positions changed
     */
    boolean update(Renderer renderer, Program program, Matrix4f[] bones) {
        int length = bones.length * FLOATS_PER_BONE;
        boolean changed = placeNormals(program.normals) || currentBones.length != length;
        if (nextBones.length != length) {
            nextBones = new float[length];
        }
        for (int i = 0; i < bones.length; i++) {
            write(bones[i], nextBones, i * FLOATS_PER_BONE);
        }
        for (int i = 0; i < length && !changed; i++) {
            changed = currentBones[i] != nextBones[i];
        }
        if (!changed) {
            return false;
        }
        if (currentBones.length != length) {
            boneData.initializeEmpty(length * 4);
        }
        float[] old = currentBones;
        currentBones = nextBones;
        nextBones = old;
        FloatBuffer data = boneData.getData().asFloatBuffer();
        data.put(currentBones, 0, length);
        boneData.setUpdateNeeded();

        Shader shader = program.shader;
        shader.getBufferBlock("m_BindPose").setBufferObject(BufferType.ShaderStorageBufferObject, bindPose);
        shader.getBufferBlock("m_Bones").setBufferObject(BufferType.ShaderStorageBufferObject, boneData);
        shader.getBufferBlock("m_Positions").setBufferObject(BufferType.ShaderStorageBufferObject, positions);
        if (normals != null) {
            shader.getBufferBlock("m_Normals").setBufferObject(BufferType.ShaderStorageBufferObject, normals.getBuffer());
            shader.getUniform("m_FirstNormal").setValue(VarType.Int, firstNormal);
        }
        renderer.dispatchCompute(shader, (vertexCount + GROUP_SIZE - 1) / GROUP_SIZE, 1, 1);
        mesh.setUpdateNeeded();
        return true;
    }

    private static void write(Matrix4f m, float[] store, int i) {
        store[i] = m.m00;
        store[i + 1] = m.m01;
        store[i + 2] = m.m02;
        store[i + 3] = m.m03;
        store[i + 4] = m.m10;
        store[i + 5] = m.m11;
        store[i + 6] = m.m12;
        store[i + 7] = m.m13;
        store[i + 8] = m.m20;
        store[i + 9] = m.m21;
        store[i + 10] = m.m22;
        store[i + 11] = m.m23;
    }

    void dispose() {
        releaseNormals();
        mesh.dispose();
        bindPose.dispose();
        boneData.dispose();
        positions.dispose();
    }
}
