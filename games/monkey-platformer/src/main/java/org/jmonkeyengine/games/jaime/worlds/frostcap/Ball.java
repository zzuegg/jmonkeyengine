package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;

/** The triangles of a round thing, all of about the same size. */
final class Ball {

    private static final int DETAIL = 2;
    private static final List<Vector3f[]> FACES = faces();

    private Ball() {
    }

    /** Nine floats per triangle, seen from outside. The corners lie a little outside, so that the sides are not too low. */
    static float[] triangles(float radius) {
        float[] out = new float[FACES.size() * 9];
        int i = 0;
        for (Vector3f[] face : FACES) {
            for (Vector3f v : face) {
                out[i++] = v.x * radius * 1.006f;
                out[i++] = v.y * radius * 1.006f;
                out[i++] = v.z * radius * 1.006f;
            }
        }
        return out;
    }

    /** An icosahedron whose sides were divided. */
    private static List<Vector3f[]> faces() {
        float g = (1 + FastMath.sqrt(5)) / 2;
        Vector3f[] v = {new Vector3f(-1, g, 0), new Vector3f(1, g, 0), new Vector3f(-1, -g, 0), new Vector3f(1, -g, 0),
            new Vector3f(0, -1, g), new Vector3f(0, 1, g), new Vector3f(0, -1, -g), new Vector3f(0, 1, -g),
            new Vector3f(g, 0, -1), new Vector3f(g, 0, 1), new Vector3f(-g, 0, -1), new Vector3f(-g, 0, 1)};
        int[][] f = {{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6},
            {7, 1, 8}, {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9}, {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        List<Vector3f[]> all = new ArrayList<>();
        for (int[] t : f) {
            divide(v[t[0]].normalize(), v[t[1]].normalize(), v[t[2]].normalize(), DETAIL, all);
        }
        return all;
    }

    private static void divide(Vector3f a, Vector3f b, Vector3f c, int depth, List<Vector3f[]> out) {
        if (depth == 0) {
            out.add(new Vector3f[] {a, b, c});
            return;
        }
        Vector3f ab = a.add(b).normalizeLocal();
        Vector3f bc = b.add(c).normalizeLocal();
        Vector3f ca = c.add(a).normalizeLocal();
        divide(a, ab, ca, depth - 1, out);
        divide(ab, b, bc, depth - 1, out);
        divide(ca, bc, c, depth - 1, out);
        divide(ab, bc, ca, depth - 1, out);
    }
}
