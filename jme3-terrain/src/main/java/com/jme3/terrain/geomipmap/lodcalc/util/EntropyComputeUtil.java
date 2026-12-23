/*
 * Copyright (c) 2009-2021 jMonkeyEngine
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
package com.jme3.terrain.geomipmap.lodcalc.util;

import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.mesh.IndexBuffer;
import java.nio.Buffer;
import java.nio.FloatBuffer;

/**
 * Computes the entropy value δ (delta) for a given terrain block and
 * LOD level.
 * See the geomipmapping paper section
 * "2.3.1 Choosing the appropriate GeoMipMap level"
 *
 * @author Kirill Vainer
 */
public class EntropyComputeUtil {
    /**
     * A private constructor to inhibit instantiation of this class.
     */
    private EntropyComputeUtil() {
    }

    /**
     * Finds the largest vertical distance between a terrain block in full detail and in a
     * reduced one. Doesn't change the mesh, which may be drawn at the same time.
     *
     * @param terrainBlock a mesh with a square grid of vertices, in rows
     * @param lodIndices the indices of the reduced detail
     * @return the distance, in units of the mesh
     */
    public static float computeLodEntropy(Mesh terrainBlock, Buffer lodIndices) {
        FloatBuffer positions = terrainBlock.getFloatBuffer(Type.Position);
        int size = (int) Math.round(Math.sqrt(positions.limit() / 3));
        IndexBuffer indices = IndexBuffer.wrapIndexBuffer(lodIndices);
        int step = terrainBlock.getMode() == Mesh.Mode.TriangleStrip ? 1 : 3;

        float entropy = 0f;
        for (int i = 0; i + 2 < indices.size(); i += step) {
            entropy = Math.max(entropy, computeTriangle(positions, size,
                    indices.get(i), indices.get(i + 1), indices.get(i + 2)));
        }
        return entropy;
    }

    /** Compares the triangle with the heights of all vertices that it covers. */
    private static float computeTriangle(FloatBuffer positions, int size, int a, int b, int c) {
        int ax = a % size;
        int az = a / size;
        int bx = b % size;
        int bz = b / size;
        int cx = c % size;
        int cz = c / size;
        int area = (bx - ax) * (cz - az) - (cx - ax) * (bz - az);
        if (area == 0) {
            // It only connects the parts of a strip.
            return 0f;
        }

        float highest = 0f;
        for (int z = Math.min(az, Math.min(bz, cz)); z <= Math.max(az, Math.max(bz, cz)); z++) {
            for (int x = Math.min(ax, Math.min(bx, cx)); x <= Math.max(ax, Math.max(bx, cx)); x++) {
                float weightA = (float) ((bx - x) * (cz - z) - (cx - x) * (bz - z)) / area;
                float weightB = (float) ((cx - x) * (az - z) - (ax - x) * (cz - z)) / area;
                float weightC = (float) ((ax - x) * (bz - z) - (bx - x) * (az - z)) / area;
                if (weightA >= 0f && weightB >= 0f && weightC >= 0f) {
                    float height = weightA * getHeight(positions, a) + weightB * getHeight(positions, b)
                            + weightC * getHeight(positions, c);
                    highest = Math.max(highest, Math.abs(height - getHeight(positions, z * size + x)));
                }
            }
        }
        return highest;
    }

    private static float getHeight(FloatBuffer positions, int vertex) {
        return positions.get(vertex * 3 + 1);
    }

}
