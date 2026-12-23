package org.jmonkeyengine.games.jaime.worlds.pinch;

import com.jme3.asset.AssetManager;
import com.jme3.scene.Node;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;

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
