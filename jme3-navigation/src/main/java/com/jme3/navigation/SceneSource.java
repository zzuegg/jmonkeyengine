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

import com.jme3.anim.SkinningControl;
import com.jme3.animation.SkeletonControl;
import com.jme3.bounding.BoundingBox;
import com.jme3.effect.ParticleEmitter;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.BatchNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.terrain.geomipmap.TerrainPatch;
import com.jme3.terrain.streaming.StreamingTerrain;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.recast4j.recast.geom.ChunkyTriMesh;

/**
 * A copy of the triangles of a scene, so that background threads can use them while the scene
 * changes. Only streamed terrain is read later. Create it on the thread that owns the scene.
 */
final class SceneSource implements NavMeshSource {

    private static final Logger logger = Logger.getLogger(SceneSource.class.getName());
    /** Meshes with more triangles than this are divided, so that a tile only looks at its part. */
    private static final int DIVIDE_ABOVE = 512;
    private static final int TRIANGLES_PER_CHUNK = 64;
    private static final String TERRAIN_PATCHES = "Terrain patches";

    private final List<Item> items = new ArrayList<>();
    private final List<StreamingTerrainSource> terrains = new ArrayList<>();
    private final BoundingBox bounds;

    /**
     * @param scene the scene to copy (not null, unaffected)
     */
    SceneSource(Spatial scene) {
        this(scene, new IdentityHashMap<>());
    }

    /**
     * @param scene the scene to copy (not null, unaffected)
     * @param meshes the meshes that were copied already (not null, modified)
     */
    SceneSource(Spatial scene, Map<Mesh, LocalMesh> meshes) {
        add(scene, NavArea.get(scene), meshes);

        boolean endless = false;
        BoundingBox all = null;
        for (Item item : items) {
            all = merge(all, item.bounds);
        }
        for (NavMeshSource terrain : terrains) {
            endless |= terrain.getBounds() == null;
            all = endless ? all : merge(all, terrain.getBounds());
        }
        bounds = endless ? null : all == null ? new BoundingBox(new Vector3f(), 0f, 0f, 0f) : all;
    }

    static BoundingBox merge(BoundingBox all, BoundingBox box) {
        if (all == null) {
            return new BoundingBox(box);
        }
        all.mergeLocal(box);
        return all;
    }

    /**
     * Returns whether there is nothing to walk on or to walk around.
     */
    boolean isEmpty() {
        return items.isEmpty() && terrains.isEmpty();
    }

    private void add(Spatial spatial, Integer inheritedArea, Map<Mesh, LocalMesh> meshes) {
        Object ownArea = spatial.getUserData(NavArea.USER_DATA);
        Integer area = ownArea instanceof Integer ? (Integer) ownArea : inheritedArea;
        if (area == null && (spatial.getControl(SkinningControl.class) != null
                || spatial.getControl(SkeletonControl.class) != null
                || spatial instanceof ParticleEmitter)) {
            return; // characters and effects
        }

        if (spatial instanceof Geometry) {
            if (area == null || area != NavArea.IGNORED) {
                addGeometry((Geometry) spatial, area == null ? NavArea.GROUND : area, meshes);
            }
            return;
        }

        if (spatial instanceof StreamingTerrain && (area == null || area != NavArea.IGNORED)) {
            terrains.add(new StreamingTerrainSource((StreamingTerrain) spatial,
                    area == null ? NavArea.GROUND : area));
        }
        for (Spatial child : ((Node) spatial).getChildren()) {
            boolean drawingOnly = spatial instanceof BatchNode && ((BatchNode) spatial).isBatch(child)
                    || spatial instanceof StreamingTerrain && TERRAIN_PATCHES.equals(child.getName());
            if (!drawingOnly) {
                add(child, area, meshes);
            }
        }
    }

    private void addGeometry(Geometry geometry, int area, Map<Mesh, LocalMesh> meshes) {
        Mesh mesh = geometry.getMesh();
        RenderQueue.Bucket bucket = geometry.getQueueBucket();
        if (mesh == null || geometry instanceof InstancedGeometry
                || bucket == RenderQueue.Bucket.Sky || bucket == RenderQueue.Bucket.Gui) {
            return;
        }
        LocalMesh local = meshes.get(mesh);
        if (local == null) {
            local = LocalMesh.create(geometry);
            meshes.put(mesh, local);
        }
        if (local.indices.length > 0) {
            // Not getWorldMatrix, which is only right after the scene was updated
            Matrix4f transform = geometry.isIgnoreTransform() ? new Matrix4f()
                    : geometry.getWorldTransform().toTransformMatrix();
            Item item = new Item(local, transform, area);
            if (Vector3f.isValidVector(item.bounds.getCenter())) {
                items.add(item);
            }
        }
    }

    @Override
    public BoundingBox getBounds() {
        return bounds;
    }

    /**
     * Forgets the heights of streamed terrains, so that they are read again.
     */
    void clearCache() {
        for (StreamingTerrainSource terrain : terrains) {
            terrain.clearCache();
        }
    }

    @Override
    public void collect(BoundingBox region, NavGeometry geometry) throws IOException {
        for (Item item : items) {
            if (overlaps(region, item.bounds)) {
                item.collect(region, geometry);
            }
        }
        for (NavMeshSource terrain : terrains) {
            if (terrain.getBounds() == null || overlaps(region, terrain.getBounds())) {
                terrain.collect(region, geometry);
            }
        }
    }

    /**
     * Compares X and Z only.
     */
    static boolean overlaps(BoundingBox a, BoundingBox b) {
        return Math.abs(a.getCenter().x - b.getCenter().x) <= a.getXExtent() + b.getXExtent()
                && Math.abs(a.getCenter().z - b.getCenter().z) <= a.getZExtent() + b.getZExtent();
    }

    /**
     * The triangles of a mesh, shared by all geometries that use it.
     */
    static final class LocalMesh {
        private static final LocalMesh EMPTY = new LocalMesh(new float[0], new int[0]);

        final float[] positions;
        final int[] indices;

        private LocalMesh(float[] positions, int[] indices) {
            this.positions = positions;
            this.indices = indices;
        }

        static LocalMesh create(Geometry geometry) {
            Mesh mesh = geometry.getMesh();
            VertexBuffer buffer = mesh.getBuffer(VertexBuffer.Type.Position);
            switch (mesh.getMode()) {
                case Triangles:
                case TriangleStrip:
                case TriangleFan:
                    break;
                default:
                    return EMPTY;
            }
            if (buffer == null || buffer.getData() == null || buffer.getNumElements() == 0) {
                return EMPTY;
            }
            if (!(buffer.getData() instanceof FloatBuffer) || buffer.getNumComponents() != 3) {
                logger.log(Level.WARNING, "{0} isn''t part of the navigation mesh, because its "
                        + "positions are not made of 3 floats.", geometry);
                return EMPTY;
            }
            FloatBuffer data = ((FloatBuffer) buffer.getData()).duplicate();
            data.rewind();
            float[] positions = new float[data.limit() / 3 * 3];
            data.get(positions);

            if (geometry instanceof TerrainPatch) {
                // The mesh has all vertices, but the indices of the current level of detail.
                return new LocalMesh(positions, gridIndices(((TerrainPatch) geometry).getSize()));
            }

            IndexBuffer source = mesh.getIndicesAsList();
            int[] indices = new int[source.size() / 3 * 3];
            int size = 0;
            int numVertices = positions.length / 3;
            for (int i = 0; i < indices.length; i += 3) {
                int a = source.get(i);
                int b = source.get(i + 1);
                int c = source.get(i + 2);
                if (a != b && b != c && a != c
                        && a < numVertices && b < numVertices && c < numVertices) {
                    indices[size++] = a;
                    indices[size++] = b;
                    indices[size++] = c;
                }
            }
            return new LocalMesh(positions, Arrays.copyOf(indices, size));
        }
    }

    /**
     * Creates the triangles of a square grid of heights, stored row by row (x varies fastest).
     *
     * @param size the number of samples along the edge
     */
    static int[] gridIndices(int size) {
        int[] indices = new int[(size - 1) * (size - 1) * 6];
        int i = 0;
        for (int z = 0; z < size - 1; ++z) {
            for (int x = 0; x < size - 1; ++x) {
                int corner = z * size + x;
                indices[i++] = corner;
                indices[i++] = corner + size;
                indices[i++] = corner + 1;
                indices[i++] = corner + 1;
                indices[i++] = corner + size;
                indices[i++] = corner + size + 1;
            }
        }
        return indices;
    }

    /**
     * A mesh at a place in the world.
     */
    private static final class Item {
        final LocalMesh mesh;
        final Matrix4f transform;
        final int area;
        final BoundingBox bounds;
        private float[] worldPositions;
        private ChunkyTriMesh chunks;

        Item(LocalMesh mesh, Matrix4f transform, int area) {
            this.mesh = mesh;
            this.transform = transform;
            this.area = area;

            float[] positions = transform();
            Vector3f min = new Vector3f(Vector3f.POSITIVE_INFINITY);
            Vector3f max = new Vector3f(Vector3f.NEGATIVE_INFINITY);
            for (int index : mesh.indices) {
                float x = positions[index * 3];
                float y = positions[index * 3 + 1];
                float z = positions[index * 3 + 2];
                min.set(Math.min(min.x, x), Math.min(min.y, y), Math.min(min.z, z));
                max.set(Math.max(max.x, x), Math.max(max.y, y), Math.max(max.z, z));
            }
            bounds = new BoundingBox(min, max);
        }

        private float[] transform() {
            float[] result = new float[mesh.positions.length];
            Vector3f position = new Vector3f();
            for (int i = 0; i < result.length; i += 3) {
                position.set(mesh.positions[i], mesh.positions[i + 1], mesh.positions[i + 2]);
                transform.mult(position, position);
                result[i] = position.x;
                result[i + 1] = position.y;
                result[i + 2] = position.z;
            }
            return result;
        }

        private int[] orient(int[] indices) {
            if (transform.determinant() >= 0f) {
                return indices;
            }
            int[] result = new int[indices.length]; // mirrored, so front and back are swapped
            for (int i = 0; i < indices.length; i += 3) {
                result[i] = indices[i];
                result[i + 1] = indices[i + 2];
                result[i + 2] = indices[i + 1];
            }
            return result;
        }

        void collect(BoundingBox region, NavGeometry geometry) {
            if (mesh.indices.length <= DIVIDE_ABOVE * 3) {
                geometry.addTriangles(transform(), orient(mesh.indices), area);
                return;
            }
            synchronized (this) {
                if (chunks == null) {
                    worldPositions = transform();
                    int[] indices = orient(mesh.indices);
                    chunks = new ChunkyTriMesh(worldPositions, indices, indices.length / 3,
                            TRIANGLES_PER_CHUNK);
                }
            }
            float[] min = {region.getCenter().x - region.getXExtent(),
                region.getCenter().z - region.getZExtent()};
            float[] max = {region.getCenter().x + region.getXExtent(),
                region.getCenter().z + region.getZExtent()};
            for (ChunkyTriMesh.ChunkyTriMeshNode node : chunks.getChunksOverlappingRect(min, max)) {
                geometry.addTriangles(worldPositions, node.tris, area);
            }
        }
    }
}
