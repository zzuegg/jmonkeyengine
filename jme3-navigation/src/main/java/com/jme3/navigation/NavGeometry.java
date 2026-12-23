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
package com.jme3.navigation;

import java.util.ArrayList;
import java.util.List;
import org.recast4j.recast.Heightfield;
import org.recast4j.recast.RecastRasterization;
import org.recast4j.recast.Telemetry;

/**
 * Collects the triangles from which one tile of a navigation mesh is built.
 *
 * @see NavMeshSource
 */
public final class NavGeometry {

    /**
     * Marks surfaces that nobody may walk on. Recast treats the area 0 as part of the ground if it
     * is hardly higher, which is right for a surface that is just too steep, but not for these.
     */
    static final int BLOCKED = NavArea.MAX + 1;

    private static final class Batch {
        float[] positions;
        int[] indices;
        int[] areas;
    }

    private final float minNormalY;
    private final List<Batch> batches = new ArrayList<>();
    private float minY = Float.POSITIVE_INFINITY;
    private float maxY = Float.NEGATIVE_INFINITY;

    /**
     * @param maxSlope the steepest slope to walk on, in degrees
     */
    NavGeometry(float maxSlope) {
        this.minNormalY = (float) Math.cos(Math.toRadians(maxSlope)) - 1e-4f;
    }

    /**
     * Adds triangles. Their front, where the corners are in counter-clockwise order, must face up
     * to be walkable. Triangles that are too steep are obstacles.
     *
     * @param positions the X, Y and Z coordinates of the corners in world space (not null, alias
     *     created)
     * @param indices three corners for each triangle (not null, alias created)
     * @param area the area of the triangles, see {@link NavArea}
     */
    public void addTriangles(float[] positions, int[] indices, int area) {
        if (area == NavArea.IGNORED || indices.length == 0) {
            return;
        }
        NavArea.check(area);
        Batch batch = new Batch();
        batch.positions = positions;
        batch.indices = indices;
        batch.areas = new int[indices.length / 3];
        for (int i = 0; i < batch.areas.length; ++i) {
            int a = indices[i * 3] * 3;
            int b = indices[i * 3 + 1] * 3;
            int c = indices[i * 3 + 2] * 3;
            float ya = positions[a + 1];
            float yb = positions[b + 1];
            float yc = positions[c + 1];
            minY = Math.min(minY, Math.min(ya, Math.min(yb, yc)));
            maxY = Math.max(maxY, Math.max(ya, Math.max(yb, yc)));
            if (area == NavArea.NOT_WALKABLE) {
                batch.areas[i] = BLOCKED;
            } else {
                float ux = positions[b] - positions[a];
                float uy = yb - ya;
                float uz = positions[b + 2] - positions[a + 2];
                float vx = positions[c] - positions[a];
                float vy = yc - ya;
                float vz = positions[c + 2] - positions[a + 2];
                float nx = uy * vz - uz * vy;
                float ny = uz * vx - ux * vz;
                float nz = ux * vy - uy * vx;
                double length = Math.sqrt((double) nx * nx + (double) ny * ny + (double) nz * nz);
                if (ny > 0f && ny >= minNormalY * length) {
                    batch.areas[i] = area;
                }
            }
        }
        batches.add(batch);
    }

    boolean isEmpty() {
        return batches.isEmpty();
    }

    float getMinY() {
        return minY;
    }

    float getMaxY() {
        return maxY;
    }

    void rasterize(Heightfield heightfield, int walkableClimb, Telemetry telemetry) {
        for (Batch batch : batches) {
            RecastRasterization.rasterizeTriangles(heightfield, batch.positions, batch.indices,
                    batch.areas, batch.areas.length, walkableClimb, telemetry);
        }
    }
}
