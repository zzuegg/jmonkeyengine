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
import com.jme3.terrain.streaming.StreamingTerrain;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/**
 * The ground of a {@link StreamingTerrain}. It loads the finest tiles itself, since plants reach
 * farther than those that the terrain keeps in memory.
 */
final class StreamingTerrainGround implements VegetationGround {

    private static final int MAX_CACHED_TILES = 64;

    private final StreamingTerrain terrain;
    private final Vector3f translation;
    private final Vector3f scale;
    private final int tileSize;
    private final int halfSize;
    private final Map<Long, FutureTask<float[]>> cache
            = new LinkedHashMap<Long, FutureTask<float[]>>(64, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, FutureTask<float[]>> eldest) {
            return size() > MAX_CACHED_TILES;
        }
    };

    StreamingTerrainGround(StreamingTerrain terrain) {
        this.terrain = terrain;
        this.translation = terrain.getWorldTranslation().clone();
        this.scale = terrain.getWorldScale().clone();
        this.tileSize = terrain.getTileSource().getTileSize();
        this.halfSize = terrain.getTileSource().getWorldSize() / 2;
    }

    @Override
    public float getSampleDistance() {
        return scale.x;
    }

    @Override
    public Reader createReader() {
        return new TileReader();
    }

    private float[] getTile(int tileX, int tileZ) throws IOException {
        long key = getKey(tileX, tileZ);
        FutureTask<float[]> task;
        synchronized (cache) {
            task = cache.get(key);
            if (task == null) {
                task = new FutureTask<>(() -> terrain.loadHeights(0, tileX, tileZ));
                cache.put(key, task);
            }
        }
        // Whoever comes first loads the tile, and the others wait for it.
        task.run();
        try {
            return task.get();
        } catch (ExecutionException exception) {
            synchronized (cache) {
                cache.remove(key, task);
            }
            throw new IOException("Could not load the ground of tile (" + tileX + ", " + tileZ
                    + ").", exception.getCause());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for a terrain tile.", exception);
        }
    }

    private static long getKey(int tileX, int tileZ) {
        return ((long) tileX << 32) | (tileZ & 0xFFFFFFFFL);
    }

    private class TileReader implements Reader {

        private int tileX;
        private int tileZ;
        private float[] heights;
        /**
         * The tiles of the last rows. The cache is shared by all threads, and could lose them
         * before the next row of plants needs them again.
         */
        private final Map<Long, float[]> recent = new HashMap<>();

        private float[] getRecentTile(int neededX, int neededZ) throws IOException {
            float[] result = recent.get(getKey(neededX, neededZ));
            if (result == null) {
                result = getTile(neededX, neededZ);
                // Plants are placed row by row, so earlier tiles are done. One row can cover
                // three rows of tiles, because plants are not exactly in line.
                recent.keySet().removeIf(key -> key.intValue() < neededZ - 2);
                recent.put(getKey(neededX, neededZ), result);
            }
            return result;
        }

        @Override
        public float getHeight(double x, double z) throws IOException {
            double localX = (x - translation.x) / scale.x;
            double localZ = (z - translation.z) / scale.z;
            if (halfSize > 0 && !(Math.abs(localX) <= halfSize && Math.abs(localZ) <= halfSize)) {
                return Float.NaN;
            }
            int column = (int) Math.floor(localX);
            int row = (int) Math.floor(localZ);
            if (halfSize > 0) {
                // The far edge of a bounded terrain belongs to its last cell.
                column = Math.min(column, halfSize - 1);
                row = Math.min(row, halfSize - 1);
            }
            int neededX = Math.floorDiv(column, tileSize);
            int neededZ = Math.floorDiv(row, tileSize);
            if (heights == null || neededX != tileX || neededZ != tileZ) {
                heights = getRecentTile(neededX, neededZ);
                tileX = neededX;
                tileZ = neededZ;
            }
            int stride = tileSize + 3;
            int index = (row - tileZ * tileSize + 1) * stride + column - tileX * tileSize + 1;
            float fx = (float) (localX - column);
            float fz = (float) (localZ - row);
            float h00 = heights[index];
            float h11 = heights[index + stride + 1];
            float height;
            if (fx >= fz) {
                float h10 = heights[index + 1];
                height = h00 + fx * (h10 - h00) + fz * (h11 - h10);
            } else {
                float h01 = heights[index + stride];
                height = h00 + fz * (h01 - h00) + fx * (h11 - h01);
            }
            return height * scale.y + translation.y;
        }
    }
}
