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
package com.jme3.meshopt;

import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_SimplifyVertex_Lock;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_buildMeshletsBound;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_buildMeshletsFlex;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_computeMeshletBounds;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_computeSphereBounds;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_optimizeMeshletLevel;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_partitionClusters;

import com.jme3.scene.mesh.MeshletData;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.meshoptimizer.MeshoptBounds;
import org.lwjgl.util.meshoptimizer.MeshoptMeshlet;

/**
 * Splits a mesh into meshlets, then repeatedly simplifies small groups of them
 * into about half as many, up to the coarsest version that keeps the shape.
 * <p>
 * The edges between groups don't change while a group is simplified, so two
 * neighbors fit together whether or not either one is replaced by its coarser
 * version. The next round makes different groups, so those edges are
 * simplified then. The method is the one of the Nanite presentation (Brian
 * Karis, 2021) and follows clusterlod.h of meshoptimizer.
 */
final class MeshletBuilder {

    private static final int MIN_TRIANGLES = MeshletData.MAX_TRIANGLES / 3;
    /**
     * Allows smaller meshlets where a full one would be stretched out.
     */
    private static final float SPLIT_FACTOR = 2f;
    /**
     * How many meshlets are simplified together. Large groups have fewer
     * edges that can't change.
     */
    private static final int GROUP_SIZE = 16;
    /**
     * How much of a group simplification aims to keep.
     */
    private static final float TARGET_RATIO = 0.5f;
    /**
     * A group that keeps more than this isn't worth a level of its own.
     */
    private static final float MAX_RATIO = 0.85f;
    /**
     * Growth of error and sphere on every level. It keeps the order intact
     * despite rounding, also in the lower precision of shaders.
     */
    private static final float GROWTH = 1.0001f;
    private static final int OPTIMIZE_LEVEL = 3;

    /**
     * An error, and the sphere at which it is projected to the screen.
     */
    private static final class LodBounds {

        private final float x;
        private final float y;
        private final float z;
        private final float radius;
        private final float error;

        private LodBounds(float x, float y, float z, float radius, float error) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.radius = radius;
            this.error = error;
        }

        private LodBounds withError(float newError) {
            return new LodBounds(x, y, z, radius, newError);
        }
    }

    private static final class Meshlet {

        private int level;
        private int[] vertices;
        /**
         * Three indices into the vertices of the meshlet per triangle.
         */
        private byte[] triangles;
        /**
         * Center and radius, then cone axis and cutoff.
         */
        private float[] bounds;
        private LodBounds own;
        private LodBounds parent;

        private void appendIndices(IntBuffer target) {
            for (byte local : triangles) {
                target.put(vertices[local & 0xff]);
            }
        }
    }

    private final Simplifier simplifier;
    private final List<Meshlet> finished = new ArrayList<>();

    private MeshletBuilder(Simplifier simplifier) {
        this.simplifier = simplifier;
    }

    /**
     * Builds the meshlets of all levels.
     *
     * @param mesh the mesh, with at least one triangle
     * @param simplifier the simplifier for the mesh
     * @return the meshlets, from fine to coarse
     */
    static MeshletData build(TriangleMesh mesh, Simplifier simplifier) {
        MeshletBuilder builder = new MeshletBuilder(simplifier);
        builder.buildLevels(mesh.getIndices());
        return builder.pack(mesh.isDeformed());
    }

    private void buildLevels(int[] indices) {
        List<Meshlet> pending = split(indices, 0, null);
        for (int level = 0; !pending.isEmpty(); level++) {
            List<List<Meshlet>> groups = group(pending);
            try (NativeArena arena = new NativeArena()) {
                ByteBuffer locks = lockEdges(arena, groups);
                int nextLevel = level + 1;
                // The groups don't depend on each other, and the order of the
                // result is the order of the groups.
                List<List<Meshlet>> results = IntStream.range(0, groups.size()).parallel()
                        .mapToObj(i -> simplify(groups.get(i), locks, nextLevel))
                        .collect(Collectors.toList());
                pending = new ArrayList<>();
                for (int i = 0; i < groups.size(); i++) {
                    finished.addAll(groups.get(i));
                    pending.addAll(results.get(i));
                }
            }
        }
    }

    /**
     * Splits triangles into meshlets.
     *
     * @param own the error of the triangles, or null for full detail
     */
    private List<Meshlet> split(int[] indices, int level, LodBounds own) {
        FloatBuffer positions = simplifier.getPositions();
        int vertexCount = simplifier.getVertexCount();
        try (NativeArena arena = new NativeArena(); MemoryStack stack = MemoryStack.stackPush()) {
            int bound = Math.toIntExact(meshopt_buildMeshletsBound(
                    indices.length, MeshletData.MAX_VERTICES, MIN_TRIANGLES));
            MeshoptMeshlet.Buffer meshlets = arena.meshlets(bound);
            IntBuffer vertices = arena.ints(indices.length);
            ByteBuffer triangles = arena.bytes(indices.length);
            int count = (int) meshopt_buildMeshletsFlex(meshlets, vertices, triangles,
                    arena.ints(indices), positions, vertexCount, 3 * Float.BYTES,
                    MeshletData.MAX_VERTICES, MIN_TRIANGLES, MeshletData.MAX_TRIANGLES,
                    0f, SPLIT_FACTOR);

            MeshoptBounds bounds = MeshoptBounds.malloc(stack);
            List<Meshlet> result = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                MeshoptMeshlet source = meshlets.get(i);
                IntBuffer sourceVertices = vertices.duplicate();
                sourceVertices.position(source.vertex_offset());
                sourceVertices.limit(source.vertex_offset() + source.vertex_count());
                ByteBuffer sourceTriangles = triangles.duplicate();
                sourceTriangles.position(source.triangle_offset());
                sourceTriangles.limit(source.triangle_offset() + source.triangle_count() * 3);
                meshopt_optimizeMeshletLevel(sourceVertices, sourceTriangles, OPTIMIZE_LEVEL);
                meshopt_computeMeshletBounds(sourceVertices, sourceTriangles, positions,
                        vertexCount, 3 * Float.BYTES, bounds);

                Meshlet meshlet = new Meshlet();
                meshlet.level = level;
                meshlet.vertices = new int[source.vertex_count()];
                sourceVertices.get(meshlet.vertices);
                meshlet.triangles = new byte[source.triangle_count() * 3];
                sourceTriangles.get(meshlet.triangles);
                boolean flat = bounds.cone_cutoff() == 0f && bounds.cone_axis(0) == 0f
                        && bounds.cone_axis(1) == 0f && bounds.cone_axis(2) == 0f;
                if (flat) {
                    // No triangle has an area, which leaves the bounds empty.
                    computeVertexBounds(arena, meshlet.vertices, bounds);
                }
                meshlet.bounds = new float[]{
                    bounds.center(0), bounds.center(1), bounds.center(2), bounds.radius(),
                    bounds.cone_axis(0), bounds.cone_axis(1), bounds.cone_axis(2),
                    flat ? 1f : bounds.cone_cutoff()
                };
                meshlet.own = own != null ? own : new LodBounds(bounds.center(0),
                        bounds.center(1), bounds.center(2), bounds.radius(), 0f);
                result.add(meshlet);
            }
            return result;
        }
    }

    private void computeVertexBounds(NativeArena arena, int[] vertices, MeshoptBounds store) {
        FloatBuffer positions = simplifier.getPositions();
        FloatBuffer points = arena.floats(vertices.length * 3);
        for (int vertex : vertices) {
            for (int axis = 0; axis < 3; axis++) {
                points.put(positions.get(vertex * 3 + axis));
            }
        }
        points.flip();
        meshopt_computeSphereBounds(points, vertices.length, 3 * Float.BYTES, null, 0, store);
    }

    /**
     * Collects meshlets that are close to each other and share many edges.
     */
    private List<List<Meshlet>> group(List<Meshlet> meshlets) {
        if (meshlets.size() <= GROUP_SIZE) {
            return Collections.singletonList(meshlets);
        }
        int[] remap = simplifier.getPositionRemap();
        int indexCount = 0;
        for (Meshlet meshlet : meshlets) {
            indexCount = Math.addExact(indexCount, meshlet.triangles.length);
        }
        try (NativeArena arena = new NativeArena()) {
            IntBuffer indices = arena.ints(indexCount);
            IntBuffer counts = arena.ints(meshlets.size());
            for (Meshlet meshlet : meshlets) {
                meshlet.appendIndices(indices);
                counts.put(meshlet.triangles.length);
            }
            indices.flip();
            counts.flip();
            for (int i = 0; i < indexCount; i++) {
                indices.put(i, remap[indices.get(i)]);
            }

            IntBuffer groupIds = arena.ints(meshlets.size());
            int groupCount = (int) meshopt_partitionClusters(groupIds, indices, counts,
                    simplifier.getPositions(), simplifier.getVertexCount(), 3 * Float.BYTES,
                    GROUP_SIZE);
            List<List<Meshlet>> result = new ArrayList<>(groupCount);
            for (int i = 0; i < groupCount; i++) {
                result.add(new ArrayList<>());
            }
            for (int i = 0; i < meshlets.size(); i++) {
                result.get(groupIds.get(i)).add(meshlets.get(i));
            }
            return result;
        }
    }

    /**
     * Locks all vertices that lie on the edge between two groups, together
     * with all others at the same position.
     */
    private ByteBuffer lockEdges(NativeArena arena, List<List<Meshlet>> groups) {
        int[] remap = simplifier.getPositionRemap();
        byte[] fixed = simplifier.getFixedLocks();
        // For each position, the last group that used it, counted from 1.
        int[] users = new int[remap.length];
        boolean[] shared = new boolean[remap.length];
        int groupNumber = 0;
        for (List<Meshlet> group : groups) {
            groupNumber++;
            for (Meshlet meshlet : group) {
                for (int vertex : meshlet.vertices) {
                    int position = remap[vertex];
                    if (users[position] != 0 && users[position] != groupNumber) {
                        shared[position] = true;
                    }
                    users[position] = groupNumber;
                }
            }
        }
        ByteBuffer locks = arena.bytes(remap.length);
        for (int v = 0; v < remap.length; v++) {
            int lock = shared[remap[v]] ? meshopt_SimplifyVertex_Lock : 0;
            locks.put(v, (byte) (fixed[v] | lock));
        }
        return locks;
    }

    /**
     * Creates the coarser version of a group, and sets the parent error of
     * its meshlets.
     *
     * @return the coarser meshlets, none if the group can't be simplified
     */
    private List<Meshlet> simplify(List<Meshlet> group, ByteBuffer locks, int level) {
        int indexCount = 0;
        for (Meshlet meshlet : group) {
            indexCount += meshlet.triangles.length;
        }
        int[] merged = new int[indexCount];
        IntBuffer target = IntBuffer.wrap(merged);
        for (Meshlet meshlet : group) {
            meshlet.appendIndices(target);
        }

        LodBounds previous = merge(group);
        LodBounds parent = previous.withError(Float.POSITIVE_INFINITY);
        List<Meshlet> result = Collections.emptyList();
        // A single meshlet can't get any cheaper to draw.
        if (group.size() > 1) {
            int targetCount = (int) (indexCount / 3 * TARGET_RATIO) * 3;
            float[] error = new float[1];
            int[] simplified = simplifier.simplifyPiece(merged, locks, targetCount, error);
            if (simplified.length > 0 && simplified.length <= indexCount * MAX_RATIO) {
                // The error of this step adds to the shift of earlier steps
                // at worst, but the maximum is what is seen in practice.
                parent = previous.withError(Math.max(previous.error, error[0]) * GROWTH);
                result = split(simplified, level, parent);
            }
        }
        for (Meshlet meshlet : group) {
            meshlet.parent = parent;
        }
        return result;
    }

    /**
     * Returns bounds that contain those of all meshlets in a group.
     */
    private static LodBounds merge(List<Meshlet> group) {
        try (NativeArena arena = new NativeArena(); MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer centers = arena.floats(group.size() * 3);
            FloatBuffer radii = arena.floats(group.size());
            float error = 0f;
            for (Meshlet meshlet : group) {
                LodBounds own = meshlet.own;
                centers.put(own.x).put(own.y).put(own.z);
                radii.put(own.radius);
                error = Math.max(error, own.error);
            }
            centers.flip();
            radii.flip();
            MeshoptBounds merged = MeshoptBounds.malloc(stack);
            meshopt_computeSphereBounds(centers, group.size(), 3 * Float.BYTES, radii,
                    Float.BYTES, merged);

            float x = merged.center(0);
            float y = merged.center(1);
            float z = merged.center(2);
            // Make sure that the sphere really contains the others.
            double radius = merged.radius();
            for (Meshlet meshlet : group) {
                double dx = (double) meshlet.own.x - x;
                double dy = (double) meshlet.own.y - y;
                double dz = (double) meshlet.own.z - z;
                radius = Math.max(radius,
                        Math.sqrt(dx * dx + dy * dy + dz * dz) + meshlet.own.radius);
            }
            return new LodBounds(x, y, z, (float) (radius * GROWTH), error);
        }
    }

    private MeshletData pack(boolean deformed) {
        int vertexCount = 0;
        int triangleCount = 0;
        for (Meshlet meshlet : finished) {
            vertexCount = Math.addExact(vertexCount, meshlet.vertices.length);
            triangleCount = Math.addExact(triangleCount, meshlet.triangles.length / 3);
        }
        ByteBuffer vertices = allocate(vertexCount, Integer.BYTES);
        ByteBuffer triangles = allocate(triangleCount, Integer.BYTES);
        ByteBuffer meshlets = allocate(finished.size(), MeshletData.MESHLET_STRIDE);
        for (Meshlet meshlet : finished) {
            int count = meshlet.triangles.length / 3;
            meshlets.putInt(vertices.position() / Integer.BYTES);
            meshlets.putInt(triangles.position() / Integer.BYTES);
            meshlets.putInt(meshlet.vertices.length | count << 16);
            meshlets.putInt(meshlet.level);
            for (float value : meshlet.bounds) {
                meshlets.putFloat(value);
            }
            putSphere(meshlets, meshlet.own);
            putSphere(meshlets, meshlet.parent);
            meshlets.putFloat(meshlet.own.error).putFloat(meshlet.parent.error);
            meshlets.putFloat(0f).putFloat(0f);

            for (int vertex : meshlet.vertices) {
                vertices.putInt(vertex);
            }
            for (int t = 0; t < count; t++) {
                triangles.put(meshlet.triangles, t * 3, 3).put((byte) 0);
            }
        }
        vertices.flip();
        triangles.flip();
        meshlets.flip();
        return new MeshletData(vertices, triangles, meshlets, deformed);
    }

    private static void putSphere(ByteBuffer target, LodBounds bounds) {
        target.putFloat(bounds.x).putFloat(bounds.y).putFloat(bounds.z).putFloat(bounds.radius);
    }

    private static ByteBuffer allocate(int count, int size) {
        return BufferUtils.createByteBuffer(Math.multiplyExact(count, size))
                .order(ByteOrder.LITTLE_ENDIAN);
    }
}
