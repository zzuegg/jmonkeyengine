package monkeykart.track;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.List;

/**
 * A closed race track as seen by the race logic: a curve with a width, on which every place has
 * a height and a surface. It needs no scene graph, so races also run in tests.
 *
 * <p>Places are looked up near a previous known distance along the road. This is quick, and it
 * lets the road cross over itself.
 */
public final class Track {

    private static final float SAMPLE_SPACING = 1f;
    private static final int SUBDIVISIONS = 64;
    /** The part of a ramp's length over which its base blends into the road. */
    private static final float RAMP_EASE = 0.35f;

    /** The distance in metres in which a kart gets fast enough to jump a gap. */
    private static final float RUN_UP = 48f;

    private final TrackDefinition definition;
    private final int count;
    private final float spacing;
    private final float length;
    private final float[] x;
    private final float[] y;
    private final float[] z;
    /** Unit direction of the road on the ground plane. */
    private final float[] dx;
    private final float[] dz;
    private final float[] halfWidth;
    private final float[] shoulder;
    private final float[] slope;
    private final float[] curvature;

    public Track(TrackDefinition definition) {
        if (definition.road.size() < 4) {
            throw new IllegalArgumentException("A track needs at least 4 road points");
        }
        this.definition = definition;

        List<TrackDefinition.Point> road = definition.road;
        int fine = road.size() * SUBDIVISIONS;
        float[][] curve = new float[fine + 1][];
        float[] along = new float[fine + 1];
        for (int i = 0; i <= fine; i++) {
            curve[i] = evaluate(road, (i % fine) / (float) SUBDIVISIONS);
            if (i > 0) {
                float ex = curve[i][0] - curve[i - 1][0];
                float ez = curve[i][2] - curve[i - 1][2];
                along[i] = along[i - 1] + FastMath.sqrt(ex * ex + ez * ez);
            }
        }
        length = along[fine];
        count = Math.round(length / SAMPLE_SPACING);
        spacing = length / count;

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
            float target = i * spacing;
            while (along[segment + 1] < target) {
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
            int previous = (i + count - 1) % count;
            int next = (i + 1) % count;
            float ex = x[next] - x[previous];
            float ez = z[next] - z[previous];
            float inverse = 1f / FastMath.sqrt(ex * ex + ez * ez);
            dx[i] = ex * inverse;
            dz[i] = ez * inverse;
        }
        for (int i = 0; i < count; i++) {
            int previous = (i + count - 2) % count;
            int next = (i + 2) % count;
            // Positive turns right, seen from above with +Y up.
            float cross = dz[next] * dx[previous] - dx[next] * dz[previous];
            curvature[i] = FastMath.asin(FastMath.clamp(cross, -1f, 1f)) / (4f * spacing);
        }
    }

    /** Evaluates a centripetal Catmull-Rom curve, which has no loops or cusps. */
    private static float[] evaluate(List<TrackDefinition.Point> road, float u) {
        int n = road.size();
        int i = (int) u;
        float t = u - i;
        float[][] p = new float[4][];
        for (int k = 0; k < 4; k++) {
            TrackDefinition.Point q = road.get((i + k - 1 + n) % n);
            p[k] = new float[] {q.x, q.y, q.z, q.width, q.bank, q.shoulder};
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

    /** @return the distance brought into the range of one lap */
    public float wrap(float distance) {
        float wrapped = distance % length;
        if (wrapped < 0f) {
            wrapped += length;
        }
        return wrapped < length ? wrapped : 0f;
    }

    /** @return how far {@code to} lies ahead of {@code from}, between minus and plus half a lap */
    public float ahead(float from, float to) {
        float difference = wrap(to - from);
        return difference > length / 2f ? difference - length : difference;
    }

    private float sample(float[] values, float distance) {
        float f = wrap(distance) / spacing;
        int i = (int) f;
        float t = f - i;
        i %= count;
        return mix(values[i], values[(i + 1) % count], t);
    }

    public float halfWidth(float distance) {
        return sample(halfWidth, distance);
    }

    /** @return how far from the middle of the road the barrier stands */
    public float barrier(float distance) {
        return sample(halfWidth, distance) + sample(shoulder, distance);
    }

    /** @return the turn per metre in radians, positive to the right */
    public float curvature(float distance) {
        return sample(curvature, distance);
    }

    /** @return the unit direction of the road on the ground plane */
    public Vector3f direction(float distance, Vector3f store) {
        store.set(sample(dx, distance), 0f, sample(dz, distance));
        return store.normalizeLocal();
    }

    /** @return the point on the ground at a place given relative to the road */
    public Vector3f point(float distance, float side, Vector3f store) {
        direction(distance, store);
        float rightX = -store.z;
        float rightZ = store.x;
        return store.set(
                sample(x, distance) + rightX * side,
                height(distance, side),
                sample(z, distance) + rightZ * side);
    }

    /** Finds the nearest place on the road, looking within 30 m of {@code near}. */
    public TrackPosition locate(Vector3f position, float near, TrackPosition store) {
        return locate(position, near, 30f, store);
    }

    public TrackPosition locate(Vector3f position, float near, float reach, TrackPosition store) {
        int middle = (int) (wrap(near) / spacing);
        int span = Math.min((int) (reach / spacing), count / 2);
        int best = middle;
        float bestDistance = Float.MAX_VALUE;
        for (int o = -span; o <= span; o++) {
            int i = Math.floorMod(middle + o, count);
            float ex = position.x - x[i];
            float ez = position.z - z[i];
            float d = ex * ex + ez * ez;
            if (d < bestDistance) {
                bestDistance = d;
                best = i;
            }
        }
        float s = best * spacing;
        float side = 0f;
        for (int k = 0; k < 4; k++) {
            float tx = sample(dx, s);
            float tz = sample(dz, s);
            float ex = position.x - sample(x, s);
            float ez = position.z - sample(z, s);
            side = -tz * ex + tx * ez;
            float correction = (tx * ex + tz * ez) / Math.max(0.3f, 1f - sample(curvature, s) * side);
            s += FastMath.clamp(correction, -spacing, spacing);
        }
        store.distance = wrap(s);
        store.side = side;
        return store;
    }

    /** @return the height of the road without ramps */
    public float roadHeight(float distance, float side) {
        return sample(y, distance) + side * sample(slope, distance);
    }

    /** @return the height of the ground, with ramps */
    public float height(float distance, float side) {
        float result = roadHeight(distance, side);
        for (TrackDefinition.Ramp ramp : definition.ramps) {
            result += rampHeight(ramp, distance, side);
        }
        return result;
    }

    private float rampHeight(TrackDefinition.Ramp ramp, float distance, float side) {
        float along = ahead(ramp.at * length, distance);
        if (along < 0f || along > ramp.length) {
            return 0f;
        }
        float centre = ramp.side * halfWidth(ramp.at * length);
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
        float tx = sample(dx, distance);
        float tz = sample(dz, distance);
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

    public Surface surface(float distance, float side) {
        if (inRange(definition.gaps, distance)) {
            return Surface.NONE;
        }
        float half = halfWidth(distance);
        if (Math.abs(side) > half) {
            return Math.abs(side) > barrier(distance) ? Surface.NONE : Surface.SHOULDER;
        }
        for (TrackDefinition.Pad pad : definition.boostPads) {
            float along = ahead(pad.at * length, distance);
            if (along >= 0f && along <= pad.length
                    && Math.abs(side - pad.side * half) <= pad.width / 2f) {
                return Surface.BOOST;
            }
        }
        return Surface.ROAD;
    }

    /** @return whether karts can leave the track here */
    public boolean isOpenEdge(float distance) {
        return inRange(definition.openEdges, distance) || inRange(definition.gaps, distance);
    }

    /** @return where a kart lost at a distance goes on: with room for a run-up if a gap follows */
    public float rescuePoint(float distance) {
        for (TrackDefinition.Range gap : definition.gaps) {
            float start = gap.from * length;
            float room = ahead(distance, start);
            if (room >= 0f && room < RUN_UP) {
                return wrap(start - RUN_UP);
            }
        }
        return distance;
    }

    public boolean isGap(float distance) {
        return inRange(definition.gaps, distance);
    }

    private boolean inRange(List<TrackDefinition.Range> ranges, float distance) {
        float fraction = wrap(distance) / length;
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
