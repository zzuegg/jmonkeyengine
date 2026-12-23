package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/** The weight of a giant clock. It swings across the road and never stops. */
public final class Pendulum extends Creature {

    /** From the place where it hangs down to the middle of the weight. */
    public static final float LENGTH = 13f;
    private static final float REACH = 1.8f;
    private static final float CLEARANCE = 1.5f;
    private static final float PUSH = 6f;
    private static final float PERIOD = 4.4f;

    /** How far it has swung to the right of the road, in radians. */
    public float angle;
    /** Where it hangs. */
    public final Vector3f pivot = new Vector3f();
    private final Track track;
    private final float distance;
    private final float widest;
    private final float phase;

    Pendulum(TrackDefinition.Creatures definition, int number, Track track) {
        super(definition);
        this.track = track;
        distance = track.at(definition.sideRoad, definition.at) + number * definition.spacing;
        widest = FastMath.asin(Math.min(0.9f, definition.range * track.halfWidth(distance) / LENGTH));
        phase = number * 0.31f;
        track.point(distance, 0f, pivot);
        pivot.y += LENGTH + CLEARANCE;
        track.direction(distance, position);
        yaw = FastMath.atan2(position.x, position.z);
        danger.distance = track.wrap(distance);
        place(0f);
    }

    private float angleAt(float time) {
        return widest * FastMath.sin(FastMath.TWO_PI * ((time / PERIOD + phase) % 1f));
    }

    private void place(float time) {
        angle = angleAt(time);
        track.point(distance, LENGTH * FastMath.sin(angle), position);
        position.y = pivot.y - LENGTH * FastMath.cos(angle);
        danger.side = LENGTH * FastMath.sin(angle);
        dangerReach = REACH;
    }

    /** @return where on the track it is */
    public float distance() {
        return danger.distance;
    }

    /** @return the angle a moment later, for smooth drawing */
    public float angle(Race race, float ahead) {
        return angleAt(race.clock() + ahead);
    }

    @Override
    float dangerSide(Race race, float seconds) {
        return LENGTH * FastMath.sin(angleAt(race.clock() + seconds));
    }

    @Override
    void step(Race race, float dt) {
        place(race.clock());
        for (Kart kart : race.karts()) {
            if (kart.rescueTime > 0f || Math.abs(kart.position.y + 0.7f - position.y) > REACH) {
                continue;
            }
            if (distance(kart, position) < REACH) {
                if (kart.hit(race)) {
                    // Pushed the way it swings.
                    float push = PUSH * Math.signum(angleAt(race.clock() + 0.02f) - angle);
                    kart.velocity.addLocal(-FastMath.cos(yaw) * push, 0f, FastMath.sin(yaw) * push);
                    race.emit(RaceEvent.Type.PENDULUM_HIT, kart, null, position, 1f);
                }
            } else {
                race.passClosely(kart, position, REACH + 1.2f);
            }
        }
    }

    @Override
    void knock(Race race, Vector3f push) {
        // Far too heavy.
    }

    @Override
    public void load(CreatureState state) {
        // The time says where it is.
    }

    @Override
    void follow(Race race) {
        place(race.clock());
    }
}
