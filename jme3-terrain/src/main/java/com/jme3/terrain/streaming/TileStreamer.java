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

import com.jme3.math.FastMath;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Decides which tiles to keep in memory, and how far from the camera each level of detail
 * reaches.
 *
 * <p>Every level is used inside a circle around the camera. A circle shrinks as soon as it
 * would touch a tile that isn't ready, and grows back at a limited speed once the tile
 * arrives. The level of detail is therefore a continuous function of position and time, which
 * is what keeps the terrain free of cracks and popping while tiles stream in.
 *
 * <p>Positions are in local units, which are cells of level 0.
 */
final class TileStreamer {

    private static final Logger logger = Logger.getLogger(TileStreamer.class.getName());

    /** Tiles are requested this much earlier than they are drawn. */
    private static final float PREFETCH = 1.25f;
    /** Keeps rounding errors in shaders from mattering at the edge of a circle. */
    private static final float MARGIN = 0.001f;

    private final TerrainTileSource source;
    private final TerrainWeightSource weightSource;
    private final int numWeights;
    private final int tileSize;
    private final int patchSize;
    private final int numLevels;
    private final float lodDistance;
    private final float morphStart;
    private final int maxTiles;
    private final int maxLoads;
    private final Executor executor;
    private final TerrainEdits edits;

    private final Map<TileKey, Tile> tiles = new HashMap<>();
    private final TileKey lookup = new TileKey();
    private final Queue<LoadResult> results = new ConcurrentLinkedQueue<>();
    private final List<Tile> pending = new ArrayList<>();
    private final Tile[] slots;
    private int numLoading;
    /** Whether the executor had no room for a tile in this frame. */
    private boolean rejected;
    private long updateCount;

    private final float[] fullRadius;
    private final float[] radius;
    /** The distance to the nearest tile of each level that can't be drawn yet. */
    private final float[] missingDistance;
    private double centerX;
    private double centerZ;
    private float altitude;
    private boolean started;
    /** True until all tiles have arrived for the first time after the camera jumped. */
    private boolean settling = true;
    private boolean complete;

    // the most urgent tiles that aren't in memory, sorted
    private final TileKey[] requests;
    private final float[] requestUrgency;
    private int numRequests;

    private static class LoadResult {
        final Tile tile;
        final Throwable error;

        LoadResult(Tile tile, Throwable error) {
            this.tile = tile;
            this.error = error;
        }
    }

    /**
     * @param weightSource supplies the strength of the layers, or null
     * @param lodDistance the radius of a level, in patches of that level
     * @param maxTiles the number of tiles to keep in memory
     * @param maxLoads the number of tiles to load at the same time
     */
    TileStreamer(TerrainTileSource source, TerrainWeightSource weightSource, int patchSize,
            float lodDistance, int maxTiles, int maxLoads, Executor executor, TerrainEdits edits) {
        this.source = source;
        this.weightSource = weightSource;
        this.numWeights = Tile.getNumWeights(weightSource);
        this.tileSize = source.getTileSize();
        this.patchSize = patchSize;
        this.numLevels = source.getNumLevels();
        this.lodDistance = lodDistance;
        this.maxTiles = maxTiles;
        this.maxLoads = maxLoads;
        this.executor = executor;
        this.edits = edits;
        this.slots = new Tile[maxTiles];

        // A patch is split as a whole if any part of it is inside the circle of the next finer
        // level, so that level is used up to a diagonal beyond its circle. The coarser level
        // must not start to morph before that.
        this.morphStart = 0.5f + (1f + MARGIN) * FastMath.sqrt(2f) / lodDistance + MARGIN;
        this.fullRadius = new float[numLevels];
        this.radius = new float[numLevels];
        this.missingDistance = new float[numLevels];
        for (int level = 0; level < numLevels; level++) {
            fullRadius[level] = lodDistance * getPatchWidth(level);
        }
        if (source.getWorldSize() > 0) {
            fullRadius[numLevels - 1] = Float.POSITIVE_INFINITY;
        }

        requests = new TileKey[maxLoads];
        requestUrgency = new float[maxLoads];
        for (int i = 0; i < maxLoads; i++) {
            requests[i] = new TileKey();
        }
    }

    /**
     * Returns the number of tiles that are needed at the same time, with some to spare.
     */
    static int suggestMaxTiles(TerrainTileSource source, int patchSize, float lodDistance) {
        int numLevels = source.getNumLevels();
        float tilesPerRadius = PREFETCH * lodDistance * patchSize / source.getTileSize();
        float circle = FastMath.PI * tilesPerRadius * tilesPerRadius + 4f * tilesPerRadius + 1f;
        float square = 2f * tilesPerRadius + 2f;
        int perLevel = (int) Math.min(circle + 4f, square * square);
        if (source.getWorldSize() > 0) {
            int top = source.getWorldSize() / (source.getTileSize() << (numLevels - 1));
            return perLevel * (numLevels - 1) + top * top + perLevel;
        }
        return perLevel * (numLevels + 1);
    }

    float getPatchWidth(int level) {
        return (float) patchSize * (1L << level);
    }

    /**
     * Returns the distance up to which a level is used. Beyond it, only coarser ones are.
     */
    float getRadius(int level) {
        return radius[level];
    }

    /**
     * Returns the distance at which a level begins to change into the next coarser one.
     */
    float getMorphStart(int level) {
        return morphStart * radius[level];
    }

    /**
     * Returns the distance at which a level has fully changed into the next coarser one.
     */
    float getMorphEnd(int level) {
        return (1f - MARGIN) * radius[level];
    }

    /**
     * Returns the distance from the camera to the nearest point of a square, the way shaders
     * measure it: horizontally, plus the altitude above the highest mountain.
     */
    float getDistance(double minX, double minZ, double width) {
        double dx = Math.max(0, Math.max(minX - centerX, centerX - minX - width));
        double dz = Math.max(0, Math.max(minZ - centerZ, centerZ - minZ - width));
        return (float) Math.sqrt(dx * dx + dz * dz + (double) altitude * altitude);
    }

    double getCenterX() {
        return centerX;
    }

    double getCenterZ() {
        return centerZ;
    }

    float getAltitude() {
        return altitude;
    }

    int getMaxTiles() {
        return maxTiles;
    }

    /**
     * Returns whether every level reaches as far as it should, or as far as it can with the
     * number of tiles that may be kept.
     */
    boolean isComplete() {
        return complete;
    }

    /**
     * Finds a tile in memory.
     *
     * @return the tile, or null if it isn't in memory or still loading
     */
    Tile getTile(int level, int x, int z) {
        Tile tile = tiles.get(lookup.set(level, x, z));
        return tile != null && tile.hasHeights() ? tile : null;
    }

    Iterable<Tile> getTiles() {
        return tiles.values();
    }

    /**
     * Returns the tiles that wait to be copied to the GPU, the most urgent ones first.
     */
    List<Tile> getTilesToUpload() {
        pending.clear();
        for (Tile tile : tiles.values()) {
            if (tile.state == Tile.State.LOADED) {
                pending.add(tile);
            }
        }
        pending.sort((a, b) -> Float.compare(a.urgency, b.urgency));
        return pending;
    }

    /**
     * Moves the camera, starts to load what is missing and updates the reach of each level.
     *
     * @param altitude the height of the camera above the highest mountain, or 0
     * @param maxGrowth how much a circle may grow, as a fraction of its full size
     */
    void update(double x, double z, float altitude, float maxGrowth) {
        double moved = Math.max(Math.abs(x - centerX), Math.abs(z - centerZ));
        if (!started || moved > tileSize) {
            started = true;
            settling = true;
        }
        centerX = x;
        centerZ = z;
        this.altitude = altitude;
        updateCount++;

        receiveTiles();

        numRequests = 0;
        for (int level = numLevels - 1; level >= 0; level--) {
            missingDistance[level] = findMissingTiles(level);
        }
        // This may discard tiles that were still in use, so the reach of a level comes later.
        requestTiles();

        boolean everythingReached = true;
        boolean growing = false;
        for (int level = numLevels - 1; level >= 0; level--) {
            float allowed = Math.min(fullRadius[level], missingDistance[level]);
            if (level < numLevels - 1) {
                allowed = Math.min(allowed, getMorphStart(level + 1)
                        - FastMath.sqrt(2f) * getPatchWidth(level + 1));
                allowed = Math.max(allowed, 0f);
            }
            // The coarsest level of a bounded terrain doesn't blend, and has no full size.
            if (!settling && fullRadius[level] < Float.POSITIVE_INFINITY) {
                float limit = radius[level] + maxGrowth * fullRadius[level];
                if (allowed > limit) {
                    allowed = limit;
                    growing = true;
                }
            }
            // The morph of the next level leaves room for the full radius, up to rounding.
            if (allowed < (1f - MARGIN) * fullRadius[level]) {
                everythingReached = false;
            }
            radius[level] = allowed;
        }

        complete = everythingReached || (!growing && isIdle());
        if (complete) {
            settling = false;
        }
    }

    /**
     * Returns whether no tile is on its way.
     */
    private boolean isIdle() {
        if (numLoading > 0 || rejected) {
            return false;
        }
        for (Tile tile : tiles.values()) {
            if (tile.lastNeeded == updateCount && tile.state != Tile.State.READY) {
                return false;
            }
        }
        return true;
    }

    private void receiveTiles() {
        LoadResult result;
        while ((result = results.poll()) != null) {
            numLoading--;
            Tile tile = result.tile;
            if (result.error != null) {
                logger.log(Level.WARNING, "Could not load terrain tile " + tile.key, result.error);
            }
            if (tile.heightsFound && tile.weightsFound) {
                tile.state = Tile.State.LOADED;
                if (edits.apply(tile.key.level, tile.key.x, tile.key.z, tile.heights)) {
                    tile.updateBounds();
                }
            } else {
                tile.state = Tile.State.ABSENT;
            }
        }
    }

    /**
     * Marks all tiles that a level needs, and queues those that aren't in memory.
     *
     * @return the distance to the nearest tile that can't be drawn yet
     */
    private float findMissingTiles(int level) {
        double width = (double) tileSize * (1L << level);
        double reach = PREFETCH * fullRadius[level];
        int minX = (int) Math.floor((centerX - reach) / width);
        int minZ = (int) Math.floor((centerZ - reach) / width);
        int maxX = (int) Math.floor((centerX + reach) / width);
        int maxZ = (int) Math.floor((centerZ + reach) / width);
        if (source.getWorldSize() > 0) {
            int end = (int) (source.getWorldSize() / 2 / width);
            minX = Math.max(minX, -end);
            minZ = Math.max(minZ, -end);
            maxX = Math.min(maxX, end - 1);
            maxZ = Math.min(maxZ, end - 1);
        }

        float nearest = Float.POSITIVE_INFINITY;
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                float distance = getDistance(x * width, z * width, width);
                if (distance >= reach) {
                    continue;
                }
                // The coarsest level comes first, since nothing can be drawn without it.
                float urgency = level == numLevels - 1 ? 0f : distance / fullRadius[level];
                Tile tile = tiles.get(lookup.set(level, x, z));
                if (tile != null) {
                    tile.lastNeeded = updateCount;
                    tile.urgency = urgency;
                    if (tile.state == Tile.State.ABSENT) {
                        interpolateAbsentTile(tile);
                    }
                } else {
                    addRequest(level, x, z, urgency);
                }
                if (tile == null || tile.state != Tile.State.READY) {
                    nearest = Math.min(nearest, distance);
                }
            }
        }
        return nearest;
    }

    private void interpolateAbsentTile(Tile tile) {
        TileKey key = tile.key;
        Tile parent = null;
        if (key.level < numLevels - 1) {
            parent = getTile(key.level + 1, key.x >> 1, key.z >> 1);
            if (parent == null) {
                return;
            }
        }
        if (!tile.heightsFound) {
            interpolateHeights(tile, parent);
        }
        if (!tile.weightsFound) {
            int samples = tileSize * weightSource.getSamplesPerCell();
            if (parent != null) {
                Tile.interpolateWeights(key, parent.key, parent.weights, tile.weights, samples);
            } else {
                Tile.fillFirstLayer(tile.weights, samples);
            }
        }
        edits.apply(key.level, key.x, key.z, tile.heights);
        tile.updateBounds();
        tile.state = Tile.State.LOADED;
    }

    private void interpolateHeights(Tile tile, Tile parent) {
        // Without a parent there is nothing to interpolate, so leave a flat plain.
        Arrays.fill(tile.heights, 0f);
        if (parent != null) {
            tile.addInterpolated(parent.key, parent.heights, 1f);

            // Replace the coarse version of the edits, which the parent contains.
            float[] parentEdits = new float[edits.isEmpty() ? 0 : tile.heights.length];
            if (edits.apply(parent.key.level, parent.key.x, parent.key.z, parentEdits)) {
                tile.addInterpolated(parent.key, parentEdits, -1f);
            }
        }
    }

    private void addRequest(int level, int x, int z, float urgency) {
        int index = numRequests;
        while (index > 0 && requestUrgency[index - 1] > urgency) {
            index--;
        }
        if (index >= maxLoads) {
            return;
        }
        int last = Math.min(numRequests, maxLoads - 1);
        TileKey reused = requests[last];
        for (int i = last; i > index; i--) {
            requests[i] = requests[i - 1];
            requestUrgency[i] = requestUrgency[i - 1];
        }
        requests[index] = reused.set(level, x, z);
        requestUrgency[index] = urgency;
        numRequests = last + 1;
    }

    private void requestTiles() {
        rejected = false;
        for (int i = 0; i < numRequests && numLoading < maxLoads; i++) {
            int slot = findFreeSlot(requestUrgency[i]);
            if (slot < 0) {
                return;
            }
            Tile recycled = slots[slot];
            if (recycled != null) {
                tiles.remove(recycled.key);
                if (recycled.lastNeeded == updateCount) {
                    TileKey key = recycled.key;
                    double width = (double) tileSize * (1L << key.level);
                    missingDistance[key.level] = Math.min(missingDistance[key.level],
                            getDistance(key.x * width, key.z * width, width));
                }
            }
            Tile tile = new Tile(new TileKey(requests[i]), slot, tileSize, patchSize, numWeights,
                    recycled);
            tile.lastNeeded = updateCount;
            tile.urgency = requestUrgency[i];
            slots[slot] = tile;
            tiles.put(tile.key, tile);
            numLoading++;
            try {
                executor.execute(() -> load(tile));
            } catch (RejectedExecutionException exception) {
                // The executor is full, so ask again in the next frame.
                rejected = true;
                numLoading--;
                slots[slot] = null;
                tiles.remove(tile.key);
                return;
            }
        }
    }

    /**
     * Finds an unused slot, or one whose tile is needed less than the new one.
     *
     * @return the index of the slot, or -1 for none
     */
    private int findFreeSlot(float urgency) {
        int oldest = -1;
        long oldestUpdate = updateCount;
        int leastUrgent = -1;
        float leastUrgency = urgency;
        for (int i = 0; i < maxTiles; i++) {
            Tile tile = slots[i];
            if (tile == null) {
                return i;
            }
            if (tile.state == Tile.State.LOADING) {
                continue;
            }
            if (tile.lastNeeded < oldestUpdate) {
                oldest = i;
                oldestUpdate = tile.lastNeeded;
            } else if (tile.lastNeeded == updateCount && tile.urgency > leastUrgency) {
                leastUrgent = i;
                leastUrgency = tile.urgency;
            }
        }
        return oldest >= 0 ? oldest : leastUrgent;
    }

    private void load(Tile tile) {
        TileKey key = tile.key;
        Throwable error = null;
        try {
            tile.heightsFound = source.loadTile(key.level, key.x, key.z, tile.heights);
            if (tile.heightsFound) {
                tile.updateBounds();
            }
        } catch (Exception | LinkageError | OutOfMemoryError exception) {
            error = exception;
        }
        tile.weightsFound = weightSource == null;
        if (weightSource != null) {
            try {
                tile.weightsFound
                        = weightSource.loadWeights(key.level, key.x, key.z, tile.weights);
            } catch (Exception | LinkageError | OutOfMemoryError exception) {
                error = exception;
            }
        }
        results.add(new LoadResult(tile, error));
    }
}
