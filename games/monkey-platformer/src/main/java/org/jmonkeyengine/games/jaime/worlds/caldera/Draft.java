package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A place where falling lava drags the air down with it. Nothing can fly there; only Dash's stripes are fast enough.
 * Marker "draft" is in the middle: half sizes "x", "y" and "z".
 */
final class Draft extends Entity implements Beating {

    private static final Vector3f DOWN = new Vector3f(0, -1, 0);

    private final Vector3f at;
    private final Vector3f half;

    Draft(Level.Marker marker) {
        at = marker.position().clone();
        half = new Vector3f(marker.number("x", 2), marker.number("y", 3), marker.number("z", 4));
    }

    @Override
    public void beat(Session session, Heart heart) {
        PlayerBody player = session.getPlayer();
        Vector3f d = player.getPosition().subtract(at);
        if (Math.abs(d.x) < half.x && Math.abs(d.y) < half.y && Math.abs(d.z) < half.z && player.getMove() != Move.RUSH) {
            player.blow(DOWN, 16);
        }
    }

    @Override
    public void step(Session session, float dt) {
        if (session.random() < .25f && session.getPlayer().getPosition().distanceSquared(at) < 1600) {
            Vector3f p = at.add((session.random() * 2 - 1) * half.x, (session.random() * 2 - 1) * half.y, (session.random() * 2 - 1) * half.z);
            session.getEffects().sparks(p, 1, -5, new ColorRGBA(1, .45f, .1f, 1));
        }
    }
}
