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
    /** How far it has turned. Positive is to the left. */
    public float angle;
    /** Radians per second. */
    public float rate;
    final float distance;
    private final float firstRate;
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

    /** @return the rate that it has in a lap of the leader */
    private float rateIn(int lap) {
        return firstRate * (lap % 2 == 1 ? 1f : -1f) * (1f + FASTER_PER_LAP * (lap - 1));
    }

    /** @return which way it will turn soon: 1 to the left, -1 to the right */
    int direction(Race race) {
        return rateIn(race.stage()) > 0f ? 1 : -1;
    }

    void step(Race race, float dt) {
        float wanted = rateIn(race.stage());
        rate += FastMath.clamp(wanted - rate, -INERTIA * dt, INERTIA * dt);
        // Without a limit the number would lose its precision.
        angle = FastMath.normalize(angle + rate * dt, -FastMath.PI, FastMath.PI);
    }

    /** @return whether there is something of it to stand on at a place of the road */
    boolean covers(float place, float side) {
        float along = track.ahead(distance, place);
        float reach = radius + (teeth > 0 ? TOOTH : 0f);
        if (Math.abs(along) > reach || track.roadAt(place) != 0) {
            return false;
        }
        float square = along * along + side * side;
        if (square <= radius * radius) {
            return true;
        }
        return square <= reach * reach && isTooth(FastMath.atan2(-side, along));
    }

    /** @param direction seen from the middle, 0 along the road and positive to the left */
    private boolean isTooth(float direction) {
        float turns = (direction - angle) / FastMath.TWO_PI * teeth;
        return Math.abs(turns - Math.round(turns)) < 0.24f;
    }

    /** @return the speed of the ground at a place, in the store */
    Vector3f speedAt(Vector3f place, Vector3f store) {
        return store.set(rate * (place.z - position.z), 0f, -rate * (place.x - position.x));
    }
}
