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
package com.jme3.renderer.framegraph.technique;

import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.framegraph.IlluminationGrid;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;

/**
 * Knows where the light probes of a view are, and which of them need attention.
 * <p>
 * The probes of a level are at fixed places in the world, the multiples of its spacing. When
 * the camera moves, probes that are left behind get a new place on the other side, while all
 * others keep their tile. A probe with the lattice position p is therefore always in the
 * tile p modulo the number of probes.
 */
final class ProbeLevels {

    /** Farther away than this many times its radius, an object changes little. */
    private static final double REACH = 4.0;
    /** By how many probes a large change close to a probe brings it forward. */
    private static final double URGENCY = 20.0;
    /** Probes that the camera does not look at come later by this many probes. */
    private static final double UNSEEN = 12.0;
    /** The cosine of the angle from the middle of the view to its corners and a bit more. */
    private static final double VIEW_CONE = 0.45;
    /** How many probes are tested for changes in a frame. The rest of the changes waits. */
    private static final int TEST_BUDGET = 60000;
    /** With more waiting changes than this, all probes are looked at again. */
    private static final int MAX_CHANGES = 2000;
    /** After how many frames moved objects make other probes relevant. */
    private static final int RELEVANCE_INTERVAL = 4;
    /** Refreshing a probe that is probably still right has to wait for all others. */
    private static final double REFRESH = 1e9;
    /** Probes without an object close to them only light the air. */
    private static final double IRRELEVANT = 1e3;

    /**
     * Moves all probes by a part of the spacing. Walls are often at round numbers, and a
     * probe exactly on a wall sees both sides or none.
     */
    private static final double OFFSET_X = 0.37;
    private static final double OFFSET_Y = 0.43;
    private static final double OFFSET_Z = 0.31;

    /** The probes with the lowest scores. */
    private static final class Selection {
        final int[] tiles;
        final double[] scores;
        int size;

        Selection(int capacity) {
            tiles = new int[capacity];
            scores = new double[capacity];
        }

        void insert(int tile, double score) {
            if (size == tiles.length && score >= scores[size - 1]) {
                return;
            }
            int i = size < tiles.length ? size++ : size - 1;
            while (i > 0 && scores[i - 1] > score) {
                scores[i] = scores[i - 1];
                tiles[i] = tiles[i - 1];
                i--;
            }
            scores[i] = score;
            tiles[i] = tile;
        }
    }

    final int countX;
    final int countY;
    final int countZ;
    final int levels;
    final int tilesPerLevel;
    final Vector4f[] data = new Vector4f[IlluminationGrid.DATA_LENGTH];
    /** Tiles whose contents belong to another place. */
    final int[] moved;
    int movedCount;

    private final double[] spacing;
    private final long[] origin;
    private final long[] places;
    private final boolean[] captured;
    /** How large the changes look that a probe has not seen yet, 0 to 1. */
    private final float[] urgency;
    private final boolean[] relevant;
    private final long[] captureTime;
    private final long[] outdatedTime;
    private final ArrayDeque<ProbeScene.Change> waitingChanges = new ArrayDeque<>();
    private boolean started;
    private boolean stepped;
    private long relevantState;
    private long relevantTime;
    private long time;
    private double cameraX;
    private double cameraY;
    private double cameraZ;
    private final Vector3f viewDirection = new Vector3f();
    private final Selection outdated;
    private final Selection others;

    ProbeLevels(int countX, int countY, int countZ, int levels, float spacing, int maxSelected) {
        this.countX = countX;
        this.countY = countY;
        this.countZ = countZ;
        this.levels = levels;
        tilesPerLevel = countX * countY * countZ;
        this.spacing = new double[levels];
        for (int i = 0; i < levels; i++) {
            this.spacing[i] = (double) spacing * (1 << i);
        }
        int tiles = tilesPerLevel * levels;
        origin = new long[levels * 3];
        places = new long[tiles * 3];
        captured = new boolean[tiles];
        urgency = new float[tiles];
        relevant = new boolean[tiles];
        captureTime = new long[tiles];
        outdatedTime = new long[tiles];
        moved = new int[tiles];
        outdated = new Selection(maxSelected);
        others = new Selection(maxSelected);
        for (int i = 0; i < data.length; i++) {
            data[i] = new Vector4f(0f, 0f, 0f, 0f);
        }
        data[1].set(countX, countY, countZ, 1f);
        // The tiles are 8 texels large for light and 16 for distances.
        data[2].set(1f / getColumns(), 1f / getRows(), 0f, 0f);
    }

    int getColumns() {
        return countX * countY;
    }

    int getRows() {
        // The last ones are for lamps.
        return countZ * levels + (ProbeLamps.MAX_LAMPS + getColumns() - 1) / getColumns();
    }

    double getSpacing(int level) {
        return spacing[level];
    }

    /**
     * Moves the levels along with the camera.
     *
     * @param center the middle of the levels, for example the camera
     */
    void update(Vector3f camera, Vector3f direction, Vector3f center) {
        viewDirection.set(direction);
        time++;
        cameraX = camera.x;
        cameraY = camera.y;
        cameraZ = camera.z;
        movedCount = 0;
        data[0].set(camera.x, camera.y, camera.z, levels);
        data[3].set(center.x - camera.x, center.y - camera.y, center.z - camera.z, 0f);
        for (int level = 0; level < levels; level++) {
            double s = spacing[level];
            long x = (long) Math.floor(center.x / s - OFFSET_X) - countX / 2 + 1;
            long y = (long) Math.floor(center.y / s - OFFSET_Y) - countY / 2 + 1;
            long z = (long) Math.floor(center.z / s - OFFSET_Z) - countZ / 2 + 1;
            int i = level * 3;
            if (!started || origin[i] != x || origin[i + 1] != y || origin[i + 2] != z) {
                origin[i] = x;
                origin[i + 1] = y;
                origin[i + 2] = z;
                assignPlaces(level);
                stepped = true;
            }
            data[4 + level * 2].set((float) ((x + OFFSET_X) * s - cameraX),
                    (float) ((y + OFFSET_Y) * s - cameraY), (float) ((z + OFFSET_Z) * s - cameraZ), (float) s);
            data[5 + level * 2].set(Math.floorMod(x, countX), Math.floorMod(y, countY),
                    Math.floorMod(z, countZ), 0f);
        }
        started = true;
    }

    private void assignPlaces(int level) {
        int o = level * 3;
        for (int z = 0; z < countZ; z++) {
            for (int y = 0; y < countY; y++) {
                for (int x = 0; x < countX; x++) {
                    long px = origin[o] + x;
                    long py = origin[o + 1] + y;
                    long pz = origin[o + 2] + z;
                    int tile = getTile(level, px, py, pz);
                    int i = tile * 3;
                    if (started && places[i] == px && places[i + 1] == py && places[i + 2] == pz) {
                        continue;
                    }
                    places[i] = px;
                    places[i + 1] = py;
                    places[i + 2] = pz;
                    if (captured[tile] || !started) {
                        moved[movedCount++] = tile;
                    }
                    captured[tile] = false;
                    urgency[tile] = 0f;
                }
            }
        }
    }

    private int getTile(int level, long x, long y, long z) {
        return Math.floorMod(x, countX) + countX * (Math.floorMod(y, countY)
                + countY * (Math.floorMod(z, countZ) + countZ * level));
    }

    /** Returns where a probe is in the world, for the axis 0 to 2. */
    private double getCoordinate(int tile, int axis) {
        double offset = axis == 0 ? OFFSET_X : axis == 1 ? OFFSET_Y : OFFSET_Z;
        return (places[tile * 3 + axis] + offset) * spacing[tile / tilesPerLevel];
    }

    /**
     * Makes all probes start again, after their textures were lost.
     */
    void reset() {
        started = false;
        Arrays.fill(captured, false);
        Arrays.fill(urgency, 0f);
    }

    /**
     * Looks at all probes again, but uses their old contents until then.
     */
    void refresh() {
        for (int i = 0; i < urgency.length; i++) {
            // This can happen in each frame, so those that already wait keep their turn.
            if (!isOutdated(i)) {
                outdatedTime[i] = time;
            }
            urgency[i] = captured[i] ? 1f : 0f;
        }
    }

    /**
     * Finds the relevant probes again if something has changed.
     */
    void updateRelevant(ProbeScene scene) {
        if (stepped || relevantState != scene.state && time - relevantTime >= RELEVANCE_INTERVAL) {
            stepped = false;
            relevantState = scene.state;
            relevantTime = time;
            findRelevant(scene.objects);
        }
    }

    /**
     * Finds the probes that light surfaces, which are those around an object.
     */
    void findRelevant(List<ProbeScene.Item> items) {
        Arrays.fill(relevant, false);
        for (int level = 0; level < levels; level++) {
            double s = spacing[level];
            int o = level * 3;
            for (int i = 0; i < items.size(); i++) {
                ProbeScene.Item item = items.get(i);
                int x0 = toIndex(item.center.x - item.extent.x, s, origin[o] + OFFSET_X, countX, -1);
                int x1 = toIndex(item.center.x + item.extent.x, s, origin[o] + OFFSET_X, countX, 1);
                int y0 = toIndex(item.center.y - item.extent.y, s, origin[o + 1] + OFFSET_Y, countY, -1);
                int y1 = toIndex(item.center.y + item.extent.y, s, origin[o + 1] + OFFSET_Y, countY, 1);
                int z0 = toIndex(item.center.z - item.extent.z, s, origin[o + 2] + OFFSET_Z, countZ, -1);
                int z1 = toIndex(item.center.z + item.extent.z, s, origin[o + 2] + OFFSET_Z, countZ, 1);
                for (int z = z0; z <= z1; z++) {
                    for (int y = y0; y <= y1; y++) {
                        for (int x = x0; x <= x1; x++) {
                            relevant[getTile(level, origin[o] + x, origin[o + 1] + y, origin[o + 2] + z)] = true;
                        }
                    }
                }
            }
        }
    }

    /**
     * Returns the first or last probe around a coordinate, with a margin because lookups
     * are moved off the surface. The range is empty if it does not touch the level.
     */
    private static int toIndex(double position, double spacing, double origin, int count, int side) {
        double index = position / spacing - origin;
        if (side < 0) {
            return (int) Math.max(0, Math.min(count, Math.floor(index - 0.5)));
        }
        return (int) Math.max(-1, Math.min(count - 1, Math.ceil(index + 0.5)));
    }

    /**
     * Marks the probes that see a change.
     */
    void markOutdated(List<ProbeScene.Change> changes) {
        waitingChanges.addAll(changes);
        if (waitingChanges.size() > MAX_CHANGES) {
            waitingChanges.clear();
            refresh();
            return;
        }
        int tested = 0;
        while (!waitingChanges.isEmpty() && tested < TEST_BUDGET) {
            tested += markOutdated(waitingChanges.poll());
        }
    }

    private int markOutdated(ProbeScene.Change change) {
        double reach = change.radius * REACH;
        int tested = 0;
        for (int level = 0; level < levels; level++) {
            double s = spacing[level];
            int o = level * 3;
            int x0 = toIndex(change.center.x - reach, s, origin[o] + OFFSET_X, countX, -1);
            int x1 = toIndex(change.center.x + reach, s, origin[o] + OFFSET_X, countX, 1);
            int y0 = toIndex(change.center.y - reach, s, origin[o + 1] + OFFSET_Y, countY, -1);
            int y1 = toIndex(change.center.y + reach, s, origin[o + 1] + OFFSET_Y, countY, 1);
            int z0 = toIndex(change.center.z - reach, s, origin[o + 2] + OFFSET_Z, countZ, -1);
            int z1 = toIndex(change.center.z + reach, s, origin[o + 2] + OFFSET_Z, countZ, 1);
            for (int z = z0; z <= z1; z++) {
                for (int y = y0; y <= y1; y++) {
                    for (int x = x0; x <= x1; x++) {
                        int tile = getTile(level, origin[o] + x, origin[o + 1] + y, origin[o + 2] + z);
                        tested++;
                        if (captured[tile]) {
                            markOutdated(tile, change, reach);
                        }
                    }
                }
            }
        }
        return tested;
    }

    private void markOutdated(int tile, ProbeScene.Change change, double reach) {
        double x = getCoordinate(tile, 0) - change.center.x;
        double y = getCoordinate(tile, 1) - change.center.y;
        double z = getCoordinate(tile, 2) - change.center.z;
        double distance = Math.sqrt(x * x + y * y + z * z);
        if (!(distance > reach)) {
            // An object without bounds changes everything.
            double size = change.radius < distance ? change.radius / distance : 1;
            if (!isOutdated(tile)) {
                outdatedTime[tile] = time;
            }
            urgency[tile] = (float) Math.max(urgency[tile], size);
        }
    }

    /**
     * Fills a batch with the most important probes. Those that see something move take turns
     * with those that have no contents yet, so that neither has to wait for all of the other.
     * The source may not get to the end of the batch, so the first one changes every frame.
     *
     * @param refreshes how many probes to look at again although nothing is known to have
     *     changed
     */
    void select(ProbeBatch batch, int refreshes) {
        outdated.size = 0;
        others.size = 0;
        for (int tile = 0; tile < captured.length; tile++) {
            (isOutdated(tile) ? outdated : others).insert(tile, getScore(tile));
        }
        int refreshed = 0;
        int nextOutdated = 0;
        int nextOther = 0;
        long turn = time;
        while (batch.size() < batch.getCapacity()) {
            boolean hasOther = nextOther < others.size
                    && (others.scores[nextOther] < REFRESH / 2 || refreshed < refreshes);
            boolean hasOutdated = nextOutdated < outdated.size;
            if (!hasOther && !hasOutdated) {
                return;
            }
            boolean useOutdated = hasOutdated;
            if (hasOther && hasOutdated) {
                double difference = outdated.scores[nextOutdated] - others.scores[nextOther];
                if (Math.abs(difference) > IRRELEVANT / 2) {
                    // One of them only lights the air, so it has fewer turns.
                    useOutdated = difference < 0 == (turn % 4 != 3);
                } else {
                    useOutdated = turn % 2 == 0;
                }
                turn++;
            }
            int tile;
            if (useOutdated) {
                tile = outdated.tiles[nextOutdated++];
            } else {
                if (others.scores[nextOther] > REFRESH / 2) {
                    refreshed++;
                }
                tile = others.tiles[nextOther++];
            }
            batch.add(tile, getCoordinate(tile, 0), getCoordinate(tile, 1), getCoordinate(tile, 2),
                    spacing[tile / tilesPerLevel]);
        }
    }

    /** Returns how long a probe can wait. The lowest score comes first. */
    private double getScore(int tile) {
        double s = spacing[tile / tilesPerLevel];
        double x = (getCoordinate(tile, 0) - cameraX) / s;
        double y = (getCoordinate(tile, 1) - cameraY) / s;
        double z = (getCoordinate(tile, 2) - cameraZ) / s;
        // In units of the spacing, so that the coarse levels, which cover much, come early.
        double distance = Math.sqrt(x * x + y * y + z * z);
        double score = distance;
        // The ones next to the camera light what it sees too.
        if (distance > 2 && x * viewDirection.x + y * viewDirection.y + z * viewDirection.z
                < distance * VIEW_CONE) {
            score += UNSEEN;
        }
        if (captured[tile]) {
            // Not so much that others never get their turn.
            double waited = Math.min((time - outdatedTime[tile]) * 0.2, IRRELEVANT / 4);
            score = isOutdated(tile) ? score - URGENCY * urgency[tile] - waited
                    : REFRESH - (time - captureTime[tile]);
        }
        return relevant[tile] ? score : score + IRRELEVANT;
    }

    void markCaptured(ProbeBatch batch) {
        for (int i = 0; i < batch.size(); i++) {
            int tile = batch.tiles[i];
            if (tile >= captured.length) {
                // A lamp.
                continue;
            }
            captured[tile] = true;
            urgency[tile] = 0f;
            captureTime[tile] = time;
        }
    }

    private boolean isOutdated(int tile) {
        return urgency[tile] > 0f;
    }

    boolean isRelevant(int tile) {
        return relevant[tile];
    }

    boolean isCaptured(int tile) {
        return captured[tile];
    }

    /**
     * Returns the number of probes around objects that have no contents yet, or old ones.
     */
    int countWaiting() {
        int count = 0;
        for (int i = 0; i < captured.length; i++) {
            if (relevant[i] && (!captured[i] || isOutdated(i))) {
                count++;
            }
        }
        return count;
    }

    /**
     * Adds a rectangle with the position of the probe relative to the camera.
     *
     * @param tileSize the width of a tile in the target in texels, and the largest texture
     *     coordinate
     */
    void addTile(TileMesh mesh, int tile, int tileSize, float value) {
        double width = 1.0 / getColumns();
        double height = 1.0 / getRows();
        mesh.add(tile % getColumns() * width, tile / getColumns() * height, width, height, tileSize,
                (float) (getCoordinate(tile, 0) - cameraX), (float) (getCoordinate(tile, 1) - cameraY),
                (float) (getCoordinate(tile, 2) - cameraZ), value);
    }
}
