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
        OFF("Off"), RAISE("Raise"), LOWER("Lower"), SMOOTH("Smooth"), FLATTEN("Flatten"), PAINT("Paint"),
        ERASE("Erase");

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

    /** The heights of all squares that a stroke has changed, because a long one can go across the whole terrain. */
    static final class Heights {
        private static final int TILE = 32;

        private final TerrainGround ground;
        private final List<int[]> places = new ArrayList<>();
        private final List<float[]> values = new ArrayList<>();

        private Heights(TerrainGround ground, float[] all, boolean[] touched) {
            this.ground = ground;
            int size = ground.getSize();
            int tiles = tilesOf(size);
            for (int i = 0; i < touched.length; i++) {
                if (touched[i]) {
                    int left = i % tiles * TILE;
                    int top = i / tiles * TILE;
                    int[] place = {left, top, Math.min(TILE, size - left)};
                    places.add(place);
                    values.add(cut(all, size, left, top, left + place[2] - 1, Math.min(size, top + TILE) - 1));
                }
            }
        }

        private static int tilesOf(int size) {
            return (size + TILE - 1) / TILE;
        }

        void apply() {
            for (int i = 0; i < places.size(); i++) {
                int[] place = places.get(i);
                ground.set(place[0], place[1], place[2], values.get(i));
            }
        }
    }

    /** Full in the middle and nothing at the edge, without a visible border. */
    static float weight(float x, float z) {
        float square = x * x + z * z;
        return square >= 1 ? 0 : (1 - square) * (1 - square);
    }

    private static float[] cut(float[] all, int size, int left, int top, int right, int bottom) {
        int width = right - left + 1;
        float[] values = new float[width * (bottom - top + 1)];
        for (int z = top; z <= bottom; z++) {
            System.arraycopy(all, z * size + left, values, (z - top) * width, width);
        }
        return values;
    }

    /** One stroke of a brush, from pressing the button until it is released. */
    interface Change {
        /**
         * Changes the ground around a point.
         *
         * @param point in the world
         * @param radius of the brush in the world
         * @param strength from 0 to 1
         * @param seconds how long the brush is there
         */
        void apply(Tool tool, Vector3f point, float radius, float strength, float seconds);

        /** Tells whether nothing has been changed. */
        boolean isEmpty();

        TerrainGround getGround();

        /** Returns what brings back what was there before the stroke. */
        Runnable getUndo();

        Runnable getRedo();
    }

    /** A stroke that changes the heights. */
    static final class Stroke implements Change {
        private final TerrainGround ground;
        private final int size;
        private final float[] before;
        private final float[] now;
        /** Where the stroke began, for making everything as high as there. */
        private final float level;
        private final boolean[] touched;
        private boolean empty = true;

        /**
         * Begins a stroke.
         *
         * @param point on the terrain, in the world
         */
        Stroke(TerrainGround ground, Vector3f point) {
            this.ground = ground;
            size = ground.getSize();
            before = ground.getAll();
            now = before.clone();
            level = ground.toGrid(point).y;
            touched = new boolean[Heights.tilesOf(size) * Heights.tilesOf(size)];
        }

        @Override
        public void apply(Tool tool, Vector3f point, float radius, float strength, float seconds) {
            Vector3f middle = ground.toGrid(point);
            Vector3f scale = ground.getScale();
            float x = middle.x;
            float z = middle.z;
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
            empty = false;
            for (int tz = z0 / Heights.TILE; tz <= z1 / Heights.TILE; tz++) {
                for (int tx = x0 / Heights.TILE; tx <= x1 / Heights.TILE; tx++) {
                    touched[tz * Heights.tilesOf(size) + tx] = true;
                }
            }
            ground.set(x0, z0, x1 - x0 + 1, cut(now, size, x0, z0, x1, z1));
        }

        private float average(float[] from, int x, int z) {
            float sum = 0;
            int count = 0;
            for (int iz = Math.max(0, z - 1); iz <= Math.min(size - 1, z + 1); iz++) {
                for (int ix = Math.max(0, x - 1); ix <= Math.min(size - 1, x + 1); ix++) {
                    // Old files can have holes in the numbers, which must not grow.
                    float height = from[iz * size + ix];
                    if (Float.isFinite(height)) {
                        sum += height;
                        count++;
                    }
                }
            }
            return count == 0 ? Float.NaN : sum / count;
        }

        @Override
        public boolean isEmpty() {
            return empty;
        }

        @Override
        public TerrainGround getGround() {
            return ground;
        }

        @Override
        public Runnable getUndo() {
            return new Heights(ground, before, touched)::apply;
        }

        @Override
        public Runnable getRedo() {
            return new Heights(ground, now, touched)::apply;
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
