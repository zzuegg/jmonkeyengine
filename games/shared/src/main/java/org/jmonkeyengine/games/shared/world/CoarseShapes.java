package org.jmonkeyengine.games.shared.world;

import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gives detailed meshes two more levels of detail, which are much coarser. Bounced light looks at the surroundings of
 * many places in tiny pictures, for which the full trees and rocks would be a waste. Nothing else uses these levels.
 */
public final class CoarseShapes {

    /** Meshes with fewer triangles stay as they are. */
    private static final int ENOUGH = 600;
    /** The material definition of leaves. Their meshes lose some of them. */
    private static final String LEAVES = "Foliage";
    /** At least one of so many leaves stays, so that a crown still looks closed. */
    private static final int THINNEST = 5;
    /** How many cells the longest side of a solid mesh is divided into. */
    private static final int CELLS = 40;
    /** The same for the coarsest level, in which a crown is a rough ball. */
    private static final int FEW_CELLS = 7;
    /** Normals with a smaller dot product belong to two sides of a wall. The faces of a box corner stay together. */
    private static final float OTHER_SIDE = -0.3f;

    private CoarseShapes() {
    }

    /** Adds the levels to all detailed meshes below a node. Meshes that already have levels keep them. */
    public static void add(Spatial scene) {
        scene.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry geometry && geometry.getMesh() != null) {
                add(geometry.getMesh(), geometry.getMaterial() != null
                        && LEAVES.equals(geometry.getMaterial().getMaterialDef().getName()));
            }
        });
    }

    private static void add(Mesh mesh, boolean leaves) {
        if (mesh.getMode() != Mesh.Mode.Triangles || mesh.getNumLodLevels() > 0 || mesh.getTriangleCount() <= ENOUGH
                || mesh.getBuffer(Type.Index) == null || mesh.isAnimated() || mesh.hasMorphTargets()) {
            return;
        }
        IndexBuffer indices = mesh.getIndexBuffer();
        int[] full = new int[indices.size()];
        for (int i = 0; i < full.length; i++) {
            full[i] = indices.get(i);
        }
        FloatBuffer positions = mesh.getFloatBuffer(Type.Position);
        // Leaves have no inside.
        FloatBuffer normals = leaves ? null : mesh.getFloatBuffer(Type.Normal);
        int[] coarse = leaves
                ? thinOut(full, findParts(full, mesh.getVertexCount()), Math.min(THINNEST, full.length / 3 / ENOUGH + 1))
                : join(full, positions, normals, mesh.getVertexCount(), CELLS);
        int[] coarsest = join(full, positions, normals, mesh.getVertexCount(), FEW_CELLS);
        List<VertexBuffer> levels = new ArrayList<>(List.of(mesh.getBuffer(Type.Index)));
        int size = full.length;
        for (int[] level : List.of(coarse, coarsest)) {
            if (level.length > 0 && level.length < size * 0.7) {
                levels.add(createLevel(level));
                size = level.length;
            }
        }
        if (levels.size() > 1) {
            mesh.setLodLevels(levels.toArray(new VertexBuffer[0]));
        }
    }

    private static VertexBuffer createLevel(int[] indices) {
        VertexBuffer level = new VertexBuffer(Type.Index);
        level.setupData(VertexBuffer.Usage.Static, 3, VertexBuffer.Format.UnsignedInt,
                BufferUtils.createIntBuffer(indices));
        return level;
    }

    /** Returns for each vertex the number of the connected part that it belongs to, or -1 if no triangle uses it. */
    static int[] findParts(int[] indices, int vertexCount) {
        int[] parent = new int[vertexCount];
        for (int i = 0; i < vertexCount; i++) {
            parent[i] = i;
        }
        for (int i = 0; i < indices.length; i += 3) {
            int root = findRoot(parent, indices[i]);
            parent[findRoot(parent, indices[i + 1])] = root;
            parent[findRoot(parent, indices[i + 2])] = root;
        }
        int[] parts = new int[vertexCount];
        int[] numbers = new int[vertexCount];
        Arrays.fill(parts, -1);
        int count = 0;
        for (int index : indices) {
            int root = findRoot(parent, index);
            if (numbers[root] == 0) {
                numbers[root] = ++count;
            }
            parts[index] = numbers[root] - 1;
        }
        return parts;
    }

    private static int findRoot(int[] parent, int vertex) {
        while (parent[vertex] != vertex) {
            parent[vertex] = parent[parent[vertex]];
            vertex = parent[vertex];
        }
        return vertex;
    }

    /** Keeps one of several parts. */
    static int[] thinOut(int[] indices, int[] parts, int step) {
        int[] result = new int[indices.length];
        int size = 0;
        for (int i = 0; i < indices.length; i += 3) {
            if (parts[indices[i]] % step == 0) {
                for (int k = 0; k < 3; k++) {
                    result[size++] = indices[i + k];
                }
            }
        }
        return Arrays.copyOf(result, size);
    }

    /**
     * Joins the vertices in each cell of a grid, and leaves out triangles that vanish or cover others. The two sides of
     * a thin wall stay apart.
     *
     * @param normals tell the sides apart, or null if there are none
     */
    static int[] join(int[] indices, FloatBuffer positions, FloatBuffer normals, int vertexCount, int cells) {
        float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < vertexCount * 3; i++) {
            min[i % 3] = Math.min(min[i % 3], positions.get(i));
            max[i % 3] = Math.max(max[i % 3], positions.get(i));
        }
        float cell = Math.max(max[0] - min[0], Math.max(max[1] - min[1], max[2] - min[2])) / cells;
        if (!(cell > 0f)) {
            return indices;
        }
        Map<Integer, List<Integer>> kept = new HashMap<>();
        int[] joined = new int[vertexCount];
        for (int i = 0; i < vertexCount; i++) {
            int key = 0;
            for (int k = 0; k < 3; k++) {
                key = key * (cells + 1) + (int) ((positions.get(i * 3 + k) - min[k]) / cell);
            }
            joined[i] = findSameSide(kept.computeIfAbsent(key, k -> new ArrayList<>(1)), i, normals);
        }
        Set<List<Integer>> known = new HashSet<>();
        int[] result = new int[indices.length];
        int size = 0;
        for (int i = 0; i < indices.length; i += 3) {
            int a = joined[indices[i]];
            int b = joined[indices[i + 1]];
            int c = joined[indices[i + 2]];
            int smallest = Math.min(a, Math.min(b, c));
            int largest = Math.max(a, Math.max(b, c));
            if (a != b && b != c && c != a && known.add(List.of(smallest, a + b + c - smallest - largest, largest))) {
                result[size++] = a;
                result[size++] = b;
                result[size++] = c;
            }
        }
        return Arrays.copyOf(result, size);
    }

    /** Returns a vertex that was kept in the same cell and does not look the other way, or else keeps this one. */
    private static int findSameSide(List<Integer> kept, int vertex, FloatBuffer normals) {
        for (int other : kept) {
            if (normals == null || dot(normals, vertex, other) > OTHER_SIDE) {
                return other;
            }
        }
        kept.add(vertex);
        return vertex;
    }

    private static float dot(FloatBuffer vectors, int a, int b) {
        return vectors.get(a * 3) * vectors.get(b * 3) + vectors.get(a * 3 + 1) * vectors.get(b * 3 + 1)
                + vectors.get(a * 3 + 2) * vectors.get(b * 3 + 2);
    }
}
