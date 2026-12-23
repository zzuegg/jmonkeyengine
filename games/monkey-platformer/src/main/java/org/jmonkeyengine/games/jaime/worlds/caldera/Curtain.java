package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Lava that falls and never cools. Marker "curtain" is at the middle of its upper edge: half sizes "x" and "z", and
 * how far it falls, "y".
 */
final class Curtain extends Entity {

    private final Vector3f at;
    private final float halfX;
    private final float halfZ;
    private final float fall;

    Curtain(Session session, Level.Marker marker) {
        at = marker.position().clone();
        halfX = marker.number("x", .5f);
        halfZ = marker.number("z", 4);
        fall = marker.number("y", 5);
        for (int side = -1; side <= 1; side += 2) {
            Geometry sheet = LavaSurface.curtain(session.getAssets(), halfZ, fall, side * halfX * .6f);
            node.attachChild(sheet);
        }
        node.setLocalTranslation(at);
    }

    @Override
    public void step(Session session, float dt) {
        Vector3f p = session.getPlayer().getPosition();
        if (session.isPlaying() && Math.abs(p.x - at.x) < halfX && Math.abs(p.z - at.z) < halfZ && p.y < at.y && p.y > at.y - fall) {
            ((CalderaRules) session.getRules()).burn(session, p.y);
        }
    }
}
