package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import monkeykart.track.TrackPosition;

/** An animal or plant on the track that has plans of its own. */
public abstract class Creature {

    public final Vector3f position = new Vector3f();
    /** The direction it faces. */
    public float yaw;
    /** Where karts should not be now or in a moment. */
    final TrackPosition danger = new TrackPosition();
    /** How far from there it is dangerous, or 0 when it is not. */
    float dangerReach;
    private final int fromLap;

    Creature(TrackDefinition.Creatures definition) {
        fromLap = definition.fromLap;
    }

    static Creature create(TrackDefinition.Creatures definition, int number, Track track) {
        switch (definition.kind) {
            case "crab":
                return new Crab(definition, number, track);
            case "snapvine":
                return new Snapvine(definition, number, track);
            case "toucan":
                return new Toucan(definition, track);
            case "totem":
                return new Totem(definition, number, track);
            case "pendulum":
                return new Pendulum(definition, number, track);
            case "snowball":
                return new Snowball(definition, number, track);
            case "skylantern":
                return new SkyLantern(definition, number, track);
            case "bomb":
                return new Bomb(definition, number, track);
            default:
                throw new IllegalArgumentException("Unknown creature " + definition.kind);
        }
    }

    /** @return whether it has come out, which some only do when the tide has fallen */
    public boolean isOut(Race race) {
        return race.stage() >= fromLap;
    }

    /** @return where on the road not to be for a kart that arrives in some seconds */
    float dangerSide(Race race, float seconds) {
        return danger.side;
    }

    /** @return how close something that flies has to come to hit it */
    float reach() {
        return FastMath.sqrt(3f);
    }

    abstract void step(Race race, float dt);

    /** A shockwave, a coconut or a heavy kart hits it. */
    abstract void knock(Race race, Vector3f push);

    /** Writes down how it looks. */
    public void save(CreatureState state) {
        state.position.set(position);
        state.yaw = yaw;
    }

    /** Takes on a look that was saved, for a race that runs on another computer. */
    public void load(CreatureState state) {
        position.set(state.position);
        yaw = state.yaw;
    }

    /** Moves to where the time or the music wants it to be, if it follows them. */
    void follow(Race race) {
    }

    /** @return the distance on the ground */
    static float distance(Kart kart, Vector3f point) {
        float ex = kart.position.x - point.x;
        float ez = kart.position.z - point.z;
        return FastMath.sqrt(ex * ex + ez * ez);
    }
}
