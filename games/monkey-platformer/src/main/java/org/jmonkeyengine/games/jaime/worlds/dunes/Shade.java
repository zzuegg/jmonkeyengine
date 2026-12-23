package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;

/** Tells whether light reaches a place, by the same convex parts that make the walkable shadows. */
final class Shade {

    private Shade() {
    }

    /** True if something stands between the light and a place. */
    static boolean covers(List<Caster> casters, Light light, Vector3f place) {
        Vector3f way = light.at(place);
        Vector3f right = way.cross(Math.abs(way.y) > .9f ? Vector3f.UNIT_X : Vector3f.UNIT_Y).normalizeLocal();
        Vector3f up = right.cross(way);
        float reach = light.isLamp() ? light.get().distance(place) : 0;
        Vector3f toLight = way.negate();
        for (Caster c : casters) {
            for (int n = 0; n < c.getParts().size(); n++) {
                if (!c.mayMeet(n, place, toLight)) {
                    continue;
                }
                Vector3f[] part = c.getParts().get(n);
                List<Vector3f> points = new ArrayList<>(part.length);
                for (Vector3f p : part) {
                    points.add(p.add(c.getOffset()).subtractLocal(place));
                }
                points = Caster.cut(points, toLight, .01f);
                if (light.isLamp()) {
                    points = Caster.cut(points, way, .05f - reach);
                }
                float[] xy = new float[points.size() * 2];
                for (int i = 0; i < points.size(); i++) {
                    Vector3f p = points.get(i);
                    float k = light.isLamp() ? reach / (reach - p.dot(toLight)) : 1;
                    xy[i * 2] = p.dot(right) * k;
                    xy[i * 2 + 1] = p.dot(up) * k;
                }
                Shape s = points.size() < 3 ? null : Shape.hull(xy, points.size(), null);
                if (s != null && s.contains(0, 0)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The share of a small area around a place that is in the shade, from 0 to 1. */
    static float share(List<Caster> casters, Light light, Vector3f place, float radius) {
        int dark = 0;
        for (int i = 0; i < 5; i++) {
            float a = i * 1.2566f;
            Vector3f p = place.add((float) Math.sin(a) * radius, 0, (float) Math.cos(a) * radius);
            dark += covers(casters, light, p) ? 1 : 0;
        }
        return dark / 5f;
    }
}
