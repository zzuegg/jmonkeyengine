package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** A place for a lantern. How far the light reaches from here belongs to the stand, not to the lantern. */
final class Stand extends Entity {

    private static final float NEAR = 1.7f;

    final Vector3f top;
    final float reach;
    private HarborLantern lantern;

    Stand(Level.Marker marker) {
        top = marker.position().add(0, marker.number("height", 1.25f), 0);
        reach = marker.number("radius", 9);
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
