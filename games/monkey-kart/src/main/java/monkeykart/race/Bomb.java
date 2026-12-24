package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/**
 * Glowing rocks that a volcano throws at one stretch of the road, one after the other, in time with the music. A ring
 * shows where the next one lands. It lies there for a moment and crumbles.
 */
public final class Bomb extends Creature {

    /** Beats from one landing to the next. */
    public static final int BEATS = 6;
    /** For how many beats before a landing its place can be seen, and for how many it is in the air. */
    public static final float WARNING = 3f;
    public static final float FLIGHT = 2.4f;
    /** For how many beats it lies on the road. */
    public static final float LYING = 1.5f;
    /** How far from its middle a landing knocks karts over. */
    public static final float SHOCK_REACH = 2.8f;
    private static final float BODY_REACH = 1.5f;
    private static final float HEIGHT = 46f;
    private static final float WAY = 38f;

    /** Beats until the next landing. */
    public float until;
    /** Where it lands next, or has just landed, on the ground. */
    public final Vector3f mark = new Vector3f();
    public final Vector3f markNormal = new Vector3f();
    private final Track track;
    private final float distance;
    private final float range;
    private final int number;
    private int landing;

    Bomb(TrackDefinition.Creatures definition, int number, Track track) {
        super(definition);
        this.track = track;
        this.number = number;
        distance = track.wrap(track.at(definition.sideRoad, definition.at) + number * definition.spacing);
        range = definition.range * track.halfWidth(distance);
        danger.distance = distance;
        dangerReach = SHOCK_REACH;
        place(0f);
        landing = landingAt(0f);
    }

    private float shifted(float beat) {
        return beat + number * 2f;
    }

    /** @return the number of the last landing */
    private int landingAt(float beat) {
        return (int) FastMath.floor(shifted(beat) / BEATS);
    }

    /** @return where a rock lands. Always the same in every race, so that nobody has bad luck. */
    private float sideAt(int landing) {
        float share = (landing * 0.618034f + number * 0.37f) % 1f;
        return (2f * Math.abs(share) - 1f) * range;
    }

    /** @return whether the last one still lies on the road */
    public boolean isLying() {
        return BEATS - until < LYING;
    }

    public boolean isFalling() {
        return until < FLIGHT;
    }

    private void place(float beat) {
        int last = landingAt(beat);
        until = (last + 1) * BEATS - shifted(beat);
        float side = sideAt(isLying() ? last : last + 1);
        track.point(distance, side, mark);
        mark.y = track.roadHeight(distance, side);
        track.normal(distance, side, markNormal);
        position.set(mark);
        danger.side = side;
        if (isLying()) {
            return;
        }
        position(Math.min(1f, until / FLIGHT), position);
    }

    /** @param t from 1, high in the air, to 0 on the ground */
    private Vector3f position(float t, Vector3f store) {
        track.direction(distance, store);
        // It comes from the left and from ahead, where drivers can see it.
        float x = store.x * 0.5f + store.z * 0.85f;
        float z = store.z * 0.5f - store.x * 0.85f;
        return store.set(mark.x + x * WAY * t, mark.y + HEIGHT * t * (1.6f - 0.6f * t), mark.z + z * WAY * t);
    }

    /** @param ahead seconds that the picture is ahead of the last step */
    public Vector3f position(Race race, float ahead, Vector3f store) {
        float t = isLying() ? 0f : FastMath.clamp((until - ahead * race.beatRate()) / FLIGHT, 0f, 1f);
        return position(t, store);
    }

    @Override
    float dangerSide(Race race, float seconds) {
        return sideAt(landingAt(race.beat() + seconds * race.beatRate() + 1f));
    }

    @Override
    void step(Race race, float dt) {
        int now = landingAt(race.beat());
        boolean lands = now == landing + 1;
        landing = now;
        place(race.beat());
        if (!isOut(race)) {
            return;
        }
        if (lands) {
            race.emit(RaceEvent.Type.BOMB_LANDED, null, null, mark, 1f);
        }
        if (!isLying()) {
            return;
        }
        for (Kart kart : race.karts()) {
            float height = kart.position.y - mark.y;
            if (kart.rescueTime > 0f || height > 2.2f || height < -1.4f) {
                continue;
            }
            float gap = distance(kart, mark);
            if (gap < BODY_REACH || lands && gap < SHOCK_REACH) {
                kart.hit(race);
            } else {
                race.passClosely(kart, mark, 3f);
            }
        }
    }

    @Override
    void knock(Race race, Vector3f push) {
        // Rock does not care.
    }

    @Override
    public void load(CreatureState state) {
        // The music says where it is.
    }

    @Override
    void follow(Race race) {
        landing = landingAt(race.beat());
        place(race.beat());
    }
}
