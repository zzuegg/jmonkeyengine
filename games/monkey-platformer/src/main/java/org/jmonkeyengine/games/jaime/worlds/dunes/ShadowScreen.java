package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;

/**
 * A flat place on which shadows become solid: a lake of light, or a wall. Works out the exact outline of the shadows
 * in every step in which the light or a caster moves, so what Jaime stands on is what he sees.
 */
final class ShadowScreen {

    /** One shadow, and the points of the caster that make its corners. */
    private record Cast(Caster caster, Shape shape, Vector3f[] sources) {
    }

    /** A piece of the outline, with the shadow to its left. */
    record Edge(float ax, float ay, float bx, float by) {
    }

    private static final float NEAR = .05f;

    private final Vector3f origin;
    private final Vector3f u;
    private final Vector3f v;
    private final Vector3f normal;
    private final Shape frame;
    private final float rise;
    private final float sink;
    private final Light light;
    private final CollisionWorld world;
    private final List<Caster> casters;
    private final List<Cast> casts = new ArrayList<>();
    private final List<Shape> shapes = new ArrayList<>();
    private final List<Shape> spots = new ArrayList<>();
    private List<Shape> pieces = new ArrayList<>();
    private final List<Edge> edges = new ArrayList<>();
    private CollisionMesh solid = new CollisionMesh(new float[0]);
    private Caster carrier;
    private int version;

    /**
     * @param origin the middle
     * @param rotation turns X to the right, Y up along the screen, and Z out of it
     * @param rise how far shadows stick out
     * @param sink how far they reach behind the screen
     */
    ShadowScreen(Vector3f origin, Quaternion rotation, float width, float height, float rise, float sink, Light light,
            List<Caster> casters, CollisionWorld world) {
        this.origin = origin;
        this.rise = rise;
        this.sink = sink;
        this.light = light;
        this.casters = casters;
        this.world = world;
        u = rotation.mult(Vector3f.UNIT_X);
        v = rotation.mult(Vector3f.UNIT_Y);
        normal = rotation.mult(Vector3f.UNIT_Z);
        float x = width / 2;
        float y = height / 2;
        frame = new Shape(-x, -y, x, -y, x, y, -x, y);
        world.add(solid);
    }

    // --- shadows ---------------------------------------------------------------------------------------

    /**
     * Works out the shadows again, and carries whoever stands on one along with it.
     *
     * @param rider a place on or just above a shadow
     * @return how far the shadow below the rider moved
     */
    Vector3f update(Vector3f rider, float dt) {
        Cast below = find(rider);
        Vector3f[] triangle = null;
        float[] weights = new float[3];
        if (below != null) {
            carrier = below.caster;
            triangle = triangle(below, x(rider), y(rider), weights);
        }
        casts.clear();
        shapes.clear();
        for (Caster c : casters) {
            for (Vector3f[] part : c.getParts()) {
                cast(c, part);
            }
        }
        split();
        CollisionMesh old = solid;
        world.remove(old);
        solid = build();
        world.add(solid);
        Vector3f motion = triangle == null ? new Vector3f() : motion(rider, below.caster, triangle, weights);
        // he stands on the old mesh until his next step finds the new one, so both have to know
        old.getVelocity().set(motion).divideLocal(dt);
        solid.getVelocity().set(motion).divideLocal(dt);
        version++;
        return motion;
    }

    private Vector3f motion(Vector3f rider, Caster caster, Vector3f[] triangle, float[] weights) {
        Vector3f after = new Vector3f();
        Vector3f p = new Vector3f();
        for (int i = 0; i < 3; i++) {
            if (!project(p.set(triangle[i]).addLocal(caster.getOffset()))) {
                return new Vector3f();
            }
            after.addLocal(p.multLocal(weights[i]));
        }
        return after.subtractLocal(place(x(rider), y(rider), 0));
    }

    /** True if the shadow of something that moves could touch the frame. */
    boolean mayBeReached(Caster caster) {
        for (Vector3f[] part : caster.getParts()) {
            for (Vector3f corner : part) {
                Vector3f p = corner.add(caster.getOffset());
                if (height(p) > 0 && project(p) && frame.depth(x(p), y(p)) > -1) {
                    return true;
                }
            }
        }
        return false;
    }

    /** True if these are the shadows that he stands on. */
    boolean isSolid(CollisionMesh ground) {
        return ground == solid;
    }

    /** Nothing moves in this step. */
    void rest() {
        solid.getVelocity().set(0, 0, 0);
    }

    /** Moves a point along its ray of light onto the screen. False if its light never gets there. */
    private boolean project(Vector3f p) {
        float h = height(p);
        if (light.isLamp()) {
            float top = height(light.get());
            if (top - h < NEAR * .5f) {
                return false;
            }
            Vector3f way = p.subtract(light.get());
            p.set(light.get()).addLocal(way.multLocal(top / (top - h)));
        } else {
            float down = -light.get().dot(normal);
            if (down < .02f) {
                return false;
            }
            p.addLocal(light.get().mult(h / down));
        }
        return true;
    }

    private void cast(Caster caster, Vector3f[] part) {
        List<Vector3f> points = new ArrayList<>(part.length);
        for (Vector3f p : part) {
            points.add(p.add(caster.getOffset()));
        }
        points = Caster.cut(points, normal, normal.dot(origin));
        if (light.isLamp()) {
            points = Caster.cut(points, normal.negate(), NEAR - normal.dot(light.get()));
        }
        if (points.size() < 3) {
            return;
        }
        float[] xy = new float[points.size() * 2];
        for (int i = 0; i < points.size(); i++) {
            Vector3f p = points.get(i).clone();
            if (!project(p)) {
                return;
            }
            xy[i * 2] = x(p);
            xy[i * 2 + 1] = y(p);
        }
        List<Integer> order = new ArrayList<>();
        Shape shape = Shape.hull(xy, points.size(), order);
        if (shape == null) {
            return;
        }
        Shape seen = shape.and(frame);
        if (seen == null) {
            return;
        }
        Vector3f[] sources = new Vector3f[order.size()];
        for (int i = 0; i < sources.length; i++) {
            sources[i] = points.get(order.get(i)).subtract(caster.getOffset());
        }
        casts.add(new Cast(caster, shape, sources));
        shapes.add(seen);
    }

    /** Splits the shadows into pieces that do not overlap, and finds the outline of them all. */
    private void split() {
        pieces = new ArrayList<>();
        for (int i = 0; i < shapes.size(); i++) {
            List<Shape> rest = new ArrayList<>();
            rest.add(shapes.get(i));
            for (int j = 0; j < i; j++) {
                rest = without(rest, shapes.get(j));
            }
            for (Shape spot : spots) {
                rest = without(rest, spot);
            }
            pieces.addAll(rest);
        }
        edges.clear();
        List<Shape> others = new ArrayList<>(shapes);
        others.addAll(spots);
        for (Shape s : shapes) {
            outline(s, others, null);
        }
        for (Shape spot : spots) {
            outline(spot, spots, shapes);
        }
    }

    private static List<Shape> without(List<Shape> from, Shape hole) {
        List<Shape> out = new ArrayList<>();
        for (Shape s : from) {
            s.minus(hole, out);
        }
        return out;
    }

    /** Adds the edges that are outside of all others and, for a hole, inside of what it is a hole in. */
    private void outline(Shape s, List<Shape> others, List<Shape> within) {
        float[] p = s.points;
        float[] range = new float[2];
        for (int i = 0; i < p.length; i += 2) {
            int j = (i + 2) % p.length;
            for (float[] part : Shape.outside(p[i], p[i + 1], p[j], p[j + 1], others, s)) {
                float ax = p[i] + (p[j] - p[i]) * part[0];
                float ay = p[i + 1] + (p[j + 1] - p[i + 1]) * part[0];
                float bx = p[i] + (p[j] - p[i]) * part[1];
                float by = p[i + 1] + (p[j + 1] - p[i + 1]) * part[1];
                if (within == null) {
                    edges.add(new Edge(ax, ay, bx, by));
                    continue;
                }
                List<Shape> before = new ArrayList<>();
                for (Shape w : within) {
                    if (w.clip(ax, ay, bx, by, range)) {
                        float from = range[0];
                        float to = range[1];
                        float cx = ax + (bx - ax) * from;
                        float cy = ay + (by - ay) * from;
                        float dx = ax + (bx - ax) * to;
                        float dy = ay + (by - ay) * to;
                        for (float[] q : Shape.outside(cx, cy, dx, dy, before, null)) {
                            // the other way around, because the shadow is outside of the hole
                            edges.add(new Edge(cx + (dx - cx) * q[1], cy + (dy - cy) * q[1], cx + (dx - cx) * q[0], cy + (dy - cy) * q[0]));
                        }
                    }
                    before.add(w);
                }
            }
        }
    }

    private CollisionMesh build() {
        int triangles = edges.size() * 2;
        for (Shape s : pieces) {
            triangles += (s.size() - 2) * 2;
        }
        float[] out = new float[triangles * 9];
        int at = 0;
        for (Shape s : pieces) {
            float[] p = s.points;
            for (int i = 2; i < p.length - 2; i += 2) {
                at = corner(out, at, p[0], p[1], rise);
                at = corner(out, at, p[i], p[i + 1], rise);
                at = corner(out, at, p[i + 2], p[i + 3], rise);
                at = corner(out, at, p[0], p[1], -sink);
                at = corner(out, at, p[i + 2], p[i + 3], -sink);
                at = corner(out, at, p[i], p[i + 1], -sink);
            }
        }
        for (Edge e : edges) {
            at = corner(out, at, e.ax, e.ay, -sink);
            at = corner(out, at, e.bx, e.by, -sink);
            at = corner(out, at, e.bx, e.by, rise);
            at = corner(out, at, e.ax, e.ay, -sink);
            at = corner(out, at, e.bx, e.by, rise);
            at = corner(out, at, e.ax, e.ay, rise);
        }
        return new CollisionMesh(out);
    }

    private int corner(float[] out, int at, float x, float y, float h) {
        out[at] = origin.x + u.x * x + v.x * y + normal.x * h;
        out[at + 1] = origin.y + u.y * x + v.y * y + normal.y * h;
        out[at + 2] = origin.z + u.z * x + v.z * y + normal.z * h;
        return at + 3;
    }

    // --- riding ----------------------------------------------------------------------------------------

    /** The shadow at a place. Prefers the caster that carried someone there before. */
    private Cast find(Vector3f at) {
        float x = x(at);
        float y = y(at);
        Cast best = null;
        float depth = -.3f;                                    // he may stand on an edge
        for (Cast c : casts) {
            float d = c.shape.depth(x, y);
            if (d > -.3f && c.caster == carrier) {
                d += 100;
            }
            if (d > depth) {
                depth = d;
                best = c;
            }
        }
        return best;
    }

    /** Three points of the caster whose shadows surround a place, and how much each counts there. */
    private Vector3f[] triangle(Cast cast, float x, float y, float[] weights) {
        float[] p = cast.shape.points;
        Vector3f[] best = null;
        float inside = Float.NEGATIVE_INFINITY;
        for (int i = 2; i < p.length - 2; i += 2) {
            float ax = p[i] - p[0];
            float ay = p[i + 1] - p[1];
            float bx = p[i + 2] - p[0];
            float by = p[i + 3] - p[1];
            float det = ax * by - ay * bx;
            if (det < 1e-6f) {
                continue;
            }
            float s = ((x - p[0]) * by - (y - p[1]) * bx) / det;
            float t = (ax * (y - p[1]) - ay * (x - p[0])) / det;
            float least = Math.min(1 - s - t, Math.min(s, t));
            if (least > inside) {
                inside = least;
                weights[0] = 1 - s - t;
                weights[1] = s;
                weights[2] = t;
                best = new Vector3f[]{cast.sources[0], cast.sources[i / 2], cast.sources[i / 2 + 1]};
            }
        }
        return best;
    }

    // --- places ----------------------------------------------------------------------------------------

    float x(Vector3f p) {
        return (p.x - origin.x) * u.x + (p.y - origin.y) * u.y + (p.z - origin.z) * u.z;
    }

    float y(Vector3f p) {
        return (p.x - origin.x) * v.x + (p.y - origin.y) * v.y + (p.z - origin.z) * v.z;
    }

    /** How far a place is in front of the screen. */
    float height(Vector3f p) {
        return (p.x - origin.x) * normal.x + (p.y - origin.y) * normal.y + (p.z - origin.z) * normal.z;
    }

    Vector3f place(float x, float y, float height) {
        float[] out = new float[3];
        corner(out, 0, x, y, height);
        return new Vector3f(out[0], out[1], out[2]);
    }

    /** True if a place on the screen is inside its frame. */
    boolean isInFrame(Vector3f p) {
        return frame.contains(x(p), y(p));
    }

    /** True if a place on the screen can be stood on. */
    boolean isShaded(float x, float y) {
        for (Shape spot : spots) {
            if (spot.contains(x, y)) {
                return false;
            }
        }
        for (Shape s : shapes) {
            if (s.contains(x, y)) {
                return true;
            }
        }
        return false;
    }

    /** Places that a mirror lights, so that there is no shadow. Takes effect with the next update. */
    List<Shape> getSpots() {
        return spots;
    }

    List<Shape> getPieces() {
        return pieces;
    }

    List<Edge> getEdges() {
        return edges;
    }

    Vector3f getNormal() {
        return normal;
    }

    float getRise() {
        return rise;
    }

    float getSink() {
        return sink;
    }

    Light getLight() {
        return light;
    }

    /** Changes whenever the shadows do. */
    int getVersion() {
        return version;
    }
}
