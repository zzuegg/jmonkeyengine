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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * The ground of a streamed terrain, with full detail everywhere. It doesn't depend on which parts
 * the terrain has in memory.
 */
final class StreamingTerrainSource implements NavMeshSource {

    /** How many heights to keep, because navigation tiles next to each other need the same ones. */
    private static final int CACHED_HEIGHTS = 4 << 20;

    private final StreamingTerrain terrain;
    private final Transform transform;
    private final int area;
    private final int tileSize;
    private final int worldSize;
    private final BoundingBox bounds;
    private final int cacheSize;
    private final Map<Long, CompletableFuture<float[]>> cache =
            new LinkedHashMap<Long, CompletableFuture<float[]>>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(
                Map.Entry<Long, CompletableFuture<float[]>> eldest) {
            return size() > cacheSize;
        }
    };

    StreamingTerrainSource(StreamingTerrain terrain, int area) {
        this.terrain = terrain;
        this.transform = terrain.getWorldTransform().clone();
        this.area = area;
        TerrainTileSource source = terrain.getTileSource();
        tileSize = source.getTileSize();
        worldSize = source.getWorldSize();
        // At least what all threads need at the same time
        cacheSize = Math.max(CACHED_HEIGHTS / ((tileSize + 3) * (tileSize + 3)),
                16 * Runtime.getRuntime().availableProcessors());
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
        float[] heights = null;
        int loadedX = 0;
        int loadedZ = 0;
        for (int z = minZ; z <= maxZ; ++z) {
            int tileZ = getTileIndex(z, maxZ);
            for (int x = minX; x <= maxX; ++x) {
                int tileX = getTileIndex(x, maxX);
                if (heights == null || tileX != loadedX || tileZ != loadedZ) {
                    heights = getTile(tileX, tileZ);
                    loadedX = tileX;
                    loadedZ = tileZ;
                }
                float height = heights[(z - tileZ * tileSize + 1) * (tileSize + 3)
                        + x - tileX * tileSize + 1];
                transform.transformVector(position.set(x, height, z), position);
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

    /**
     * Returns the tile that has a sample. The last sample also belongs to the tile before, which
     * may be the last one there is.
     */
    private int getTileIndex(int sample, int last) {
        return Math.floorDiv(sample == last ? sample - 1 : sample, tileSize);
    }

    /**
     * Forgets the heights, so that they are read again.
     */
    void clearCache() {
        synchronized (cache) {
            cache.clear();
        }
    }

    private float[] getTile(int x, int z) throws IOException {
        long key = (long) x << 32 | z & 0xffffffffL;
        CompletableFuture<float[]> tile;
        boolean load = false;
        synchronized (cache) {
            tile = cache.get(key);
            if (tile == null) {
                tile = new CompletableFuture<>();
                cache.put(key, tile);
                load = true;
            }
        }
        if (load) {
            try {
                tile.complete(terrain.loadHeights(0, x, z));
            } catch (IOException | RuntimeException | Error exception) {
                synchronized (cache) {
                    cache.remove(key, tile);
                }
                tile.completeExceptionally(exception);
            }
        }
        try {
            return tile.join();
        } catch (CompletionException exception) {
            throw new IOException("Could not load terrain tile " + x + ", " + z,
                    exception.getCause());
        }
    }
}
