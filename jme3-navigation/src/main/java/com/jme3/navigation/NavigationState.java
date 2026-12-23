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
import com.jme3.bounding.BoundingSphere;
import com.jme3.bounding.BoundingVolume;
import com.jme3.math.FastMath;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import java.io.IOException;
import java.nio.Buffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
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
 * should have a {@link NavAgent} instead, which lets them walk and avoid each other.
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
    /** Waiting for a second counts as much as being this much closer to a center. */
    private static final float DISTANCE_PER_SECOND = 20f;
    /** How often to build a tile again if it failed. */
    private static final int MAX_RETRIES = 5;

    /**
     * A tile that exists or should exist.
     */
    private static final class Tile {
        final int x;
        final int z;
        boolean building;
        /** Whether the navigation mesh has a version of it, maybe an old one. */
        boolean built;
        int failures;
        /** When building it began the last time, or when it was created. */
        double buildTime;
        /** When to try again after a failure. */
        double retryTime;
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
        List<Shape> shapes;
        SceneSource source;
        float age;

        Obstacle(Spatial spatial) {
            this.spatial = spatial;
            shapes = getShapes();
            source = new SceneSource(spatial, meshes);
        }

        List<Shape> getShapes() {
            List<Shape> result = new ArrayList<>();
            spatial.depthFirstTraversal(new SceneGraphVisitorAdapter() {
                @Override
                public void visit(Geometry geometry) {
                    if (geometry.getMesh() != null) {
                        result.add(new Shape(geometry));
                    }
                }
            });
            return result;
        }

        /**
         * Reads the obstacle again if it has changed.
         *
         * @return true if it has changed
         */
        boolean update(float tolerance) {
            List<Shape> newShapes = getShapes();
            boolean sameMeshes = newShapes.size() == shapes.size();
            boolean samePlace = true;
            for (int i = 0; i < shapes.size() && sameMeshes; ++i) {
                sameMeshes = newShapes.get(i).hasSameMesh(shapes.get(i));
                samePlace &= newShapes.get(i).isClose(shapes.get(i), tolerance);
            }
            if (sameMeshes && samePlace) {
                return false;
            }
            if (!sameMeshes) {
                meshes.clear();
            }
            shapes = newShapes;
            source = new SceneSource(spatial, meshes);
            return true;
        }
    }

    /**
     * What is remembered of a geometry to find out whether it has changed.
     */
    private static final class Shape {
        final Mesh mesh;
        final Buffer positions;
        final Integer area;
        final Vector3f center = new Vector3f();
        final Vector3f extent = new Vector3f();
        /** Four corners of the bounds in world space, which no movement leaves in place. */
        final Vector3f[] corners = new Vector3f[4];

        Shape(Geometry geometry) {
            mesh = geometry.getMesh();
            VertexBuffer buffer = mesh.getBuffer(VertexBuffer.Type.Position);
            positions = buffer == null ? null : buffer.getData();
            area = NavArea.get(geometry);
            BoundingVolume bounds = mesh.getBound();
            if (bounds instanceof BoundingBox) {
                center.set(bounds.getCenter());
                ((BoundingBox) bounds).getExtent(extent);
            } else if (bounds instanceof BoundingSphere) {
                float radius = ((BoundingSphere) bounds).getRadius();
                center.set(bounds.getCenter());
                extent.set(radius, radius, radius);
            }
            Transform transform = geometry.getWorldTransform();
            for (int i = 0; i < corners.length; ++i) {
                corners[i] = transform.transformVector(new Vector3f(
                        center.x + (i == 1 ? -extent.x : extent.x),
                        center.y + (i == 2 ? -extent.y : extent.y),
                        center.z + (i == 3 ? -extent.z : extent.z)), null);
            }
        }

        boolean hasSameMesh(Shape other) {
            return mesh == other.mesh && positions == other.positions
                    && center.equals(other.center) && extent.equals(other.extent)
                    && Objects.equals(area, other.area);
        }

        boolean isClose(Shape other, float tolerance) {
            for (int i = 0; i < corners.length; ++i) {
                if (corners[i].distance(other.corners[i]) > tolerance) {
                    return false;
                }
            }
            return true;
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
    /** The tiles that changed since the last time that building them began. */
    private final Set<Tile> dirtyTiles = new LinkedHashSet<>();
    private final List<Tile> failedTiles = new ArrayList<>();
    /** Tiles for which there was no space. */
    private final List<Tile> missingTiles = new ArrayList<>();
    /** Tiles that are out of range and still have to be removed. */
    private final ArrayDeque<Tile> obsoleteTiles = new ArrayDeque<>();
    /** Sources for which there may be no tiles yet. */
    private final List<NavMeshSource> newSources = new ArrayList<>();
    private int numBuilding;
    private double time;
    private final Crowd crowd;

    private float range = Float.POSITIVE_INFINITY;
    private final List<Spatial> centers = new ArrayList<>();
    private List<Vector3f> lastCenters = List.of();
    private boolean rangeChanged = true;
    private boolean waitingForCenter;
    private boolean fullWarning;

    private Executor executor;
    /** What is used until the next stop. */
    private Executor currentExecutor;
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
     * that was loaded with the level. Only what
     * changes from now on, and tiles that it doesn't have, are built.
     *
     * @param navMesh the navigation mesh to change (not null, alias created)
     * @param builtFrom the scenes that it was built from (not null). They are treated like those
     *     from {@link #addScene(Spatial)}. If it was also built from volumes or sources, add those
     *     again.
     */
    public NavigationState(NavMesh navMesh, Spatial... builtFrom) {
        this.navMesh = navMesh;
        settings = navMesh.getSettings();
        builder = new TileBuilder(settings);
        crowd = new Crowd(navMesh);
        tileSize = settings.getTileSize();
        navMesh.forEachTilePosition((x, z) -> {
            Tile tile = new Tile(x, z);
            tile.built = true;
            tiles.put(key(x, z), tile);
        });
        for (Spatial scene : builtFrom) {
            SceneSource source = new SceneSource(scene);
            scenes.put(scene, source);
            sources = with(sources, source);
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
     * Adds something that may move, turn or change its size, such as a door or a crate, or a node
     * with parts that do. It counts until it is removed, also if it isn't attached to the scene.
     * If you change the vertices of a mesh in place, add the obstacle again. Characters can walk on it if it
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
     * is also built first. Without any, the camera of the application is used, as soon as the
     * state is initialized. That happens in the first frame after it was attached.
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
        waitingForCenter = false;
        if (Float.isInfinite(range)) {
            if (rangeChanged) {
                newSources.clear();
                newSources.addAll(sources);
            }
            for (NavMeshSource source : newSources) {
                if (source.getBounds() == null) {
                    throw new IllegalStateException(
                            "The world is endless. Use setRange to choose a part of it.");
                }
                createTiles(source.getBounds());
            }
            newSources.clear();
            rangeChanged = false;
            return;
        }

        newSources.clear();
        List<Vector3f> positions = getCenters();
        if (positions.isEmpty()) {
            waitingForCenter = true; // keeps what there is
            return;
        }
        if (!rangeChanged && !haveCentersMoved(positions)) {
            return;
        }
        rangeChanged = false;
        lastCenters = positions;
        for (Iterator<Tile> it = tiles.values().iterator(); it.hasNext();) {
            Tile tile = it.next();
            if (getDistance(tile, positions, tileSize) > range + tileSize) {
                it.remove();
                dirtyTiles.remove(tile);
                if (tile.built) {
                    obsoleteTiles.add(tile);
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
                        createTile(x, z);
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

    private void createTiles(BoundingBox bounds) {
        Vector3f min = bounds.getMin(null);
        Vector3f max = bounds.getMax(null);
        checkSize((Math.floor(max.x / tileSize) - Math.floor(min.x / tileSize) + 1.0)
                * (Math.floor(max.z / tileSize) - Math.floor(min.z / tileSize) + 1.0));
        for (int z = (int) Math.floor(min.z / tileSize); z <= Math.floor(max.z / tileSize); ++z) {
            for (int x = (int) Math.floor(min.x / tileSize); x <= Math.floor(max.x / tileSize);
                    ++x) {
                createTile(x, z);
            }
        }
    }

    private void createTile(int x, int z) {
        Long key = key(x, z);
        if (!tiles.containsKey(key)) {
            Tile tile = new Tile(x, z);
            tile.buildTime = time;
            tiles.put(key, tile);
            dirtyTiles.add(tile);
        }
    }

    private void changed(NavMeshSource source) {
        if (sources.contains(source)) {
            // Creating tiles waits until the next update, because the range may be set until then
            newSources.add(source);
        } else {
            newSources.remove(source);
        }
        markDirty(source.getBounds());
    }

    /**
     * Lets existing tiles be built again.
     *
     * @param bounds what has changed, or null for everything
     */
    private void markDirty(BoundingBox bounds) {
        if (bounds == null) {
            dirtyTiles.addAll(tiles.values());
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
                    Tile tile = tiles.get(key(x, z));
                    if (tile != null) {
                        dirtyTiles.add(tile);
                    }
                }
            }
        } else {
            for (Tile tile : tiles.values()) {
                if (tile.x >= minX && tile.x <= maxX && tile.z >= minZ && tile.z <= maxZ) {
                    dirtyTiles.add(tile);
                }
            }
        }
    }

    private static Long key(int x, int z) {
        return (long) x << 32 | z & 0xffffffffL;
    }

    // ---------------------------------------------------------------- building

    /**
     * Sets what builds the tiles. By default, the state has some threads of its own with low
     * priority. Set it before the state is attached, or call {@link #stop()} to change it later.
     *
     * @param executor the executor to use (alias created), or null for the default. It must run
     *     everything that it accepts.
     */
    public void setExecutor(Executor executor) {
        this.executor = executor;
    }

    /**
     * Returns how many tiles still have to be built, for example for a loading screen. A tile for
     * which a source couldn't be read isn't counted. It is tried again some times later.
     *
     * @return the number of tiles, or 0 if there is nothing to wait for
     */
    public int getPendingTiles() {
        updateRange();
        return dirtyTiles.size() + numBuilding + (waitingForCenter ? 1 : 0);
    }

    /**
     * Starts everything that waits for a free thread, puts finished tiles into the navigation mesh
     * and moves all agents. An application does that by itself.
     *
     * @param tpf the time since the last call in seconds
     */
    @Override
    public void update(float tpf) {
        time += tpf;
        watchObstacles(tpf, OBSTACLE_INTERVAL);
        updateRange();
        retryFailedTiles();
        applyResults(NANOS_PER_FRAME);
        startBuilding(4);
        crowd.update(tpf, getApplication() == null ? null
                : getStateManager().getParallelExecutor());
    }

    Crowd getCrowd() {
        return crowd;
    }

    void join(CrowdMember member) {
        crowd.join(member);
    }

    float getAgentRadius() {
        return settings.getAgentRadius();
    }

    float getAgentHeight() {
        return settings.getAgentHeight();
    }

    /**
     * Waits until the navigation mesh is up to date.
     *
     * @throws IllegalStateException if there is a range, but neither a center nor a camera
     */
    public void finishUpdates() {
        watchObstacles(0f, 0f);
        updateRange();
        if (waitingForCenter) {
            throw new IllegalStateException("The range needs a center. Use addCenter, or wait for "
                    + "the first frame, so that the camera is known.");
        }
        applyResults(Long.MAX_VALUE);
        startBuilding(64);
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
            startBuilding(64);
        }
    }

    private void watchObstacles(float tpf, float interval) {
        for (Obstacle obstacle : obstacles.values()) {
            obstacle.age += tpf;
            if (obstacle.age >= interval) {
                obstacle.age = 0f;
                NavMeshSource old = obstacle.source;
                if (obstacle.update(settings.getCellSize() / 2f)) {
                    removeSource(old);
                    addSource(obstacle.source);
                }
            }
        }
    }

    private boolean isKnown(Tile tile) {
        return tiles.get(key(tile.x, tile.z)) == tile;
    }

    private void retryFailedTiles() {
        for (Iterator<Tile> it = failedTiles.iterator(); it.hasNext();) {
            Tile tile = it.next();
            if (time >= tile.retryTime) {
                it.remove();
                if (isKnown(tile)) {
                    dirtyTiles.add(tile);
                }
            }
        }
    }

    private void applyResults(long nanos) {
        long start = System.nanoTime();
        boolean removed = false;
        while (!obsoleteTiles.isEmpty() && System.nanoTime() - start <= nanos) {
            Tile tile = obsoleteTiles.poll();
            Tile successor = tiles.get(key(tile.x, tile.z));
            if (successor == null) {
                navMesh.setTile(tile.x, tile.z, null);
                removed = true;
            } else {
                successor.built = true; // came back into range before it was removed
            }
        }

        while (System.nanoTime() - start <= nanos) {
            BuiltTile result = results.poll();
            if (result == null) {
                break;
            }
            --numBuilding;
            Tile tile = result.tile;
            tile.building = false;
            if (!isKnown(tile)) {
                continue; // out of range meanwhile
            }
            if (result.failed) {
                // Better the old one than none
                if (++tile.failures <= MAX_RETRIES) {
                    tile.retryTime = time + (1 << tile.failures);
                    failedTiles.add(tile);
                }
                continue;
            }
            tile.failures = 0;
            if (result.data == null) {
                if (tile.built) {
                    navMesh.setTile(tile.x, tile.z, null);
                    tile.built = false;
                    removed = true;
                }
                forgetIfUnused(tile);
            } else if (navMesh.hasSpace(tile.x, tile.z)) {
                navMesh.setTile(tile.x, tile.z, result.data);
                tile.built = true;
            } else {
                missingTiles.add(tile);
                if (!fullWarning) {
                    fullWarning = true;
                    logger.log(Level.WARNING, "The navigation mesh is full, so parts of it are "
                            + "missing. Raise NavMeshSettings.setMaxTiles, which is {0}, or use a "
                            + "shorter range.", settings.getMaxTiles());
                }
            }
        }
        if (removed && !missingTiles.isEmpty()) {
            for (Tile tile : missingTiles) {
                if (isKnown(tile)) {
                    dirtyTiles.add(tile);
                }
            }
            missingTiles.clear();
        }
    }

    /**
     * Without a range, obstacles that travel far would leave more and more empty tiles behind.
     */
    private void forgetIfUnused(Tile tile) {
        if (Float.isInfinite(range) && !dirtyTiles.contains(tile)) {
            BoundingBox region = builder.getRegion(tile.x, tile.z);
            for (NavMeshSource source : sources) {
                BoundingBox bounds = source.getBounds();
                if (bounds == null || SceneSource.overlaps(region, bounds)) {
                    return;
                }
            }
            tiles.remove(key(tile.x, tile.z));
        }
    }

    /**
     * @param tilesPerThread how many tiles may wait for each thread
     */
    private void startBuilding(int tilesPerThread) {
        if (dirtyTiles.isEmpty()) {
            return;
        }
        if (currentExecutor == null) {
            start();
        }
        int free = numThreads * tilesPerThread - numBuilding;
        if (free <= 0) {
            return;
        }
        // The most important tiles, with the least important of them first
        PriorityQueue<Tile> next = new PriorityQueue<>(
                Comparator.comparingDouble((Tile tile) -> -tile.priority));
        List<Vector3f> positions = getCenters();
        for (Tile tile : dirtyTiles) {
            if (!tile.building) {
                tile.priority = positions.isEmpty() ? 0f : getDistance(tile, positions, tileSize);
                if (tile.built) {
                    // A wrong tile is worse than none
                    tile.priority *= 0.25f;
                }
                // Obstacles that always move close to a center must not hold up everything else
                tile.priority -= (float) (time - tile.buildTime) * DISTANCE_PER_SECOND;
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
        // Before the task starts, because some executors run it at once
        dirtyTiles.remove(tile);
        tile.building = true;
        tile.buildTime = time;
        ++numBuilding;
        try {
            currentExecutor.execute(task);
        } catch (RejectedExecutionException exception) {
            tile.building = false;
            --numBuilding;
            dirtyTiles.add(tile);
            throw exception;
        }
    }

    private void start() {
        // One processor is left to the application
        numThreads = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() - 1));
        currentExecutor = executor;
        if (executor == null) {
            ownExecutor = Executors.newFixedThreadPool(numThreads, runnable -> {
                Thread thread = new Thread(runnable, "Navigation mesh");
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });
            currentExecutor = ownExecutor;
        }
    }

    /**
     * Stops the background threads. An application does that by itself when the state is
     * detached. They start again when they are needed.
     */
    public void stop() {
        currentExecutor = null;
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
        crowd.pause();
    }
}
