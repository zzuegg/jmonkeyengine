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
package com.jme3.editor;

import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.util.BufferUtils;

/** Makes a cube of size 1 with round edges. It is an ordinary mesh, so games can load it without the editor. */
final class RoundedBox {

    private static final Vector3f[] SIDES = {Vector3f.UNIT_X, Vector3f.UNIT_Y, Vector3f.UNIT_Z,
        Vector3f.UNIT_X.negate(), Vector3f.UNIT_Y.negate(), Vector3f.UNIT_Z.negate()};

    private RoundedBox() {
    }

    /**
     * @param radius of the edges, less than 0.5
     * @param steps how many parts half of an edge has
     */
    static Mesh make(float radius, int steps) {
        // The places of the lines on one side: some around one edge, some around the other. Between them it is flat.
        int count = 2 * (steps + 1);
        float flat = 0.5f - radius;
        Vector3f[] positions = new Vector3f[6 * count * count];
        Vector3f[] normals = new Vector3f[positions.length];
        Vector2f[] coordinates = new Vector2f[positions.length];
        int[] triangles = new int[6 * (count - 1) * (count - 1) * 6];
        int vertex = 0;
        int index = 0;
        for (Vector3f side : SIDES) {
            Vector3f up = Math.abs(side.y) > 0.5f ? Vector3f.UNIT_Z.mult(-side.y) : Vector3f.UNIT_Y;
            Vector3f right = up.cross(side);
            for (int row = 0; row < count; row++) {
                for (int column = 0; column < count; column++) {
                    float x = slope(column, steps);
                    float y = slope(row, steps);
                    Vector3f normal = side.add(right.mult(x)).addLocal(up.mult(y)).normalizeLocal();
                    Vector3f center = side.add(right.mult(column <= steps ? -1 : 1)).addLocal(up.mult(row <= steps ? -1 : 1))
                            .multLocal(flat);
                    Vector3f position = center.addLocal(normal.mult(radius));
                    positions[vertex] = position;
                    normals[vertex] = normal;
                    coordinates[vertex] = new Vector2f(position.dot(right) + 0.5f, position.dot(up) + 0.5f);
                    if (row > 0 && column > 0) {
                        int below = vertex - count;
                        for (int corner : new int[] {below - 1, below, vertex, below - 1, vertex, vertex - 1}) {
                            triangles[index++] = corner;
                        }
                    }
                    vertex++;
                }
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, BufferUtils.createFloatBuffer(positions));
        mesh.setBuffer(Type.Normal, 3, BufferUtils.createFloatBuffer(normals));
        mesh.setBuffer(Type.TexCoord, 2, BufferUtils.createFloatBuffer(coordinates));
        mesh.setBuffer(Type.Index, 3, BufferUtils.createIntBuffer(triangles));
        mesh.updateBound();
        return mesh;
    }

    /** How far the normal leans to the side: from -1 at one edge to 0 on the flat part, and on to 1. */
    private static float slope(int line, int steps) {
        return line <= steps ? -FastMath.tan(FastMath.QUARTER_PI * (steps - line) / steps)
                : FastMath.tan(FastMath.QUARTER_PI * (line - steps - 1) / steps);
    }
}
