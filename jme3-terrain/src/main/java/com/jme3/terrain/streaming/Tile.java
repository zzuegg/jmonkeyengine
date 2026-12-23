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

import java.util.Arrays;

/**
 * A tile in memory. Belongs to the loader thread while it is LOADING, and to the thread that
 * updates the scene graph otherwise.
 */
final class Tile {

    enum State {
        /** A background thread fills in the heights. */
        LOADING,
        /** The heights or the weights are missing, so it waits for its parent to interpolate. */
        ABSENT,
        /** The heights are known, but not yet on the GPU. */
        LOADED,
        /** Ready to be drawn. */
        READY
    }

    final TileKey key;
    final int slot;
    final int tileSize;
    final int patchSize;
    final float[] heights;
    /** The strength of the layers, or null if they aren't streamed. */
    final byte[] weights;
    final float[] patchMin;
    final float[] patchMax;
    State state = State.LOADING;
    /** The last update in which the tile was wanted. */
    long lastNeeded;
    /** True if the heights changed after they were copied to the GPU. */
    boolean modified;
    /** Whether the source had this tile. Set by the loader thread. */
    boolean heightsFound;
    boolean weightsFound;
    /** How soon the tile is needed, 0 being the most urgent. */
    float urgency;

    /**
     * @param numWeights the length of the weights, or 0 for none
     * @param recycled a tile whose memory can be reused, or null
     */
    Tile(TileKey key, int slot, int tileSize, int patchSize, int numWeights, Tile recycled) {
        this.key = key;
        this.slot = slot;
        this.tileSize = tileSize;
        this.patchSize = patchSize;
        if (recycled == null) {
            int patches = tileSize / patchSize;
            heights = new float[(tileSize + 3) * (tileSize + 3)];
            weights = numWeights > 0 ? new byte[numWeights] : null;
            patchMin = new float[patches * patches];
            patchMax = new float[patches * patches];
        } else {
            heights = recycled.heights;
            weights = recycled.weights;
            patchMin = recycled.patchMin;
            patchMax = recycled.patchMax;
        }
    }

    /**
     * Returns the number of bytes that the weights of a tile take, or 0 without a source.
     */
    static int getNumWeights(TerrainWeightSource source) {
        if (source == null) {
            return 0;
        }
        int stride = source.getTileSize() * source.getSamplesPerCell() + 3;
        return 4 * source.getNumMaps() * stride * stride;
    }

    boolean hasHeights() {
        return state == State.LOADED || state == State.READY;
    }

    float getSample(int x, int z) {
        return heights[(z + 1) * (tileSize + 3) + x + 1];
    }

    /**
     * Returns the height on the triangle that contains the given position.
     *
     * @param x the position in cells of this level, from 0 to tileSize
     * @param z the position in cells of this level, from 0 to tileSize
     */
    float interpolate(float x, float z) {
        int column = Math.max(0, Math.min((int) x, tileSize - 1));
        int row = Math.max(0, Math.min((int) z, tileSize - 1));
        float fx = x - column;
        float fz = z - row;
        float h00 = getSample(column, row);
        float h11 = getSample(column + 1, row + 1);
        if (fx >= fz) {
            float h10 = getSample(column + 1, row);
            return h00 + fx * (h10 - h00) + fz * (h11 - h10);
        } else {
            float h01 = getSample(column, row + 1);
            return h00 + fz * (h01 - h00) + fx * (h11 - h01);
        }
    }

    /**
     * Adds heights of the next coarser level, interpolated so that the shape stays the same.
     *
     * @param parentKey the tile of the next coarser level that contains this one
     * @param parentHeights the heights to interpolate (unaffected)
     * @param scale the factor to multiply them by
     */
    void addInterpolated(TileKey parentKey, float[] parentHeights, float scale) {
        int stride = tileSize + 3;
        // Even samples exist in the parent. Odd ones lie in the middle of an edge.
        int originX = (key.x - 2 * parentKey.x) * tileSize / 2;
        int originZ = (key.z - 2 * parentKey.z) * tileSize / 2;
        for (int z = -1; z <= tileSize + 1; z++) {
            int row0 = originZ + (z >> 1) + 1;
            int row1 = row0 + (z & 1);
            for (int x = -1; x <= tileSize + 1; x++) {
                int column0 = originX + (x >> 1) + 1;
                int column1 = column0 + (x & 1);
                heights[(z + 1) * stride + x + 1] += 0.5f * scale
                        * (parentHeights[row0 * stride + column0]
                        + parentHeights[row1 * stride + column1]);
            }
        }
    }

    /**
     * Fills in the weights from those of the next coarser level.
     *
     * @param parentKey the tile of the next coarser level that contains this one
     * @param parentWeights the weights to interpolate (unaffected)
     * @param weights storage for the result (modified)
     * @param samples the number of samples along the edge of a tile, without the border
     */
    static void interpolateWeights(TileKey key, TileKey parentKey, byte[] parentWeights,
            byte[] weights, int samples) {
        int stride = samples + 3;
        int originX = (key.x - 2 * parentKey.x) * samples / 2;
        int originZ = (key.z - 2 * parentKey.z) * samples / 2;
        int numMaps = weights.length / (4 * stride * stride);
        int index = 0;
        for (int map = 0; map < numMaps; map++) {
            for (int z = -1; z <= samples + 1; z++) {
                int row0 = (map * stride + originZ + (z >> 1) + 1) * stride;
                int row1 = row0 + (z & 1) * stride;
                for (int x = -1; x <= samples + 1; x++) {
                    int column0 = originX + (x >> 1) + 1;
                    int column1 = column0 + (x & 1);
                    for (int channel = 0; channel < 4; channel++) {
                        int sum = (parentWeights[4 * (row0 + column0) + channel] & 0xFF)
                                + (parentWeights[4 * (row0 + column1) + channel] & 0xFF)
                                + (parentWeights[4 * (row1 + column0) + channel] & 0xFF)
                                + (parentWeights[4 * (row1 + column1) + channel] & 0xFF);
                        weights[index++] = (byte) ((sum + 2) / 4);
                    }
                }
            }
        }
    }

    /**
     * Uses only the first layer, as materials without an alpha map do.
     */
    static void fillFirstLayer(byte[] weights, int samples) {
        Arrays.fill(weights, (byte) 0);
        int mapLength = 4 * (samples + 3) * (samples + 3);
        for (int i = 0; i < mapLength; i += 4) {
            weights[i] = (byte) 255;
        }
    }

    void updateBounds() {
        int patches = tileSize / patchSize;
        for (int patchZ = 0; patchZ < patches; patchZ++) {
            for (int patchX = 0; patchX < patches; patchX++) {
                float min = Float.POSITIVE_INFINITY;
                float max = Float.NEGATIVE_INFINITY;
                for (int z = 0; z <= patchSize; z++) {
                    int start = (patchZ * patchSize + z + 1) * (tileSize + 3)
                            + patchX * patchSize + 1;
                    for (int i = start; i <= start + patchSize; i++) {
                        float height = heights[i];
                        min = Math.min(min, height);
                        max = Math.max(max, height);
                    }
                }
                patchMin[patchZ * patches + patchX] = min;
                patchMax[patchZ * patches + patchX] = max;
            }
        }
    }
}
