package org.jmonkeyengine.games.jaime.worlds.pinch;

import com.jme3.asset.AssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;

/**
 * The beach of the first boss. Markers: "bigpinch" is where he waits and the middle of his arena (radius), and "rock" is
 * something that he can run into (radius).
 */
public final class PinchRules extends WorldRules {

    private final boolean test;
    private BigPinch pinch;
    private Sparring sparring;

    /** @param test true for the grey level that is built in code */
    public PinchRules(boolean test) {
        this.test = test;
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? new TestArena(assets).build() : null;
    }

    /** The sun is low, over the wreck. */
    @Override
    public void light(DaylightState daylight) {
        daylight.setSun(new Vector3f(-.80f, -.42f, .30f), new ColorRGBA(5.2f, 3.95f, 2.75f, 1));
        daylight.setSkyColors(new ColorRGBA(.13f, .22f, .52f, 1), new ColorRGBA(.98f, .62f, .40f, 1), new ColorRGBA(.14f, .22f, .30f, 1));
        daylight.setClouds(new ColorRGBA(1.25f, .86f, .66f, 1), new ColorRGBA(.44f, .36f, .50f, 1), .48f);
    }

    @Override
    public void start(Session session) {
        if (!test) {
            session.getSounds().loop("shore", null, .10f, 0);
        }
    }

    @Override
    public Entity create(Session session, Level.Marker marker) {
        if (marker.kind().equals("bigpinch")) {
            pinch = new BigPinch(session, marker);
            return pinch;
        }
        return null;
    }

    /** Script word "fight round": plays against Big Pinch until a round is over. */
    @Override
    public boolean follow(Session session, String[] words, InputFrame in) {
        if (!words[0].equals("fight")) {
            return super.follow(session, words, in);
        }
        if (sparring == null) {
            sparring = new Sparring(pinch);
        }
        sparring.play(session, in);
        return pinch.getRound() > Integer.parseInt(words[1]);
    }

    @Override
    public float patience(String word) {
        return word.equals("fight") ? 90 : super.patience(word);
    }

    public BigPinch getPinch() {
        return pinch;
    }
}
