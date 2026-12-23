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
package com.jme3.terrain.vegetation;

import com.jme3.math.Vector3f;

/**
 * The ground of a terrain that keeps all its heights in memory, such as
 * {@link com.jme3.terrain.geomipmap.TerrainQuad}. It works on a copy of the heights.
 */
final class HeightMapGround implements VegetationGround, VegetationGround.Reader {

    private final float[] heights;
    private final int size;
    private final Vector3f translation;
    private final Vector3f scale;

    HeightMapGround(float[] heights, Vector3f translation, Vector3f scale) {
        this.heights = heights;
        this.size = (int) Math.round(Math.sqrt(heights.length));
        this.translation = translation.clone();
        this.scale = scale.clone();
    }

    @Override
    public float getSampleDistance() {
        return scale.x;
    }

    @Override
    public Reader createReader() {
        return this;
    }

    @Override
    public float getHeight(double x, double z) {
        double half = (size - 1) / 2.0;
        double column = (x - translation.x) / scale.x + half;
        double row = (z - translation.z) / scale.z + half;
        if (!(column >= 0 && column <= size - 1 && row >= 0 && row <= size - 1)) {
            return Float.NaN;
        }
        int x0 = Math.min((int) column, size - 2);
        int z0 = Math.min((int) row, size - 2);
        float fx = (float) (column - x0);
        float fz = (float) (row - z0);
        int index = z0 * size + x0;
        float h10 = heights[index + 1];
        float h01 = heights[index + size];
        float height;
        // TerrainQuad splits its cells between these two corners, except for a few in the
        // corners of each patch.
        if (fx + fz <= 1f) {
            float h00 = heights[index];
            height = h00 + fx * (h10 - h00) + fz * (h01 - h00);
        } else {
            float h11 = heights[index + size + 1];
            height = h11 + (1f - fx) * (h01 - h11) + (1f - fz) * (h10 - h11);
        }
        return height * scale.y + translation.y;
    }
}
