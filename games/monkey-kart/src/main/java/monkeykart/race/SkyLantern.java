package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/** A paper lantern that the wind carries across the road and back. Whoever catches it gets its light. */
public final class SkyLantern extends Creature {

    /** The part of a kart's own lantern that it fills. */
    private static final float LIGHT = 0.4f;
    private static final float REACH = 2.1f;
    private static final float HEIGHT = 1.5f;
    /** Seconds until another one takes its place. */
    private static final float AWAY = 7f;

    /** Seconds until it is there again. */
    public float away;
    private final Track track;
    private final float distance;
    private final float range;
    private final int number;

    SkyLantern(TrackDefinition.Creatures definition, int number, Track track) {
        super(definition);
        this.track = track;
        this.number = number;
        distance = track.wrap(track.at(definition.sideRoad, definition.at) + number * definition.spacing);
        range = definition.range * track.halfWidth(distance);
        place(0f);
    }

    /** It is blown to the other side each time that the wind turns, some of them later than others. */
    private void place(float beat) {
        int beats = track.definition().wind.beats;
        float t = (beat - number * 1.5f) / beats;
        float way = t - 2f * FastMath.floor(t / 2f);
        float share = way < 1f ? way : 2f - way;
        share = share * share * (3f - 2f * share);
        // To the right of the road or to the left, wherever the wind blows then.
        Vector3f along = track.direction(distance, new Vector3f());
        float angle = track.definition().wind.turns[0] * FastMath.DEG_TO_RAD;
        float right = along.x * FastMath.cos(angle) - along.z * FastMath.sin(angle) < 0f ? -1f : 1f;
        float side = right * (2f * share - 1f) * range;
        track.point(distance, side, position);
        position.y = track.roadHeight(distance, side) + HEIGHT + 0.25f * FastMath.sin(beat * 0.7f + number);
        yaw = beat * 0.15f + number;
        danger.distance = distance;
        danger.side = side;
    }

    /** @return how high its light is, from 0 to 1, while it appears */
    public float shown() {
        return FastMath.clamp(1f - away * 2f, 0f, 1f);
    }

    @Override
    void step(Race race, float dt) {
        place(race.beat());
        away = Math.max(0f, away - dt);
        if (away > 0f || !isOut(race)) {
            return;
        }
        for (Kart kart : race.karts()) {
            if (!kart.finished && kart.rescueTime <= 0f && distance(kart, position) < REACH && Math.abs(kart.position.y + 1f - position.y) < 2.2f) {
                kart.light(race, LIGHT);
                race.emit(RaceEvent.Type.LANTERN_TAKEN, kart, null, position, 1f);
                away = AWAY;
                return;
            }
        }
    }

    @Override
    void knock(Race race, Vector3f push) {
        // Paper gives way.
    }

    @Override
    public void save(CreatureState state) {
        super.save(state);
        state.a = away;
    }

    @Override
    public void load(CreatureState state) {
        away = state.a;
    }

    @Override
    void follow(Race race) {
        place(race.beat());
    }
}
