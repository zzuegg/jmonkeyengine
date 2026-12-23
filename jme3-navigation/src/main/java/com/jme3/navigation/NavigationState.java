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

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingVolume;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.recast4j.detour.MeshData;

/**
 * Keeps a navigation mesh up to date while the world changes: obstacles move, parts of the level
 * appear and disappear, and endless terrain streams in around the characters.
 *
 * <pre>
 * NavigationState navigation = new NavigationState(new NavMeshSettings());
 * navigation.addScene(level);
 * navigation.addObstacle(crate); // may be moved at any time
 * stateManager.attach(navigation);
 *
 * NavPath path = navigation.getNavMesh().findPath(start, goal);
 * </pre>
 *
 * <p>The navigation mesh consists of square tiles. Background threads build those that changed,
 * and the application's thread only puts the results into the navigation mesh. So changes take
 * effect some frames later. {@link #finishUpdates()} waits for them, for example behind a loading
 * screen.
 *
 * <p>Obstacles are for things that stand still most of the time. Characters that move all the time
 * should avoid each other instead.
 *
 * <p>All methods must be called on the thread that updates the scene. Without an application, for
 * example on a server, call {@link #update(float)} regularly and {@link #stop()} at the end.
 */
public class NavigationState extends BaseAppState {

    private static final Logger logger = Logger.getLogger(NavigationState.class.getName());
    /** An obstacle that moves all the time is looked at in this interval, in seconds. */
    private static final float OBSTACLE_INTERVAL = 0.1f;
    /** How long putting tiles into the navigation mesh may take in each frame. */
    private static final long NANOS_PER_FRAME = 1_000_000L;

    /**
     * A tile that exists or should exist.
     */
    private static final class Tile {
        final int x;
        final int z;
        /** Whether something changed since the last time that building it began. */
        boolean dirty = true;
        boolean building;
        /** Whether it was in the navigation mesh once. */
        boolean built;
        float priority;

        Tile(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    /**
     * A tile that a background thread has finished.
     */
    private static final class BuiltTile {
        final Tile tile;
        final MeshData data;
        final boolean failed;

        BuiltTile(Tile tile, MeshData data, boolean failed) {
            this.tile = tile;
            this.data = data;
            this.failed = failed;
        }
    }

    /**
     * Something that is watched for movements.
     */
    private static final class Obstacle {
        final Spatial spatial;
        final Map<Mesh, SceneSource.LocalMesh> meshes = new IdentityHashMap<>();
        final Vector3f center = new Vector3f();
        final Vector3f extent = new Vector3f();
        final Quaternion rotation = new Quaternion();
        SceneSource source;
        float age;

        Obstacle(Spatial spatial) {
            this.spatial = spatial;
            remember();
            source = new SceneSource(spatial, meshes);
        }

        void remember() {
            readBounds(spatial, center, extent);
            rotation.set(spatial.getWorldRotation());
        }

        boolean hasMoved(float tolerance) {
            Vector3f newCenter = new Vector3f();
            Vector3f newExtent = new Vector3f();
            readBounds(spatial, newCenter, newExtent);
            return newCenter.distance(center) > tolerance || newExtent.distance(extent) > tolerance
                    || getAngle(rotation, spatial.getWorldRotation()) * extent.length() > tolerance;
        }

        /** The angle between two rotations. It is exact for small ones, unlike an arc cosine. */
        private static float getAngle(Quaternion a, Quaternion b) {
            float sign = a.dot(b) < 0f ? -1f : 1f;
            float x = a.getX() - sign * b.getX();
            float y = a.getY() - sign * b.getY();
            float z = a.getZ() - sign * b.getZ();
            float w = a.getW() - sign * b.getW();
            return 4f * FastMath.asin(FastMath.sqrt(x * x + y * y + z * z + w * w) / 2f);
        }

        private static void readBounds(Spatial spatial, Vector3f center, Vector3f extent) {
            BoundingVolume bounds = spatial.getWorldBound();
            if (bounds == null) {
                center.set(spatial.getWorldTranslation());
                extent.set(0f, 0f, 0f);
                return;
            }
            BoundingBox box = new BoundingBox();
            box.setCenter(bounds.getCenter());
            box.mergeLocal(bounds);
            center.set(box.getCenter());
            box.getExtent(extent);
        }
    }

    private final NavMeshSettings settings;
    private final NavMesh navMesh;
    private final TileBuilder builder;
    private final float tileSize;
    /** Never modified, only replaced, because the background threads use them. */
    private List<NavMeshSource> sources = List.of();
    private List<NavVolume> volumes = List.of();
    private final Map<Spatial, SceneSource> scenes = new IdentityHashMap<>();
    private final Map<Spatial, Obstacle> obstacles = new IdentityHashMap<>();
    private final Map<Long, Tile> tiles = new HashMap<>();
    private final ConcurrentLinkedQueue<BuiltTile> results = new ConcurrentLinkedQueue<>();
    private int numDirty;
    private int numBuilding;

    private float range = Float.POSITIVE_INFINITY;
    private final List<Spatial> centers = new ArrayList<>();
    private List<Vector3f> lastCenters = List.of();
    private boolean rangeChanged = true;
    private boolean fullWarning;

    private Executor executor;
    private ExecutorService ownExecutor;
    private int numThreads;

    /**
     * Creates a state with an empty navigation mesh.
     *
     * @param settings who the navigation mesh is for (not null, unaffected)
     */
    public NavigationState(NavMeshSettings settings) {
        this(new NavMesh(settings));
    }

    /**
     * Creates a state that continues with a navigation mesh that was built before, for example one
     * that was loaded with the level. Only what changes from now on is built again.
     *
     * @param navMesh the navigation mesh to change (not null, alias created)
     * @param builtFrom the scenes that it was built from (not null). They are treated like those
     *     from {@link #addScene(Spatial)}.
     */
    public NavigationState(NavMesh navMesh, Spatial... builtFrom) {
        this.navMesh = navMesh;
        settings = navMesh.getSettings();
        builder = new TileBuilder(settings);
        tileSize = settings.getTileSize();
        navMesh.forEachTilePosition((x, z) -> {
            Tile tile = new Tile(x, z);
            tile.dirty = false;
            tile.built = true;
            tiles.put(key(x, z), tile);
        });
        for (Spatial scene : builtFrom) {
            SceneSource source = new SceneSource(scene);
            scenes.put(scene, source);
            sources = with(sources, source);
            if (source.getBounds() != null) {
                createTiles(source.getBounds(), false); // those without a place to walk
            }
        }
    }

    /**
     * Returns the navigation mesh, for finding paths and for adding links.
     *
     * @return the pre-existing instance, which stays the same (not null)
     */
    public NavMesh getNavMesh() {
        return navMesh;
    }

    // ---------------------------------------------------------------- what the world consists of

    /**
     * Adds a part of the level that doesn't move, as it is now. {@link NavMeshBuilder#addScene}
     * describes what counts. If it was added before, it is replaced by how it looks now, for
     * example after a {@link com.jme3.terrain.geomipmap.TerrainQuad} was edited.
     *
     * @param scene the scene (not null, alias created)
     */
    public void addScene(Spatial scene) {
        SceneSource source = new SceneSource(scene);
        removeScene(scene);
        scenes.put(scene, source);
        addSource(source);
    }

    /**
     * Removes a part of the level. It does nothing if the part wasn't added.
     *
     * @param scene the scene that was added
     */
    public void removeScene(Spatial scene) {
        SceneSource source = scenes.remove(scene);
        if (source != null) {
            removeSource(source);
        }
    }

    /**
     * Adds something that may move, turn or change its size, such as a door or a crate. It counts
     * until it is removed, also if it isn't attached to the scene. Characters can walk on it if it
     * is large and flat enough. Use {@link NavArea#set} to forbid that.
     *
     * <p>Don't add obstacles that are also below a scene that was added, or their old place would
     * stay blocked. Set {@link NavArea#IGNORED} for a part of a scene to keep it out, or attach
     * obstacles to a node of their own.
     *
     * @param obstacle the obstacle (not null, alias created)
     */
    public void addObstacle(Spatial obstacle) {
        removeObstacle(obstacle);
        Obstacle entry = new Obstacle(obstacle);
        obstacles.put(obstacle, entry);
        addSource(entry.source);
    }

    /**
     * Removes an obstacle. It does nothing if it wasn't added.
     *
     * @param obstacle the obstacle that was added
     */
    public void removeObstacle(Spatial obstacle) {
        Obstacle entry = obstacles.remove(obstacle);
        if (entry != null) {
            removeSource(entry.source);
        }
    }

    /**
     * Adds something that isn't in the scene graph.
     *
     * @param source the source to add (not null, alias created)
     */
    public void addSource(NavMeshSource source) {
        if (source == null) {
            throw new IllegalArgumentException("The source must not be null");
        }
        sources = with(sources, source);
        changed(source);
    }

    /**
     * Removes something that isn't in the scene graph. It does nothing if it wasn't added.
     *
     * @param source the source that was added
     */
    public void removeSource(NavMeshSource source) {
        if (sources.contains(source)) {
            sources = without(sources, source);
            changed(source);
        }
    }

    /**
     * Adds a part of space where the ground has another area. If volumes overlap, the one that was
     * added last wins.
     *
     * @param volume the volume to add (not null)
     */
    public void addVolume(NavVolume volume) {
        if (volume == null) {
            throw new IllegalArgumentException("The volume must not be null");
        }
        volumes = with(volumes, volume);
        markDirty(volume.getBounds());
    }

    /**
     * Removes a volume. It does nothing if it wasn't added.
     *
     * @param volume the volume that was added
     */
    public void removeVolume(NavVolume volume) {
        if (volumes.contains(volume)) {
            volumes = without(volumes, volume);
            markDirty(volume.getBounds());
        }
    }

    /**
     * Builds a part of the navigation mesh again. Call this after a
     * {@link com.jme3.terrain.streaming.StreamingTerrain} was edited, or if a
     * {@link NavMeshSource} has changed.
     *
     * @param region the part that changed in world space, of which only X and Z matter, or null
     *     for everything
     */
    public void invalidate(BoundingBox region) {
        for (NavMeshSource source : sources) {
            if (source instanceof SceneSource) {
                ((SceneSource) source).clearCache();
            }
        }
        markDirty(region);
    }

    private static <T> List<T> with(List<T> list, T item) {
        List<T> result = new ArrayList<>(list);
        result.add(item);
        return result;
    }

    private static <T> List<T> without(List<T> list, T item) {
        List<T> result = new ArrayList<>(list);
        result.remove(item);
        return result;
    }

    // ---------------------------------------------------------------- which part of it is needed

    /**
     * Sets how much of the world has a navigation mesh. An endless world needs a range.
     *
     * @param range how far it reaches around each center in world units, or infinity for
     *     everything (default). Tiles are removed a bit later than this, so that walking back and
     *     forth doesn't build them again and again.
     */
    public void setRange(float range) {
        if (!(range > 0f)) {
            throw new IllegalArgumentException("The range must be positive");
        }
        this.range = range;
        rangeChanged = true;
    }

    /**
     * Returns how much of the world has a navigation mesh.
     *
     * @return the distance from each center in world units, or infinity for everything
     */
    public float getRange() {
        return range;
    }

    /**
     * Adds something that the range is measured from, such as a player. What is close to a center
     * is also built first. Without any, the camera of the application is used.
     *
     * @param center the spatial (not null, alias created)
     */
    public void addCenter(Spatial center) {
        if (center == null) {
            throw new IllegalArgumentException("The center must not be null");
        }
        centers.add(center);
        rangeChanged = true;
    }

    /**
     * Removes a center. It does nothing if it wasn't added.
     *
     * @param center the spatial that was added
     */
    public void removeCenter(Spatial center) {
        rangeChanged |= centers.remove(center);
    }

    private List<Vector3f> getCenters() {
        List<Vector3f> result = new ArrayList<>(centers.size() + 1);
        for (Spatial center : centers) {
            result.add(center.getWorldTranslation().clone());
        }
        if (result.isEmpty() && getApplication() != null && getApplication().getCamera() != null) {
            result.add(getApplication().getCamera().getLocation().clone());
        }
        return result;
    }

    private static float getDistance(Tile tile, List<Vector3f> positions, float size) {
        return getDistance(tile.x, tile.z, positions, size);
    }

    /**
     * Returns the distance from a tile to the closest position, seen from above.
     */
    private static float getDistance(int tileX, int tileZ, List<Vector3f> positions, float size) {
        float best = Float.POSITIVE_INFINITY;
        for (Vector3f position : positions) {
            float x = Math.max(0f, Math.abs(position.x - (tileX + 0.5f) * size) - size / 2f);
            float z = Math.max(0f, Math.abs(position.z - (tileZ + 0.5f) * size) - size / 2f);
            best = Math.min(best, x * x + z * z);
        }
        return FastMath.sqrt(best);
    }

    private boolean haveCentersMoved(List<Vector3f> positions) {
        if (positions.size() != lastCenters.size()) {
            return true;
        }
        for (int i = 0; i < positions.size(); ++i) {
            if (positions.get(i).distance(lastCenters.get(i)) > tileSize / 4f) {
                return true;
            }
        }
        return false;
    }

    private void updateRange() {
        boolean everything = Float.isInfinite(range);
        List<Vector3f> positions = getCenters();
        if (!rangeChanged && (everything || !haveCentersMoved(positions))) {
            return;
        }
        rangeChanged = false;
        lastCenters = positions;
        if (everything) {
            for (NavMeshSource source : sources) {
                if (source.getBounds() == null) {
                    throw new IllegalStateException(
                            "The world is endless. Use setRange to choose a part of it.");
                }
                createTiles(source.getBounds(), true);
            }
            return;
        }

        for (Iterator<Tile> it = tiles.values().iterator(); it.hasNext();) {
            Tile tile = it.next();
            if (getDistance(tile, positions, tileSize) > range + tileSize) {
                it.remove();
                numDirty -= tile.dirty ? 1 : 0;
                if (tile.built) {
                    navMesh.setTile(tile.x, tile.z, null);
                }
            }
        }
        for (Vector3f position : positions) {
            int minX = (int) Math.floor((position.x - range) / tileSize);
            int minZ = (int) Math.floor((position.z - range) / tileSize);
            int maxX = (int) Math.floor((position.x + range) / tileSize);
            int maxZ = (int) Math.floor((position.z + range) / tileSize);
            checkSize((double) (maxX - (long) minX + 1) * (maxZ - (long) minZ + 1));
            for (int z = minZ; z <= maxZ; ++z) {
                for (int x = minX; x <= maxX; ++x) {
                    if (getDistance(x, z, List.of(position), tileSize) <= range) {
                        createTile(x, z, true);
                    }
                }
            }
        }
    }

    private void checkSize(double size) {
        if (!(size <= 1 << 22)) {
            throw new IllegalStateException(
                    "The world is too large for the size of the tiles: " + size + " tiles");
        }
    }

    private void createTiles(BoundingBox bounds, boolean dirty) {
        Vector3f min = bounds.getMin(null);
        Vector3f max = bounds.getMax(null);
        checkSize((Math.floor(max.x / tileSize) - Math.floor(min.x / tileSize) + 1.0)
                * (Math.floor(max.z / tileSize) - Math.floor(min.z / tileSize) + 1.0));
        for (int z = (int) Math.floor(min.z / tileSize); z <= Math.floor(max.z / tileSize); ++z) {
            for (int x = (int) Math.floor(min.x / tileSize); x <= Math.floor(max.x / tileSize);
                    ++x) {
                createTile(x, z, dirty);
            }
        }
    }

    private void createTile(int x, int z, boolean dirty) {
        Long key = key(x, z);
        if (!tiles.containsKey(key)) {
            Tile tile = new Tile(x, z);
            tile.dirty = dirty;
            tiles.put(key, tile);
            numDirty += dirty ? 1 : 0;
        }
    }

    private void changed(NavMeshSource source) {
        BoundingBox bounds = source.getBounds();
        if (Float.isInfinite(range)) {
            // Creating tiles waits until the next update, because the range may be set until then
            rangeChanged = true;
        }
        markDirty(bounds);
    }

    /**
     * Lets existing tiles be built again.
     *
     * @param bounds what has changed, or null for everything
     */
    private void markDirty(BoundingBox bounds) {
        if (bounds == null) {
            for (Tile tile : tiles.values()) {
                markDirty(tile);
            }
            return;
        }
        BoundingBox region = builder.getRegion(0, 0); // larger than the tile
        float border = region.getXExtent() - tileSize / 2f;
        double minX = Math.floor((bounds.getCenter().x - bounds.getXExtent() - border) / tileSize);
        double maxX = Math.floor((bounds.getCenter().x + bounds.getXExtent() + border) / tileSize);
        double minZ = Math.floor((bounds.getCenter().z - bounds.getZExtent() - border) / tileSize);
        double maxZ = Math.floor((bounds.getCenter().z + bounds.getZExtent() + border) / tileSize);
        if ((maxX - minX + 1.0) * (maxZ - minZ + 1.0) <= tiles.size()) {
            for (int z = (int) minZ; z <= maxZ; ++z) {
                for (int x = (int) minX; x <= maxX; ++x) {
                    markDirty(tiles.get(key(x, z)));
                }
            }
        } else {
            for (Tile tile : tiles.values()) {
                if (tile.x >= minX && tile.x <= maxX && tile.z >= minZ && tile.z <= maxZ) {
                    markDirty(tile);
                }
            }
        }
    }

    private void markDirty(Tile tile) {
        if (tile != null && !tile.dirty) {
            tile.dirty = true;
            ++numDirty;
        }
    }

    private static Long key(int x, int z) {
        return (long) x << 32 | z & 0xffffffffL;
    }

    // ---------------------------------------------------------------- building

    /**
     * Sets what builds the tiles. By default, the state has some threads of its own with low
     * priority. It takes effect when the state is attached the next time.
     *
     * @param executor the executor to use (alias created), or null for the default
     */
    public void setExecutor(Executor executor) {
        this.executor = executor;
    }

    /**
     * Returns how many tiles still have to be built, for example for a loading screen.
     *
     * @return the number of tiles, or 0 if the navigation mesh is up to date
     */
    public int getPendingTiles() {
        updateRange();
        return numDirty + numBuilding;
    }

    /**
     * Starts everything that waits for a free thread, and shows what is finished. An application
     * does that by itself.
     *
     * @param tpf the time since the last call in seconds
     */
    @Override
    public void update(float tpf) {
        watchObstacles(tpf, OBSTACLE_INTERVAL);
        updateRange();
        applyResults(NANOS_PER_FRAME);
        startBuilding();
    }

    /**
     * Waits until the navigation mesh is up to date.
     */
    public void finishUpdates() {
        watchObstacles(0f, 0f);
        updateRange();
        startBuilding();
        while (numBuilding > 0) {
            synchronized (results) {
                while (results.isEmpty()) {
                    try {
                        results.wait();
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
            applyResults(Long.MAX_VALUE);
            startBuilding();
        }
    }

    private void watchObstacles(float tpf, float interval) {
        for (Obstacle obstacle : obstacles.values()) {
            obstacle.age += tpf;
            if (obstacle.age >= interval && obstacle.hasMoved(settings.getCellSize() / 2f)) {
                obstacle.age = 0f;
                NavMeshSource old = obstacle.source;
                obstacle.remember();
                obstacle.source = new SceneSource(obstacle.spatial, obstacle.meshes);
                removeSource(old);
                addSource(obstacle.source);
            }
        }
    }

    private void applyResults(long nanos) {
        long start = System.nanoTime();
        BuiltTile result;
        while ((result = results.poll()) != null) {
            --numBuilding;
            Tile tile = result.tile;
            tile.building = false;
            if (tiles.get(key(tile.x, tile.z)) != tile || result.failed) {
                continue; // out of range meanwhile, or better the old one than none
            }
            if (navMesh.hasSpace(tile.x, tile.z)) {
                navMesh.setTile(tile.x, tile.z, result.data);
                tile.built = true;
            } else if (!fullWarning) {
                fullWarning = true;
                logger.log(Level.WARNING, "The navigation mesh is full, so parts of it are missing."
                        + " Raise NavMeshSettings.setMaxTiles, which is {0}, or use a shorter range.",
                        settings.getMaxTiles());
            }
            if (System.nanoTime() - start > nanos) {
                break;
            }
        }
    }

    private void startBuilding() {
        if (numDirty == 0) {
            return;
        }
        if (numThreads == 0) {
            start();
        }
        int free = numThreads * 4 - numBuilding;
        if (free <= 0) {
            return;
        }
        // The most important tiles, with the least important of them first
        PriorityQueue<Tile> next = new PriorityQueue<>(
                Comparator.comparingDouble((Tile tile) -> -tile.priority));
        List<Vector3f> positions = getCenters();
        for (Tile tile : tiles.values()) {
            if (tile.dirty && !tile.building) {
                tile.priority = positions.isEmpty() ? 0f : getDistance(tile, positions, tileSize);
                if (tile.built) {
                    // A wrong tile is worse than none
                    tile.priority *= 0.25f;
                }
                next.add(tile);
                if (next.size() > free) {
                    next.poll();
                }
            }
        }
        List<Tile> ordered = new ArrayList<>(next);
        ordered.sort(Comparator.comparingDouble(tile -> tile.priority));
        for (Tile tile : ordered) {
            build(tile);
        }
    }

    private void build(Tile tile) {
        tile.dirty = false;
        tile.building = true;
        --numDirty;
        ++numBuilding;
        List<NavMeshSource> currentSources = sources;
        List<NavVolume> currentVolumes = volumes;
        Runnable task = () -> {
            BuiltTile result = new BuiltTile(tile, null, true);
            try {
                result = new BuiltTile(tile, builder.build(tile.x, tile.z, currentSources,
                        currentVolumes), false);
            } catch (IOException | RuntimeException exception) {
                logger.log(Level.WARNING, "Could not build tile " + tile.x + ", " + tile.z
                        + " of the navigation mesh.", exception);
            } finally {
                synchronized (results) {
                    results.add(result);
                    results.notifyAll();
                }
            }
        };
        Executor target = executor != null ? executor : ownExecutor;
        target.execute(task);
    }

    private void start() {
        // One processor is left to the application
        numThreads = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() - 1));
        if (executor == null) {
            ownExecutor = Executors.newFixedThreadPool(numThreads, runnable -> {
                Thread thread = new Thread(runnable, "Navigation mesh");
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });
        }
    }

    /**
     * Stops the background threads. An application does that by itself when the state is
     * detached. They start again when they are needed.
     */
    public void stop() {
        numThreads = 0;
        if (ownExecutor != null) {
            ownExecutor.shutdown(); // finishes the tiles that it already has
            ownExecutor = null;
        }
    }

    @Override
    protected void initialize(Application app) {
        // threads start when there is something to do
    }

    @Override
    protected void cleanup(Application app) {
        stop();
    }

    @Override
    protected void onEnable() {
        // update() is called from now on
    }

    @Override
    protected void onDisable() {
        // Changes are collected until it is enabled again
    }
}
