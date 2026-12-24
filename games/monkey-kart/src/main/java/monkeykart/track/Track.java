package monkeykart.track;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A closed race track as seen by the race logic: a curve with a width, on which every place has
 * a height and a surface. It needs no scene graph, so races also run in tests.
 *
 * <p>Places are looked up near a previous known distance along the road. This is quick, and it
 * lets the road cross over itself.
 *
 * <p>Side roads leave the main road and join it again. A distance on a side road is a number
 * beyond the length of a lap, see {@link #at}. Everything that takes a distance also takes
 * these, and a distance that runs past the end of a side road continues on the main road.
 */
public final class Track {

    private static final float SAMPLE_SPACING = 1f;
    private static final int SUBDIVISIONS = 64;
    /** The part of a ramp's length over which its base blends into the road. */
    private static final float RAMP_EASE = 0.35f;
    /** The distance in metres in which a kart gets fast enough to jump a gap. */
    private static final float RUN_UP = 48f;
    /** Room between a gap and the place where a kart is put down behind it. */
    private static final float LANDING = 4f;
    private static final float LONGEST_PIT = 160f;
    /** Room between the numbers for the distances of different roads. */
    private static final float ROAD_MARGIN = 1000f;
    /** The distance from the main road over which a side road gets a height of its own. */
    private static final float JOIN = 24f;
    /** How close to its barrier a place changes to the road beside it. More than half a kart. */
    private static final float EDGE = 1f;

    private final TrackDefinition definition;
    private final Road main;
    private final Road[] sideRoads;
    private final float length;
    private final List<Tile> tiles = new ArrayList<>();
    /** The tiles at or near each metre, because every kart asks many times in each step. */
    private final Map<Integer, List<Tile>> tilesByMetre = new HashMap<>();

    public Track(TrackDefinition definition) {
        if (definition.road.size() < 4) {
            throw new IllegalArgumentException("A track needs at least 4 road points");
        }
        this.definition = definition;
        List<TrackDefinition.Point> road = definition.road;
        int n = road.size();
        TrackDefinition.Point[][] pieces = new TrackDefinition.Point[n][4];
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < 4; k++) {
                pieces[i][k] = road.get((i + k - 1 + n) % n);
            }
        }
        main = new Road(pieces, true);
        length = main.length;
        sideRoads = new Road[definition.sideRoads.size()];
        float base = length + ROAD_MARGIN;
        for (int r = 0; r < sideRoads.length; r++) {
            sideRoads[r] = sideRoad(definition.sideRoads.get(r));
            sideRoads[r].base = base;
            base += sideRoads[r].length + ROAD_MARGIN;
        }
        for (TrackDefinition.Tiles group : definition.tiles) {
            for (int i = 0; i < group.count; i++) {
                float start = wrap(at(group.sideRoad, group.at) + group.offset + i * group.spacing);
                Tile tile = new Tile(group, i, start, group.side * halfWidth(start));
                tiles.add(tile);
                for (float along = -1f; along <= tile.length + 2f; along += 1f) {
                    List<Tile> here = tilesByMetre.computeIfAbsent((int) wrap(start + along), k -> new ArrayList<>());
                    if (!here.contains(tile)) {
                        here.add(tile);
                    }
                }
            }
        }
    }

    private Road sideRoad(TrackDefinition.SideRoad side) {
        float from = side.from * length;
        float to = side.to * length;
        List<TrackDefinition.Point> points = new ArrayList<>();
        points.add(join(from - 25f, side.fromSide, side));
        points.add(join(from, side.fromSide, side));
        points.addAll(side.road);
        points.add(join(to, side.toSide, side));
        points.add(join(to + 25f, side.toSide, side));
        TrackDefinition.Point[][] pieces = new TrackDefinition.Point[points.size() - 3][4];
        for (int i = 0; i < pieces.length; i++) {
            for (int k = 0; k < 4; k++) {
                pieces[i][k] = points.get(i + k);
            }
        }
        Road road = new Road(pieces, false);
        road.start = from;
        road.span = wrap(to - from);
        fitToMainRoad(road);
        return road;
    }

    private TrackDefinition.Point join(float distance, float side, TrackDefinition.SideRoad road) {
        Vector3f place = point(distance, side * halfWidth(distance), new Vector3f());
        TrackDefinition.Point point = new TrackDefinition.Point();
        point.x = place.x;
        point.y = place.y;
        point.z = place.z;
        point.width = road.width;
        point.shoulder = road.shoulder;
        return point;
    }

    /** Lays the ends of a side road flat on the main road, up to where the two are well apart. */
    private void fitToMainRoad(Road road) {
        int middle = road.count / 2;
        for (int i = 0; i < middle && fitToMainRoad(road, i); i++) {
            // Goes on from the beginning.
        }
        for (int i = road.count - 1; i >= middle && fitToMainRoad(road, i); i--) {
            // Goes on from the end.
        }
    }

    /** @return whether the main road is still close */
    private boolean fitToMainRoad(Road road, int i) {
        Vector3f point = new Vector3f();
        TrackPosition place = new TrackPosition();
        float near = road.start + beside(i * road.spacing, road.length, road.span);
        float edge = road.halfWidth[i];
        float[] heights = new float[2];
        for (int k = 0; k < 2; k++) {
            float side = k == 0 ? -edge : edge;
            point.set(road.x[i] - road.dz[i] * side, 0f, road.z[i] + road.dx[i] * side);
            locateOn(main, point, near, 60f, place);
            heights[k] = roadHeight(place.distance, place.side);
        }
        point.set(road.x[i], 0f, road.z[i]);
        locateOn(main, point, near, 60f, place);
        float beyond = Math.abs(place.side) - barrier(place.distance) - edge - road.shoulder[i];
        float t = FastMath.clamp(beyond / JOIN, 0f, 1f);
        float own = t * t * (3f - 2f * t);
        road.y[i] = mix((heights[0] + heights[1]) / 2f, road.y[i], own);
        road.slope[i] = mix((heights[1] - heights[0]) / (2f * edge), road.slope[i], own);
        return t < 1f;
    }

    /** One curve with everything measured along it. */
    private static final class Road {
        final boolean closed;
        final int count;
        final float spacing;
        final float length;
        final float[] x;
        final float[] y;
        final float[] z;
        /** Unit direction of the road on the ground plane. */
        final float[] dx;
        final float[] dz;
        final float[] halfWidth;
        final float[] shoulder;
        final float[] slope;
        final float[] curvature;
        /** The number that stands for the beginning of this road. */
        float base;
        /** Where the main road is left, and the length of the main road up to the other end. */
        float start;
        float span;

        Road(TrackDefinition.Point[][] pieces, boolean closed) {
            this.closed = closed;
            int fine = pieces.length * SUBDIVISIONS;
            float[][] curve = new float[fine + 1][];
            float[] along = new float[fine + 1];
            for (int i = 0; i <= fine; i++) {
                int piece = Math.min(i / SUBDIVISIONS, pieces.length - 1);
                curve[i] = evaluate(pieces[piece], i / (float) SUBDIVISIONS - piece);
                if (i > 0) {
                    float ex = curve[i][0] - curve[i - 1][0];
                    float ez = curve[i][2] - curve[i - 1][2];
                    along[i] = along[i - 1] + FastMath.sqrt(ex * ex + ez * ez);
                }
            }
            length = along[fine];
            int steps = Math.round(length / SAMPLE_SPACING);
            spacing = length / steps;
            // An open road also has a sample at its end.
            count = closed ? steps : steps + 1;

            x = new float[count];
            y = new float[count];
            z = new float[count];
            dx = new float[count];
            dz = new float[count];
            halfWidth = new float[count];
            shoulder = new float[count];
            slope = new float[count];
            curvature = new float[count];
            int segment = 0;
            for (int i = 0; i < count; i++) {
                float target = Math.min(i * spacing, length);
                while (segment < fine - 1 && along[segment + 1] < target) {
                    segment++;
                }
                float t = (target - along[segment]) / (along[segment + 1] - along[segment]);
                float[] a = curve[segment];
                float[] b = curve[segment + 1];
                x[i] = mix(a[0], b[0], t);
                y[i] = mix(a[1], b[1], t);
                z[i] = mix(a[2], b[2], t);
                halfWidth[i] = mix(a[3], b[3], t) / 2f;
                slope[i] = FastMath.tan(mix(a[4], b[4], t) * FastMath.DEG_TO_RAD);
                shoulder[i] = mix(a[5], b[5], t);
            }
            for (int i = 0; i < count; i++) {
                int previous = index(i - 1);
                int next = index(i + 1);
                float ex = x[next] - x[previous];
                float ez = z[next] - z[previous];
                float inverse = 1f / FastMath.sqrt(ex * ex + ez * ez);
                dx[i] = ex * inverse;
                dz[i] = ez * inverse;
            }
            for (int i = 0; i < count; i++) {
                int previous = index(i - 2);
                int next = index(i + 2);
                // Positive turns right, seen from above with +Y up.
                float cross = dz[next] * dx[previous] - dx[next] * dz[previous];
                curvature[i] = FastMath.asin(FastMath.clamp(cross, -1f, 1f)) / (4f * spacing);
            }
        }

        int index(int i) {
            return closed ? Math.floorMod(i, count) : Math.max(0, Math.min(count - 1, i));
        }

        float sample(float[] values, float s) {
            float f = s / spacing;
            int i = (int) f;
            return mix(values[index(i)], values[index(i + 1)], f - i);
        }
    }

    /** Evaluates a centripetal Catmull-Rom curve, which has no loops or cusps. */
    private static float[] evaluate(TrackDefinition.Point[] q, float t) {
        float[][] p = new float[4][];
        for (int k = 0; k < 4; k++) {
            p[k] = new float[] {q[k].x, q[k].y, q[k].z, q[k].width, q[k].bank, q[k].shoulder};
        }
        float[] knot = new float[4];
        for (int k = 1; k < 4; k++) {
            float ex = p[k][0] - p[k - 1][0];
            float ey = p[k][1] - p[k - 1][1];
            float ez = p[k][2] - p[k - 1][2];
            float distance = FastMath.sqrt(ex * ex + ey * ey + ez * ez);
            knot[k] = knot[k - 1] + Math.max(FastMath.sqrt(distance), 1e-3f);
        }
        float at = mix(knot[1], knot[2], t);
        float[] result = new float[6];
        for (int c = 0; c < 3; c++) {
            float a1 = lerpKnots(p[0][c], p[1][c], knot[0], knot[1], at);
            float a2 = lerpKnots(p[1][c], p[2][c], knot[1], knot[2], at);
            float a3 = lerpKnots(p[2][c], p[3][c], knot[2], knot[3], at);
            float b1 = lerpKnots(a1, a2, knot[0], knot[2], at);
            float b2 = lerpKnots(a2, a3, knot[1], knot[3], at);
            result[c] = lerpKnots(b1, b2, knot[1], knot[2], at);
        }
        float eased = t * t * (3f - 2f * t);
        for (int c = 3; c < 6; c++) {
            result[c] = mix(p[1][c], p[2][c], eased);
        }
        return result;
    }

    private static float lerpKnots(float a, float b, float ka, float kb, float at) {
        return a + (b - a) * (at - ka) / (kb - ka);
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public TrackDefinition definition() {
        return definition;
    }

    /** @return the length of one lap in metres */
    public float length() {
        return length;
    }

    /** @return how many side roads there are */
    public int sideRoadCount() {
        return sideRoads.length;
    }

    /** @return the length of a side road in metres */
    public float sideRoadLength(int sideRoad) {
        return sideRoads[sideRoad].length;
    }

    /**
     * Finds the number that stands for a place.
     *
     * @param sideRoad 0 for the main road, otherwise the number of the side road, from 1
     * @param fraction from 0 at the beginning of this road to 1 at its end
     */
    public float at(int sideRoad, float fraction) {
        return sideRoad == 0 ? wrap(fraction * length)
                : sideRoads[sideRoad - 1].base + fraction * sideRoads[sideRoad - 1].length;
    }

    /** @return the side road that a distance belongs to, from 1, or 0 for the main road */
    public int roadAt(float distance) {
        if (distance < length + ROAD_MARGIN / 2f) {
            return 0;
        }
        for (int r = 0; r < sideRoads.length; r++) {
            float s = distance - sideRoads[r].base;
            if (s >= 0f && s <= sideRoads[r].length) {
                return r + 1;
            }
        }
        return 0;
    }

    /**
     * Brings a distance into the range of its road. One that runs past the end of a side road
     * becomes a distance on the main road.
     */
    public float wrap(float distance) {
        float along = distance;
        if (distance >= length + ROAD_MARGIN / 2f) {
            Road road = nearestRoad(distance);
            float s = distance - road.base;
            if (s >= 0f && s <= road.length) {
                return distance;
            }
            along = s < 0f ? road.start + s : road.start + road.span + s - road.length;
        }
        float wrapped = along % length;
        if (wrapped < 0f) {
            wrapped += length;
        }
        return wrapped < length ? wrapped : 0f;
    }

    private Road nearestRoad(float distance) {
        for (Road road : sideRoads) {
            if (distance < road.base + road.length + ROAD_MARGIN / 2f) {
                return road;
            }
        }
        throw new IllegalArgumentException("No road has the distance " + distance);
    }

    /** @return the matching distance on the main road */
    public float mainDistance(float distance) {
        float wrapped = wrap(distance);
        int r = roadAt(wrapped);
        if (r == 0) {
            return wrapped;
        }
        Road road = sideRoads[r - 1];
        return wrap(road.start + beside(wrapped - road.base, road.length, road.span));
    }

    /**
     * Compares two roads between the same places. Near both ends the same number of metres has
     * passed on them, and the middle makes up for the difference in length.
     */
    private static float beside(float along, float length, float otherLength) {
        float equal = 0.35f * Math.min(length, otherLength);
        if (along <= equal) {
            return along;
        }
        if (along >= length - equal) {
            return otherLength - length + along;
        }
        return equal + (along - equal) * (otherLength - 2f * equal) / (length - 2f * equal);
    }

    /**
     * Measures along the main road, also for places on side roads.
     *
     * @return how far {@code to} lies ahead of {@code from}, between minus and plus half a lap
     */
    public float ahead(float from, float to) {
        int road = roadAt(wrap(from));
        if (road > 0 && road == roadAt(wrap(to))) {
            return wrap(to) - wrap(from);
        }
        float difference = mainDistance(to) - mainDistance(from);
        if (difference < 0f) {
            difference += length;
        }
        return difference > length / 2f ? difference - length : difference;
    }

    private float sample(java.util.function.Function<Road, float[]> values, float distance) {
        float wrapped = wrap(distance);
        int r = roadAt(wrapped);
        Road road = r == 0 ? main : sideRoads[r - 1];
        return road.sample(values.apply(road), wrapped - road.base);
    }

    public float halfWidth(float distance) {
        return sample(r -> r.halfWidth, distance);
    }

    /** @return how far from the middle of the road the barrier stands */
    public float barrier(float distance) {
        return sample(r -> r.halfWidth, distance) + sample(r -> r.shoulder, distance);
    }

    /** @return the turn per metre in radians, positive to the right */
    public float curvature(float distance) {
        return sample(r -> r.curvature, distance);
    }

    /** @return the unit direction of the road on the ground plane */
    public Vector3f direction(float distance, Vector3f store) {
        store.set(sample(r -> r.dx, distance), 0f, sample(r -> r.dz, distance));
        return store.normalizeLocal();
    }

    /** @return the point on the ground at a place given relative to the road */
    public Vector3f point(float distance, float side, Vector3f store) {
        direction(distance, store);
        float rightX = -store.z;
        float rightZ = store.x;
        return store.set(
                sample(r -> r.x, distance) + rightX * side,
                height(distance, side),
                sample(r -> r.z, distance) + rightZ * side);
    }

    /** Finds the nearest place on the same road, looking within 30 m of {@code near}. */
    public TrackPosition locate(Vector3f position, float near, TrackPosition store) {
        return locate(position, near, 30f, store);
    }

    public TrackPosition locate(Vector3f position, float near, float reach, TrackPosition store) {
        float wrapped = wrap(near);
        int r = roadAt(wrapped);
        return locateOn(r == 0 ? main : sideRoads[r - 1], position, wrapped, reach, store);
    }

    private TrackPosition locateOn(Road road, Vector3f position, float near, float reach, TrackPosition store) {
        int middle = (int) ((road.closed ? wrap(near) : near - road.base) / road.spacing);
        int span = Math.min((int) (reach / road.spacing), road.count / 2);
        int best = middle;
        float bestDistance = Float.MAX_VALUE;
        for (int o = -span; o <= span; o++) {
            int i = road.index(middle + o);
            float ex = position.x - road.x[i];
            float ez = position.z - road.z[i];
            float d = ex * ex + ez * ez;
            if (d < bestDistance) {
                bestDistance = d;
                best = i;
            }
        }
        float s = best * road.spacing;
        float side = 0f;
        for (int k = 0; k < 4; k++) {
            if (road.closed) {
                s = wrap(s);
            }
            float tx = road.sample(road.dx, s);
            float tz = road.sample(road.dz, s);
            float ex = position.x - road.sample(road.x, s);
            float ez = position.z - road.sample(road.z, s);
            side = -tz * ex + tx * ez;
            float correction = (tx * ex + tz * ez) / Math.max(0.3f, 1f - road.sample(road.curvature, s) * side);
            s += FastMath.clamp(correction, -road.spacing, road.spacing);
            if (!road.closed) {
                s = FastMath.clamp(s, 0f, road.length);
            }
        }
        store.distance = road.closed ? wrap(s) : road.base + s;
        store.side = side;
        return store;
    }

    /**
     * Moves a place to the side road or back to the main road where it has left its road. The
     * main road wins where both overlap.
     *
     * @param open one bit for each side road that can be entered, the lowest for the first
     * @return whether the place is on another road now
     */
    public boolean changeRoad(Vector3f position, TrackPosition place, int open) {
        int now = roadAt(place.distance);
        TrackPosition other = new TrackPosition();
        if (now > 0) {
            Road road = sideRoads[now - 1];
            float s = place.distance - road.base;
            if (Math.min(s, road.length - s) > 3f * JOIN && Math.abs(place.side) < barrier(place.distance) - EDGE) {
                return false;
            }
            locateOn(main, position, mainDistance(place.distance), 40f, other);
            boolean ended = s < 0.5f || s > road.length - 0.5f;
            // The shoulder of the main road goes on where this road's barrier would cross it.
            boolean crossed = Math.abs(place.side) > barrier(place.distance) - EDGE
                    && Math.abs(other.side) < barrier(other.distance) - EDGE;
            if (!ended && !crossed && Math.abs(other.side) > halfWidth(other.distance)) {
                return false;
            }
            place.distance = other.distance;
            place.side = other.side;
            return true;
        }
        if (open == 0 || Math.abs(place.side) <= halfWidth(place.distance)) {
            return false;
        }
        for (int r = 0; r < sideRoads.length; r++) {
            Road road = sideRoads[r];
            float s = ahead(road.start, place.distance);
            if ((open >> r & 1) == 0 || s < -5f || s > road.span + 5f) {
                continue;
            }
            float near = road.base + beside(FastMath.clamp(s, 0f, road.span), road.span, road.length);
            locateOn(road, position, near, 60f, other);
            float along = other.distance - road.base;
            if (along > 0.5f && along < road.length - 0.5f && Math.abs(other.side) <= barrier(other.distance) - 2f * EDGE) {
                place.distance = other.distance;
                place.side = other.side;
                return true;
            }
        }
        return false;
    }

    /**
     * Checks whether a point lies inside another road than its own, for fences that must not
     * block a fork.
     *
     * @param distance the place of the point on its own road
     * @return the number of a side road from 1, 0 if the point of a side road is on the main road,
     *         or -1 if it is on no other road
     */
    public int otherRoadAt(Vector3f position, float distance, float margin) {
        TrackPosition other = new TrackPosition();
        if (roadAt(wrap(distance)) > 0) {
            locateOn(main, position, mainDistance(distance), 60f, other);
            return Math.abs(other.side) < barrier(other.distance) - margin ? 0 : -1;
        }
        for (int r = 0; r < sideRoads.length; r++) {
            Road road = sideRoads[r];
            float s = ahead(road.start, distance);
            if (s < -5f || s > road.span + 5f) {
                continue;
            }
            locateOn(road, position, road.base + beside(FastMath.clamp(s, 0f, road.span), road.span, road.length),
                    60f, other);
            float along = other.distance - road.base;
            if (along > 0.5f && along < road.length - 0.5f
                    && Math.abs(other.side) < barrier(other.distance) - margin) {
                return r + 1;
            }
        }
        return -1;
    }

    /** @return the height of the road without ramps */
    public float roadHeight(float distance, float side) {
        return sample(r -> r.y, distance) + side * sample(r -> r.slope, distance);
    }

    /** @return the height of the ground, with ramps */
    public float height(float distance, float side) {
        float result = roadHeight(distance, side);
        for (TrackDefinition.Ramp ramp : definition.ramps) {
            result += rampHeight(ramp, distance, side);
        }
        return result;
    }

    /** @return how far a distance lies ahead on the same road, or a large number on another road */
    private float offset(float from, float distance) {
        float wrapped = wrap(distance);
        if (roadAt(from) != roadAt(wrapped)) {
            return Float.MAX_VALUE;
        }
        return roadAt(from) == 0 ? ahead(from, wrapped) : wrapped - from;
    }

    private float rampHeight(TrackDefinition.Ramp ramp, float distance, float side) {
        float along = offset(at(ramp.sideRoad, ramp.at), distance);
        if (along < 0f || along > ramp.length) {
            return 0f;
        }
        float centre = ramp.side * halfWidth(at(ramp.sideRoad, ramp.at));
        if (Math.abs(side - centre) > ramp.width / 2f) {
            return 0f;
        }
        return rampProfile(ramp, along / ramp.length);
    }

    /** @return the height of a ramp at a fraction of its length: curved at the base, then straight */
    public static float rampProfile(TrackDefinition.Ramp ramp, float t) {
        float value = t < RAMP_EASE ? t * t / (2f * RAMP_EASE) : t - RAMP_EASE / 2f;
        return ramp.height * value / (1f - RAMP_EASE / 2f);
    }

    /** @return the upward unit normal of the ground */
    public Vector3f normal(float distance, float side, Vector3f store) {
        float e = 0.4f;
        float here = height(distance, side);
        float along = steepest(height(distance + e, side) - here, here - height(distance - e, side)) / e;
        float across = steepest(height(distance, side + e) - here, here - height(distance, side - e)) / e;
        float tx = sample(r -> r.dx, distance);
        float tz = sample(r -> r.dz, distance);
        // The right-hand direction is (-tz, 0, tx).
        store.set(-(along * tx - across * tz), 1f, -(along * tz + across * tx));
        return store.normalizeLocal();
    }

    /** Averages two slopes, ignoring the drop at the edge of a ramp. */
    private static float steepest(float a, float b) {
        if (Math.abs(a - b) > 0.4f) {
            return Math.abs(a) < Math.abs(b) ? a : b;
        }
        return (a + b) / 2f;
    }

    /** @return the pieces of road that change with the beat */
    public List<Tile> tiles() {
        return Collections.unmodifiableList(tiles);
    }

    private List<Tile> tilesNear(float distance) {
        return tiles.isEmpty() ? tiles : tilesByMetre.getOrDefault((int) wrap(distance), Collections.emptyList());
    }

    /** @return the tile at a place, or null */
    public Tile tileAt(float distance, float side) {
        for (Tile tile : tilesNear(distance)) {
            float along = offset(tile.start, distance);
            if (along >= 0f && along <= tile.length && Math.abs(side - tile.side) <= tile.width / 2f) {
                return tile;
            }
        }
        return null;
    }

    /** @return the surface without tiles, whose state depends on the race */
    public Surface surface(float distance, float side) {
        if (isGap(distance)) {
            return Surface.NONE;
        }
        float half = halfWidth(distance);
        if (Math.abs(side) > half) {
            return Math.abs(side) > barrier(distance) ? Surface.NONE : Surface.SHOULDER;
        }
        for (TrackDefinition.Pad pad : definition.boostPads) {
            float along = offset(at(pad.sideRoad, pad.at), distance);
            if (along >= 0f && along <= pad.length
                    && Math.abs(side - pad.side * half) <= pad.width / 2f) {
                return Surface.BOOST;
            }
        }
        return Surface.ROAD;
    }

    /** @return whether karts can leave the track here */
    public boolean isOpenEdge(float distance) {
        return inRange(definition.openEdges, distance) || isGap(distance);
    }

    /** @return a number that changes with the shape of the roads, so that old times are not compared */
    public int fingerprint() {
        int hash = definition.laps;
        for (int road = 0; road <= sideRoads.length; road++) {
            float end = road == 0 ? length : sideRoads[road - 1].length;
            Vector3f point = new Vector3f();
            for (float s = 0f; s < end; s += 5f) {
                float distance = at(road, s / end);
                for (int part = -1; part <= 1; part++) {
                    float side = part * 0.6f * halfWidth(distance);
                    point(distance, side, point);
                    hash = 31 * hash + Math.round(point.x * 4f);
                    hash = 31 * hash + Math.round(point.y * 4f);
                    hash = 31 * hash + Math.round(point.z * 4f);
                    hash = 31 * hash + surface(distance, side).ordinal();
                }
            }
        }
        for (TrackDefinition.Switch pair : definition.switches) {
            hash = 31 * hash + Objects.hash(pair.first, pair.second);
            for (TrackDefinition.Gong gong : pair.gongs) {
                hash = 31 * hash + Objects.hash(gong.sideRoad, gong.at, gong.side);
            }
        }
        for (TrackDefinition.Creatures group : definition.creatures) {
            hash = 31 * hash + Objects.hash(group.kind, group.sideRoad, group.at, group.count,
                    group.spacing, group.side, group.range, group.fromLap);
        }
        for (TrackDefinition.Turntable turntable : definition.turntables) {
            hash = 31 * hash + Objects.hash(turntable.at, turntable.offset, turntable.radius, turntable.hub,
                    turntable.speed, turntable.teeth, turntable.phase);
        }
        if (definition.tempo > 0f) {
            hash = 31 * hash + Float.hashCode(definition.tempo);
        }
        for (TrackDefinition.Tiles group : definition.tiles) {
            hash = 31 * hash + Objects.hash(group.kind, group.sideRoad, group.at, group.count, group.spacing,
                    group.offset, group.side, group.width, group.length, group.pattern, group.shift);
        }
        if (definition.lava) {
            hash = 31 * hash + Objects.hash(definition.theme.waterHeight, definition.theme.tide);
            for (TrackDefinition.Tiles group : definition.tiles) {
                hash = 31 * hash + Objects.hash(group.lift, group.pace);
            }
        }
        for (String trick : definition.tricks) {
            hash = 31 * hash + trick.hashCode();
        }
        if (!definition.tricks.isEmpty()) {
            for (TrackDefinition.Tiles group : definition.tiles) {
                hash = 31 * hash + Objects.hash(group.lift, group.pace);
            }
        }
        for (TrackDefinition.Hoop hoop : definition.hoops) {
            hash = 31 * hash + Objects.hash(hoop.sideRoad, hoop.at, hoop.side, hoop.height, hoop.radius);
        }
        if (definition.wind != null) {
            hash = 31 * hash + Objects.hash(definition.wind.beats, Arrays.hashCode(definition.wind.turns));
            for (TrackDefinition.Range range : definition.wind.open) {
                hash = 31 * hash + Objects.hash(range.from, range.to);
            }
            for (TrackDefinition.SideRoad road : definition.sideRoads) {
                hash = 31 * hash + (road.windy ? 1 : 0);
            }
        }
        if (definition.snow) {
            for (TrackDefinition.Range range : definition.ice) {
                hash = 31 * hash + Objects.hash(range.from, range.to);
            }
            for (TrackDefinition.SideRoad road : definition.sideRoads) {
                hash = 31 * hash + road.ground.hashCode();
            }
        }
        return hash;
    }

    /** @return where a kart lost at a distance goes on: with room for a run-up if a gap follows */
    public float rescuePoint(float distance) {
        float room = 0f;
        // Back to the edge, for a place in the middle of a gap.
        while (isGap(distance + room)) {
            room -= 1f;
        }
        while (!isGap(distance + room)) {
            room += 1f;
            if (room > RUN_UP) {
                return distance;
            }
        }
        // Not so far back that an earlier gap comes in between.
        float back = Math.max(room, 1f);
        while (back < RUN_UP && !isGap(distance + room - back - LANDING)) {
            back += 1f;
        }
        float result = distance + room - back;
        return roadAt(distance) == 0 ? wrap(result) : Math.max(result, at(roadAt(distance), 0f));
    }

    /**
     * Finds where to go on for whoever keeps falling.
     *
     * @param distance the last safe place before the pit
     * @return the road behind the pit, or the same place if there is no such road
     */
    public float pointAfterPit(float distance) {
        int road = roadAt(distance);
        float ahead = 0f;
        while (!isOpenEdge(distance + ahead)) {
            ahead += 1f;
            if (ahead > RUN_UP) {
                return distance;
            }
        }
        float firm = 0f;
        // Solid ground that is long enough to go on from.
        while (firm < LANDING) {
            ahead += 1f;
            firm = isOpenEdge(distance + ahead) ? 0f : firm + 1f;
            if (ahead > LONGEST_PIT || roadAt(wrap(distance + ahead)) != road) {
                return distance;
            }
        }
        return road == 0 ? wrap(distance + ahead) : distance + ahead;
    }

    public boolean isGap(float distance) {
        if (inRange(definition.gaps, distance)) {
            return true;
        }
        for (Tile tile : tilesNear(distance)) {
            if (isPit(tile)) {
                float along = offset(tile.start, distance);
                if (along >= 0f && along < tile.length) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isPit(Tile tile) {
        return tile.kind == Tile.Kind.FLOOR || tile.kind == Tile.Kind.LEDGE;
    }

    private boolean inRange(List<TrackDefinition.Range> ranges, float distance) {
        float fraction = wrap(distance) / length;
        if (fraction > 1f) {
            // Gaps and open edges are on the main road.
            return false;
        }
        for (TrackDefinition.Range range : ranges) {
            boolean inside = range.from <= range.to
                    ? fraction >= range.from && fraction <= range.to
                    : fraction >= range.from || fraction <= range.to;
            if (inside) {
                return true;
            }
        }
        return false;
    }

    /** @return the distance along the road of a starting place, the first of which is 0 */
    public float gridDistance(int place) {
        return length - 6f - place * 4f;
    }

    public float gridSide(int place) {
        return (place % 2 == 0 ? -1f : 1f) * halfWidth(gridDistance(place)) * 0.4f;
    }
}
