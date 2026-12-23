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

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.VertexBuffer;

/**
 * A square of plants that are loaded, culled and drawn together.
 */
final class VegetationCell {

    final int x;
    final int z;
    /** The plants, or null if they haven't been placed yet. */
    Placement placement;
    VertexBuffer instances;
    VegetationGeometry[] geometries;
    /** True while a background thread places the plants. */
    boolean loading;
    /** True if the ground changed after the plants were placed. */
    boolean outdated;
    /** The last update in which the cell was in reach. */
    long lastNeeded;

    VegetationCell(int x, int z) {
        this.x = x;
        this.z = z;
    }

    /**
     * Returns the distance from a point to the nearest origin of a plant, or less.
     */
    float getMinDistance(Vector3f point) {
        Vector3f min = placement.min;
        Vector3f max = placement.max;
        float dx = Math.max(0f, Math.max(min.x - point.x, point.x - max.x));
        float dy = Math.max(0f, Math.max(min.y - point.y, point.y - max.y));
        float dz = Math.max(0f, Math.max(min.z - point.z, point.z - max.z));
        return FastMath.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Returns the distance from a point to the farthest origin of a plant, or more.
     */
    float getMaxDistance(Vector3f point) {
        Vector3f min = placement.min;
        Vector3f max = placement.max;
        float dx = Math.max(point.x - min.x, max.x - point.x);
        float dy = Math.max(point.y - min.y, max.y - point.y);
        float dz = Math.max(point.z - min.z, max.z - point.z);
        return FastMath.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Returns the number of plants whose rank is below a limit.
     */
    int countBelow(float limit) {
        float[] ranks = placement.ranks;
        int low = 0;
        int high = ranks.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (ranks[middle] < limit) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }
}
