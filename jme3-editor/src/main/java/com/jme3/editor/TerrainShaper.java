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

import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.terrain.geomipmap.NormalRecalcControl;
import com.jme3.terrain.geomipmap.TerrainLodControl;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.noise.basis.ImprovedNoise;
import java.util.ArrayList;
import java.util.List;

/** Makes terrains and changes their heights. */
final class TerrainShaper {

    /** What a brush does to the ground. */
    enum Tool {
        OFF("Off"), RAISE("Raise"), LOWER("Lower"), SMOOTH("Smooth"), FLATTEN("Flatten");

        private final String text;

        Tool(String text) {
            this.text = text;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    /** How a new terrain looks. */
    enum Ground {
        FLAT("Flat"), HILLS("Hills");

        private final String text;

        Ground(String text) {
            this.text = text;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    /** The heights of a rectangle of points. */
    static final class Heights {
        private final int left;
        private final int top;
        private final int width;
        private final float[] values;

        private Heights(int left, int top, int width, float[] values) {
            this.left = left;
            this.top = top;
            this.width = width;
            this.values = values;
        }

        private static Heights cut(float[] all, int size, int left, int top, int right, int bottom) {
            int width = right - left + 1;
            float[] values = new float[width * (bottom - top + 1)];
            for (int z = top; z <= bottom; z++) {
                System.arraycopy(all, z * size + left, values, (z - top) * width, width);
            }
            return new Heights(left, top, width, values);
        }

        void apply(TerrainQuad terrain) {
            if (values.length == 0) {
                return;
            }
            int half = terrain.getTotalSize() / 2;
            Vector3f scale = terrain.getWorldScale();
            List<Vector2f> places = new ArrayList<>(values.length);
            List<Float> heights = new ArrayList<>(values.length);
            for (int i = 0; i < values.length; i++) {
                // The terrain divides by its scale again.
                places.add(new Vector2f((left + i % width - half) * scale.x, (top + i / width - half) * scale.z));
                heights.add(values[i]);
            }
            terrain.setHeight(places, heights);
            terrain.updateModelBound();
        }
    }

    /** One stroke of a brush, from pressing the button until it is released. */
    static final class Stroke {
        private final TerrainQuad terrain;
        private final int size;
        private final float[] before;
        private final float[] now;
        /** Where the stroke began, for making everything as high as there. */
        private final float level;
        private int left = Integer.MAX_VALUE;
        private int top = Integer.MAX_VALUE;
        private int right = -1;
        private int bottom = -1;

        /**
         * Begins a stroke.
         *
         * @param point on the terrain, in the world
         */
        Stroke(TerrainQuad terrain, Vector3f point) {
            this.terrain = terrain;
            size = terrain.getTotalSize();
            before = terrain.getHeightMap();
            now = before.clone();
            level = terrain.worldToLocal(point, null).y;
        }

        /**
         * Changes the ground around a point.
         *
         * @param point in the world
         * @param radius of the brush in the world
         * @param strength from 0 to 1
         * @param seconds how long the brush is there
         */
        void apply(Tool tool, Vector3f point, float radius, float strength, float seconds) {
            Vector3f middle = terrain.worldToLocal(point, null);
            Vector3f scale = terrain.getWorldScale();
            float x = middle.x + size / 2;
            float z = middle.z + size / 2;
            float wide = radius / Math.abs(scale.x);
            float deep = radius / Math.abs(scale.z);
            int x0 = Math.max(0, (int) Math.ceil(x - wide));
            int x1 = Math.min(size - 1, (int) Math.floor(x + wide));
            int z0 = Math.max(0, (int) Math.ceil(z - deep));
            int z1 = Math.min(size - 1, (int) Math.floor(z + deep));
            if (x0 > x1 || z0 > z1) {
                return;
            }
            // Large brushes make large hills in the same time.
            float rise = (tool == Tool.LOWER ? -1 : 1) * strength * radius * seconds / scale.y;
            float share = 1 - (float) Math.exp(-10 * strength * seconds);
            float[] old = tool == Tool.SMOOTH ? now.clone() : now;
            for (int iz = z0; iz <= z1; iz++) {
                for (int ix = x0; ix <= x1; ix++) {
                    float weight = weight((ix - x) / wide, (iz - z) / deep);
                    int i = iz * size + ix;
                    if (tool == Tool.SMOOTH) {
                        now[i] = FastMath.interpolateLinear(share * weight, old[i], average(old, ix, iz));
                    } else if (tool == Tool.FLATTEN) {
                        now[i] = FastMath.interpolateLinear(share * weight, old[i], level);
                    } else {
                        now[i] += rise * weight;
                    }
                }
            }
            left = Math.min(left, x0);
            top = Math.min(top, z0);
            right = Math.max(right, x1);
            bottom = Math.max(bottom, z1);
            Heights.cut(now, size, x0, z0, x1, z1).apply(terrain);
        }

        /** Full in the middle and nothing at the edge, without a visible border. */
        private static float weight(float x, float z) {
            float square = x * x + z * z;
            return square >= 1 ? 0 : (1 - square) * (1 - square);
        }

        private float average(float[] from, int x, int z) {
            float sum = 0;
            int count = 0;
            for (int iz = Math.max(0, z - 1); iz <= Math.min(size - 1, z + 1); iz++) {
                for (int ix = Math.max(0, x - 1); ix <= Math.min(size - 1, x + 1); ix++) {
                    sum += from[iz * size + ix];
                    count++;
                }
            }
            return sum / count;
        }

        boolean isEmpty() {
            return right < 0;
        }

        TerrainQuad getTerrain() {
            return terrain;
        }

        /** Returns what was there before the stroke. */
        Heights getBefore() {
            return Heights.cut(before, size, left, top, right, bottom);
        }

        Heights getAfter() {
            return Heights.cut(now, size, left, top, right, bottom);
        }
    }

    private static final int PATCH = 64;

    private TerrainShaper() {
    }

    /**
     * Makes a terrain.
     *
     * @param cells how many squares it has on each side, a power of two and at least 64
     * @param cell how large each of them is
     * @param seed chooses the hills
     */
    static TerrainQuad create(String name, int cells, float cell, Ground ground, Material material, long seed) {
        int size = cells + 1;
        float[] heights = new float[size * size];
        if (ground == Ground.HILLS) {
            float shift = seed % 1000 * 7.31f;
            for (int i = 0; i < heights.length; i++) {
                heights[i] = hills(i % size / (float) cells, i / size / (float) cells, shift) * cells * cell;
            }
        }
        TerrainQuad terrain = new TerrainQuad(name, PATCH / 2 + 1, size, heights);
        // The terrain itself has squares of one unit, and some of its methods only work with this scale.
        terrain.setLocalScale(cell, 1, cell);
        terrain.setMaterial(material);
        // Far away, games draw fewer triangles. The editor does not run it.
        TerrainLodControl detail = new TerrainLodControl(terrain);
        detail.setUseRenderCamera(true);
        terrain.addControl(detail);
        return terrain;
    }

    /** Wide hills with smaller ones on them, as a part of the size of the terrain. */
    private static float hills(float x, float z, float shift) {
        float sum = 0;
        float height = 0.06f;
        float waves = 3;
        for (int i = 0; i < 6; i++) {
            sum += height * ImprovedNoise.noise(x * waves + shift, i * 17.3f + 0.5f, z * waves + shift);
            waves *= 2.03f;
            // Rough hills everywhere look like crumpled paper.
            height *= 0.42f;
        }
        return sum;
    }

    /** Makes the light on the ground right after a change. Games have a control for it, which the editor does not run. */
    static void updateNormals(TerrainQuad terrain) {
        NormalRecalcControl control = terrain.getControl(NormalRecalcControl.class);
        if (control == null) {
            // An old scene can be without it.
            control = new NormalRecalcControl(terrain);
        }
        if (control.getTerrain() == terrain) {
            control.update(0);
        }
    }
}
