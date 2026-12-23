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
    /** Which of the three places it stands on, one hop after the other. */
    private static final int[] PLACES = {-1, 0, 1, 0};

    /** From 0 at a landing to 1 at the next. */
    public float phase;
    /** Seconds since it was knocked over, or negative while it hops. */
    public float down = -1f;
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

    /** @return whether it is in the air */
    public boolean isHopping() {
        return down < 0f && phase > STANDING;
    }

    @Override
    void step(Race race, float dt) {
        int now = (int) FastMath.floor(race.beat() / BEATS);
        boolean lands = now != hop;
        hop = now;
        if (down >= 0f) {
            down += dt;
            if (lands && down > DOWN_TIME) {
                down = -1f;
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
                if (kart.chargeTime > 0f) {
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
        if (down >= 0f) {
            return;
        }
        down = 0f;
        dangerReach = 0f;
        position.y = track.roadHeight(distance, side);
        race.emit(RaceEvent.Type.CREATURE_KNOCKED, null, null, position, 1f);
    }
}
