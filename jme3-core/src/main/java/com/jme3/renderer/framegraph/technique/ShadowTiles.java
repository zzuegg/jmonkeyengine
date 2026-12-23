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

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Finer parts of the shadow maps of lamps, only where the screen shows something.
 * <p>
 * Each face is divided into 2x2, 4x4, ... tiles, which all have the same number of texels. A
 * tile is only useful together with the larger ones that it lies in, because shaders walk down
 * from the face and stop where nothing finer exists. Each tile has its own border for the
 * filter, so shaders can use it like a whole face.
 */
final class ShadowTiles {

    /** What the filter can reach outside of a tile, in texels. The shader has the same number. */
    static final int BORDER = 11;
    /** The finest level that shaders look for is 8 levels finer than the first one. */
    static final int MAX_LEVEL = 7;
    /** Tiles stay for this many frames after a point has needed them. */
    private static final int KEPT_FRAMES = 70;
    /** All visible points of a still picture come within this many frames. */
    private static final int SEARCH_FRAMES = 20;
    /** Tiles are made this much before they are needed, and requested even earlier. */
    private static final float EARLY = 1.1f;
    private static final float REQUEST = 1.6f;
    /** Within this many frames, shaders start to use a new tile. */
    private static final int BLEND_FRAMES = 16;
    private static final int FADE_FRAMES = 10;
    /** A tile that changes in this many frames in a row is not worth keeping. */
    private static final int BUSY_FRAMES = 8;
    /** After this many frames without a change it is worth it again. */
    private static final int CALM_FRAMES = 40;
    /** How many times finer than its whole map tiles must be, so that a lamp gets them. */
    private static final float MIN_GAIN = 2f;
    private static final float KEEP_GAIN = 1.6f;
    /** How many of the needed tiles must be there, so that whole maps can be small. */
    private static final float MIN_COVERED = 0.8f;

    /** A part of a face. Level 0 is the whole face. */
    static final class Tile {
        final LampShadowMap map;
        final int face;
        final int level;
        final int x;
        final int y;
        private Tile[] children;
        /** The place in the texture in units, or -1. */
        int position = -1;
        /** How many times the next coarser map has too few texels, at a detail of 1. */
        private float ratio;
        private long ratioFrame;
        private long neededFrame;
        /** Changes with the objects in the whole face, and with those in this tile. */
        long faceState;
        long state;
        long renderedState;
        /** Whether shaders may read it. */
        boolean valid;
        /** From 0 to 1, how much of the resolution shaders use. */
        private float weight;
        /** The same, but never more than the coarser tile around it has. */
        private float shownWeight;
        private int changes;
        /** Whether something in it changes all the time. */
        private boolean busy;
        /** Whether it is one of the few busy tiles that are rendered anyway. */
        private boolean selected;
        /** Whether it has to be rendered in this frame. */
        boolean planned;

        private Tile(LampShadowMap map, int face, int level, int x, int y) {
            this.map = map;
            this.face = face;
            this.level = level;
            this.x = x;
            this.y = y;
        }

        /**
         * Counts how often it changes.
         *
         * @param changed whether something in it is different than in the last frame
         */
        void updateChanges(boolean changed) {
            changes = changed ? Math.min(changes + CALM_FRAMES / BUSY_FRAMES, CALM_FRAMES) : Math.max(changes - 1, 0);
            busy = changes == CALM_FRAMES || busy && changes > 0;
        }

        /** Tiles that are not needed any more go first. */
        private float getPriority(long frame) {
            return frame - neededFrame > SEARCH_FRAMES ? ratio * 0.01f : ratio;
        }
    }

    /** The tiles of a lamp. */
    private static final class Lamp {
        final Tile[] roots = new Tile[LampShadowMap.FACES];
        /** How many points of the last frames it lights. */
        float points;
        /** The sum of the logarithms of how many texels a face needs at these points. */
        float wanted;
        /** Whether tiles are much better than its whole map. */
        boolean active;
        /** How many tiles shaders may read. */
        int validCount;
    }

    final int size;
    /** The base 2 logarithm of the size in units. */
    final int unitLevel;
    /** The number of tiles along a side of the texture. */
    final int columns;
    /**
     * For each place in the texture, the places of the four finer tiles in its tile plus 1, or 0
     * if they don't exist.
     */
    final float[] table;
    /** Lowers all resolutions so that everything fits into the texture. */
    float detail = 1f;
    private final TileAllocator allocator;
    /** The detail if all lamps had tiles, to decide which ones get them. */
    private float estimate = 1f;
    private final Map<LampShadowMap, Lamp> lamps = new IdentityHashMap<>();
    private final List<Tile> placed = new ArrayList<>();
    private float[] ratios = new float[256];
    private int ratioCount;
    private float[] activeRatios = new float[256];
    private int activeRatioCount;
    private boolean isNew = true;
    private int kept;
    private final List<Tile> tracked = new ArrayList<>();

    ShadowTiles(TileAllocator allocator, int mapSize) {
        this.allocator = allocator;
        int unit = mapSize / TileAllocator.UNITS;
        size = Math.max(128, unit);
        unitLevel = Integer.numberOfTrailingZeros(size / unit);
        columns = mapSize / size;
        table = new float[columns * columns * 4];
    }

    int getInnerSize() {
        return size - 2 * BORDER;
    }

    /** Returns where a tile and its border begin, from -1 to 1 across the face. */
    float getStart(int place, int level) {
        return 2f * (place - (float) BORDER / getInnerSize()) / (1 << level) - 1f;
    }

    float getEnd(int place, int level) {
        return 2f * (place + 1f + (float) BORDER / getInnerSize()) / (1 << level) - 1f;
    }

    /** Returns the tiles that have a place in the texture (do not modify). */
    Collection<Tile> getPlaced() {
        return placed;
    }

    /**
     * Returns the first level whose tiles are finer than the whole face.
     */
    int getFirstLevel(int faceSize) {
        float inner = LampShadowMap.getInnerSize(faceSize);
        int level = 0;
        while (level < MAX_LEVEL && getInnerSize() << level <= inner) {
            level++;
        }
        return level;
    }

    /**
     * Requests the tiles that a visible point needs.
     *
     * @param faceSize the size of the whole faces in texels
     * @param x the position relative to the light
     * @param resolution how many texels a unit needs at the point
     */
    void require(LampShadowMap map, int faceSize, float x, float y, float z, float resolution, long frame) {
        LampShadowMap.Placement placement = map.placement;
        int face = 0;
        if (!placement.isCone()) {
            float best = 0f;
            for (int i = 0; i < 3; i++) {
                Vector3f axis = LampShadowMap.getCubeAxis(i);
                float d = axis.x * x + axis.y * y + axis.z * z;
                if (Math.abs(d) > best) {
                    best = Math.abs(d);
                    face = i * 2 + (d < 0f ? 1 : 0);
                }
            }
            if (!placement.usesFace(face)) {
                return;
            }
        }
        map.setAxes(face);
        float depth = map.direction.x * x + map.direction.y * y + map.direction.z * z;
        if (depth <= placement.near) {
            return;
        }
        float width = 2f * depth * placement.getTangent();
        float wanted = width * resolution;
        float inner = LampShadowMap.getInnerSize(faceSize);
        Lamp lamp = lamps.computeIfAbsent(map, key -> new Lamp());
        // Points far from the camera count too. They get blurrier with tiles.
        lamp.points++;
        lamp.wanted += FastMath.log(Math.max(wanted, 1f));
        float least = 1f / (Math.max(detail, estimate) * REQUEST);
        if (wanted / inner <= least) {
            return;
        }
        float u = (map.right.x * x + map.right.y * y + map.right.z * z) / width + 0.5f;
        float v = (map.up.x * x + map.up.y * y + map.up.z * z) / width + 0.5f;
        if (!(u >= 0f && u < 1f && v >= 0f && v < 1f)) {
            return;
        }
        Tile[] roots = lamp.roots;
        Tile tile = roots[face];
        if (tile == null) {
            tile = new Tile(map, face, 0, 0, 0);
            roots[face] = tile;
        }
        int first = getFirstLevel(faceSize);
        while (true) {
            tile.neededFrame = frame;
            float ratio = 0f;
            if (tile.level >= first) {
                ratio = wanted / (tile.level == 0 ? inner : Math.max(inner, getInnerSize() << tile.level - 1));
            }
            if (ratio >= tile.ratio || frame - tile.ratioFrame > SEARCH_FRAMES) {
                tile.ratio = ratio;
                tile.ratioFrame = frame;
            }
            if (tile.level == MAX_LEVEL || tile.level >= first && wanted / (getInnerSize() << tile.level) <= least) {
                return;
            }
            int column = Math.min((int) (u * (2 << tile.level)), tile.x * 2 + 1);
            int row = Math.min((int) (v * (2 << tile.level)), tile.y * 2 + 1);
            int child = column % 2 + row % 2 * 2;
            if (tile.children == null) {
                tile.children = new Tile[4];
            }
            if (tile.children[child] == null) {
                tile.children[child] = new Tile(map, face, tile.level + 1, column, row);
            }
            tile = tile.children[child];
        }
    }

    /**
     * Forgets the tiles that nothing needs any more, and finds the resolution that fits.
     *
     * @param space the number of tiles that fit into the texture
     * @param estimatedSpace the same if all lamps had tiles
     */
    void update(long frame, int space, int estimatedSpace) {
        activeRatioCount = 0;
        kept = 0;
        ratioCount = 0;
        tracked.clear();
        for (Lamp lamp : lamps.values()) {
            lamp.validCount = 0;
            for (int i = 0; i < lamp.roots.length; i++) {
                if (lamp.roots[i] != null && !update(lamp.roots[i], lamp, frame)) {
                    lamp.roots[i] = null;
                }
            }
        }
        float all = getFitting(ratios, ratioCount, estimatedSpace);
        estimate = isNew ? all : FastMath.clamp(all, estimate * 0.96f, estimate * 1.01f);
        isNew = isNew && ratioCount == 0;
        float fitting = activeRatioCount == 0 ? estimate : getFitting(activeRatios, activeRatioCount, space);
        // Changes slowly, so that nobody sees it. Until then the least important tiles are
        // missing, whose resolution is hardly needed.
        detail = placed.isEmpty() ? fitting : FastMath.clamp(fitting, detail * 0.96f, detail * 1.01f);
    }

    /** Returns the detail at which a number of tiles are enough. */
    private static float getFitting(float[] ratios, int count, int space) {
        if (space <= 0) {
            return 1f / 64f;
        }
        if (count <= space) {
            return 1f;
        }
        Arrays.sort(ratios, 0, count);
        return FastMath.clamp(1f / (ratios[count - space - 1] * EARLY), 1f / 64f, 1f);
    }

    /**
     * Decides whether a lamp has tiles. They cost time, so they have to be clearly better than
     * its whole map, on average over what the lamp lights on the screen.
     *
     * @param wholeTexels the texels of a face that the lamp has without tiles
     */
    void choose(LampShadowMap map, float wholeTexels) {
        Lamp lamp = lamps.get(map);
        if (lamp != null && lamp.points > 0f) {
            float gain = FastMath.exp(lamp.wanted / lamp.points) * estimate / wholeTexels;
            lamp.active = gain > (lamp.active ? KEEP_GAIN : MIN_GAIN);
            // Forgets old points slowly.
            lamp.points *= 0.9f;
            lamp.wanted *= 0.9f;
        }
    }

    boolean isActive(LampShadowMap map) {
        Lamp lamp = lamps.get(map);
        return lamp != null && lamp.active;
    }

    /** Tests whether shaders can read a tile of the lamp. */
    boolean hasTiles(LampShadowMap map) {
        Lamp lamp = lamps.get(map);
        return lamp != null && lamp.validCount > 0;
    }

    /**
     * Tests whether shaders can read nearly all tiles of a level that the visible points need.
     */
    boolean isCovered(LampShadowMap map, int level, long frame) {
        Lamp lamp = lamps.get(map);
        if (lamp == null) {
            return false;
        }
        int[] counts = new int[2];
        for (Tile root : lamp.roots) {
            if (root != null) {
                count(root, level, frame, counts);
            }
        }
        return counts[0] > 0 && counts[1] >= counts[0] * MIN_COVERED;
    }

    /** Counts the tiles of a level that are needed, and those of them that shaders may read. */
    private void count(Tile tile, int level, long frame, int[] counts) {
        if (tile.level == level) {
            if (tile.ratio * detail * EARLY > 1f && frame - tile.neededFrame <= SEARCH_FRAMES) {
                counts[0]++;
                counts[1] += tile.valid ? 1 : 0;
            }
        } else if (tile.children != null) {
            for (Tile child : tile.children) {
                if (child != null) {
                    count(child, level, frame, counts);
                }
            }
        }
    }

    /**
     * Finds out how much of the resolution of each tile shaders use. Tiles whose coarser tile
     * is missing can't be found by shaders, so they blend in again when it comes back.
     *
     * @param first the level that shaders begin with
     */
    void updateWeights(LampShadowMap map, int first) {
        Lamp lamp = lamps.get(map);
        if (lamp != null) {
            for (Tile root : lamp.roots) {
                if (root != null) {
                    updateWeights(root, first, 1f);
                }
            }
        }
    }

    private void updateWeights(Tile tile, int first, float limit) {
        if (tile.level >= first) {
            if (limit < 0f) {
                tile.weight = 0f;
            }
            tile.shownWeight = Math.max(Math.min(tile.weight, limit), 0f);
            limit = tile.valid && limit >= 0f ? tile.shownWeight : -1f;
        }
        if (tile.children != null) {
            for (Tile child : tile.children) {
                if (child != null) {
                    updateWeights(child, first, limit);
                }
            }
        }
    }

    /** Returns false if the tile is not needed any more. */
    private boolean update(Tile tile, Lamp lamp, long frame) {
        if (frame - tile.neededFrame > KEPT_FRAMES) {
            remove(tile);
            return false;
        }
        kept++;
        lamp.validCount += tile.valid ? 1 : 0;
        if (tile.position >= 0 || tile.changes > 0) {
            tracked.add(tile);
        }
        if (tile.ratio > 0f && frame - tile.neededFrame <= SEARCH_FRAMES) {
            if (ratioCount == ratios.length) {
                ratios = Arrays.copyOf(ratios, ratioCount * 2);
            }
            ratios[ratioCount++] = tile.ratio;
            if (lamp.active) {
                if (activeRatioCount == activeRatios.length) {
                    activeRatios = Arrays.copyOf(activeRatios, activeRatioCount * 2);
                }
                activeRatios[activeRatioCount++] = tile.ratio;
            }
        }
        if (tile.children != null) {
            for (int i = 0; i < 4; i++) {
                if (tile.children[i] != null && !update(tile.children[i], lamp, frame)) {
                    tile.children[i] = null;
                }
            }
        }
        return true;
    }

    /** Returns how many tiles are known, with and without a place. */
    int getKnownCount() {
        return kept;
    }

    /**
     * Returns the tiles whose changes matter: those with a place, and those that lost it
     * because they changed too often.
     */
    List<Tile> getTracked() {
        return tracked;
    }

    /**
     * Decides which of the tiles that change all the time stay, and blends tiles in and out.
     * The others would have to be rendered in every frame. Without them, shaders use the
     * coarser maps.
     *
     * @param limit how many of them stay
     */
    void selectBusy(long frame, int limit) {
        List<Tile> candidates = new ArrayList<>();
        for (Tile tile : tracked) {
            if (tile.busy && tile.map.visibleFrame == frame && isActive(tile.map)) {
                candidates.add(tile);
            } else {
                tile.selected = false;
            }
        }
        // Coarser tiles are always more important than the finer ones in them. The factor
        // keeps tiles from taking turns, and is too small to change that.
        candidates.sort(Comparator.comparingDouble(tile -> -tile.getPriority(frame) * (tile.selected ? 1.5f : 1f)));
        for (int i = 0; i < candidates.size(); i++) {
            candidates.get(i).selected = i < limit;
        }
        for (Tile tile : tracked) {
            if (tile.position < 0 || tile.map.visibleFrame != frame) {
                continue;
            }
            if (isActive(tile.map) && (!tile.busy || tile.selected)) {
                tile.weight = Math.min(1f, tile.weight + 1f / BLEND_FRAMES);
            } else {
                tile.weight -= 1f / FADE_FRAMES;
                if (tile.weight <= 0f) {
                    release(tile);
                }
            }
        }
    }

    /**
     * Hides a tile that is outdated. It blends in again later.
     */
    void hide(Tile tile) {
        tile.valid = false;
        tile.weight = 0f;
    }

    /** Sorts tiles by their importance. */
    void sort(List<Tile> list, long frame) {
        list.sort(Comparator.comparingDouble(tile -> -tile.getPriority(frame)));
    }

    /**
     * Finds places for the most important tiles that have none yet. Tiles that are less
     * important make room.
     *
     * @param limit how many tiles to place
     * @param makeRoom gives back space that is less important than any tile, and returns
     *     false if there is none
     * @return the tiles with a new place, which have to be rendered
     */
    List<Tile> placeMissing(long frame, int limit, BooleanSupplier makeRoom) {
        List<Tile> missing = new ArrayList<>();
        for (Lamp lamp : lamps.values()) {
            for (Tile root : lamp.roots) {
                if (lamp.active && root != null && root.map.visibleFrame == frame) {
                    findMissing(root, frame, missing);
                }
            }
        }
        if (missing.isEmpty()) {
            return missing;
        }
        missing.sort(Comparator.comparingDouble(tile -> -tile.ratio));
        List<Tile> leastImportant = null;
        int count = 0;
        while (count < missing.size() && count < limit) {
            Tile tile = missing.get(count);
            int position = allocator.allocate(unitLevel);
            if (position < 0 && makeRoom.getAsBoolean()) {
                continue;
            }
            if (position < 0) {
                if (leastImportant == null) {
                    leastImportant = new ArrayList<>(placed);
                    leastImportant.sort(Comparator.comparingDouble(other -> -other.getPriority(frame)));
                }
                Tile last = leastImportant.isEmpty() ? null : leastImportant.remove(leastImportant.size() - 1);
                // The difference keeps two tiles from taking turns.
                if (last == null || last.getPriority(frame) > tile.ratio * 0.8f) {
                    break;
                }
                release(last);
                continue;
            }
            tile.position = position;
            tile.faceState = 0;
            tile.valid = false;
            tile.weight = 1f / BLEND_FRAMES;
            placed.add(tile);
            count++;
        }
        return missing.subList(0, count);
    }

    private void findMissing(Tile tile, long frame, List<Tile> missing) {
        if (tile.ratio * detail * EARLY > 1f && tile.position < 0 && frame - tile.neededFrame <= SEARCH_FRAMES
                && (!tile.busy || tile.selected)) {
            missing.add(tile);
        }
        if (tile.children != null) {
            for (Tile child : tile.children) {
                if (child != null) {
                    findMissing(child, frame, missing);
                }
            }
        }
    }

    private void release(Tile tile) {
        tile.weight = 0f;
        if (tile.position >= 0) {
            allocator.release(tile.position, unitLevel);
            placed.remove(tile);
            tile.position = -1;
        }
        tile.valid = false;
        tile.planned = false;
    }

    /**
     * Makes room for something larger. Chooses the place with the least important tiles.
     *
     * @param level the base 2 logarithm of its size in units
     * @return false if there is no place with only tiles
     */
    boolean releaseSquare(int level, long frame) {
        level = Math.max(level, unitLevel);
        Map<Integer, List<Tile>> squares = new HashMap<>();
        for (Tile tile : placed) {
            int x = tile.position % TileAllocator.UNITS >> level;
            int y = tile.position / TileAllocator.UNITS >> level;
            squares.computeIfAbsent(x + y * TileAllocator.UNITS, key -> new ArrayList<>()).add(tile);
        }
        List<Tile> best = null;
        float lowest = Float.POSITIVE_INFINITY;
        for (Map.Entry<Integer, List<Tile>> square : squares.entrySet()) {
            int position = square.getKey() << level;
            int area = square.getValue().size() << 2 * unitLevel;
            if (area + allocator.getFreeArea(position, level) == 1 << 2 * level) {
                float priority = 0f;
                for (Tile tile : square.getValue()) {
                    priority += tile.getPriority(frame);
                }
                if (priority < lowest) {
                    lowest = priority;
                    best = square.getValue();
                }
            }
        }
        if (best == null) {
            return false;
        }
        best.forEach(this::release);
        return true;
    }

    /** Removes all tiles of a map, for example because the light has moved. */
    void remove(LampShadowMap map) {
        Lamp lamp = lamps.remove(map);
        if (lamp != null) {
            for (Tile root : lamp.roots) {
                if (root != null) {
                    remove(root);
                }
            }
        }
    }

    private void remove(Tile tile) {
        release(tile);
        if (tile.children != null) {
            for (Tile child : tile.children) {
                if (child != null) {
                    remove(child);
                }
            }
        }
    }

    /**
     * Returns the number of the place in the texture plus 1, or 0 if shaders can't read it.
     * The fraction tells how much of the resolution they should use.
     */
    private float getPlace(Tile tile) {
        if (tile == null || !tile.valid) {
            return 0;
        }
        return (tile.position % TileAllocator.UNITS >> unitLevel)
                + (tile.position / TileAllocator.UNITS >> unitLevel) * columns + 1 + tile.shownWeight * 0.99f;
    }

    /**
     * Writes for each tile which finer ones it has.
     */
    void updateTable() {
        for (Tile tile : placed) {
            int index = ((tile.position % TileAllocator.UNITS >> unitLevel)
                    + (tile.position / TileAllocator.UNITS >> unitLevel) * columns) * 4;
            for (int i = 0; i < 4; i++) {
                table[index + i] = tile.children == null ? 0f : getPlace(tile.children[i]);
            }
        }
    }

    /**
     * Returns the places of all tiles of a level.
     *
     * @return the places plus 1 or 0 by face, row and column, or null if there are none
     */
    float[] getRoots(LampShadowMap map, int level) {
        Lamp lamp = lamps.get(map);
        if (lamp == null) {
            return null;
        }
        Tile[] roots = lamp.roots;
        int count = map.placement.isCone() ? 1 : LampShadowMap.FACES;
        float[] places = new float[FastMath.toMultipleOf(count << 2 * level, 4)];
        boolean found = false;
        for (int i = 0; i < count; i++) {
            if (roots[i] != null) {
                found |= writePlaces(roots[i], level, places, i << 2 * level);
            }
        }
        return found ? places : null;
    }

    private boolean writePlaces(Tile tile, int level, float[] places, int start) {
        if (tile.level == level) {
            float place = getPlace(tile);
            places[start + (tile.y << level) + tile.x] = place;
            return place > 0;
        }
        boolean found = false;
        if (tile.children != null) {
            for (Tile child : tile.children) {
                if (child != null) {
                    found |= writePlaces(child, level, places, start);
                }
            }
        }
        return found;
    }
}
