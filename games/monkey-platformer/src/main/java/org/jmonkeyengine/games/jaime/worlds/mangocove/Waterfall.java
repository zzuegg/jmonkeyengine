package org.jmonkeyengine.games.jaime.worlds.mangocove;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** Where the waterfall meets the lagoon: mist, spray, rings of foam and the roar. */
final class Waterfall extends Entity {

    private static final ColorRGBA FOAM = new ColorRGBA(.9f, .97f, 1, .85f);

    private final Vector3f at;
    private final float radius;
    private float untilRing;

    Waterfall(Session session, Level.Marker marker) {
        at = marker.position().clone();
        radius = marker.number("radius", 2);
        session.getEffects().mist(at, radius);
        session.getSounds().loop("waterfall", at.add(0, 3, 0), .55f, 6);
    }

    @Override
    public void step(Session session, float dt) {
        // the chance of the game is not used here, so that a picture never changes how it plays
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        untilRing -= tpf;
        if (untilRing <= 0) {
            untilRing = .28f;
            float x = (FastMath.nextRandomFloat() * 2 - 1) * radius * .8f;
            session.getEffects().ring(at.add(x, 0, .5f * FastMath.nextRandomFloat()), 1.5f + FastMath.nextRandomFloat(), 1.8f, FOAM);
        }
    }
}
