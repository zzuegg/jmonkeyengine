package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** A lever that covers the lamp of the lighthouse, so that the fog and all that lives in it come back. */
final class Keeper extends Entity {

    private static final float NEAR = 1.4f;

    private final HarborRules rules;
    private final Vector3f at;
    private final Material window;

    Keeper(Level.Marker marker, HarborRules rules) {
        this.rules = rules;
        at = marker.position().clone();
        window = Dwelling.windows(marker.node());
    }

    @Override
    public void step(Session session, float dt) {
        Lighthouse lamp = rules.getLamp();
        if (lamp != null && lamp.isFound() && !rules.isCarrying() && session.isPlaying() && session.getPlayer().getPosition().distance(at) < NEAR) {
            session.offer(lamp.isBurning() ? "Cover the lighthouse" : "Light the lighthouse", () -> lamp.toggle(session));
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        Lighthouse lamp = rules.getLamp();
        Dwelling.shine(window, lamp != null && lamp.isBurning() ? 1 : 0, session.getTime());
    }
}
