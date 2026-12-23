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

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import org.recast4j.detour.ClosestPointOnPolyResult;
import org.recast4j.detour.FindNearestPolyResult;
import org.recast4j.detour.FindRandomPointResult;
import org.recast4j.detour.Link;
import org.recast4j.detour.MeshData;
import org.recast4j.detour.MeshHeader;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.NavMeshParams;
import org.recast4j.detour.NavMeshQuery;
import org.recast4j.detour.OffMeshConnection;
import org.recast4j.detour.Poly;
import org.recast4j.detour.PolyDetail;
import org.recast4j.detour.QueryFilter;
import org.recast4j.detour.RaycastHit;
import org.recast4j.detour.Result;
import org.recast4j.detour.StraightPathItem;
import org.recast4j.detour.Tupple2;
import org.recast4j.detour.io.MeshDataReader;
import org.recast4j.detour.io.MeshDataWriter;

/**
 * The part of a world where characters can walk, made of convex polygons. {@link NavMeshBuilder}
 * creates it.
 *
 * <p>All methods can be called from any thread, for example to look for many paths at once.
 */
public class NavMesh implements Savable {

    private static final NavFilter ALL = new NavFilter();
    private static final int NO_LINK = org.recast4j.detour.NavMesh.DT_NULL_LINK;

    /**
     * A link and how it is connected. It has a polygon in a tile of its own, on a layer above the
     * ground. So links can be added and removed without building the ground again, and may be
     * longer than a tile.
     */
    private static final class LinkEntry {
        final NavLink link;
        /** Also the layer of the tile, above the ground, which is layer 0. */
        final int id;
        boolean enabled = true;
        /** Null if the polygon doesn't exist yet. */
        MeshTile tile;
        /** The polygons that it connects, or 0 if it isn't connected. */
        long startRef;
        long endRef;
        MeshTile startTile;
        MeshTile endTile;

        LinkEntry(NavLink link, int id) {
            this.link = link;
            this.id = id;
        }
    }

    /**
     * The areas of the polygons of a tile, for choosing random points.
     */
    private static final class TileSurface {
        final float[] sizes;
        final float total;

        TileSurface(MeshData data) {
            sizes = new float[data.header.polyCount];
            float sum = 0f;
            for (int i = 0; i < sizes.length; ++i) {
                Poly polygon = data.polys[i];
                for (int k = 2; k < polygon.vertCount; ++k) {
                    sizes[i] += triangleSize(data, polygon, k);
                }
                sum += sizes[i];
            }
            total = sum;
        }

        /** The triangle of the first corner, corner k - 1 and corner k, seen from above. */
        static float triangleSize(MeshData data, Poly polygon, int k) {
            int a = polygon.verts[0] * 3;
            int b = polygon.verts[k - 1] * 3;
            int c = polygon.verts[k] * 3;
            float[] v = data.verts;
            return Math.abs((v[b] - v[a]) * (v[c + 2] - v[a + 2])
                    - (v[b + 2] - v[a + 2]) * (v[c] - v[a])) / 2f;
        }
    }

    /**
     * A query that also works for huge distances.
     */
    private static final class Query extends NavMeshQuery {
        Query(org.recast4j.detour.NavMesh mesh) {
            super(mesh);
        }

        @Override
        public List<MeshTile> queryTiles(float[] center, float[] halfExtents) {
            org.recast4j.detour.NavMesh mesh = getAttachedNavMesh();
            double columns = 2.0 * halfExtents[0] / mesh.getParams().tileWidth + 1.0;
            double rows = 2.0 * halfExtents[2] / mesh.getParams().tileHeight + 1.0;
            if (columns * rows <= mesh.getMaxTiles()) {
                return super.queryTiles(center, halfExtents);
            }
            // Fewer tiles than places where one could be
            List<MeshTile> result = new ArrayList<>();
            for (int i = 0; i < mesh.getMaxTiles(); ++i) {
                MeshTile tile = mesh.getTile(i);
                if (tile.data != null && tile.data.header != null
                        && tile.data.header.bmin[0] <= center[0] + halfExtents[0]
                        && tile.data.header.bmax[0] >= center[0] - halfExtents[0]
                        && tile.data.header.bmin[2] <= center[2] + halfExtents[2]
                        && tile.data.header.bmax[2] >= center[2] - halfExtents[2]) {
                    result.add(tile);
                }
            }
            return result;
        }
    }

    private NavMeshSettings settings;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final ConcurrentLinkedQueue<NavMeshQuery> queries = new ConcurrentLinkedQueue<>();
    private final Map<Integer, LinkEntry> links = new LinkedHashMap<>();
    private final Map<NavLink, LinkEntry> entries = new IdentityHashMap<>();
    private final Map<MeshData, TileSurface> surfaces = new IdentityHashMap<>();
    /** Places in the lists of Detour's links that can be used again. */
    private final Map<MeshTile, ArrayDeque<Integer>> freeLinks = new IdentityHashMap<>();
    private org.recast4j.detour.NavMesh mesh;
    private int nextLinkId = 1;
    private volatile int version;

    /**
     * For serialization only. Do not use.
     */
    protected NavMesh() {
    }

    /**
     * Creates an empty navigation mesh.
     *
     * @param settings the settings (alias created)
     */
    NavMesh(NavMeshSettings settings) {
        initialize(settings);
    }

    private void initialize(NavMeshSettings settings) {
        this.settings = settings;
        NavMeshParams params = new NavMeshParams();
        params.tileWidth = settings.getTileSize();
        params.tileHeight = settings.getTileSize();
        params.maxTiles = settings.getMaxTiles();
        params.maxPolys = 1 << 20;
        mesh = new org.recast4j.detour.NavMesh(params, TileBuilder.MAX_CORNERS);

        // Detour creates the entries of its hash table when they are read for the first time,
        // which isn't safe for several readers. So create all of them now. The table has a power
        // of two as its size, and the factor of the hash is odd, so this reaches every entry.
        int tableSize = FastMath.nearestPowerOfTwo(settings.getMaxTiles());
        for (int x = 0; x <= tableSize; ++x) {
            mesh.getTilesAt(x, 0);
        }
    }

    /**
     * Returns the settings.
     *
     * @return a new object
     */
    public NavMeshSettings getSettings() {
        return settings.clone();
    }

    /**
     * Returns a number that changes with every change of the navigation mesh, for example to find
     * out whether a path may be outdated.
     *
     * @return the number of changes
     */
    public int getVersion() {
        return version;
    }

    /**
     * Returns whether there is nowhere to walk.
     *
     * @return true if it has no polygons
     */
    public boolean isEmpty() {
        return read(query -> surfaces.isEmpty());
    }

    /**
     * Returns the point on the navigation mesh that is closest to a position.
     *
     * @param position the position in world space (not null, unaffected)
     * @param maxDistance how far away the point may be (&gt;0). It may be infinite.
     * @return a new vector in world space, or null if there is none
     */
    public Vector3f findNearest(Vector3f position, float maxDistance) {
        return findNearest(position, maxDistance, null);
    }

    /**
     * Returns the point in the allowed areas that is closest to a position.
     *
     * @param position the position in world space (not null, unaffected)
     * @param maxDistance how far away the point may be (&gt;0). It may be infinite.
     * @param filter the areas to look at, or null for all
     * @return a new vector in world space, or null if there is none
     */
    public Vector3f findNearest(Vector3f position, float maxDistance, NavFilter filter) {
        FindNearestPolyResult nearest =
                read(query -> findNearest(query, position, maxDistance, detourFilter(filter)));
        return nearest == null ? null : NavFilter.toVector(nearest.getNearestPos());
    }

    /**
     * Finds the best path. The start and the goal may be a little off the navigation mesh, for
     * example at the center of a character.
     *
     * @param start where to start in world space (not null, unaffected)
     * @param goal where to go in world space (not null, unaffected)
     * @return a new path, which may be incomplete, or null if the start or the goal is not on the
     *     navigation mesh
     */
    public NavPath findPath(Vector3f start, Vector3f goal) {
        return findPath(start, goal, null);
    }

    /**
     * Finds the best path for a character with preferences.
     *
     * @param start where to start in world space (not null, unaffected)
     * @param goal where to go in world space (not null, unaffected)
     * @param filter the areas and their costs, or null for the shortest path
     * @return a new path, which may be incomplete, or null if the start or the goal is not on the
     *     navigation mesh
     */
    public NavPath findPath(Vector3f start, Vector3f goal, NavFilter filter) {
        return read(query -> findPath(query, start, goal, detourFilter(filter),
                filter == null || filter.isUniform()));
    }

    private NavPath findPath(NavMeshQuery query, Vector3f start, Vector3f goal, QueryFilter filter,
            boolean anyAngle) {
        float distance = getSearchDistance();
        FindNearestPolyResult from = findNearest(query, start, distance, filter);
        FindNearestPolyResult to = findNearest(query, goal, distance, filter);
        if (from == null || to == null) {
            return null;
        }
        List<Long> polygons = findPolygons(query, from.getNearestRef(), from.getNearestPos(),
                to.getNearestRef(), to.getNearestPos(), filter, anyAngle);
        if (polygons == null) {
            return null;
        }
        long last = polygons.get(polygons.size() - 1);
        boolean complete = last == to.getNearestRef();
        float[] end = to.getNearestPos();
        if (!complete) {
            Result<ClosestPointOnPolyResult> closest = query.closestPointOnPoly(last, end);
            if (closest.failed()) {
                return null;
            }
            end = closest.result.getClosest();
        }
        Result<List<StraightPathItem>> corners = query.findStraightPath(from.getNearestPos(), end,
                polygons, polygons.size() * 2 + 2, 0);
        if (corners.failed()) {
            return null;
        }

        List<NavPath.Waypoint> waypoints = new ArrayList<>(corners.result.size());
        for (StraightPathItem corner : corners.result) {
            NavLink link = null;
            if ((corner.getFlags() & NavMeshQuery.DT_STRAIGHTPATH_OFFMESH_CONNECTION) != 0) {
                link = getLink(corner.getRef());
            } else if (waypoints.isEmpty()) {
                link = getLinkAtStart(polygons, corner.getPos());
            }
            waypoints.add(new NavPath.Waypoint(NavFilter.toVector(corner.getPos()), link));
        }
        return new NavPath(waypoints, complete);
    }

    /**
     * Finds the polygons that a path leads over. Needs the read lock.
     *
     * @param anyAngle true if all allowed areas have the same cost
     * @return a new list that ends on the ground, or null if nothing was found. The path is
     *     incomplete if it doesn't end with the last polygon.
     */
    static List<Long> findPolygons(NavMeshQuery query, long startRef, float[] start, long endRef,
            float[] end, QueryFilter filter, boolean anyAngle) {
        // Any angle: looks for shortcuts between polygons, which avoids some detours. It takes
        // every shortcut, even through areas with a high cost, so it needs equal costs.
        Result<List<Long>> found = query.findPath(startRef, endRef, start, end, filter,
                anyAngle ? NavMeshQuery.DT_FINDPATH_ANY_ANGLE : 0, Float.MAX_VALUE);
        if (found.failed() || found.result.isEmpty()) {
            return null;
        }
        List<Long> polygons = new ArrayList<>(found.result);
        // Without a complete path, the search may have stopped in the middle of a link.
        while (polygons.size() > 1 && isLink(query, polygons.get(polygons.size() - 1))) {
            polygons.remove(polygons.size() - 1);
        }
        return polygons;
    }

    static boolean isLink(NavMeshQuery query, long polygonRef) {
        Result<Tupple2<MeshTile, Poly>> polygon =
                query.getAttachedNavMesh().getTileAndPolyByRef(polygonRef);
        // It may have been removed since the path was found
        return polygon.succeeded() && polygon.result.first.data.header.layer != 0;
    }

    /**
     * Returns the link that a path begins with. Detour doesn't report it if the path starts exactly
     * where the link does.
     */
    private NavLink getLinkAtStart(List<Long> polygons, float[] start) {
        if (polygons.size() < 2 || !isLink(polygons.get(1))) {
            return null;
        }
        Result<Tupple2<float[], float[]>> ends = mesh.getOffMeshConnectionPolyEndPoints(
                polygons.get(0), polygons.get(1));
        if (ends.failed()) {
            return null;
        }
        float x = ends.result.first[0] - start[0];
        float z = ends.result.first[2] - start[2];
        return x * x + z * z < 1e-5f ? getLink(polygons.get(1)) : null;
    }

    /**
     * Follows a straight line over the ground until it meets a wall or an edge, for example to
     * find out whether a character can charge at another one. Links are not used.
     *
     * @param start where to start in world space (not null, unaffected)
     * @param end where to go in world space, of which only X and Z matter (not null, unaffected)
     * @param filter the areas that may be entered, or null for all
     * @return a new vector with the position where the way ends, or null if the line is free. If
     *     the start isn't on the navigation mesh, the way ends there.
     */
    public Vector3f raycast(Vector3f start, Vector3f end, NavFilter filter) {
        return read(query -> {
            QueryFilter detourFilter = detourFilter(filter);
            FindNearestPolyResult from =
                    findNearest(query, start, getSearchDistance(), detourFilter);
            if (from == null) {
                return start.clone();
            }
            float[] target = NavFilter.toArray(end);
            Result<RaycastHit> result = query.raycast(from.getNearestRef(), from.getNearestPos(),
                    target, detourFilter, 0, 0);
            if (result.failed()) {
                return start.clone();
            }
            RaycastHit hit = result.result;
            if (hit.t > 1f) {
                return null;
            }
            Vector3f position = NavFilter.toVector(from.getNearestPos());
            position.interpolateLocal(end, hit.t);
            if (!hit.path.isEmpty()) {
                Result<ClosestPointOnPolyResult> ground = query.closestPointOnPoly(
                        hit.path.get(hit.path.size() - 1), NavFilter.toArray(position));
                if (ground.succeeded()) {
                    position.y = ground.result.getClosest()[1];
                }
            }
            return position;
        });
    }

    /**
     * Returns a random point. Large areas are more likely than small ones.
     *
     * @param filter the areas to choose from, or null for all
     * @return a new vector in world space, or null if there is nowhere to walk
     */
    public Vector3f findRandomPoint(NavFilter filter) {
        return read(query -> {
            QueryFilter detourFilter = detourFilter(filter);
            // Choose the tile first, and then the polygon, both by their size
            MeshTile chosen = null;
            float sum = 0f;
            for (int i = 0; i < mesh.getMaxTiles(); ++i) {
                MeshTile tile = mesh.getTile(i);
                TileSurface surface = tile.data == null ? null : surfaces.get(tile.data);
                if (surface != null) {
                    float size = filter == null ? surface.total
                            : getAllowedSize(tile, surface, detourFilter);
                    sum += size;
                    if (size > 0f && FastMath.nextRandomFloat() * sum <= size) {
                        chosen = tile;
                    }
                }
            }
            if (chosen == null) {
                return null;
            }
            TileSurface surface = surfaces.get(chosen.data);
            int polygon = -1;
            sum = 0f;
            for (int i = 0; i < surface.sizes.length; ++i) {
                if (surface.sizes[i] > 0f && detourFilter.passFilter(
                        mesh.getPolyRefBase(chosen) | i, chosen, chosen.data.polys[i])) {
                    sum += surface.sizes[i];
                    if (FastMath.nextRandomFloat() * sum <= surface.sizes[i]) {
                        polygon = i;
                    }
                }
            }
            return polygon < 0 ? null : getRandomPoint(query, chosen, polygon);
        });
    }

    private float getAllowedSize(MeshTile tile, TileSurface surface, QueryFilter filter) {
        float sum = 0f;
        long base = mesh.getPolyRefBase(tile);
        for (int i = 0; i < surface.sizes.length; ++i) {
            if (filter.passFilter(base | i, tile, tile.data.polys[i])) {
                sum += surface.sizes[i];
            }
        }
        return sum;
    }

    private Vector3f getRandomPoint(NavMeshQuery query, MeshTile tile, int index) {
        Poly polygon = tile.data.polys[index];
        int triangle = 2;
        float sum = 0f;
        for (int k = 2; k < polygon.vertCount; ++k) {
            float size = TileSurface.triangleSize(tile.data, polygon, k);
            sum += size;
            if (FastMath.nextRandomFloat() * sum <= size) {
                triangle = k;
            }
        }
        float u = FastMath.nextRandomFloat();
        float v = FastMath.nextRandomFloat();
        if (u + v > 1f) {
            u = 1f - u;
            v = 1f - v;
        }
        float[] point = new float[3];
        for (int axis = 0; axis < 3; ++axis) {
            float a = tile.data.verts[polygon.verts[0] * 3 + axis];
            float b = tile.data.verts[polygon.verts[triangle - 1] * 3 + axis];
            float c = tile.data.verts[polygon.verts[triangle] * 3 + axis];
            point[axis] = a + (b - a) * u + (c - a) * v;
        }
        Result<ClosestPointOnPolyResult> ground =
                query.closestPointOnPoly(mesh.getPolyRefBase(tile) | index, point);
        return NavFilter.toVector(ground.failed() ? point : ground.result.getClosest());
    }

    /**
     * Returns a random point that can be reached from a position, for example to let a character
     * wander around.
     *
     * @param center the position in world space (not null, unaffected)
     * @param radius how far away from the center the point may be (&gt;0)
     * @param filter the areas that may be entered, or null for all
     * @return a new vector in world space, or null if the center isn't on the navigation mesh
     */
    public Vector3f findRandomPoint(Vector3f center, float radius, NavFilter filter) {
        return read(query -> {
            QueryFilter detourFilter = detourFilter(filter);
            FindNearestPolyResult from =
                    findNearest(query, center, getSearchDistance(), detourFilter);
            if (from == null) {
                return null;
            }
            Result<FindRandomPointResult> result = query.findRandomPointWithinCircle(
                    from.getNearestRef(), from.getNearestPos(), radius, detourFilter,
                    RandomNumbers.INSTANCE);
            return result.failed() ? null : NavFilter.toVector(result.result.getRandomPt());
        });
    }

    /**
     * Adds a jump, ladder or other connection. It can be used at once.
     *
     * @param link the link to add (not null, alias created)
     */
    public void addLink(NavLink link) {
        write(() -> addLink(link, true));
    }

    private void addLink(NavLink link, boolean enabled) {
        if (!entries.containsKey(link)) {
            checkSpace();
            LinkEntry entry = new LinkEntry(link, nextLinkId++);
            entry.enabled = enabled;
            links.put(entry.id, entry);
            entries.put(link, entry);
            createPolygon(entry);
            connect(entry);
        }
    }

    /**
     * Removes a link. It does nothing if there is no such link.
     *
     * @param link the link to remove
     */
    public void removeLink(NavLink link) {
        write(() -> {
            LinkEntry entry = entries.remove(link);
            if (entry != null) {
                links.remove(entry.id);
                disconnect(entry);
                mesh.removeTile(mesh.getTileRef(entry.tile));
            }
        });
    }

    /**
     * Returns whether both ends of a link are close enough to the navigation mesh. Otherwise, no
     * path uses the link.
     *
     * @param link the link to look at
     * @return true if it is connected
     */
    public boolean isConnected(NavLink link) {
        return read(query -> {
            LinkEntry entry = entries.get(link);
            return entry != null && entry.startRef != 0L;
        });
    }

    /**
     * Opens or closes a link. It takes effect at once, for example to pull up a ladder.
     *
     * @param link the link to change (not null)
     * @param enabled true to open it (default), false to close it
     */
    public void setLinkEnabled(NavLink link, boolean enabled) {
        write(() -> {
            LinkEntry entry = entries.get(link);
            if (entry == null) {
                throw new IllegalArgumentException("The navigation mesh doesn't have this link");
            }
            entry.enabled = enabled;
            entry.tile.data.polys[0].flags = NavFilter.flags(enabled);
        });
    }

    /**
     * Returns whether a link is open.
     *
     * @param link the link to look at
     * @return true if it is open, false if it was closed or doesn't belong to this navigation mesh
     */
    public boolean isLinkEnabled(NavLink link) {
        return read(query -> {
            LinkEntry entry = entries.get(link);
            return entry != null && entry.enabled;
        });
    }

    /**
     * Returns the links, including those that are closed or not connected.
     *
     * @return a new list of the original links
     */
    public List<NavLink> getLinks() {
        return read(query -> {
            List<NavLink> result = new ArrayList<>();
            for (LinkEntry entry : links.values()) {
                result.add(entry.link);
            }
            return result;
        });
    }

    // For the builder, the view and agents

    /**
     * Runs something that needs the navigation mesh not to change meanwhile.
     */
    <T> T read(Function<NavMeshQuery, T> task) {
        lock.readLock().lock();
        try {
            NavMeshQuery query = queries.poll();
            if (query == null) {
                query = new Query(mesh);
            }
            T result = task.apply(query);
            queries.add(query); // not after an exception, when its state is unknown
            return result;
        } finally {
            lock.readLock().unlock();
        }
    }

    void write(Runnable task) {
        lock.writeLock().lock();
        try {
            task.run();
            ++version;
        } finally {
            lock.writeLock().unlock();
        }
    }

    org.recast4j.detour.NavMesh getDetourMesh() {
        return mesh;
    }

    /**
     * Returns how far a position may be from the navigation mesh to count as on it.
     */
    float getSearchDistance() {
        return Math.max(settings.getAgentHeight(), 4f * settings.getAgentRadius());
    }

    static FindNearestPolyResult findNearest(NavMeshQuery query, Vector3f position,
            float maxDistance, QueryFilter filter) {
        float extent = Math.min(maxDistance, 1e9f); // Detour rejects infinite ones
        Result<FindNearestPolyResult> result = query.findNearestPoly(NavFilter.toArray(position),
                new float[] {extent, extent, extent}, filter);
        if (result.failed() || result.result.getNearestRef() == 0L) {
            return null;
        }
        float distance = NavFilter.toVector(result.result.getNearestPos()).distance(position);
        return distance <= maxDistance ? result.result : null;
    }

    static QueryFilter detourFilter(NavFilter filter) {
        return (filter == null ? ALL : filter).getDetourFilter();
    }

    private boolean isLink(long polygonRef) {
        return mesh.getTile(org.recast4j.detour.NavMesh.decodePolyIdTile(polygonRef))
                .data.header.layer != 0;
    }

    /**
     * Returns the link that belongs to a polygon of Detour, or null for the ground. Needs the read
     * lock.
     */
    NavLink getLink(long polygonRef) {
        LinkEntry entry = links.get(mesh.getTile(
                org.recast4j.detour.NavMesh.decodePolyIdTile(polygonRef)).data.header.layer);
        return entry == null ? null : entry.link;
    }

    /**
     * Calls a function for each tile of the ground. Needs the read lock.
     */
    void forEachTile(Consumer<MeshData> consumer) {
        for (int i = 0; i < mesh.getMaxTiles(); ++i) {
            MeshData data = mesh.getTile(i).data;
            if (data != null && data.header != null && data.header.layer == 0) {
                consumer.accept(data);
            }
        }
    }

    /**
     * Calls a function with the position of each tile of the ground, counted in tiles.
     */
    void forEachTilePosition(BiConsumer<Integer, Integer> consumer) {
        read(query -> {
            forEachTile(data -> consumer.accept(data.header.x, data.header.y));
            return null;
        });
    }

    /**
     * Returns whether a tile can be set without exceeding the maximum number of tiles.
     */
    boolean hasSpace(int x, int z) {
        return read(query -> mesh.getTileCount() < mesh.getMaxTiles()
                || mesh.getTileRefAt(x, z, 0) != 0L);
    }

    /**
     * Adds many tiles at once.
     *
     * @param tiles the tiles, or null where there is nothing
     */
    void setTiles(MeshData[] tiles) {
        write(() -> {
            for (MeshData data : tiles) {
                if (data != null) {
                    replaceTile(data.header.x, data.header.y, data);
                }
            }
            for (LinkEntry entry : links.values()) {
                connect(entry);
            }
        });
    }

    /**
     * Replaces one tile.
     *
     * @param data the new tile, or null to remove the old one
     */
    void setTile(int x, int z, MeshData data) {
        write(() -> {
            replaceTile(x, z, data);
            for (LinkEntry entry : links.values()) {
                if (isNear(entry, entry.link.getStart(), x, z)
                        || isNear(entry, entry.link.getEnd(), x, z)) {
                    // Also if it is connected, because the new ground may be closer
                    disconnect(entry);
                    connect(entry);
                }
            }
        });
    }

    private void checkSpace() {
        if (mesh.getTileCount() >= mesh.getMaxTiles()) {
            throw new IllegalStateException("The navigation mesh is full. "
                    + "Raise NavMeshSettings.setMaxTiles, which is " + mesh.getMaxTiles());
        }
    }

    private void replaceTile(int x, int z, MeshData data) {
        long ref = mesh.getTileRefAt(x, z, 0);
        if (ref != 0L) {
            MeshTile tile = mesh.getTileByRef(ref);
            for (LinkEntry entry : links.values()) {
                if (entry.startTile == tile || entry.endTile == tile) {
                    disconnect(entry);
                }
            }
            surfaces.remove(tile.data);
            freeLinks.remove(tile);
            mesh.removeTile(ref);
        }
        if (data != null) {
            checkSpace();
            mesh.addTile(data, 0, 0L);
            surfaces.put(data, new TileSurface(data));
        }
    }

    private float getRadius(LinkEntry entry) {
        float radius = entry.link.getRadius();
        return radius > 0f ? radius : settings.getAgentRadius() * 2f;
    }

    private boolean isNear(LinkEntry entry, Vector3f position, int tileX, int tileZ) {
        float size = settings.getTileSize();
        float radius = getRadius(entry);
        return position.x >= tileX * size - radius && position.x <= (tileX + 1) * size + radius
                && position.z >= tileZ * size - radius && position.z <= (tileZ + 1) * size + radius;
    }

    /**
     * Creates the tile with the polygon of a link. Detour doesn't connect it, because it only can
     * do that for ends in neighboring tiles, so the tile doesn't say that it has a connection.
     */
    private void createPolygon(LinkEntry entry) {
        Vector3f start = entry.link.getStart();
        Vector3f end = entry.link.getEnd();
        MeshHeader header = new MeshHeader();
        header.magic = MeshHeader.DT_NAVMESH_MAGIC;
        header.version = MeshHeader.DT_NAVMESH_VERSION;
        header.x = (int) Math.floor(start.x / settings.getTileSize());
        header.y = (int) Math.floor(start.z / settings.getTileSize());
        header.layer = entry.id;
        header.polyCount = 1;
        header.vertCount = 2;
        header.walkableHeight = settings.getAgentHeight();
        header.walkableRadius = settings.getAgentRadius();
        header.walkableClimb = settings.getMaxClimb();
        for (int axis = 0; axis < 3; ++axis) {
            header.bmin[axis] = Math.min(start.get(axis), end.get(axis));
            header.bmax[axis] = Math.max(start.get(axis), end.get(axis));
        }
        Poly polygon = new Poly(0, TileBuilder.MAX_CORNERS);
        polygon.vertCount = 2;
        polygon.verts[1] = 1;
        polygon.flags = NavFilter.flags(entry.enabled);
        polygon.setArea(entry.link.getArea());
        polygon.setType(Poly.DT_POLYTYPE_OFFMESH_CONNECTION);
        MeshData data = new MeshData();
        data.header = header;
        data.polys = new Poly[] {polygon};
        data.verts = new float[] {start.x, start.y, start.z, end.x, end.y, end.z};
        data.detailMeshes = new PolyDetail[0];
        data.detailVerts = new float[0];
        data.detailTris = new int[0];
        data.offMeshCons = new OffMeshConnection[0];
        entry.tile = mesh.getTileByRef(mesh.addTile(data, 0, 0L));
    }

    /**
     * Connects both ends of a link to the ground, if there is any.
     */
    private void connect(LinkEntry entry) {
        if (entry.startRef != 0L) {
            return;
        }
        float[] start = NavFilter.toArray(entry.link.getStart());
        float[] end = NavFilter.toArray(entry.link.getEnd());
        long startRef = findGround(entry, start);
        long endRef = startRef == 0L ? 0L : findGround(entry, end);
        if (endRef == 0L) {
            return;
        }
        System.arraycopy(start, 0, entry.tile.data.verts, 0, 3);
        System.arraycopy(end, 0, entry.tile.data.verts, 3, 3);
        entry.startRef = startRef;
        entry.endRef = endRef;
        entry.startTile = mesh.getTile(org.recast4j.detour.NavMesh.decodePolyIdTile(startRef));
        entry.endTile = mesh.getTile(org.recast4j.detour.NavMesh.decodePolyIdTile(endRef));

        long ref = mesh.getPolyRefBase(entry.tile);
        addDetourLink(entry.tile, ref, startRef, 0);
        addDetourLink(entry.tile, ref, endRef, 1);
        addDetourLink(entry.startTile, startRef, ref, 0xff);
        if (entry.link.isTwoWay() && endRef != startRef) {
            addDetourLink(entry.endTile, endRef, ref, 0xff);
        }
    }

    /**
     * Moves the end of a link to the ground.
     *
     * @param position the position (modified)
     * @return the polygon, or 0 if there is no ground
     */
    private long findGround(LinkEntry entry, float[] position) {
        float radius = getRadius(entry);
        float height = Math.max(settings.getAgentHeight(), settings.getMaxClimb());
        FindNearestPolyResult nearest = new Query(mesh).findNearestPoly(position,
                new float[] {radius, height, radius}, ALL.getDetourFilter()).result;
        if (nearest == null || nearest.getNearestRef() == 0L) {
            return 0L;
        }
        float[] ground = nearest.getNearestPos();
        float x = ground[0] - position[0];
        float y = ground[1] - position[1];
        float z = ground[2] - position[2];
        if (x * x + z * z > radius * radius || Math.abs(y) > height) {
            return 0L;
        }
        System.arraycopy(ground, 0, position, 0, 3);
        return nearest.getNearestRef();
    }

    private void disconnect(LinkEntry entry) {
        if (entry.startRef != 0L) {
            long ref = mesh.getPolyRefBase(entry.tile);
            removeDetourLink(entry.startTile, entry.startRef, ref);
            removeDetourLink(entry.endTile, entry.endRef, ref);
            entry.tile.polyLinks[0] = NO_LINK;
            entry.tile.links.clear(); // Nothing else uses this tile
            entry.startRef = 0L;
            entry.endRef = 0L;
            entry.startTile = null;
            entry.endTile = null;
        }
    }

    private void addDetourLink(MeshTile tile, long polygonRef, long targetRef, int edge) {
        int polygon = (int) (polygonRef - mesh.getPolyRefBase(tile));
        Link link = new Link();
        link.ref = targetRef;
        link.edge = edge;
        link.next = tile.polyLinks[polygon];
        ArrayDeque<Integer> free = freeLinks.get(tile);
        int index = free == null || free.isEmpty() ? tile.links.size() : free.pop();
        if (index == tile.links.size()) {
            tile.links.add(link);
        } else {
            tile.links.set(index, link);
        }
        tile.polyLinks[polygon] = index;
    }

    private void removeDetourLink(MeshTile tile, long polygonRef, long targetRef) {
        int polygon = (int) (polygonRef - mesh.getPolyRefBase(tile));
        int previous = NO_LINK;
        for (int i = tile.polyLinks[polygon]; i != NO_LINK; i = tile.links.get(i).next) {
            Link link = tile.links.get(i);
            if (link.ref == targetRef) {
                if (previous == NO_LINK) {
                    tile.polyLinks[polygon] = link.next;
                } else {
                    tile.links.get(previous).next = link.next;
                }
                freeLinks.computeIfAbsent(tile, key -> new ArrayDeque<>()).push(i);
                return;
            }
            previous = i;
        }
    }

    /**
     * Random numbers for Detour that are safe for several threads.
     */
    private static final class RandomNumbers extends NavMeshQuery.FRand {
        static final RandomNumbers INSTANCE = new RandomNumbers();

        @Override
        public float frand() {
            return FastMath.nextRandomFloat();
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule out = ex.getCapsule(this);
        lock.readLock().lock();
        try {
            List<MeshData> tiles = new ArrayList<>();
            forEachTile(tiles::add);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            for (MeshData tile : tiles) {
                new MeshDataWriter().write(bytes, tile, ByteOrder.LITTLE_ENDIAN, false);
            }
            out.write(settings, "settings", null);
            out.write(tiles.size(), "tileCount", 0);
            out.write(bytes.toByteArray(), "tiles", null);
            NavLink[] savedLinks = new NavLink[links.size()];
            boolean[] enabled = new boolean[links.size()];
            int i = 0;
            for (LinkEntry entry : links.values()) {
                savedLinks[i] = entry.link;
                enabled[i++] = entry.enabled;
            }
            out.write(savedLinks, "links", null);
            out.write(enabled, "linksEnabled", null);
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule in = im.getCapsule(this);
        initialize((NavMeshSettings) in.readSavable("settings", null));
        MeshData[] tiles = new MeshData[in.readInt("tileCount", 0)];
        ByteBuffer bytes = ByteBuffer.wrap(in.readByteArray("tiles", new byte[0]));
        bytes.order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < tiles.length; ++i) {
            tiles[i] = new MeshDataReader().read(bytes, TileBuilder.MAX_CORNERS);
        }
        setTiles(tiles);
        Savable[] savedLinks = in.readSavableArray("links", new Savable[0]);
        boolean[] enabled = in.readBooleanArray("linksEnabled", new boolean[0]);
        write(() -> {
            for (int i = 0; i < savedLinks.length; ++i) {
                addLink((NavLink) savedLinks[i], enabled[i]);
            }
        });
    }
}
