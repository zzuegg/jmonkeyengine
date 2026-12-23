package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** Jaime thinks aloud when he first comes to a place. Marker "hint": "radius", "says" with lines separated by |. */
final class Hint extends Entity {

    private static final float LINE = 4.2f;

    private final Vector3f at;
    private final float radius;
    private final String[] lines;
    private int next;
    private float wait;

    Hint(Level.Marker marker) {
        at = marker.position().clone();
        radius = marker.number("radius", 5);
        lines = marker.text("says", "").split("\\|");
    }

    @Override
    public void step(Session session, float dt) {
        wait -= dt;
        if (wait > 0 || next == 0 && session.getPlayer().getPosition().distance(at) > radius) {
            return;
        }
        if (next == lines.length) {
            remove();
            return;
        }
        session.hint(lines[next++]);
        wait = LINE;
    }

    @Override
    public Vector3f getMiddle() {
        return at;
    }
}
