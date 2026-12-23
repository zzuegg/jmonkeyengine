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
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.terrain.geomipmap.TerrainGrid;
import com.jme3.terrain.geomipmap.TerrainPatch;
import com.jme3.terrain.geomipmap.TerrainQuad;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The heights of a terrain as one large grid. The methods of the terrain itself
 * make several objects for each point, do not find the ground if it is turned,
 * and fail if a game has put something else into the terrain.
 */
final class TerrainGround {

    private final TerrainQuad terrain;
    private final int size;
    /** Squares on each side of a patch. */
    private final int cells;
    /** By row and column. */
    private final TerrainPatch[][] patches;
    private final Vector3f step;

    private TerrainGround(TerrainQuad terrain, int cells, TerrainPatch[][] patches, Vector3f step) {
        this.terrain = terrain;
        this.size = terrain.getTotalSize();
        this.cells = cells;
        this.patches = patches;
        this.step = step;
    }

    /** Returns the ground of a terrain, or null if brushes can't change it. */
    static TerrainGround of(TerrainQuad terrain) {
        List<TerrainPatch> all = new ArrayList<>();
        terrain.getAllTerrainPatches(all);
        // A grid loads its parts again and again.
        if (all.isEmpty() || terrain instanceof TerrainGrid) {
            return null;
        }
        int cells = all.get(0).getSize() - 1;
        Vector3f step = all.get(0).getStepScale();
        int rows = cells < 1 ? 0 : (terrain.getTotalSize() - 1) / cells;
        if (rows * rows != all.size() || step.x == 0 || step.y == 0 || step.z == 0) {
            return null;
        }
        TerrainPatch[][] patches = new TerrainPatch[rows][rows];
        for (TerrainPatch patch : all) {
            float x = 0;
            float z = 0;
            for (Spatial at = patch; at != terrain; at = at.getParent()) {
                x += at.getLocalTranslation().x;
                z += at.getLocalTranslation().z;
            }
            int column = Math.round((x / step.x + rows * cells / 2f) / cells);
            int row = Math.round((z / step.z + rows * cells / 2f) / cells);
            if (patch.getSize() != cells + 1 || patch.getHeightMap() == null || column < 0 || row < 0 || column >= rows
                    || row >= rows || patches[row][column] != null) {
                return null;
            }
            patches[row][column] = patch;
        }
        return new TerrainGround(terrain, cells, patches, step.clone());
    }

    TerrainQuad getTerrain() {
        return terrain;
    }

    List<TerrainPatch> getPatches() {
        List<TerrainPatch> result = new ArrayList<>();
        for (TerrainPatch[] row : patches) {
            result.addAll(Arrays.asList(row));
        }
        return result;
    }

    /** Returns the material of the first patch. Usually all have the same. */
    Material getMaterial() {
        return patches[0][0].getMaterial();
    }

    /**
     * Finds where the points are in a texture that covers the terrain once.
     *
     * @param origin gets the place of the first point, from 0 to 1
     * @param step gets how far it is to the next column and row
     */
    void findTexture(Vector2f origin, Vector2f step) {
        FloatBuffer places = (FloatBuffer) patches[0][0].getMesh().getBuffer(VertexBuffer.Type.TexCoord).getData();
        int last = (cells + 1) * cells;
        origin.set(places.get(0), places.get(1));
        step.set((places.get(cells * 2) - origin.x) / cells, (places.get(last * 2 + 1) - origin.y) / cells);
    }

    /** Returns how many points there are on each side. */
    int getSize() {
        return size;
    }

    /** Returns the height of a point, which can be NaN in old files. */
    float get(int x, int z) {
        int column = Math.min(x / cells, patches.length - 1);
        int row = Math.min(z / cells, patches.length - 1);
        return patches[row][column].getHeightMap()[(z - row * cells) * (cells + 1) + x - column * cells];
    }

    /** Returns a copy of all heights, row by row. */
    float[] getAll() {
        float[] all = new float[size * size];
        for (int row = 0; row < patches.length; row++) {
            for (int column = 0; column < patches.length; column++) {
                float[] from = patches[row][column].getHeightMap();
                for (int z = 0; z <= cells; z++) {
                    System.arraycopy(from, z * (cells + 1), all, (row * cells + z) * size + column * cells, cells + 1);
                }
            }
        }
        return all;
    }

    /**
     * Changes the heights of a rectangle.
     *
     * @param values the heights, row by row
     */
    void set(int left, int top, int width, float[] values) {
        int right = left + width - 1;
        int bottom = top + values.length / width - 1;
        // The points at the edges belong to both sides.
        for (int row = Math.max(0, (top - 1) / cells); row < patches.length && row * cells <= bottom; row++) {
            for (int column = Math.max(0, (left - 1) / cells);
                    column < patches.length && column * cells <= right; column++) {
                set(patches[row][column], left - column * cells, top - row * cells, right - column * cells,
                        bottom - row * cells, width, values);
            }
        }
        // Only to tell the terrain where the light is not right any more.
        touch(left, top);
        touch(right, top);
        touch(left, bottom);
        touch(right, bottom);
    }

    private void set(TerrainPatch patch, int left, int top, int right, int bottom, int width, float[] values) {
        int x0 = Math.max(0, left);
        int x1 = Math.min(cells, right);
        int z0 = Math.max(0, top);
        int z1 = Math.min(cells, bottom);
        if (x0 > x1 || z0 > z1) {
            return;
        }
        float[] heights = patch.getHeightMap();
        VertexBuffer buffer = patch.getMesh().getBuffer(VertexBuffer.Type.Position);
        FloatBuffer positions = (FloatBuffer) buffer.getData();
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                int i = z * (cells + 1) + x;
                heights[i] = values[(z - top) * width + x - left];
                positions.put(i * 3 + 1, heights[i] * step.y);
            }
        }
        buffer.setUpdateNeeded();
        patch.updateModelBound();
    }

    private void touch(int x, int z) {
        Vector3f scale = terrain.getWorldScale();
        int half = size / 2;
        // The terrain divides by its scale again.
        terrain.setHeight(new Vector2f((x - half) * scale.x, (z - half) * scale.z), get(x, z));
    }

    /** Returns the size of a square and of one unit of height in the world. */
    Vector3f getScale() {
        return terrain.getWorldScale().mult(step);
    }

    /** Tells whether the terrain has a size in all directions. */
    boolean isUsable() {
        Vector3f scale = getScale();
        return Vector3f.isValidVector(scale) && scale.x != 0 && scale.y != 0 && scale.z != 0;
    }

    /** Converts a point in the world to columns, height and rows. */
    Vector3f toGrid(Vector3f world) {
        return terrain.worldToLocal(world, null).divideLocal(step).addLocal(size / 2, 0, size / 2);
    }

    /** Returns the point of the ground at a column and row, or null if it has none there. */
    Vector3f toWorld(float x, float z) {
        float height = heightAt(x, z);
        return Float.isNaN(height) ? null
                : terrain.localToWorld(new Vector3f(x - size / 2, height, z - size / 2).multLocal(step), null);
    }

    /** Returns the height between the points, or NaN outside. */
    private float heightAt(float x, float z) {
        if (!(x >= 0 && z >= 0 && x <= size - 1 && z <= size - 1)) {
            return Float.NaN;
        }
        int column = Math.min(size - 2, (int) x);
        int row = Math.min(size - 2, (int) z);
        float right = x - column;
        float down = z - row;
        return FastMath.interpolateLinear(down,
                FastMath.interpolateLinear(right, get(column, row), get(column + 1, row)),
                FastMath.interpolateLinear(right, get(column, row + 1), get(column + 1, row + 1)));
    }

    /**
     * Returns how far away a ray hits the ground.
     *
     * @return the distance, or infinity if it does not hit it
     */
    float hit(Ray ray) {
        Vector3f from = toGrid(ray.getOrigin());
        // Scales and turns keep the distance along a line in proportion.
        Vector3f move = toGrid(ray.getOrigin().add(ray.getDirection())).subtractLocal(from);
        float[] range = {0, Float.POSITIVE_INFINITY};
        clip(range, from.x, move.x);
        clip(range, from.z, move.z);
        // As fine as the squares. A line that touches nothing but the tip of one can be missed.
        float across = Math.max(Math.abs(move.x), Math.abs(move.z));
        if (!(range[0] <= range[1])) {
            return Float.POSITIVE_INFINITY;
        } else if (across < 1e-6f) {
            float height = heightAt(clamp(from.x), clamp(from.z));
            float distance = (height - from.y) / move.y;
            return distance >= 0 ? distance : Float.POSITIVE_INFINITY;
        }
        float length = 0.5f / across;
        float last = range[0];
        float above = over(from, move, last);
        for (int i = 1; last < range[1]; i++) {
            float next = Math.min(range[1], range[0] + i * length);
            float now = over(from, move, next);
            if (above >= 0 != now >= 0 && !Float.isNaN(above) && !Float.isNaN(now)) {
                return between(from, move, last, next, above >= 0);
            }
            if (next == last) {
                break;
            }
            last = next;
            above = now;
        }
        return Float.POSITIVE_INFINITY;
    }

    private float between(Vector3f from, Vector3f move, float near, float far, boolean above) {
        float a = near;
        float b = far;
        for (int i = 0; i < 16; i++) {
            float middle = (a + b) / 2;
            if (over(from, move, middle) >= 0 == above) {
                a = middle;
            } else {
                b = middle;
            }
        }
        return (a + b) / 2;
    }

    /** How high a point of a line is over the ground. */
    private float over(Vector3f from, Vector3f move, float distance) {
        return from.y + move.y * distance
                - heightAt(clamp(from.x + move.x * distance), clamp(from.z + move.z * distance));
    }

    private float clamp(float position) {
        return Math.max(0, Math.min(size - 1, position));
    }

    /** Leaves only the part of a line that is over the terrain. */
    private void clip(float[] range, float from, float move) {
        if (Math.abs(move) < 1e-9f) {
            if (from < 0 || from > size - 1) {
                range[1] = Float.NEGATIVE_INFINITY;
            }
            return;
        }
        float a = -from / move;
        float b = (size - 1 - from) / move;
        range[0] = Math.max(range[0], Math.min(a, b));
        range[1] = Math.min(range[1], Math.max(a, b));
    }
}
