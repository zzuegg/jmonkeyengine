package org.jmonkeyengine.games.jaime.world;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.scene.VertexBuffer;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Triangles that things can stand on and bump into, in a bounding volume tree. The mesh can move as a
 * whole, which is how moving platforms work: its triangles stay as they are and queries move into its space.
 */
public final class CollisionMesh {

    private static final int LEAF_SIZE = 4;

    /** Receives the triangles near a query, in the space of the mesh. */
    interface TriangleVisitor {
        void visit(float[] vertices, int offset);
    }

    final Vector3f position = new Vector3f();
    final Quaternion rotation = new Quaternion();
    private final Vector3f velocity = new Vector3f();
    private boolean enabled = true;
    private boolean hidingView = true;
    private boolean solid = true;

    private final float[] vertices;      // 9 floats per triangle
    private float[] bounds = new float[6 * 64];
    private int[] children = new int[2 * 64]; // inner: index of the left and right child; leaf: ~first, count
    private int nodeCount;
    private final int[] order;

    /** @param triangles nine floats per triangle, wound counterclockwise seen from outside */
    public CollisionMesh(float[] triangles) {
        int count = triangles.length / 9;
        order = new int[count];
        for (int i = 0; i < count; i++) {
            order[i] = i;
        }
        vertices = new float[triangles.length];
        if (count > 0) {
            build(triangles, 0, count);
        }
        for (int i = 0; i < count; i++) {
            System.arraycopy(triangles, order[i] * 9, vertices, i * 9, 9);
        }
    }

    /** Whether the camera stays in front of it. False for small moving things, which would push the camera to and fro. */
    public void setHidingView(boolean hidingView) {
        this.hidingView = hidingView;
    }

    boolean isHidingView() {
        return hidingView;
    }

    /** False for something that only keeps the camera out, while everybody else goes through it. */
    public void setSolid(boolean solid) {
        this.solid = solid;
    }

    boolean isSolid() {
        return solid;
    }

    /** Collects every geometry below a spatial, except those marked with the user data "collide" = false. */
    public static CollisionMesh of(Spatial spatial, Matrix4f toMeshSpace) {
        List<float[]> parts = new ArrayList<>();
        collect(spatial, toMeshSpace, parts);
        int length = 0;
        for (float[] part : parts) {
            length += part.length;
        }
        float[] all = new float[length];
        int at = 0;
        for (float[] part : parts) {
            System.arraycopy(part, 0, all, at, part.length);
            at += part.length;
        }
        return new CollisionMesh(all);
    }

    private static void collect(Spatial spatial, Matrix4f toMeshSpace, List<float[]> out) {
        if (!Level.flag(spatial, "collide", true)) {
            return;
        }
        if (spatial instanceof Geometry geometry) {
            Mesh mesh = geometry.getMesh();
            if (mesh.getMode() != Mesh.Mode.Triangles || mesh.getBuffer(VertexBuffer.Type.Position) == null) {
                return;
            }
            Matrix4f m = toMeshSpace.mult(geometry.getWorldMatrix());
            FloatBuffer positions = mesh.getFloatBuffer(VertexBuffer.Type.Position);
            IndexBuffer indices = mesh.getIndicesAsList();
            float[] tris = new float[mesh.getTriangleCount() * 9];
            Vector3f v = new Vector3f();
            for (int i = 0; i < tris.length / 3; i++) {
                BufferUtils.populateFromBuffer(v, positions, indices.get(i));
                m.mult(v, v);
                tris[i * 3] = v.x;
                tris[i * 3 + 1] = v.y;
                tris[i * 3 + 2] = v.z;
            }
            out.add(tris);
        } else if (spatial instanceof com.jme3.scene.Node node) {
            for (Spatial child : node.getChildren()) {
                collect(child, toMeshSpace, out);
            }
        }
    }

    private int build(float[] tris, int first, int count) {
        int node = nodeCount++;
        if (node * 6 + 6 > bounds.length) {
            bounds = java.util.Arrays.copyOf(bounds, bounds.length * 2);
            children = java.util.Arrays.copyOf(children, children.length * 2);
        }
        int b = node * 6;
        for (int k = 0; k < 3; k++) {
            float min = Float.POSITIVE_INFINITY;
            float max = Float.NEGATIVE_INFINITY;
            for (int i = first; i < first + count; i++) {
                for (int c = 0; c < 3; c++) {
                    float x = tris[order[i] * 9 + c * 3 + k];
                    min = Math.min(min, x);
                    max = Math.max(max, x);
                }
            }
            bounds[b + k] = min;
            bounds[b + 3 + k] = max;
        }
        if (count <= LEAF_SIZE) {
            children[node * 2] = ~first;
            children[node * 2 + 1] = count;
            return node;
        }
        int axis = 0;
        for (int k = 1; k < 3; k++) {
            if (bounds[b + 3 + k] - bounds[b + k] > bounds[b + 3 + axis] - bounds[b + axis]) {
                axis = k;
            }
        }
        int half = count / 2;
        select(tris, first, first + count - 1, first + half, axis);
        int left = build(tris, first, half);
        int right = build(tris, first + half, count - half);
        children[node * 2] = left;
        children[node * 2 + 1] = right;
        return node;
    }

    private static float center(float[] tris, int triangle, int axis) {
        int o = triangle * 9 + axis;
        return tris[o] + tris[o + 3] + tris[o + 6];
    }

    /** Quickselect: puts the k-th triangle along the axis at index k, smaller ones before it. */
    private void select(float[] tris, int lo, int hi, int k, int axis) {
        while (lo < hi) {
            float pivot = center(tris, order[(lo + hi) >>> 1], axis);
            int i = lo;
            int j = hi;
            while (i <= j) {
                while (center(tris, order[i], axis) < pivot) {
                    i++;
                }
                while (center(tris, order[j], axis) > pivot) {
                    j--;
                }
                if (i <= j) {
                    int t = order[i];
                    order[i++] = order[j];
                    order[j--] = t;
                }
            }
            if (k <= j) {
                hi = j;
            } else if (k >= i) {
                lo = i;
            } else {
                return;
            }
        }
    }

    /** Visits the triangles whose tree leaves touch the box, given in the space of the mesh. */
    void visit(float x0, float y0, float z0, float x1, float y1, float z1, TriangleVisitor visitor) {
        if (nodeCount > 0 && enabled) {
            visit(0, x0, y0, z0, x1, y1, z1, visitor);
        }
    }

    private void visit(int node, float x0, float y0, float z0, float x1, float y1, float z1, TriangleVisitor visitor) {
        int b = node * 6;
        if (bounds[b] > x1 || bounds[b + 3] < x0 || bounds[b + 1] > y1 || bounds[b + 4] < y0
                || bounds[b + 2] > z1 || bounds[b + 5] < z0) {
            return;
        }
        int left = children[node * 2];
        if (left < 0) {
            int first = ~left;
            for (int i = first; i < first + children[node * 2 + 1]; i++) {
                visitor.visit(vertices, i * 9);
            }
        } else {
            visit(left, x0, y0, z0, x1, y1, z1, visitor);
            visit(children[node * 2 + 1], x0, y0, z0, x1, y1, z1, visitor);
        }
    }

    /**
     * Casts a ray in the space of the mesh. Only the front of a triangle is hit.
     *
     * @return the distance, or limit if nothing is closer; the normal of the hit triangle is stored
     */
    float ray(Vector3f o, Vector3f d, float limit, Vector3f normal) {
        return nodeCount == 0 || !enabled ? limit : ray(0, o, d, limit, normal);
    }

    private float ray(int node, Vector3f o, Vector3f d, float limit, Vector3f normal) {
        int b = node * 6;
        float near = 0;
        float far = limit;
        for (int k = 0; k < 3; k++) {
            float ok = o.get(k);
            float dk = d.get(k);
            if (Math.abs(dk) < 1e-9f) {
                if (ok < bounds[b + k] || ok > bounds[b + 3 + k]) {
                    return limit;
                }
            } else {
                float t0 = (bounds[b + k] - ok) / dk;
                float t1 = (bounds[b + 3 + k] - ok) / dk;
                near = Math.max(near, Math.min(t0, t1));
                far = Math.min(far, Math.max(t0, t1));
                if (near > far) {
                    return limit;
                }
            }
        }
        int left = children[node * 2];
        if (left >= 0) {
            limit = ray(left, o, d, limit, normal);
            return ray(children[node * 2 + 1], o, d, limit, normal);
        }
        for (int i = ~left; i < ~left + children[node * 2 + 1]; i++) {
            limit = rayTriangle(i * 9, o, d, limit, normal);
        }
        return limit;
    }

    private float rayTriangle(int i, Vector3f o, Vector3f d, float limit, Vector3f normal) {
        float[] v = vertices;
        float e1x = v[i + 3] - v[i];
        float e1y = v[i + 4] - v[i + 1];
        float e1z = v[i + 5] - v[i + 2];
        float e2x = v[i + 6] - v[i];
        float e2y = v[i + 7] - v[i + 1];
        float e2z = v[i + 8] - v[i + 2];
        float px = d.y * e2z - d.z * e2y;
        float py = d.z * e2x - d.x * e2z;
        float pz = d.x * e2y - d.y * e2x;
        float det = e1x * px + e1y * py + e1z * pz;
        if (det < 1e-10f) {
            return limit;                  // parallel, or seen from behind
        }
        float tx = o.x - v[i];
        float ty = o.y - v[i + 1];
        float tz = o.z - v[i + 2];
        float u = tx * px + ty * py + tz * pz;
        if (u < 0 || u > det) {
            return limit;
        }
        float qx = ty * e1z - tz * e1y;
        float qy = tz * e1x - tx * e1z;
        float qz = tx * e1y - ty * e1x;
        float w = d.x * qx + d.y * qy + d.z * qz;
        if (w < 0 || u + w > det) {
            return limit;
        }
        float t = (e2x * qx + e2y * qy + e2z * qz) / det;
        if (t < 0 || t >= limit) {
            return limit;
        }
        normal.set(e1y * e2z - e1z * e2y, e1z * e2x - e1x * e2z, e1x * e2y - e1y * e2x).normalizeLocal();
        return t;
    }

    /** Moves the mesh, and remembers its speed so that whoever stands on it can be carried along. */
    public void moveTo(Vector3f newPosition, Quaternion newRotation, float dt) {
        if (dt > 0) {
            newPosition.subtract(position, velocity).divideLocal(dt);
        }
        position.set(newPosition);
        rotation.set(newRotation);
    }

    public Vector3f getVelocity() {
        return velocity;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** The box around the triangles, in the space of the mesh. */
    public BoundingBox getBounds() {
        return nodeCount == 0 ? new BoundingBox()
                : new BoundingBox(new Vector3f(bounds[0], bounds[1], bounds[2]), new Vector3f(bounds[3], bounds[4], bounds[5]));
    }

    public int getTriangleCount() {
        return order.length;
    }
}
