package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.jmonkeyengine.games.shared.world.FogBankFilter;

/** Something that is told in the harbor. It plays by itself, and tells the camera where to look. */
public abstract class Story {

    /** Where the camera flies while a text is shown. */
    record Shot(float seconds, Vector3f from, Vector3f to, Vector3f lookFrom, Vector3f lookTo, String text) {
    }

    private static final float FADE = .8f;

    private final List<Shot> shots;
    private final Vector3f at = new Vector3f();
    private final Vector3f look = new Vector3f();
    /** In seconds since it began. */
    float time;

    Story(Shot... shots) {
        this.shots = List.of(shots);
    }

    abstract void start(Session session, LightField field, List<Musician> band);

    abstract void step(Session session, float dt);

    /** Called once per picture, to change the time of day. */
    abstract void show(DaylightState daylight, FogBankFilter fog);

    /** What the last picture shows instead of a text, or null if there is none. */
    public String getResult() {
        return null;
    }

    /** Fills in what a text leaves open. */
    String fill(String text) {
        return text;
    }

    private int current() {
        float begin = 0;
        for (int i = 0; i < shots.size() - 1; i++) {
            begin += shots.get(i).seconds;
            if (time < begin) {
                return i;
            }
        }
        return shots.size() - 1;
    }

    private float begin(int shot) {
        float begin = 0;
        for (int i = 0; i < shot; i++) {
            begin += shots.get(i).seconds;
        }
        return begin;
    }

    /** Moves the camera to where it belongs now. */
    public void look(Camera camera) {
        int i = current();
        Shot shot = shots.get(i);
        float share = FastMath.saturate((time - begin(i)) / shot.seconds);
        share = share * share * (3 - 2 * share) * .6f + share * .4f;
        camera.setLocation(at.interpolateLocal(shot.from, shot.to, share));
        camera.lookAt(look.interpolateLocal(shot.lookFrom, shot.lookTo, share), Vector3f.UNIT_Y);
    }

    /** What is told now, or null while the result is shown. */
    public String getText() {
        String text = shots.get(current()).text;
        return text == null ? null : fill(text);
    }

    /** How clearly the text can be seen, from 0 to 1. */
    public float getTextStrength() {
        int i = current();
        Shot shot = shots.get(i);
        float t = time - begin(i);
        float in = FastMath.saturate((t - .5f) / FADE);
        return shot.text == null ? in : Math.min(in, FastMath.saturate((shot.seconds - t) / FADE));
    }

    public boolean isOver() {
        return time >= begin(shots.size());
    }
}
