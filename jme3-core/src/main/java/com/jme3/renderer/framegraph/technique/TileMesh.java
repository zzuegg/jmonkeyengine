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
package com.jme3.renderer.framegraph.technique;

import com.jme3.light.LightList;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.Matrix4f;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Format;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * Draws a material on many small rectangles of a texture at once, with different values for
 * each. ProbeTile.vert is the vertex shader.
 */
final class TileMesh {

    private final Mesh mesh = new Mesh();
    private final Geometry geometry = new Geometry("Tiles", mesh);
    private final LightList noLights = new LightList(geometry);
    private FloatBuffer positions;
    private FloatBuffer values;
    private IntBuffer indices;
    private int capacity;
    private int size;

    TileMesh() {
        geometry.setCullHint(Geometry.CullHint.Never);
        reserve(64);
    }

    private void reserve(int count) {
        if (count <= capacity) {
            return;
        }
        FloatBuffer oldPositions = positions;
        FloatBuffer oldValues = values;
        capacity = Math.max(count, capacity * 2);
        positions = BufferUtils.createFloatBuffer(capacity * 16);
        values = BufferUtils.createFloatBuffer(capacity * 16);
        indices = BufferUtils.createIntBuffer(capacity * 6);
        for (int i = 0; i < capacity; i++) {
            int v = i * 4;
            indices.put(v).put(v + 1).put(v + 2).put(v).put(v + 2).put(v + 3);
        }
        if (oldPositions != null) {
            oldPositions.flip();
            oldValues.flip();
            positions.put(oldPositions);
            values.put(oldValues);
        }
    }

    void clear() {
        size = 0;
        positions.clear();
        values.clear();
    }

    int size() {
        return size;
    }

    /**
     * Adds a rectangle.
     *
     * @param left the left edge in the target, from 0 to 1
     * @param extentX the width as a part of the target
     * @param texels the largest texture coordinate, starting with 0
     */
    void add(double left, double bottom, double extentX, double extentY, float texels,
            float x, float y, float z, float w) {
        reserve(size + 1);
        for (int i = 0; i < 4; i++) {
            int right = i == 1 || i == 2 ? 1 : 0;
            int top = i / 2;
            positions.put((float) ((left + right * extentX) * 2 - 1)).put((float) ((bottom + top * extentY) * 2 - 1))
                    .put(right * texels).put(top * texels);
            values.put(x).put(y).put(z).put(w);
        }
        size++;
    }

    /**
     * Draws the rectangles to the current frame buffer.
     */
    void render(Material material, RenderManager renderManager) {
        if (size == 0) {
            return;
        }
        positions.flip();
        values.flip();
        indices.limit(size * 6).position(0);
        update(Type.Position, 4, Format.Float, positions);
        update(Type.TexCoord, 4, Format.Float, values);
        update(Type.Index, 3, Format.UnsignedInt, indices);
        mesh.updateCounts();
        geometry.setMaterial(material);
        geometry.updateGeometricState();
        RenderState forcedState = renderManager.getForcedRenderState();
        renderManager.setForcedRenderState(null);
        try {
            renderManager.setWorldMatrix(Matrix4f.IDENTITY);
            // Not through the render manager, whose filters are meant for the scene.
            noLights.clear();
            material.render(geometry, noLights, renderManager);
        } finally {
            renderManager.setForcedRenderState(forcedState);
            clear();
        }
    }

    private void update(Type type, int components, Format format, java.nio.Buffer data) {
        VertexBuffer buffer = mesh.getBuffer(type);
        if (buffer == null) {
            buffer = new VertexBuffer(type);
            buffer.setupData(Usage.Stream, components, format, data);
            mesh.setBuffer(buffer);
        } else {
            buffer.updateData(data);
        }
    }
}
