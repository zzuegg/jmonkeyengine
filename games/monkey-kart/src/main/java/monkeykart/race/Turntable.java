package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/** A round piece of road that turns and carries karts along: a carousel or a gear. */
public final class Turntable {

    /** How far the teeth of gears reach beyond the radius. */
    public static final float TOOTH = 2.4f;
    /** Radians per second that the speed can change by in each second. */
    private static final float INERTIA = 0.45f;
    private static final float FASTER_PER_LAP = 0.15f;

    public final Vector3f position = new Vector3f();
    public final float radius;
    public final float hub;
    public final int teeth;
    /** The direction of the road, which the angle starts from. */
    public final float yaw;
    /** How far beside the road the fence around it begins, before and behind it, or 0 without a fence. */
    public float openBefore;
    public float openBehind;
    /** Whether the road begins or ends there, instead of another gear. */
    public boolean endsBefore;
    public boolean endsBehind;
    /** How far it has turned. Positive is to the left. */
    public float angle;
    /** Radians per second. */
    public float rate;
    final float distance;
    private float firstRate;
    private final float phase;
    private final Track track;

    Turntable(TrackDefinition.Turntable definition, Track track) {
        this.track = track;
        radius = definition.radius;
        hub = definition.hub;
        teeth = definition.teeth;
        phase = definition.phase;
        firstRate = definition.speed / radius;
        distance = track.wrap(track.at(0, definition.at) + definition.offset);
        track.point(distance, 0f, position);
        Vector3f direction = track.direction(distance, new Vector3f());
        yaw = FastMath.atan2(direction.x, direction.z);
        rate = firstRate;
        angle = phase;
    }

    /** @param share how fast it turns, compared to what the track asks for */
    void slowDown(float share) {
        firstRate *= share;
        rate *= share;
    }

    /**
     * Puts a fence around a gear and ground between its teeth.
     *
     * @param before where the fence begins, beside the middle of the road
     * @param endsBefore whether to close the space up to the end of the road there
     */
    void fence(float before, boolean endsBefore, float behind, boolean endsBehind) {
        this.endsBefore = endsBefore;
        this.endsBehind = endsBehind;
        openBefore = before;
        openBehind = behind;
    }

    public boolean isFenced() {
        return openBefore > 0f;
    }

    /** @return how far from the middle everything of it ends */
    public float reach() {
        return radius + (teeth > 0 ? TOOTH : 0f);
    }

    /** @return the rate that it has in a lap of the leader */
    private float rateIn(int lap) {
        return firstRate * (lap % 2 == 1 ? 1f : -1f) * (1f + FASTER_PER_LAP * (lap - 1));
    }

    /** @return which way it will turn soon: 1 to the left, -1 to the right */
    int direction(Race race) {
        return rateIn(race.stage()) > 0f ? 1 : -1;
    }

    /**
     * Turns it to where it is at a time. It only depends on when the laps began, so that everybody gets the same.
     *
     * @param stage the lap that the leader is in
     * @param stageStart when each lap began, from index 1
     */
    void turnTo(float clock, int stage, float[] stageStart) {
        double turned = phase;
        double speed = firstRate;
        for (int lap = 1; lap <= stage && stageStart[lap] <= clock; lap++) {
            float end = lap < stage ? Math.min(clock, stageStart[lap + 1]) : clock;
            double time = end - stageStart[lap];
            double missing = rateIn(lap) - speed;
            double change = Math.signum(missing) * INERTIA;
            double changing = Math.min(time, Math.abs(missing) / INERTIA);
            turned += speed * changing + 0.5 * change * changing * changing;
            speed += change * changing;
            turned += speed * (time - changing);
        }
        rate = (float) speed;
        // Without a limit the number would lose its precision.
        angle = (float) (turned - Math.rint(turned / (2 * Math.PI)) * 2 * Math.PI);
    }

    /** @return whether there is something of it to stand on at a place of the road */
    boolean covers(float place, float side) {
        float along = track.ahead(distance, place);
        float reach = reach();
        if (Math.abs(along) > reach || track.roadAt(place) != 0) {
            return false;
        }
        float square = along * along + side * side;
        if (square <= radius * radius) {
            return true;
        }
        return square <= reach * reach && (isFenced() || isTooth(FastMath.atan2(-side, along)));
    }

    /** @param direction seen from the middle, 0 along the road and positive to the left */
    private boolean isTooth(float direction) {
        float turns = (direction - angle) / FastMath.TWO_PI * teeth;
        return Math.abs(turns - Math.round(turns)) < 0.24f;
    }

    /** Carries something that lies on it along for a moment. */
    void carry(Vector3f place, float dt) {
        float sin = FastMath.sin(rate * dt);
        float cos = FastMath.cos(rate * dt);
        float x = place.x - position.x;
        float z = place.z - position.z;
        place.x = position.x + x * cos + z * sin;
        place.z = position.z + z * cos - x * sin;
    }

    /**
     * Keeps something out of what stands in the middle, also above the ground.
     *
     * @param bounce 0 to slide along it, 1 to come back as fast
     * @return how fast it ran into the middle, or a negative number if it did not touch it
     */
    float keepOut(Vector3f place, Vector3f velocity, float size, float bounce) {
        float x = place.x - position.x;
        float z = place.z - position.z;
        float gap = FastMath.sqrt(x * x + z * z);
        float room = hub + size;
        if (hub <= 0f || gap >= room || gap < 0.01f) {
            return -1f;
        }
        x /= gap;
        z /= gap;
        place.x += x * (room - gap);
        place.z += z * (room - gap);
        float inward = -(velocity.x * x + velocity.z * z);
        if (inward > 0f) {
            velocity.x += x * inward * (1f + bounce);
            velocity.z += z * inward * (1f + bounce);
        }
        return Math.max(0f, inward);
    }

    /**
     * Keeps something that wants to leave inside the fence, if there is one.
     *
     * @param bounce 0 to slide along it, 1 to come back as fast
     * @return how fast it ran into the fence, or a negative number if it did not touch it
     */
    float keepIn(Vector3f place, Vector3f velocity, float size, float bounce) {
        if (!isFenced() || place.y < position.y - 1.2f) {
            return -1f;
        }
        float x = place.x - position.x;
        float z = place.z - position.z;
        float gap = FastMath.sqrt(x * x + z * z);
        float room = reach() - size;
        float inward = keepOnApron(place, velocity, x, z, size, bounce);
        if (inward >= 0f) {
            return inward;
        }
        // Whoever is farther out is not on this gear.
        if (gap <= room || gap > room + 1f) {
            return -1f;
        }
        x /= gap;
        z /= gap;
        float outward = velocity.x * x + velocity.z * z;
        float along = x * FastMath.sin(yaw) + z * FastMath.cos(yaw);
        float beside = gap * FastMath.sqrt(Math.max(0f, 1f - along * along));
        if (outward <= 0f || beside < (along > 0f ? openBehind : openBefore)) {
            return -1f;
        }
        place.x += x * (room - gap);
        place.z += z * (room - gap);
        velocity.x -= x * outward * (1f + bounce);
        velocity.z -= z * outward * (1f + bounce);
        return outward;
    }

    /** Does the same along the straight rails between the road and the gear. */
    private float keepOnApron(Vector3f place, Vector3f velocity, float x, float z, float size, float bounce) {
        float sin = FastMath.sin(yaw);
        float cos = FastMath.cos(yaw);
        float along = x * sin + z * cos;
        float open = along > 0f ? openBehind : openBefore;
        if (!(along > 0f ? endsBehind : endsBefore) || Math.abs(along) > reach() || Math.abs(along) < apronStart(open)) {
            return -1f;
        }
        float side = z * sin - x * cos;
        float sign = Math.signum(side);
        float outward = (velocity.z * sin - velocity.x * cos) * sign;
        float excess = Math.abs(side) - open + size;
        if (excess <= 0f || excess > 1f || outward <= 0f) {
            return -1f;
        }
        place.x += cos * sign * excess;
        place.z -= sin * sign * excess;
        velocity.x += cos * sign * outward * (1f + bounce);
        velocity.z -= sin * sign * outward * (1f + bounce);
        return outward;
    }

    /** @return how far from the middle, along the road, the straight rails meet the round ones */
    public float apronStart(float open) {
        return FastMath.sqrt(Math.max(0f, reach() * reach() - open * open));
    }

    /** @return whether a place is on the still ground between the end of the road and a gear with a fence */
    boolean isApron(float place, float side) {
        float along = track.ahead(distance, place);
        return track.roadAt(place) == 0 && Math.abs(along) <= reach()
                && (along > 0f ? endsBehind && Math.abs(side) <= openBehind : endsBefore && Math.abs(side) <= openBefore);
    }

    /** @return the speed of the ground at a place, in the store */
    Vector3f speedAt(Vector3f place, Vector3f store) {
        return store.set(rate * (place.z - position.z), 0f, -rate * (place.x - position.x));
    }
}
