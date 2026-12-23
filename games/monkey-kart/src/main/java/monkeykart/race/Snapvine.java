package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import monkeykart.track.TrackPosition;

/**
 * A hungry plant beside the road. It leans back, then bites where a passing kart is going to be, so that braking or
 * swerving makes it miss. It eats the item of its victim. After each bite its head lies on the road for a moment, and
 * the way past it is free.
 */
public final class Snapvine extends Creature {

    /** What it does, in this order. */
    public enum Mood { SWAY, AIM, BITE, DAZED }

    public static final float AIM_TIME = 0.42f;
    private static final float BITE_TIME = 0.2f;
    private static final float REACH = 5.2f;
    private static final float MOUTH = 1.5f;

    public Mood mood = Mood.SWAY;
    public float moodTime;
    /** Where the head is, or is going to be while it aims. */
    public final Vector3f target = new Vector3f();
    private float dazed;
    private boolean fed;
    private final Track track;
    private final Vector3f goal = new Vector3f();
    private final TrackPosition aimed = new TrackPosition();
    private final TrackPosition place = new TrackPosition();

    Snapvine(TrackDefinition.Creatures definition, int number, Track track) {
        super(definition);
        this.track = track;
        place.distance = track.at(definition.sideRoad, definition.at) + number * definition.spacing;
        float half = track.halfWidth(place.distance);
        place.side = Math.signum(definition.side) * (Math.abs(definition.side) * half);
        track.point(place.distance, place.side, position);
        track.direction(place.distance, target);
        float inward = -Math.signum(place.side);
        yaw = FastMath.atan2(-target.z * inward, target.x * inward);
        danger.distance = track.wrap(place.distance);
        danger.side = place.side;
    }

    private void set(Mood next) {
        mood = next;
        moodTime = 0f;
    }

    @Override
    void step(Race race, float dt) {
        moodTime += dt;
        dangerReach = mood == Mood.DAZED ? 0f : REACH + 0.4f;
        switch (mood) {
            case SWAY:
                aim(race);
                break;
            case AIM:
                if (moodTime >= AIM_TIME) {
                    fed = false;
                    set(Mood.BITE);
                }
                break;
            case BITE:
                bite(race);
                if (moodTime >= BITE_TIME) {
                    dazed = fed ? 3.5f : 1.8f;
                    set(Mood.DAZED);
                }
                break;
            default:
                if (moodTime >= dazed) {
                    set(Mood.SWAY);
                }
                break;
        }
    }

    /** Looks for a kart that will be in reach by the time the mouth is there. */
    private void aim(Race race) {
        float wait = AIM_TIME + BITE_TIME / 2f;
        float nearest = REACH;
        for (Kart kart : race.karts()) {
            if (kart.rescueTime > 0f || kart.speed() < 3f || kart.item == null && kart.safeTime > 0f) {
                continue;
            }
            float x = kart.position.x + kart.velocity.x * wait;
            float z = kart.position.z + kart.velocity.z * wait;
            float far = FastMath.sqrt(FastMath.sqr(x - position.x) + FastMath.sqr(z - position.z));
            if (far < nearest) {
                // On a slope the kart is going to be higher or lower than it is now.
                goal.set(x, 0f, z);
                track.locate(goal, kart.place.distance, aimed);
                float above = kart.position.y - track.height(kart.place.distance, kart.place.side);
                goal.y = track.height(aimed.distance, aimed.side) + above;
                if (Math.abs(goal.y - position.y) < 1.6f) {
                    nearest = far;
                    target.set(goal);
                }
            }
        }
        if (nearest < REACH) {
            yaw = FastMath.atan2(target.x - position.x, target.z - position.z);
            set(Mood.AIM);
            race.emit(RaceEvent.Type.SNAPVINE_AIMS, null, null, position, 1f);
        }
    }

    private void bite(Race race) {
        if (fed || moodTime < BITE_TIME * 0.4f) {
            return;
        }
        for (Kart kart : race.karts()) {
            if (kart.rescueTime > 0f || Math.abs(kart.position.y - target.y) > 1.4f) {
                continue;
            }
            float gap = distance(kart, target);
            if (gap < MOUTH) {
                fed = true;
                if (kart.chargeTime > 0f || kart.uses(Ability.NOSE_BALLOON)) {
                    kart.light(race, kart.chargeTime > 0f ? 0.12f : 0f);
                    race.emit(RaceEvent.Type.CREATURE_KNOCKED, null, null, target, 1f);
                } else if (kart.item != null && !kart.shield) {
                    race.emit(RaceEvent.Type.BITTEN, kart, kart.item, target, 1f);
                    kart.item = null;
                    kart.itemRoll = 0f;
                } else {
                    race.emit(RaceEvent.Type.BITTEN, kart, null, target, 1f);
                    kart.hit(race);
                }
                return;
            }
            race.passClosely(kart, target, 3.2f);
        }
    }

    @Override
    void knock(Race race, Vector3f push) {
        if (mood != Mood.DAZED) {
            target.set(position).addLocal(FastMath.sin(yaw) * 2.4f, 0f, FastMath.cos(yaw) * 2.4f);
        }
        dazed = 6f;
        set(Mood.DAZED);
        race.emit(RaceEvent.Type.CREATURE_KNOCKED, null, null, position, 1f);
    }

    @Override
    public void save(CreatureState state) {
        super.save(state);
        state.other.set(target);
        state.mood = mood.ordinal();
        state.a = moodTime;
    }

    @Override
    public void load(CreatureState state) {
        super.load(state);
        target.set(state.other);
        mood = Mood.values()[state.mood];
        moodTime = state.a;
    }
}
