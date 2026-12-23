package org.jmonkeyengine.games.jaime.world;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything solid in a level. Offers the two queries a platformer needs: rays, and the deepest contact
 * of a sphere. Not thread safe; queries do not allocate.
 */
public final class CollisionWorld {

    /** Which contacts a sphere query should report. */
    public interface ContactFilter {
        boolean accept(Vector3f normal);
    }

    /** Result of a query. */
    public static final class Hit {
        public final Vector3f normal = new Vector3f();
        public float distance;
        public CollisionMesh mesh;
    }

    private final List<CollisionMesh> meshes = new ArrayList<>();
    private final Vector3f o = new Vector3f();
    private final Vector3f d = new Vector3f();
    private final Vector3f n = new Vector3f();
    private final Vector3f best = new Vector3f();
    private final Vector3f closest = new Vector3f();
    private final Vector3f worldNormal = new Vector3f();
    private final Quaternion inverse = new Quaternion();

    // state of the running sphere query, read by the visitor
    private float bestDepth;
    private float radius;
    private ContactFilter filter;
    private CollisionMesh current;
    private final CollisionMesh.TriangleVisitor sphereVisitor = this::sphereTriangle;

    public void add(CollisionMesh mesh) {
        meshes.add(mesh);
    }

    public void remove(CollisionMesh mesh) {
        meshes.remove(mesh);
    }

    /** Casts a ray with a unit direction. Returns false if nothing is within the limit. */
    public boolean ray(Vector3f origin, Vector3f direction, float limit, Hit hit) {
        return ray(origin, direction, limit, hit, false);
    }

    /** The same for the camera, which looks past some things. */
    public boolean view(Vector3f origin, Vector3f direction, float limit, Hit hit) {
        return ray(origin, direction, limit, hit, true);
    }

    private boolean ray(Vector3f origin, Vector3f direction, float limit, Hit hit, boolean view) {
        hit.mesh = null;
        for (CollisionMesh mesh : meshes) {
            if (view ? !mesh.isHidingView() : !mesh.isSolid()) {
                continue;
            }
            toLocal(mesh, origin);
            inverse.mult(direction, d);
            float t = mesh.ray(o, d, limit, n);
            if (t < limit) {
                limit = t;
                hit.mesh = mesh;
                mesh.rotation.mult(n, hit.normal);
            }
        }
        hit.distance = limit;
        return hit.mesh != null;
    }

    /**
     * Finds the contact that a sphere is deepest in. The normal points from the surface to the sphere,
     * and the distance is how far the sphere has to move along it to get out.
     */
    public boolean sphere(Vector3f center, float sphereRadius, ContactFilter contactFilter, Hit hit) {
        bestDepth = 0;
        radius = sphereRadius;
        filter = contactFilter;
        hit.mesh = null;
        for (CollisionMesh mesh : meshes) {
            if (!mesh.isSolid()) {
                continue;
            }
            toLocal(mesh, center);
            current = mesh;
            float before = bestDepth;
            float r = sphereRadius;
            mesh.visit(o.x - r, o.y - r, o.z - r, o.x + r, o.y + r, o.z + r, sphereVisitor);
            if (bestDepth > before) {
                hit.mesh = mesh;
                hit.normal.set(best);
            }
        }
        hit.distance = bestDepth;
        return hit.mesh != null;
    }

    private void toLocal(CollisionMesh mesh, Vector3f point) {
        inverse.set(mesh.rotation).inverseLocal();
        point.subtract(mesh.position, o);
        inverse.mult(o, o);
    }

    private void sphereTriangle(float[] v, int i) {
        closestPoint(v, i, o, closest);
        o.subtract(closest, n);
        float distance = n.length();
        if (distance >= radius || radius - distance <= bestDepth) {
            return;
        }
        // the back of a triangle is never solid, so thin gaps in the geometry cannot trap anyone
        float ax = v[i + 3] - v[i];
        float ay = v[i + 4] - v[i + 1];
        float az = v[i + 5] - v[i + 2];
        float bx = v[i + 6] - v[i];
        float by = v[i + 7] - v[i + 1];
        float bz = v[i + 8] - v[i + 2];
        float fx = ay * bz - az * by;
        float fy = az * bx - ax * bz;
        float fz = ax * by - ay * bx;
        if ((o.x - v[i]) * fx + (o.y - v[i + 1]) * fy + (o.z - v[i + 2]) * fz < 0) {
            return;
        }
        if (distance > 1e-5f) {
            n.divideLocal(distance);
        } else {
            n.set(fx, fy, fz).normalizeLocal();
        }
        current.rotation.mult(n, worldNormal);
        if (filter == null || filter.accept(worldNormal)) {
            bestDepth = radius - distance;
            best.set(worldNormal);
        }
    }

    /** Closest point of a triangle, after Ericson, Real-Time Collision Detection, 5.1.5. */
    private static void closestPoint(float[] v, int i, Vector3f p, Vector3f out) {
        float abx = v[i + 3] - v[i];
        float aby = v[i + 4] - v[i + 1];
        float abz = v[i + 5] - v[i + 2];
        float acx = v[i + 6] - v[i];
        float acy = v[i + 7] - v[i + 1];
        float acz = v[i + 8] - v[i + 2];
        float apx = p.x - v[i];
        float apy = p.y - v[i + 1];
        float apz = p.z - v[i + 2];
        float d1 = abx * apx + aby * apy + abz * apz;
        float d2 = acx * apx + acy * apy + acz * apz;
        if (d1 <= 0 && d2 <= 0) {
            out.set(v[i], v[i + 1], v[i + 2]);
            return;
        }
        float bpx = p.x - v[i + 3];
        float bpy = p.y - v[i + 4];
        float bpz = p.z - v[i + 5];
        float d3 = abx * bpx + aby * bpy + abz * bpz;
        float d4 = acx * bpx + acy * bpy + acz * bpz;
        if (d3 >= 0 && d4 <= d3) {
            out.set(v[i + 3], v[i + 4], v[i + 5]);
            return;
        }
        float vc = d1 * d4 - d3 * d2;
        if (vc <= 0 && d1 >= 0 && d3 <= 0) {
            float t = d1 / (d1 - d3);
            out.set(v[i] + t * abx, v[i + 1] + t * aby, v[i + 2] + t * abz);
            return;
        }
        float cpx = p.x - v[i + 6];
        float cpy = p.y - v[i + 7];
        float cpz = p.z - v[i + 8];
        float d5 = abx * cpx + aby * cpy + abz * cpz;
        float d6 = acx * cpx + acy * cpy + acz * cpz;
        if (d6 >= 0 && d5 <= d6) {
            out.set(v[i + 6], v[i + 7], v[i + 8]);
            return;
        }
        float vb = d5 * d2 - d1 * d6;
        if (vb <= 0 && d2 >= 0 && d6 <= 0) {
            float t = d2 / (d2 - d6);
            out.set(v[i] + t * acx, v[i + 1] + t * acy, v[i + 2] + t * acz);
            return;
        }
        float va = d3 * d6 - d5 * d4;
        if (va <= 0 && d4 - d3 >= 0 && d5 - d6 >= 0) {
            float t = (d4 - d3) / (d4 - d3 + d5 - d6);
            out.set(v[i + 3] + t * (v[i + 6] - v[i + 3]), v[i + 4] + t * (v[i + 7] - v[i + 4]), v[i + 5] + t * (v[i + 8] - v[i + 5]));
            return;
        }
        float sum = va + vb + vc;
        float s = vb / sum;
        float t = vc / sum;
        out.set(v[i] + abx * s + acx * t, v[i + 1] + aby * s + acy * t, v[i + 2] + abz * s + acz * t);
    }
}
