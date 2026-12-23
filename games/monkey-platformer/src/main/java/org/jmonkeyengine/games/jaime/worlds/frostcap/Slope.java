package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;

/** The way of the tray race: a line down the mountain. Places on it are a distance from the start and one to the side. */
final class Slope {

    private static final Vector3f DOWN = new Vector3f(0, -1, 0);

    private final Vector3f[] points;                            // with heights
    private final float[] along;

    /** @param way "x,z x,z ..." */
    Slope(Session session, String way) {
        String[] all = way.trim().split(" ");
        points = new Vector3f[all.length];
        along = new float[all.length];
        for (int i = 0; i < all.length; i++) {
            String[] xz = all[i].split(",");
            points[i] = new Vector3f(Float.parseFloat(xz[0]), 0, Float.parseFloat(xz[1]));
            points[i].y = height(session, points[i].x, 60, points[i].z);
            if (i > 0) {
                along[i] = along[i - 1] + points[i].distance(points[i - 1]);
            }
        }
    }

    private static float height(Session session, float x, float from, float z) {
        CollisionWorld.Hit hit = session.getHit();
        return session.getLevel().getWorld().ray(new Vector3f(x, from, z), DOWN, 80, hit) ? from - hit.distance : 0;
    }

    float getLength() {
        return along[along.length - 1];
    }

    private int part(float s) {
        int low = 0;
        int high = points.length - 2;
        while (low < high) {
            int middle = (low + high + 1) / 2;
            if (along[middle] <= s) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return low;
    }

    /** The direction downhill, with its slope. */
    Vector3f way(float s) {
        Vector3f a = direction(part(Math.max(0, s - 1.5f)));
        Vector3f b = direction(part(Math.min(getLength(), s + 1.5f)));
        return a.addLocal(b).normalizeLocal();
    }

    private Vector3f direction(int i) {
        return points[i + 1].subtract(points[i]).normalizeLocal();
    }

    /** How fast the way turns, in radians per metre; positive to the right of whoever goes down. */
    float bend(float s) {
        Vector3f a = way(Math.max(0, s - 3));
        Vector3f b = way(Math.min(getLength(), s + 3));
        return -FastMath.normalize(FastMath.atan2(b.x, b.z) - FastMath.atan2(a.x, a.z), -FastMath.PI, FastMath.PI) / 6;
    }

    /** A place on the line without what is beside it. */
    Vector3f middle(float s) {
        int i = part(s);
        float t = FastMath.clamp((s - along[i]) / (along[i + 1] - along[i]), 0, 1);
        return new Vector3f().interpolateLocal(points[i], points[i + 1], t);
    }

    /** A place on the ground. @param side metres to the right of the line */
    Vector3f place(Session session, float s, float side) {
        Vector3f p = middle(s);
        Vector3f w = way(s);
        float flat = FastMath.sqrt(w.x * w.x + w.z * w.z);
        p.x -= w.z / flat * side;
        p.z += w.x / flat * side;
        p.y = height(session, p.x, p.y + 3, p.z);
        return p;
    }

    /** The turn of something that lies on the ground there and looks downhill. */
    Quaternion turn(Session session, float s, float side) {
        Vector3f a = place(session, Math.max(0, s - .7f), side);
        Vector3f b = place(session, Math.min(getLength(), s + .7f), side);
        Vector3f l = place(session, s, side - .5f);
        Vector3f r = place(session, s, side + .5f);
        Vector3f forward = b.subtractLocal(a).normalizeLocal();
        Vector3f up = r.subtractLocal(l).crossLocal(forward).normalizeLocal();
        if (up.y < 0) {
            up.negateLocal();
        }
        return new Quaternion().fromAxes(up.cross(forward), up, forward);
    }
}
