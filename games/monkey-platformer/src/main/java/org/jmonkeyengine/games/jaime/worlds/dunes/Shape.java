package org.jmonkeyengine.games.jaime.worlds.dunes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A convex polygon in the plane of a {@link ShadowScreen}, counterclockwise, with the operations that shadows need. */
final class Shape {

    private static final float EPSILON = 1e-4f;
    private static final float GRID = 2048;

    /** x and y of every corner, in turn. */
    final float[] points;

    Shape(float... points) {
        this.points = points;
    }

    int size() {
        return points.length / 2;
    }

    /**
     * The smallest convex polygon around some points.
     *
     * @param points x and y of every point, in turn
     * @param order receives the index of the point that became each corner; may be null
     * @return the polygon, or null if the points lie on a line
     */
    static Shape hull(float[] points, int count, List<Integer> order) {
        float[] xy = new float[count * 2];
        for (int i = 0; i < xy.length; i++) {
            xy[i] = Math.round(points[i] * GRID) / GRID;       // so that points in a row are exactly in a row
        }
        Integer[] sorted = new Integer[count];
        Arrays.setAll(sorted, i -> i);
        Arrays.sort(sorted, (a, b) -> xy[a * 2] != xy[b * 2] ? Float.compare(xy[a * 2], xy[b * 2]) : Float.compare(xy[a * 2 + 1], xy[b * 2 + 1]));
        int[] stack = new int[count * 2 + 1];
        int n = 0;
        for (int i = 0; i < count; i++) {
            while (n >= 2 && turn(xy, stack[n - 2], stack[n - 1], sorted[i]) <= EPSILON) {
                n--;
            }
            stack[n++] = sorted[i];
        }
        int lower = n + 1;
        for (int i = count - 2; i >= 0; i--) {
            while (n >= lower && turn(xy, stack[n - 2], stack[n - 1], sorted[i]) <= EPSILON) {
                n--;
            }
            stack[n++] = sorted[i];
        }
        n--;                                                   // the first point came again
        if (n < 3) {
            return null;
        }
        float[] out = new float[n * 2];
        for (int i = 0; i < n; i++) {
            out[i * 2] = xy[stack[i] * 2];
            out[i * 2 + 1] = xy[stack[i] * 2 + 1];
            if (order != null) {
                order.add(stack[i]);
            }
        }
        return new Shape(out);
    }

    private static float turn(float[] xy, int a, int b, int c) {
        return (xy[b * 2] - xy[a * 2]) * (xy[c * 2 + 1] - xy[a * 2 + 1]) - (xy[b * 2 + 1] - xy[a * 2 + 1]) * (xy[c * 2] - xy[a * 2]);
    }

    /** How far a point is to the left of an edge, which is the inside. */
    private float inside(int edge, float x, float y) {
        int a = edge * 2;
        int b = (edge + 1) % size() * 2;
        float dx = points[b] - points[a];
        float dy = points[b + 1] - points[a + 1];
        return (dx * (y - points[a + 1]) - dy * (x - points[a])) / (float) Math.sqrt(dx * dx + dy * dy);
    }

    boolean contains(float x, float y) {
        return depth(x, y) >= 0;
    }

    /** The distance to the nearest edge line; negative outside. */
    float depth(float x, float y) {
        float depth = Float.POSITIVE_INFINITY;
        for (int i = 0; i < size(); i++) {
            depth = Math.min(depth, inside(i, x, y));
        }
        return depth;
    }

    float area() {
        float sum = 0;
        for (int i = 0; i < points.length; i += 2) {
            int j = (i + 2) % points.length;
            sum += points[i] * points[j + 1] - points[j] * points[i + 1];
        }
        return sum / 2;
    }

    /** Cuts along an edge of another polygon. Returns what is on the wanted side, or null if that is nothing. */
    private Shape cut(Shape by, int edge, boolean keepInside) {
        float[] out = new float[points.length + 4];
        int n = 0;
        int size = size();
        for (int i = 0; i < size; i++) {
            int j = (i + 1) % size;
            float ax = points[i * 2];
            float ay = points[i * 2 + 1];
            float bx = points[j * 2];
            float by1 = points[j * 2 + 1];
            float da = by.inside(edge, ax, ay);
            float db = by.inside(edge, bx, by1);
            if (!keepInside) {
                da = -da;
                db = -db;
            }
            if (da >= 0) {
                out[n++] = ax;
                out[n++] = ay;
            }
            if (da > 0 && db < 0 || da < 0 && db > 0) {
                float t = da / (da - db);
                out[n++] = ax + (bx - ax) * t;
                out[n++] = ay + (by1 - ay) * t;
            }
        }
        if (n < 6) {
            return null;
        }
        Shape s = new Shape(Arrays.copyOf(out, n));
        return s.area() < EPSILON ? null : s;
    }

    /** What two polygons have in common, or null. */
    Shape and(Shape other) {
        Shape s = this;
        for (int i = 0; i < other.size() && s != null; i++) {
            s = s.cut(other, i, true);
        }
        return s;
    }

    /** Adds the convex pieces of this polygon that lie outside another one. */
    void minus(Shape other, List<Shape> out) {
        if (and(other) == null) {
            out.add(this);
            return;
        }
        Shape rest = this;
        for (int i = 0; i < other.size() && rest != null; i++) {
            Shape piece = rest.cut(other, i, false);
            if (piece != null) {
                out.add(piece);
            }
            rest = rest.cut(other, i, true);
        }
    }

    /**
     * Finds the part of a line that is inside.
     *
     * @param range receives the start and the end, from 0 to 1
     * @return false if the line stays outside
     */
    boolean clip(float ax, float ay, float bx, float by, float[] range) {
        float from = 0;
        float to = 1;
        for (int i = 0; i < size(); i++) {
            float da = inside(i, ax, ay) - EPSILON;
            float db = inside(i, bx, by) - EPSILON;
            if (da <= 0 && db <= 0) {
                return false;
            }
            if (da < 0) {
                from = Math.max(from, da / (da - db));
            } else if (db < 0) {
                to = Math.min(to, da / (da - db));
            }
        }
        range[0] = from;
        range[1] = to;
        return to - from > 1e-5f;
    }

    /** Removes the inside of some polygons from a line. Each result is a start and an end, from 0 to 1. */
    static List<float[]> outside(float ax, float ay, float bx, float by, List<Shape> shapes, Shape except) {
        List<float[]> parts = new ArrayList<>();
        parts.add(new float[]{0, 1});
        float[] range = new float[2];
        for (Shape s : shapes) {
            if (s == except || !s.clip(ax, ay, bx, by, range)) {
                continue;
            }
            List<float[]> next = new ArrayList<>();
            for (float[] p : parts) {
                if (p[0] < range[0]) {
                    next.add(new float[]{p[0], Math.min(p[1], range[0])});
                }
                if (p[1] > range[1]) {
                    next.add(new float[]{Math.max(p[0], range[1]), p[1]});
                }
            }
            parts = next;
        }
        return parts;
    }
}
