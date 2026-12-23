package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/**
 * A carved totem that hops across the road in time with the music and shakes the ground where it lands. Karts can
 * pass below it while it is in the air.
 */
public final class Totem extends Creature {

    /** Beats from one landing to the next. */
    public static final int BEATS = 2;
    /** The part of that time for which it stands. */
    public static final float STANDING = 0.5f;
    /** How far from its middle a landing knocks karts over. */
    public static final float SHOCK_REACH = 3f;
    private static final float HOP_HEIGHT = 3.6f;
    private static final float BODY_REACH = 1.75f;
    private static final float DOWN_TIME = 5f;
    /** More than a kart drives in a second. */
    private static final float FREE_ROOM = 38f;
    /** Which of the three places it stands on, one hop after the other. */
    private static final int[] PLACES = {-1, 0, 1, 0};

    /** From 0 at a landing to 1 at the next. */
    public float phase;
    /** Seconds since it was knocked over, or negative while it hops. */
    public float down = -1f;
    /** Whether it waits out of sight for a moment at which no kart is near. */
    public boolean away;
    /** Where it lands next, on the ground. */
    public final Vector3f mark = new Vector3f();
    public final Vector3f markNormal = new Vector3f();
    private final Track track;
    private final float distance;
    private final float range;
    private final int number;
    private int hop;
    private float side;

    Totem(TrackDefinition.Creatures definition, int number, Track track) {
        super(definition);
        this.track = track;
        this.number = number;
        distance = track.wrap(track.at(definition.sideRoad, definition.at) + number * definition.spacing);
        range = definition.range * track.halfWidth(distance);
        Vector3f direction = track.direction(distance, new Vector3f());
        yaw = FastMath.atan2(direction.x, direction.z) + FastMath.PI;
        danger.distance = distance;
        place(0f);
        // One that joins later must not land on somebody without a warning.
        away = definition.fromLap > 1;
        if (away) {
            dangerReach = 0f;
        }
    }

    private float sideAt(int hop) {
        return PLACES[Math.floorMod(hop + number, PLACES.length)] * range;
    }

    private void place(float beat) {
        phase = beat / BEATS - hop;
        float from = sideAt(hop);
        float to = sideAt(hop + 1);
        float t = FastMath.clamp((phase - STANDING) / (1f - STANDING), 0f, 1f);
        side = from + (to - from) * t;
        track.point(distance, side, position);
        position.y = track.roadHeight(distance, side) + HOP_HEIGHT * 4f * t * (1f - t);
        track.point(distance, to, mark);
        mark.y = track.roadHeight(distance, to);
        track.normal(distance, to, markNormal);
        // Whoever sees it now arrives after it has moved on, except at the end of a jump.
        danger.side = phase > 0.35f ? to : from;
        dangerReach = SHOCK_REACH;
    }

    private boolean isFree(Race race) {
        track.point(distance, 0f, mark);
        for (Kart kart : race.karts()) {
            if (distance(kart, mark) < FREE_ROOM) {
                return false;
            }
        }
        return true;
    }

    /** @return whether it is in the air */
    public boolean isHopping() {
        return down < 0f && !away && phase > STANDING;
    }

    @Override
    void step(Race race, float dt) {
        int now = (int) FastMath.floor(race.beat() / BEATS);
        boolean lands = now == hop + 1;
        hop = now;
        if (away) {
            if (lands && isFree(race)) {
                away = false;
                place(race.beat());
                race.emit(RaceEvent.Type.TOTEM_LANDED, null, null, position, 1f);
            }
            return;
        }
        if (down >= 0f) {
            down += dt;
            if (down > DOWN_TIME) {
                down = -1f;
                away = true;
            }
            return;
        }
        place(race.beat());
        if (lands) {
            race.emit(RaceEvent.Type.TOTEM_LANDED, null, null, position, 1f);
        }
        for (Kart kart : race.karts()) {
            float height = kart.position.y - position.y;
            if (kart.rescueTime > 0f || height > 2.6f || height < -1.4f) {
                continue;
            }
            float gap = distance(kart, position);
            if (gap < BODY_REACH) {
                if (kart.chargeTime > 0f || kart.uses(Ability.NOSE_BALLOON)) {
                    kart.light(race, 0.12f);
                    knock(race, kart.velocity);
                    return;
                }
                kart.hit(race);
            } else if (lands && kart.grounded && gap < SHOCK_REACH) {
                kart.hit(race);
            } else {
                race.passClosely(kart, position, 3.2f);
            }
        }
    }

    @Override
    void knock(Race race, Vector3f push) {
        if (down >= 0f || away) {
            return;
        }
        down = 0f;
        dangerReach = 0f;
        position.y = track.roadHeight(distance, side);
        race.emit(RaceEvent.Type.CREATURE_KNOCKED, null, null, position, 1f);
    }

    @Override
    public void save(CreatureState state) {
        super.save(state);
        state.mood = away ? 2 : down >= 0f ? 1 : 0;
        state.a = Math.max(0f, down);
    }

    @Override
    public void load(CreatureState state) {
        away = state.mood == 2;
        down = state.mood == 1 ? state.a : -1f;
        if (down >= 0f) {
            super.load(state);
        }
    }

    @Override
    void follow(Race race) {
        if (!away && down < 0f) {
            hop = (int) FastMath.floor(race.beat() / BEATS);
            place(race.beat());
        }
    }
}
