package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/**
 * A wind that turns with the music, always at the same beats, so that every computer knows it. Open roads feel it: karts are
 * fast with it and slow against it, and it pushes them aside where it comes from there. Bells ring before it turns.
 */
public final class Wind {

    /** How much faster karts are with it, and how much slower against it. */
    private static final float WITH = 0.34f;
    private static final float AGAINST = 0.24f;
    /** Metres a second to which it pushes karts aside, on the ground and in the air. */
    private static final float PUSH = 2.1f;
    private static final float PUSH_IN_AIR = 4.5f;
    /** Beats that it takes to turn. */
    private static final float TURNING = 1.5f;
    /** How much stronger it blows on the last lap. */
    private static final float STORM = 1.35f;

    private final Race race;
    private final TrackDefinition.Wind definition;

    Wind(Race race) {
        this.race = race;
        definition = race.track().definition().wind;
    }

    private int turnAt(float beat) {
        return (int) FastMath.floor(beat / definition.beats);
    }

    private Vector3f turned(int turn, Vector3f store) {
        float angle = definition.turns[Math.floorMod(turn, definition.turns.length)] * FastMath.DEG_TO_RAD;
        return store.set(FastMath.sin(angle), 0f, FastMath.cos(angle));
    }

    /** @return where it blows to, with a length of 1 or less while it turns */
    public Vector3f at(float beat, Vector3f store) {
        int turn = turnAt(beat);
        turned(turn, store);
        float since = beat - turn * definition.beats;
        // It has blown the same way before the start.
        if (since < TURNING && turn > 0) {
            Vector3f before = turned(turn - 1, new Vector3f());
            store.interpolateLocal(before, 1f - since / TURNING);
        }
        return store;
    }

    /** @return where it blows to once it has turned, also while it still does */
    public Vector3f settled(float beat, Vector3f store) {
        return turned(turnAt(beat), store);
    }

    /** @return where it blows to after it has turned the next time */
    public Vector3f next(float beat, Vector3f store) {
        return turned(turnAt(beat) + 1, store);
    }

    /** @return beats until it turns */
    public float untilTurn(float beat) {
        return (turnAt(beat) + 1) * definition.beats - beat;
    }

    /** @return whether the bells ring because it is about to turn */
    public boolean isRinging(float beat) {
        return untilTurn(beat) <= definition.warning;
    }

    /** @return 1, or more in the storm of the last lap */
    public float strength() {
        return race.lapNow() >= race.track().definition().laps ? STORM : 1f;
    }

    /** @return how open the road is there, from 0 to 1 */
    public float openness(float distance) {
        Track track = race.track();
        int road = track.roadAt(distance);
        if (road > 0) {
            if (!track.definition().sideRoads.get(road - 1).windy) {
                return 0f;
            }
            float along = distance - track.at(road, 0f);
            return grown(Math.min(along, track.sideRoadLength(road - 1) - along));
        }
        for (TrackDefinition.Range range : definition.open) {
            float along = track.ahead(track.at(0, range.from), distance);
            float left = track.ahead(distance, track.at(0, range.to));
            if (along >= 0f && left >= 0f) {
                return grown(Math.min(along, left));
            }
        }
        return 0f;
    }

    /** @param inside metres from the end of an open stretch */
    private static float grown(float inside) {
        return FastMath.clamp(inside / 12f, 0f, 1f);
    }

    /** @return how much faster a kart is that drives in a direction, 1 being as fast as without wind */
    float pace(Kart kart, Vector3f forward) {
        float open = openness(kart.place.distance);
        if (open <= 0f) {
            return 1f;
        }
        Vector3f wind = at(race.beat(), new Vector3f());
        return 1f + open * share(forward.x * wind.x + forward.z * wind.z) * strength();
    }

    /** @param with from -1 straight against it to 1 with it */
    private static float share(float with) {
        return with * (with > 0f ? WITH : AGAINST);
    }

    /** Moves a kart aside, but not along the road, where it changes the speed instead. */
    void push(Kart kart, float dt) {
        float open = openness(kart.place.distance);
        if (open <= 0f || kart.chargeTime > 0f) {
            return;
        }
        Vector3f wind = at(race.beat(), new Vector3f());
        Vector3f along = race.track().direction(kart.place.distance, new Vector3f());
        float right = along.x * wind.z - along.z * wind.x;
        float way = right * open * strength() * (kart.grounded ? PUSH : PUSH_IN_AIR) * dt;
        kart.position.x -= along.z * way;
        kart.position.z += along.x * way;
    }

    /**
     * @param road the number of a side road
     * @param seconds until somebody gets there
     * @param speed how fast they drive
     * @return how much faster they are there because of the wind, on average, or negative. The storm of the last lap adds to it
     */
    public float gain(int road, float seconds, float speed) {
        Track track = race.track();
        float length = track.sideRoadLength(road - 1);
        Vector3f wind = new Vector3f();
        Vector3f along = new Vector3f();
        float sum = 0f;
        int parts = 6;
        for (int i = 0; i < parts; i++) {
            float way = (i + 0.5f) / parts * length;
            at(race.beat() + (seconds + way / speed) * race.beatRate(), wind);
            track.direction(track.at(road, 0f) + way, along);
            sum += share(along.x * wind.x + along.z * wind.z);
        }
        return sum / parts * strength();
    }
}
