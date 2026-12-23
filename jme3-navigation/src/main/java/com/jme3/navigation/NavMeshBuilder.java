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

import com.jme3.bounding.BoundingBox;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import org.recast4j.detour.MeshData;

/**
 * Builds a navigation mesh for a level that doesn't change. {@link NavigationState} is for worlds that
 * do.
 *
 * <pre>
 * NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
 * builder.addScene(level);
 * NavMesh navMesh = builder.build();
 * NavPath path = navMesh.findPath(start, goal);
 * </pre>
 *
 * <p>Building takes from milliseconds to many seconds, depending on the size of the level. Do it
 * on a loading thread, or save the result as a j3o file: a {@link NavMesh} is a Savable.
 */
public class NavMeshBuilder {

    private final NavMeshSettings settings;
    private final List<NavMeshSource> sources = new ArrayList<>();
    private final List<NavVolume> volumes = new ArrayList<>();
    private final List<NavLink> links = new ArrayList<>();

    /**
     * Creates a builder.
     *
     * @param settings who the navigation mesh is for (not null, unaffected)
     */
    public NavMeshBuilder(NavMeshSettings settings) {
        this.settings = settings.clone();
    }

    /**
     * Adds a scene as it is now: later changes have no effect, except for a
     * {@link com.jme3.terrain.streaming.StreamingTerrain}, whose heights are read while building.
     * Don't edit them meanwhile. Everything made of triangles
     * counts, also if it is invisible, except for animated characters, particles, the sky and the
     * GUI. Use {@link NavArea#set(Spatial, int)} to leave out other objects, or to make some that
     * nobody can walk on.
     *
     * <p>Call this on the thread that owns the scene.
     *
     * @param scene the scene, including terrains of any kind (not null, unaffected)
     */
    public void addScene(Spatial scene) {
        SceneSource source = new SceneSource(scene);
        if (!source.isEmpty()) {
            sources.add(source);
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
        sources.add(source);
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
        volumes.add(volume);
    }

    /**
     * Adds a jump, ladder or other connection. If one of its ends is too far away from the
     * navigation mesh, it isn't used, see {@link NavMesh#isConnected(NavLink)}.
     *
     * @param link the link to add (not null, alias created)
     */
    public void addLink(NavLink link) {
        if (link == null) {
            throw new IllegalArgumentException("The link must not be null");
        }
        links.add(link);
    }

    /**
     * Builds the navigation mesh for everything that was added, on all processor cores.
     *
     * @return a new navigation mesh
     * @throws IllegalStateException if something without bounds was added, such as an endless
     *     terrain
     */
    public NavMesh build() {
        BoundingBox bounds = null;
        for (NavMeshSource source : sources) {
            if (source.getBounds() == null) {
                throw new IllegalStateException(
                        "The world is endless. Use build(BoundingBox) to choose a part of it.");
            }
            bounds = SceneSource.merge(bounds, source.getBounds());
        }
        return build(bounds == null ? new BoundingBox(new Vector3f(), 0f, 0f, 0f) : bounds);
    }

    /**
     * Builds the navigation mesh for a part of the world, on all processor cores.
     *
     * @param bounds the part to build in world space, of which only X and Z matter (not null,
     *     unaffected). It is enlarged to whole tiles.
     * @return a new navigation mesh
     */
    public NavMesh build(BoundingBox bounds) {
        float size = settings.getTileSize();
        Vector3f min = bounds.getMin(null);
        Vector3f max = bounds.getMax(null);
        int minX = (int) Math.floor(min.x / size);
        int minZ = (int) Math.floor(min.z / size);
        double columns = Math.floor(max.x / size) - Math.floor(min.x / size) + 1.0;
        double rows = Math.floor(max.z / size) - Math.floor(min.z / size) + 1.0;
        if (!(columns * rows + links.size() <= 1 << 22)) {
            throw new IllegalStateException("The world is too large for the size of the tiles: "
                    + columns + " x " + rows + " tiles");
        }
        int width = (int) columns;
        int depth = (int) rows;

        NavMeshSettings meshSettings = settings.clone();
        meshSettings.setMaxTiles(Math.max(settings.getMaxTiles(), width * depth + links.size()));
        NavMesh navMesh = new NavMesh(meshSettings);
        TileBuilder builder = new TileBuilder(settings);
        MeshData[] tiles = new MeshData[width * depth];
        // Close to each other in the world means close to each other in time, so that sources
        // don't have to load the same things again and again.
        int[] order = IntStream.range(0, tiles.length).boxed()
                .sorted(Comparator.comparingLong(i -> interleave(i % width) | interleave(i / width) << 1))
                .mapToInt(Integer::intValue).toArray();
        try {
            IntStream.range(0, tiles.length).parallel().forEach(n -> {
                int i = order[n];
                try {
                    tiles[i] = builder.build(minX + i % width, minZ + i / width, sources, volumes);
                } catch (IOException exception) {
                    throw new UncheckedIOException(exception);
                }
            });
        } finally {
            // The terrain may be edited before the next build
            for (NavMeshSource source : sources) {
                if (source instanceof SceneSource) {
                    ((SceneSource) source).clearCache();
                }
            }
        }
        navMesh.setTiles(tiles);
        for (NavLink link : links) {
            navMesh.addLink(link);
        }
        return navMesh;
    }

    /**
     * Moves each bit of a number to twice its position.
     */
    private static long interleave(int number) {
        long result = 0L;
        for (int bit = 0; bit < 31; ++bit) {
            result |= (long) (number >> bit & 1) << 2 * bit;
        }
        return result;
    }
}
