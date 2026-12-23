package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/**
 * A coconut crab that crosses the road sideways, over and over. It stops at unforeseen moments. Whoever passes it
 * closely gets light for the lantern.
 */
public final class Crab extends Creature {

    private static final float SPEED = 2.6f;
    private static final float REACH = 1.6f;
    private static final float AWAY_TIME = 6f;

    /** Metres walked so far, for the legs. */
    public float walked;
    /** Seconds since it was knocked into the air, or negative while it walks. */
    public float flying = -1f;
    /** While positive it stands still with its claws up. */
    public float pause;
    private final Track track;
    private final float distance;
    private final float range;
    private final Vector3f velocity = new Vector3f();
    private float side;
    private float direction;
    private int turns;

    Crab(TrackDefinition.Creatures definition, int number, Track track) {
        super(definition);
        this.track = track;
        distance = track.at(definition.sideRoad, definition.at) + number * definition.spacing;
        range = definition.range * track.halfWidth(distance);
        direction = number % 2 == 0 ? 1f : -1f;
        turns = number;
        side = direction * range * (number * 0.37f % 1f * 2f - 1f);
        place();
    }

    private void place() {
        track.point(distance, side, position);
        track.direction(distance, velocity);
        yaw = FastMath.atan2(velocity.x, velocity.z) + FastMath.PI;
        velocity.zero();
        danger.distance = track.wrap(distance);
        // Where it will be when somebody who sees it now arrives.
        danger.side = pause > 0f ? side : FastMath.clamp(side + direction * SPEED * 0.6f, -range, range);
        dangerReach = REACH;
    }

    /** @return whether no kart is so close that the crab would come as an unfair surprise */
    private boolean isFree(Race race) {
        track.point(distance, 0f, velocity);
        for (Kart kart : race.karts()) {
            if (distance(kart, velocity) < 25f) {
                return false;
            }
        }
        return true;
    }

    /** @return where it is a moment later, for smooth drawing */
    public Vector3f position(float ahead, Vector3f store) {
        store.set(position);
        return flying < 0f || flying > AWAY_TIME ? store
                : store.addLocal(velocity.x * ahead, velocity.y * ahead, velocity.z * ahead);
    }

    @Override
    void step(Race race, float dt) {
        if (flying >= 0f) {
            flying += dt;
            velocity.y -= 24f * dt;
            position.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
            if (flying > AWAY_TIME && isFree(race)) {
                // Comes back from the edge of the road.
                flying = -1f;
                side = -direction * range;
                place();
            }
            return;
        }
        if (pause > 0f) {
            pause -= dt;
        } else {
            float before = side;
            side += direction * SPEED * dt;
            walked += SPEED * dt;
            // Halfway it stops now and then, which looks like chance but is the same in every race.
            float stop = ((turns * 7 + 3) % 5 - 2) * 0.3f * range;
            if ((before - stop) * (side - stop) <= 0f && turns % 3 != 0) {
                pause = 0.7f;
            }
            if (side * direction >= range) {
                direction = -direction;
                turns++;
                pause = 0.5f;
            }
        }
        place();
        for (Kart kart : race.karts()) {
            float height = kart.position.y - position.y;
            if (kart.rescueTime > 0f || height > 1.3f || height < -1f) {
                continue;
            }
            float gap = distance(kart, position);
            if (gap < REACH) {
                Vector3f push = new Vector3f(kart.velocity).multLocal(0.8f);
                if (kart.chargeTime > 0f) {
                    kart.light(race, 0.12f);
                }
                kart.hit(race);
                knock(race, push);
                return;
            }
            race.passClosely(kart, position, 2.6f);
        }
    }

    @Override
    void knock(Race race, Vector3f push) {
        if (flying >= 0f) {
            return;
        }
        flying = 0f;
        dangerReach = 0f;
        velocity.set(push.x, 10f, push.z);
        race.emit(RaceEvent.Type.CREATURE_KNOCKED, null, null, position, 1f);
    }

    @Override
    public void save(CreatureState state) {
        super.save(state);
        state.velocity.set(velocity);
        state.a = flying;
        state.b = pause;
        state.c = walked;
    }

    @Override
    public void load(CreatureState state) {
        super.load(state);
        velocity.set(state.velocity);
        flying = state.a;
        pause = state.b;
        walked = state.c;
    }
}
