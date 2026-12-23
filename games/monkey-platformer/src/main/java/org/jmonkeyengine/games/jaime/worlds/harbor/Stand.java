package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** A place for a lantern. How far the light reaches from here belongs to the stand, not to the lantern. */
final class Stand extends Entity {

    private static final float NEAR = 1.7f;

    final Vector3f top;
    /** Where he wakes up: beside the stand, on the side that the marker faces. */
    final Vector3f wake;
    final float reach;
    /** Its name in the saved game, or null if it is not remembered. */
    final String id;
    /** New lanterns appear here. */
    final boolean rack;
    private HarborLantern lantern;

    Stand(Level.Marker marker) {
        top = marker.position().add(0, marker.number("height", 1.25f), 0);
        wake = marker.position().add(FastMath.sin(marker.yaw()) * 1.4f, .1f, FastMath.cos(marker.yaw()) * 1.4f);
        reach = marker.number("radius", 9);
        id = marker.text("id", null);
        rack = marker.number("rack", 0) > 0;
        node.setLocalTranslation(marker.position());
    }

    @Override
    public void step(Session session, float dt) {
        // waits for a lantern
    }

    boolean isNear(Vector3f player) {
        float dx = player.x - top.x;
        float dz = player.z - top.z;
        return dx * dx + dz * dz < NEAR * NEAR && Math.abs(player.y + 1 - top.y) < 1.6f;
    }

    HarborLantern getLantern() {
        return lantern;
    }

    void setLantern(HarborLantern lantern) {
        this.lantern = lantern;
    }
}
