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
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.OpaqueComparator;
import com.jme3.scene.Geometry;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Finer parts of the shadow maps of the sun, only where the screen shows something.
 * <p>
 * Each level is an endless grid of tiles, which stays in place in the world and has texels of
 * half the size of the next coarser one. A table for each level tells shaders where the tiles
 * around the camera are. Shaders fall back to coarser tiles and then to the cascades of
 * {@link CascadedSunShadows}, so tiles can be missing at any time.
 */
final class SunShadowTiles {

    /** Of the texture that all tiles share. */
    static final int MAP_SIZE = 4096;
    /** The size of a tile, and what the filter can reach outside of it. In texels. */
    private static final int SIZE = 128;
    private static final int BORDER = 11;
    private static final int INNER = SIZE - 2 * BORDER;
    private static final int COLUMNS = MAP_SIZE / SIZE;
    /** The texels of level 0 have a size of 2 to the power of this. */
    private static final int FINEST = -10;
    private static final int LEVELS = 16;
    /** How many tiles in a row the table of a level has. */
    private static final int WINDOW = 64;
    /** Shaders look for this many levels, for soft edges and where finer ones are missing. */
    private static final int CHAIN = 5;
    /** Tiles must be this much finer than the cascades. */
    private static final double MIN_GAIN = 1.3;

    /** Tiles stay for this many frames after a point has needed them. */
    private static final int KEPT_FRAMES = 70;
    /** All visible points of a still picture come within this many frames. */
    private static final int SEARCH_FRAMES = 20;
    /** Tiles are made this much before they are needed, and requested even earlier. */
    private static final float EARLY = 1.1f;
    private static final float REQUEST = 1.6f;
    /** Within this many frames, shaders start or stop to use a tile. */
    private static final int BLEND_FRAMES = 16;
    private static final int FADE_FRAMES = 10;
    /** A tile that changes in this many frames in a row is not worth keeping. */
    private static final int BUSY_FRAMES = 8;
    private static final int CALM_FRAMES = 40;
    /** How many tiles to render in a frame. */
    private static final int NEW_TILES = 48;
    private static final int OUTDATED_TILES = 96;
    private static final int BUSY_TILES = 32;
    /** The same when all of them are outdated at once, because the sun has turned. */
    private static final int TURNED_TILES = 256;
    /** A sun that turns twice within this many frames counts as moving. */
    private static final int STILL_FRAMES = 60;

    private static final class Tile {
        final int level;
        final long x;
        final long y;
        /** The place in the texture, or -1. */
        int place = -1;
        /** How many times too large the texels of the next coarser level are, at a detail of 1. */
        float ratio;
        long ratioFrame;
        long neededFrame;
        boolean outdated;
        /** From 0 to 1, how much of the resolution shaders use. */
        float weight;
        /** Whether something in it is different than in the last frame. */
        boolean changed;
        int changes;
        /** Whether something in it changes all the time. */
        boolean busy;
        /** Whether it is one of the few busy tiles that are rendered anyway. */
        boolean selected;
        boolean planned;

        Tile(int level, long x, long y) {
            this.level = level;
            this.x = x;
            this.y = y;
        }

        /** Tiles that are not needed any more go last. */
        float getPriority(long frame) {
            return frame - neededFrame > SEARCH_FRAMES ? ratio * 0.01f : ratio;
        }
    }

    /** An object that casts shadows, with its bounds as seen from the light. */
    private static final class Caster {
        double x;
        double y;
        double extentX;
        double extentY;
        long state;
        long seen;
    }

    /** For each level: where the camera is in its tile, and the place of this tile in the table. */
    final Vector4f[] data = new Vector4f[LEVELS + 1];
    final DataTexture table = new DataTexture(Format.R32F, 1, WINDOW);
    Texture texture;

    private final Map<Long, Tile> tiles = new HashMap<>();
    private final List<Tile> placed = new ArrayList<>();
    private final int[] freePlaces = new int[COLUMNS * COLUMNS];
    private int freeCount;
    private final Map<Geometry, Caster> casters = new IdentityHashMap<>();
    /** The last visible points, to look again when the sun has turned. */
    private final Vector3f[][] points = new Vector3f[SEARCH_FRAMES][VisiblePoints.COLUMNS * VisiblePoints.ROWS];
    private final int[] pointCounts = new int[SEARCH_FRAMES];
    private int nextPoints;
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f();
    private final Vector3f direction = new Vector3f();
    private final Vector3f location = new Vector3f();
    private final double[] cameraX = new double[LEVELS];
    private final double[] cameraY = new double[LEVELS];
    private final Camera camera = new Camera(1, 1);
    private final GeometryList tileCasters = new GeometryList(new OpaqueComparator());
    private final float[] lastTable = new float[WINDOW * WINDOW * LEVELS];
    private float[] ratios = new float[256];
    private double nearDepth;
    private double farDepth;
    private float detail = 1f;
    private float pixelSlope;
    private float pixelSize;
    private float distance;
    private ShadowCascades cascades;
    private long frame;
    private long turnedFrame = -STILL_FRAMES;
    private boolean moving;
    private boolean uploaded;
    private int planned;

    SunShadowTiles() {
        for (int i = 0; i < data.length; i++) {
            data[i] = new Vector4f();
        }
        table.reserve(lastTable.length);
        camera.setParallelProjection(true);
        camera.resize(MAP_SIZE, MAP_SIZE, false);
        clear();
    }

    /** Returns how many tiles have to be rendered in this frame. */
    int getPlannedCount() {
        return planned;
    }

    int getPlacedCount() {
        return placed.size();
    }

    private static double getTexelSize(int level) {
        return Math.scalb(1.0, level + FINEST);
    }

    /** Removes all tiles. */
    private void clear() {
        tiles.clear();
        placed.clear();
        freeCount = freePlaces.length;
        for (int i = 0; i < freeCount; i++) {
            freePlaces[i] = freeCount - 1 - i;
        }
        planned = 0;
    }

    /** Forgets everything, for example while the light is off. */
    void reset() {
        clear();
        casters.clear();
        Arrays.fill(pointCounts, 0);
    }

    /**
     * Starts a frame.
     *
     * @param view the camera
     * @param pixelSlope the size of a pixel at a distance of 1, without pixelSize
     * @param pixelSize the size of a pixel at any distance, for parallel cameras
     * @param distance where shadows end
     */
    void beginFrame(Camera view, ShadowCascades cascades, float pixelSlope, float pixelSize, float distance) {
        frame++;
        this.cascades = cascades;
        this.pixelSlope = pixelSlope;
        this.pixelSize = pixelSize;
        this.distance = distance;
        location.set(view.getLocation());
        if (texture != null && texture.getImage().getId() == -1) {
            // It has lost its contents after a display restart.
            texture = null;
        }
        if (planned > 0) {
            // The last pass did not run.
            clear();
        }
        boolean turned = !cascades.right.equals(right) || !cascades.direction.equals(direction);
        if (turned) {
            moving = frame - turnedFrame < STILL_FRAMES;
            turnedFrame = frame;
            right.set(cascades.right);
            up.set(cascades.up);
            direction.set(cascades.direction);
            // The grid turns around the origin, so all tiles are in other places.
            clear();
            casters.clear();
        } else if (frame - turnedFrame >= STILL_FRAMES) {
            moving = false;
        }
        for (int i = 0; i < LEVELS; i++) {
            double size = getTexelSize(i) * INNER;
            double x = ShadowCascades.dot(right, location.x, location.y, location.z) / size;
            double y = ShadowCascades.dot(up, location.x, location.y, location.z) / size;
            cameraX[i] = Math.floor(x);
            cameraY[i] = Math.floor(y);
            data[i].set((float) (x - cameraX[i]), (float) (y - cameraY[i]),
                    Math.floorMod((long) cameraX[i], WINDOW), Math.floorMod((long) cameraY[i], WINDOW));
        }
        if (turned && !moving) {
            for (int i = 0; i < SEARCH_FRAMES; i++) {
                require(points[i], pointCounts[i]);
            }
        }
    }

    /** Requests the tiles that visible points need. */
    void require(VisiblePoints.Reader reader) {
        Vector3f[] store = points[nextPoints];
        int count = 0;
        for (int row = 0; row < VisiblePoints.ROWS; row++) {
            for (int column = 0; column < VisiblePoints.COLUMNS; column++) {
                if (store[count] == null) {
                    store[count] = new Vector3f();
                }
                if (reader.getPoint(column, row, store[count])) {
                    count++;
                }
            }
        }
        pointCounts[nextPoints] = count;
        nextPoints = (nextPoints + 1) % SEARCH_FRAMES;
        if (!moving) {
            require(store, count);
        }
    }

    private void require(Vector3f[] list, int count) {
        for (int i = 0; i < count; i++) {
            Vector3f point = list[i];
            float away = point.distance(location);
            if (away < distance) {
                require(ShadowCascades.dot(right, point.x, point.y, point.z),
                        ShadowCascades.dot(up, point.x, point.y, point.z), away * pixelSlope + pixelSize);
            }
        }
    }

    /**
     * Requests the tiles for a point.
     *
     * @param pixel the size of a pixel there
     */
    private void require(double x, double y, float pixel) {
        double coarsest = getCascadeTexelSize(x, y) / MIN_GAIN;
        int first = getLevel(pixel / (detail * REQUEST));
        // One more, because the first one can be there only in case it is needed soon.
        for (int level = first; level <= first + CHAIN && level < LEVELS; level++) {
            double texelSize = getTexelSize(level);
            if (texelSize > coarsest) {
                return;
            }
            long tileX = (long) Math.floor(x / (texelSize * INNER));
            long tileY = (long) Math.floor(y / (texelSize * INNER));
            if (!isInWindow(level, tileX, tileY)) {
                continue;
            }
            long key = (tileX & 0xfffffffL) << 32 | (tileY & 0xfffffffL) << 4 | level;
            Tile tile = tiles.get(key);
            if (tile == null) {
                tile = new Tile(level, tileX, tileY);
                tiles.put(key, tile);
            }
            tile.neededFrame = frame;
            float ratio = (float) (2.0 * texelSize / pixel);
            if (ratio >= tile.ratio || frame - tile.ratioFrame > SEARCH_FRAMES) {
                tile.ratio = ratio;
                tile.ratioFrame = frame;
            }
        }
    }

    /** Returns the coarsest level whose texels are not larger than a pixel. */
    private static int getLevel(double pixel) {
        return Math.max(0, Math.min(Math.getExponent(pixel) - FINEST, LEVELS - 1));
    }

    /** Returns the size of the texels that a point has without tiles. */
    private double getCascadeTexelSize(double x, double y) {
        for (int i = 0; i < cascades.count; i++) {
            double fromCenter = Math.max(Math.abs(x - cascades.centerX[i]), Math.abs(y - cascades.centerY[i]));
            if (fromCenter < cascades.halfSize[i]) {
                return cascades.texelSize[i];
            }
        }
        return 0.0;
    }

    private boolean isInWindow(int level, long x, long y) {
        return Math.max(Math.abs(x - cameraX[level]), Math.abs(y - cameraY[level])) < WINDOW / 2;
    }

    /**
     * Tells what an object looks like in this frame. All objects that can cast shadows must be
     * told in each frame, between {@link #beginFrame} and {@link #endFrame}.
     *
     * @param x the center of the bounds as seen from the light
     * @param state a different number for each object and each of its states
     */
    void addCaster(Geometry geometry, double x, double y, double extentX, double extentY, long state) {
        if (moving) {
            return;
        }
        Caster caster = casters.get(geometry);
        boolean isNew = caster == null;
        if (isNew) {
            caster = new Caster();
            casters.put(geometry, caster);
        } else if (caster.state != state) {
            markChanged(caster);
        }
        caster.seen = frame;
        if (isNew || caster.state != state) {
            caster.x = x;
            caster.y = y;
            caster.extentX = extentX;
            caster.extentY = extentY;
            caster.state = state;
            markChanged(caster);
        }
    }

    private void markChanged(Caster caster) {
        for (int i = 0; i < placed.size(); i++) {
            Tile tile = placed.get(i);
            tile.changed |= touches(caster, tile);
        }
    }

    private static boolean touches(Caster caster, Tile tile) {
        double texelSize = getTexelSize(tile.level);
        double half = texelSize * SIZE / 2.0;
        return Math.abs(caster.x - (tile.x + 0.5) * texelSize * INNER) < half + caster.extentX
                && Math.abs(caster.y - (tile.y + 0.5) * texelSize * INNER) < half + caster.extentY;
    }

    /** Decides what to render, after all objects are known. */
    void endFrame() {
        casters.values().removeIf(caster -> {
            if (caster.seen == frame) {
                return false;
            }
            markChanged(caster);
            return true;
        });
        if (moving) {
            clear();
            updateTable();
            return;
        }
        updateDepthRange();
        forgetUnneeded();
        updateDetail();
        boolean turned = turnedFrame == frame;
        selectBusy();
        List<Tile> outdated = new ArrayList<>();
        for (Tile tile : placed) {
            tile.outdated |= tile.changed;
            tile.changed = false;
            if (tile.outdated) {
                outdated.add(tile);
            }
        }
        sort(outdated);
        for (int i = 0; i < outdated.size(); i++) {
            if (i < OUTDATED_TILES) {
                plan(outdated.get(i));
            } else {
                // It blends in again later.
                outdated.get(i).weight = 0f;
            }
        }
        placeMissing(turned ? TURNED_TILES : NEW_TILES, turned ? 1f : 1f / BLEND_FRAMES);
        updateTable();
    }

    /** Depths have a wide range that is kept, because all tiles have to be rendered again after a change. */
    private void updateDepthRange() {
        double length = cascades.farDepth - cascades.nearDepth;
        if (cascades.nearDepth < nearDepth || cascades.farDepth > farDepth || farDepth - nearDepth > length * 4.0) {
            nearDepth = cascades.nearDepth - length * 0.5;
            farDepth = cascades.farDepth + length * 0.5;
            for (Tile tile : placed) {
                tile.outdated = true;
            }
        }
    }

    private void forgetUnneeded() {
        tiles.values().removeIf(tile -> {
            if (frame - tile.neededFrame <= KEPT_FRAMES && isInWindow(tile.level, tile.x, tile.y)) {
                return false;
            }
            if (tile.place >= 0) {
                release(tile);
            }
            return true;
        });
    }

    /** Lowers the resolution until all needed tiles fit into the texture. */
    private void updateDetail() {
        int count = 0;
        if (ratios.length < tiles.size()) {
            ratios = new float[tiles.size() * 2];
        }
        for (Tile tile : tiles.values()) {
            if (frame - tile.neededFrame <= SEARCH_FRAMES) {
                ratios[count++] = tile.ratio;
            }
        }
        int space = freePlaces.length * 9 / 10;
        float fitting = 1f;
        if (count > space) {
            Arrays.sort(ratios, 0, count);
            fitting = Math.min(1f, 1f / (ratios[count - space - 1] * EARLY));
        }
        // Changes slowly, so that nobody sees it.
        detail = placed.isEmpty() ? fitting : FastMath.clamp(fitting, detail * 0.96f, detail * 1.01f);
    }

    /** Decides which of the tiles that change all the time stay, and blends tiles in and out. */
    private void selectBusy() {
        List<Tile> candidates = new ArrayList<>();
        for (Tile tile : placed) {
            tile.changes = tile.changed ? Math.min(tile.changes + CALM_FRAMES / BUSY_FRAMES, CALM_FRAMES)
                    : Math.max(tile.changes - 1, 0);
            tile.busy = tile.changes == CALM_FRAMES || tile.busy && tile.changes > 0;
            if (tile.busy) {
                candidates.add(tile);
            } else {
                tile.selected = false;
            }
        }
        // The factor keeps tiles from taking turns.
        candidates.sort(Comparator.comparingDouble(tile -> -tile.getPriority(frame) * (tile.selected ? 1.5f : 1f)));
        for (int i = 0; i < candidates.size(); i++) {
            candidates.get(i).selected = i < BUSY_TILES;
        }
        for (int i = placed.size() - 1; i >= 0; i--) {
            Tile tile = placed.get(i);
            if (!tile.busy || tile.selected) {
                tile.weight = Math.min(1f, tile.weight + 1f / BLEND_FRAMES);
            } else {
                tile.weight = Math.max(0f, tile.weight - 1f / FADE_FRAMES);
                if (tile.weight == 0f) {
                    release(tile);
                }
            }
        }
    }

    private void sort(List<Tile> list) {
        list.sort(Comparator.comparingDouble(tile -> -tile.getPriority(frame)));
    }

    private void plan(Tile tile) {
        tile.outdated = false;
        tile.planned = true;
        planned++;
    }

    private void release(Tile tile) {
        freePlaces[freeCount++] = tile.place;
        tile.place = -1;
        tile.weight = 0f;
        tile.outdated = false;
        placed.remove(tile);
    }

    /** Finds places for the most important tiles that have none yet. */
    private void placeMissing(int limit, float weight) {
        List<Tile> missing = new ArrayList<>();
        for (Tile tile : tiles.values()) {
            if (tile.place < 0) {
                if (tile.changes > 0) {
                    // Without a place nobody sees its changes, so this is only a pause.
                    tile.changes--;
                    tile.busy &= tile.changes > 0;
                }
                if (!tile.busy && tile.ratio * detail * EARLY > 1f && frame - tile.neededFrame <= SEARCH_FRAMES) {
                    missing.add(tile);
                }
            }
        }
        if (missing.isEmpty()) {
            return;
        }
        sort(missing);
        List<Tile> leastImportant = null;
        for (int i = 0; i < missing.size() && i < limit; i++) {
            Tile tile = missing.get(i);
            if (freeCount == 0) {
                if (leastImportant == null) {
                    leastImportant = new ArrayList<>(placed);
                    sort(leastImportant);
                }
                Tile last = leastImportant.isEmpty() ? null : leastImportant.remove(leastImportant.size() - 1);
                // The difference keeps two tiles from taking turns.
                if (last == null || last.planned || last.getPriority(frame) > tile.ratio * 0.8f) {
                    return;
                }
                release(last);
            }
            tile.place = freePlaces[--freeCount];
            tile.weight = weight;
            placed.add(tile);
            plan(tile);
        }
    }

    /** Describes the tiles for shaders. */
    private void updateTable() {
        Arrays.fill(table.data, 0f);
        for (Tile tile : placed) {
            if (tile.weight > 0f) {
                int column = Math.floorMod(tile.x, WINDOW);
                int row = Math.floorMod(tile.y, WINDOW) + tile.level * WINDOW;
                // The fraction is the weight.
                table.data[column + row * WINDOW] = tile.place + 1f + tile.weight * 0.99f;
            }
        }
        if (!uploaded || !Arrays.equals(table.data, lastTable)) {
            table.upload(lastTable.length);
            System.arraycopy(table.data, 0, lastTable, 0, lastTable.length);
            uploaded = true;
        }
        double depthScale = 1.0 / Math.max(farDepth - nearDepth, 1e-6);
        double depth = ShadowCascades.dot(direction, location.x, location.y, location.z);
        data[LEVELS].set(placed.isEmpty() ? 0f : 1f / detail, (float) ((depth - nearDepth) * depthScale),
                (float) depthScale, (float) ((farDepth - nearDepth) * 1.2e-7));
    }

    /** Renders the tiles that are outdated. */
    void render(Texture target, ShadowCasterRenderer renderer) {
        boolean isNew = texture != target;
        texture = target;
        for (Tile tile : placed) {
            if (tile.planned || isNew) {
                tileCasters.clear();
                for (Map.Entry<Geometry, Caster> entry : casters.entrySet()) {
                    Caster caster = entry.getValue();
                    // Something smaller than half a texel only causes flicker.
                    if (Math.max(caster.extentX, caster.extentY) >= getTexelSize(tile.level) * 0.25
                            && touches(caster, tile)) {
                        tileCasters.add(entry.getKey());
                    }
                }
                setCamera(tile);
                renderer.render(camera, tileCasters, null);
                tile.planned = false;
            }
        }
        tileCasters.clear();
        planned = 0;
    }

    private void setCamera(Tile tile) {
        double texelSize = getTexelSize(tile.level);
        double x = (tile.x + 0.5) * texelSize * INNER;
        double y = (tile.y + 0.5) * texelSize * INNER;
        float left = (float) (tile.place % COLUMNS) / COLUMNS;
        float bottom = (float) (tile.place / COLUMNS) / COLUMNS;
        camera.setViewPort(left, left + 1f / COLUMNS, bottom, bottom + 1f / COLUMNS);
        float half = (float) (texelSize * SIZE / 2.0);
        camera.setFrustum(0f, (float) (farDepth - nearDepth), -half, half, half, -half);
        camera.setRotation(cascades.cameras[0].getRotation());
        camera.setLocation(new Vector3f(
                (float) (right.x * x + up.x * y + direction.x * nearDepth),
                (float) (right.y * x + up.y * y + direction.y * nearDepth),
                (float) (right.z * x + up.z * y + direction.z * nearDepth)));
    }

    void dispose() {
        table.dispose();
    }
}
