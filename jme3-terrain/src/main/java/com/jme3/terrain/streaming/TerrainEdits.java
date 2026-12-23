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
package com.jme3.terrain.streaming;

import java.util.HashMap;
import java.util.Map;

/**
 * Remembers height changes, so that they survive when tiles are unloaded and show up in
 * every level of detail. Only blocks of samples that were changed take up memory. Any thread may
 * read them.
 */
final class TerrainEdits {

    private final int blockSize;
    private final Map<TileKey, float[]> blocks = new HashMap<>();
    private final TileKey lookup = new TileKey();

    TerrainEdits(int blockSize) {
        this.blockSize = blockSize;
    }

    Map<TileKey, float[]> getBlocks() {
        return blocks;
    }

    synchronized boolean isEmpty() {
        return blocks.isEmpty();
    }

    /**
     * Raises one sample.
     */
    synchronized void add(int level, int x, int z, float delta) {
        int blockX = Math.floorDiv(x, blockSize);
        int blockZ = Math.floorDiv(z, blockSize);
        float[] block = blocks.get(lookup.set(level, blockX, blockZ));
        if (block == null) {
            block = new float[blockSize * blockSize];
            blocks.put(new TileKey(lookup), block);
        }
        block[(z - blockZ * blockSize) * blockSize + x - blockX * blockSize] += delta;
    }

    /**
     * Adds the changes to the heights of a tile.
     *
     * @return true if the tile was modified
     */
    synchronized boolean apply(int level, int tileX, int tileZ, float[] heights) {
        if (blocks.isEmpty()) {
            return false;
        }

        boolean modified = false;
        int stride = blockSize + 3;
        // The samples of the tile, including its border, reach into the blocks around it.
        for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
            for (int offsetX = -1; offsetX <= 1; offsetX++) {
                float[] block = blocks.get(lookup.set(level, tileX + offsetX, tileZ + offsetZ));
                if (block == null) {
                    continue;
                }
                modified = true;
                int shiftX = offsetX * blockSize + 1;
                int shiftZ = offsetZ * blockSize + 1;
                int endX = Math.min(blockSize, stride - shiftX);
                int endZ = Math.min(blockSize, stride - shiftZ);
                for (int z = Math.max(0, -shiftZ); z < endZ; z++) {
                    for (int x = Math.max(0, -shiftX); x < endX; x++) {
                        heights[(z + shiftZ) * stride + x + shiftX] += block[z * blockSize + x];
                    }
                }
            }
        }
        return modified;
    }
}
