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
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;
import java.util.function.Function;
import org.recast4j.detour.ClosestPointOnPolyResult;
import org.recast4j.detour.FindNearestPolyResult;
import org.recast4j.detour.FindRandomPointResult;
import org.recast4j.detour.Link;
import org.recast4j.detour.MeshData;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.NavMeshParams;
import org.recast4j.detour.NavMeshQuery;
import org.recast4j.detour.OffMeshConnection;
import org.recast4j.detour.Poly;
import org.recast4j.detour.QueryFilter;
import org.recast4j.detour.RaycastHit;
import org.recast4j.detour.Result;
import org.recast4j.detour.StraightPathItem;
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
     * A link and what the navigation mesh knows about it.
     */
    static final class LinkEntry {
        final NavLink link;
        /** Finds the link again in the data of a tile. */
        final int id;
        /** The connection that Detour can't make, because the ends are too far apart. */
        private MeshTile farStart;
        private MeshTile farEnd;
        private int farPoly;
        private long farRef;

        LinkEntry(NavLink link, int id) {
            this.link = link;
            this.id = id;
        }
    }

    private NavMeshSettings settings;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final ConcurrentLinkedQueue<NavMeshQuery> queries = new ConcurrentLinkedQueue<>();
    private final Map<Integer, LinkEntry> links = new LinkedHashMap<>();
    private final Map<NavLink, LinkEntry> entries = new IdentityHashMap<>();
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
        return read(query -> mesh.getTileCount() == 0);
    }

    /**
     * Returns the point on the navigation mesh that is closest to a position.
     *
     * @param position the position in world space (not null, unaffected)
     * @param maxDistance how far away the point may be (&gt;0)
     * @return a new vector in world space, or null if there is none
     */
    public Vector3f findNearest(Vector3f position, float maxDistance) {
        return findNearest(position, maxDistance, null);
    }

    /**
     * Returns the point in the allowed areas that is closest to a position.
     *
     * @param position the position in world space (not null, unaffected)
     * @param maxDistance how far away the point may be (&gt;0)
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
        return read(query -> findPath(query, start, goal, detourFilter(filter)));
    }

    private NavPath findPath(NavMeshQuery query, Vector3f start, Vector3f goal, QueryFilter filter) {
        float distance = getSearchDistance();
        FindNearestPolyResult from = findNearest(query, start, distance, filter);
        FindNearestPolyResult to = findNearest(query, goal, distance, filter);
        if (from == null || to == null) {
            return null;
        }
        // Any angle: looks for shortcuts between polygons, which avoids some detours.
        Result<List<Long>> found = query.findPath(from.getNearestRef(), to.getNearestRef(),
                from.getNearestPos(), to.getNearestPos(), filter,
                NavMeshQuery.DT_FINDPATH_ANY_ANGLE, Float.MAX_VALUE);
        if (found.failed() || found.result.isEmpty()) {
            return null;
        }

        List<Long> polygons = found.result;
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
            }
            waypoints.add(new NavPath.Waypoint(NavFilter.toVector(corner.getPos()), link));
        }
        return new NavPath(waypoints, complete);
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
        Result<FindRandomPointResult> result = read(query -> mesh.getTileCount() == 0 ? null
                : query.findRandomPoint(detourFilter(filter), RandomNumbers.INSTANCE));
        return result == null || result.failed() ? null
                : NavFilter.toVector(result.result.getRandomPt());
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
     * Returns whether both ends of a link are close enough to the navigation mesh. Otherwise, no
     * path uses the link.
     *
     * @param link the link to look at (not null)
     * @return true if it is connected
     */
    public boolean isConnected(NavLink link) {
        return read(query -> {
            LinkEntry entry = entries.get(link);
            MeshTile tile = entry == null ? null : getStartTile(entry);
            OffMeshConnection connection = tile == null ? null : getConnection(tile, entry);
            if (connection == null) {
                return false;
            }
            boolean start = false;
            boolean end = false;
            for (int i = tile.polyLinks[connection.poly]; i != NO_LINK; i = tile.links.get(i).next) {
                start |= tile.links.get(i).edge == 0;
                end |= tile.links.get(i).edge == 1;
            }
            return start && end;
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
            link.setEnabled(enabled);
            MeshTile tile = getStartTile(entry);
            OffMeshConnection connection = tile == null ? null : getConnection(tile, entry);
            if (connection != null) {
                tile.data.polys[connection.poly].flags = NavFilter.flags(enabled);
            }
        });
    }

    /**
     * Returns the links, including those that aren't connected.
     *
     * @return a new list of the original links
     */
    public List<NavLink> getLinks() {
        return read(query -> new ArrayList<>(entries.isEmpty() ? new ArrayList<>() : linkList()));
    }

    private List<NavLink> linkList() {
        List<NavLink> result = new ArrayList<>();
        for (LinkEntry entry : links.values()) {
            result.add(entry.link);
        }
        return result;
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
                query = new NavMeshQuery(mesh);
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
        Result<FindNearestPolyResult> result = query.findNearestPoly(NavFilter.toArray(position),
                new float[] {maxDistance, maxDistance, maxDistance}, filter);
        if (result.failed() || result.result.getNearestRef() == 0L) {
            return null;
        }
        float distance = NavFilter.toVector(result.result.getNearestPos()).distance(position);
        return distance <= maxDistance ? result.result : null;
    }

    static QueryFilter detourFilter(NavFilter filter) {
        return (filter == null ? ALL : filter).getDetourFilter();
    }

    LinkEntry registerLink(NavLink link) {
        LinkEntry entry = entries.get(link);
        if (entry == null) {
            entry = new LinkEntry(link, nextLinkId++);
            links.put(entry.id, entry);
            entries.put(link, entry);
        }
        return entry;
    }

    List<LinkEntry> getLinkEntries() {
        return new ArrayList<>(links.values());
    }

    /**
     * Returns the link that belongs to a polygon of Detour. Needs the read lock.
     */
    NavLink getLink(long polygonRef) {
        MeshTile tile = mesh.getTile(org.recast4j.detour.NavMesh.decodePolyIdTile(polygonRef));
        int polygon = (int) (polygonRef - mesh.getPolyRefBase(tile));
        int index = polygon - tile.data.header.offMeshBase;
        LinkEntry entry = links.get(tile.data.offMeshCons[index].userId);
        return entry == null ? null : entry.link;
    }

    /**
     * Calls a function for each tile. Needs the read lock.
     */
    void forEachTile(Consumer<MeshData> consumer) {
        for (int i = 0; i < mesh.getMaxTiles(); ++i) {
            MeshData data = mesh.getTile(i).data;
            if (data != null && data.header != null) {
                consumer.accept(data);
            }
        }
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
            connectFarLinks();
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
            connectFarLinks();
        });
    }

    private void replaceTile(int x, int z, MeshData data) {
        long ref = mesh.getTileRefAt(x, z, 0);
        if (ref != 0L) {
            MeshTile tile = mesh.getTileByRef(ref);
            for (LinkEntry entry : links.values()) {
                if (entry.farStart != null && (entry.farStart == tile || entry.farEnd == tile)) {
                    disconnectFarLink(entry);
                }
            }
            mesh.removeTile(ref);
        }
        if (data != null) {
            if (mesh.getTileCount() >= mesh.getMaxTiles()) {
                throw new IllegalStateException("The navigation mesh is full. "
                        + "Raise NavMeshSettings.setMaxTiles, which is " + mesh.getMaxTiles());
            }
            mesh.addTile(data, 0, 0L);
        }
    }

    // Detour only connects links that end in the same tile or in one next to it.

    private int tileIndex(float coordinate) {
        return (int) Math.floor(coordinate / settings.getTileSize());
    }

    private MeshTile getStartTile(LinkEntry entry) {
        Vector3f start = entry.link.getStart();
        List<MeshTile> tiles = mesh.getTilesAt(tileIndex(start.x), tileIndex(start.z));
        return tiles.isEmpty() ? null : tiles.get(0);
    }

    private static OffMeshConnection getConnection(MeshTile tile, LinkEntry entry) {
        for (OffMeshConnection connection : tile.data.offMeshCons) {
            if (connection.userId == entry.id) {
                return connection;
            }
        }
        return null;
    }

    private void connectFarLinks() {
        for (LinkEntry entry : links.values()) {
            Vector3f start = entry.link.getStart();
            Vector3f end = entry.link.getEnd();
            if (entry.farStart != null || Math.abs(tileIndex(start.x) - tileIndex(end.x)) <= 1
                    && Math.abs(tileIndex(start.z) - tileIndex(end.z)) <= 1) {
                continue;
            }
            MeshTile tile = getStartTile(entry);
            OffMeshConnection connection = tile == null ? null : getConnection(tile, entry);
            if (connection == null || tile.polyLinks[connection.poly] == NO_LINK) {
                continue; // The start isn't connected.
            }
            float[] extents = {connection.rad, settings.getMaxClimb(), connection.rad};
            FindNearestPolyResult nearest = new NavMeshQuery(mesh).findNearestPoly(
                    NavFilter.toArray(end), extents, ALL.getDetourFilter()).result;
            if (nearest == null || nearest.getNearestRef() == 0L) {
                continue;
            }
            float[] landing = nearest.getNearestPos();
            float x = landing[0] - end.x;
            float z = landing[2] - end.z;
            if (x * x + z * z > connection.rad * connection.rad) {
                continue;
            }

            long ref = nearest.getNearestRef();
            MeshTile endTile = mesh.getTile(org.recast4j.detour.NavMesh.decodePolyIdTile(ref));
            Poly polygon = tile.data.polys[connection.poly];
            System.arraycopy(landing, 0, tile.data.verts, polygon.verts[1] * 3, 3);
            entry.farStart = tile;
            entry.farEnd = endTile;
            entry.farPoly = connection.poly;
            entry.farRef = ref;
            addDetourLink(tile, connection.poly, ref, 1);
            if (entry.link.isTwoWay()) {
                addDetourLink(endTile, (int) (ref - mesh.getPolyRefBase(endTile)),
                        mesh.getPolyRefBase(tile) | connection.poly, 0xff);
            }
        }
    }

    private void disconnectFarLink(LinkEntry entry) {
        removeDetourLink(entry.farStart, entry.farPoly, entry.farRef);
        removeDetourLink(entry.farEnd,
                (int) (entry.farRef - mesh.getPolyRefBase(entry.farEnd)),
                mesh.getPolyRefBase(entry.farStart) | entry.farPoly);
        entry.farStart = null;
        entry.farEnd = null;
    }

    private static void addDetourLink(MeshTile tile, int polygon, long ref, int edge) {
        Link link = new Link();
        link.ref = ref;
        link.edge = edge;
        link.next = tile.polyLinks[polygon];
        tile.links.add(link);
        tile.polyLinks[polygon] = tile.links.size() - 1;
    }

    private static void removeDetourLink(MeshTile tile, int polygon, long ref) {
        int previous = NO_LINK;
        for (int i = tile.polyLinks[polygon]; i != NO_LINK; i = tile.links.get(i).next) {
            Link link = tile.links.get(i);
            if (link.ref == ref) {
                if (previous == NO_LINK) {
                    tile.polyLinks[polygon] = link.next;
                } else {
                    tile.links.get(previous).next = link.next;
                }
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
            int[] ids = new int[links.size()];
            int i = 0;
            for (LinkEntry entry : links.values()) {
                ids[i++] = entry.id;
            }
            out.write(ids, "linkIds", null);
            out.write(linkList().toArray(new NavLink[0]), "links", null);
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule in = im.getCapsule(this);
        initialize((NavMeshSettings) in.readSavable("settings", null));
        int[] ids = in.readIntArray("linkIds", new int[0]);
        Savable[] savedLinks = in.readSavableArray("links", new Savable[0]);
        for (int i = 0; i < ids.length; ++i) {
            LinkEntry entry = new LinkEntry((NavLink) savedLinks[i], ids[i]);
            links.put(entry.id, entry);
            entries.put(entry.link, entry);
            nextLinkId = Math.max(nextLinkId, entry.id + 1);
        }
        MeshData[] tiles = new MeshData[in.readInt("tileCount", 0)];
        ByteBuffer bytes = ByteBuffer.wrap(in.readByteArray("tiles", new byte[0]));
        bytes.order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < tiles.length; ++i) {
            tiles[i] = new MeshDataReader().read(bytes, TileBuilder.MAX_CORNERS);
        }
        setTiles(tiles);
    }
}
