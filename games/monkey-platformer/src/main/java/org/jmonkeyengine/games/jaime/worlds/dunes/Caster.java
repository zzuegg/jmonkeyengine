package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Something whose shadow can be walked on, as a set of convex parts. Geometries with the user data "proxy" stand in
 * for a detailed model; without any, each geometry is taken as one convex part.
 */
final class Caster {

    private final List<Vector3f[]> parts = new ArrayList<>();
    private final List<Vector3f> middles = new ArrayList<>();
    private final List<Float> radii = new ArrayList<>();
    private final Vector3f offset = new Vector3f();

    Caster(Spatial model) {
        List<Geometry> all = new ArrayList<>();
        List<Geometry> proxies = new ArrayList<>();
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry g) {
                all.add(g);
                if (isProxy(g)) {
                    proxies.add(g);
                    g.setCullHint(Spatial.CullHint.Always);
                }
            }
        });
        for (Geometry g : proxies.isEmpty() ? all : proxies) {
            addPart(corners(g));
        }
    }

    /** @param points the corners of one convex part, in the world */
    Caster(Vector3f... points) {
        addPart(points);
    }

    /** Extras of a glTF file are kept by the nodes around a geometry. */
    private static boolean isProxy(Spatial s) {
        return s != null && (s.getUserData("proxy") != null || isProxy(s.getParent()));
    }

    private void addPart(Vector3f[] corners) {
        Vector3f middle = new Vector3f();
        for (Vector3f c : corners) {
            middle.addLocal(c);
        }
        middle.divideLocal(corners.length);
        float radius = 0;
        for (Vector3f c : corners) {
            radius = Math.max(radius, c.distance(middle));
        }
        parts.add(corners);
        middles.add(middle);
        radii.add(radius);
    }

    private static Vector3f[] corners(Geometry g) {
        FloatBuffer positions = g.getMesh().getFloatBuffer(VertexBuffer.Type.Position);
        Set<Vector3f> corners = new LinkedHashSet<>();         // models repeat a corner for every face
        for (int i = 0; i < g.getVertexCount(); i++) {
            Vector3f v = new Vector3f();
            BufferUtils.populateFromBuffer(v, positions, i);
            corners.add(g.getWorldMatrix().mult(v, v));
        }
        return corners.toArray(new Vector3f[0]);
    }

    /** Keeps the part of a convex body whose distance along an axis is at least the given one. */
    static List<Vector3f> cut(List<Vector3f> corners, Vector3f axis, float least) {
        boolean all = true;
        for (Vector3f p : corners) {
            all &= p.dot(axis) >= least;
        }
        if (all) {
            return corners;
        }
        List<Vector3f> out = new ArrayList<>();
        for (Vector3f a : corners) {
            float da = a.dot(axis) - least;
            if (da < 0) {
                continue;
            }
            out.add(a);
            for (Vector3f b : corners) {
                float db = b.dot(axis) - least;
                if (db < 0) {
                    out.add(new Vector3f().interpolateLocal(a, b, da / (da - db)));
                }
            }
        }
        return out;
    }

    List<Vector3f[]> getParts() {
        return parts;
    }

    /** False if a part can't be on the straight line from a place in a direction. This is much faster than to try it. */
    boolean mayMeet(int part, Vector3f place, Vector3f direction) {
        Vector3f way = middles.get(part).add(offset).subtractLocal(place);
        float along = way.dot(direction);
        float radius = radii.get(part);
        return along > -radius && way.lengthSquared() - along * along <= radius * radius;
    }

    /** How far it has moved from where it was made. */
    Vector3f getOffset() {
        return offset;
    }
}
