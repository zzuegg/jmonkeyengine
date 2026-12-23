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

import com.jme3.bounding.BoundingBox;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.terrain.streaming.TerrainTileSource;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The ground of a streamed terrain, with full detail everywhere. It doesn't depend on which parts
 * the terrain has in memory.
 */
final class StreamingTerrainSource implements NavMeshSource {

    /** Navigation tiles are usually smaller than terrain tiles, so many use the same one. */
    private static final int CACHE_SIZE = 32;

    private final StreamingTerrain terrain;
    private final Transform transform;
    private final int area;
    private final int tileSize;
    private final int worldSize;
    private final BoundingBox bounds;
    private final Map<Long, float[]> cache = new LinkedHashMap<Long, float[]>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, float[]> eldest) {
            return size() > CACHE_SIZE;
        }
    };

    StreamingTerrainSource(StreamingTerrain terrain, int area) {
        this.terrain = terrain;
        this.transform = terrain.getWorldTransform().clone();
        this.area = area;
        TerrainTileSource source = terrain.getTileSource();
        tileSize = source.getTileSize();
        worldSize = source.getWorldSize();
        if (worldSize > 0) {
            float half = worldSize / 2f;
            float height = source.getMaxHeight();
            bounds = new BoundingBox(
                    transform.transformVector(new Vector3f(-half, 0f, -half), null),
                    transform.transformVector(new Vector3f(half, height, half), null));
        } else {
            bounds = null;
        }
    }

    @Override
    public BoundingBox getBounds() {
        return bounds;
    }

    @Override
    public void collect(BoundingBox region, NavGeometry geometry) throws IOException {
        Vector3f min = transform.transformInverseVector(region.getMin(null).setY(0f), null);
        Vector3f max = transform.transformInverseVector(region.getMax(null).setY(0f), null);
        int minX = (int) Math.floor(min.x);
        int minZ = (int) Math.floor(min.z);
        int maxX = (int) Math.ceil(max.x);
        int maxZ = (int) Math.ceil(max.z);
        if (worldSize > 0) {
            minX = Math.max(minX, -worldSize / 2);
            minZ = Math.max(minZ, -worldSize / 2);
            maxX = Math.min(maxX, worldSize / 2);
            maxZ = Math.min(maxZ, worldSize / 2);
        }
        int width = maxX - minX;
        int depth = maxZ - minZ;
        if (width <= 0 || depth <= 0) {
            return;
        }

        float[] positions = new float[(width + 1) * (depth + 1) * 3];
        Vector3f position = new Vector3f();
        int i = 0;
        for (int z = minZ; z <= maxZ; ++z) {
            for (int x = minX; x <= maxX; ++x) {
                transform.transformVector(position.set(x, getHeight(x, z, maxX, maxZ), z), position);
                positions[i++] = position.x;
                positions[i++] = position.y;
                positions[i++] = position.z;
            }
        }

        int[] indices = new int[width * depth * 6];
        i = 0;
        for (int z = 0; z < depth; ++z) {
            for (int x = 0; x < width; ++x) {
                int corner = z * (width + 1) + x;
                indices[i++] = corner;
                indices[i++] = corner + width + 1;
                indices[i++] = corner + 1;
                indices[i++] = corner + 1;
                indices[i++] = corner + width + 1;
                indices[i++] = corner + width + 2;
            }
        }
        geometry.addTriangles(positions, indices, area);
    }

    private float getHeight(int x, int z, int maxX, int maxZ) throws IOException {
        int tileX = Math.floorDiv(x, tileSize);
        int tileZ = Math.floorDiv(z, tileSize);
        // The last sample also belongs to the tile before, which may be the last one there is.
        if (x == maxX && x == tileX * tileSize) {
            --tileX;
        }
        if (z == maxZ && z == tileZ * tileSize) {
            --tileZ;
        }
        float[] heights = getTile(tileX, tileZ);
        return heights[(z - tileZ * tileSize + 1) * (tileSize + 3) + x - tileX * tileSize + 1];
    }

    private float[] getTile(int x, int z) throws IOException {
        long key = (long) x << 32 | z & 0xffffffffL;
        synchronized (cache) {
            float[] heights = cache.get(key);
            if (heights != null) {
                return heights;
            }
        }
        float[] heights = terrain.loadHeights(0, x, z);
        synchronized (cache) {
            cache.put(key, heights);
        }
        return heights;
    }
}
