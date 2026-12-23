package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;

/** One flight, remembered by the air. Its oldest parts are forgotten first. */
final class Stroke {

    /** How many seconds the air remembers each part of it. */
    static final float LIFE = 25;
    private static final float SPACING = .9f;
    private static final float QUICK_END = 1.5f;

    /** A part of the way: where it was, where it led, and when. */
    static final class Point {
        final Vector3f at;
        final Vector3f along;
        final float born;

        Point(Vector3f at, Vector3f along, float born) {
            this.at = at;
            this.along = along;
            this.born = born;
        }
    }

    private final int number;
    private final List<Point> points = new ArrayList<>();
    private int first;
    private boolean finished;
    private float end = Float.MAX_VALUE;

    Stroke(int number) {
        this.number = number;
    }

    /** Remembers where he is now. Returns true if that is far enough from the last place to matter. */
    boolean paint(Vector3f at, Vector3f velocity, float now) {
        if (points.isEmpty()) {
            points.add(new Point(at.clone(), velocity.normalize(), now));
            return true;
        }
        Point last = points.get(points.size() - 1);
        Vector3f way = at.subtract(last.at);
        if (way.length() < SPACING) {
            return false;
        }
        way.normalizeLocal();
        // the last part now knows where it leads to
        if (points.size() > 1) {
            last.along.set(at).subtractLocal(points.get(points.size() - 2).at).normalizeLocal();
        } else {
            last.along.set(way);
        }
        points.add(new Point(at.clone(), way, now));
        return true;
    }

    void finish() {
        finished = true;
    }

    /** Makes all of it fade soon, because there is a newer one. */
    void hurry(float now) {
        end = Math.min(end, now + QUICK_END);
    }

    /** Forgets what is too old. Returns false when nothing is left. */
    boolean age(float now) {
        while (first < points.size() && getLeft(first, now) <= 0) {
            first++;
        }
        return !finished || points.size() - first > 1;
    }

    /** How many seconds a part will still be there. */
    float getLeft(int point, float now) {
        return Math.min(points.get(point).born + LIFE, end) - now;
    }

    /** Which stroke of the visit it is. */
    int getNumber() {
        return number;
    }

    List<Point> getPoints() {
        return points;
    }

    /** The oldest part that is still there. */
    int getFirst() {
        return first;
    }

    int getLast() {
        return points.size() - 1;
    }

    /** False while he is still flying it. */
    boolean isFinished() {
        return finished;
    }

    /** When it ends as a whole, if that is before its parts do. */
    float getEnd() {
        return end;
    }

    /** The place at a position along the way; 2.5 is in the middle between the points 2 and 3. */
    Vector3f place(float s, Vector3f out) {
        int i = clamp((int) s);
        int k = Math.min(i + 1, getLast());
        return out.interpolateLocal(points.get(i).at, points.get(k).at, Math.max(0, Math.min(1, s - i)));
    }

    Vector3f direction(float s, Vector3f out) {
        int i = clamp((int) s);
        int k = Math.min(i + 1, getLast());
        return out.interpolateLocal(points.get(i).along, points.get(k).along, Math.max(0, Math.min(1, s - i))).normalizeLocal();
    }

    private int clamp(int i) {
        return Math.max(first, Math.min(i, getLast()));
    }

    /** Goes on along the way by a distance, and returns the new position. */
    float advance(float s, float distance) {
        while (distance > 0 && s < getLast()) {
            int i = (int) s;
            float length = Math.max(.01f, points.get(i).at.distance(points.get(i + 1).at));
            float rest = (i + 1 - s) * length;
            if (distance < rest) {
                return s + distance / length;
            }
            distance -= rest;
            s = i + 1;
        }
        return s;
    }

    /**
     * The position closest to a place, between two positions.
     *
     * @return the position; how far away it is can be asked with {@link #place}
     */
    float nearest(Vector3f p, int from, int to) {
        float best = Float.MAX_VALUE;
        float where = from;
        for (int i = Math.max(from, first); i < Math.min(to, getLast()); i++) {
            Vector3f a = points.get(i).at;
            Vector3f b = points.get(i + 1).at;
            float dx = b.x - a.x;
            float dy = b.y - a.y;
            float dz = b.z - a.z;
            float t = ((p.x - a.x) * dx + (p.y - a.y) * dy + (p.z - a.z) * dz) / Math.max(1e-6f, dx * dx + dy * dy + dz * dz);
            t = Math.max(0, Math.min(1, t));
            float ex = a.x + dx * t - p.x;
            float ey = a.y + dy * t - p.y;
            float ez = a.z + dz * t - p.z;
            float d = ex * ex + ey * ey + ez * ez;
            if (d < best) {
                best = d;
                where = i + t;
            }
        }
        return where;
    }
}
