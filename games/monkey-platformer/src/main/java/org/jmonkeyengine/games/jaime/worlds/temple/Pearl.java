package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial.CullHint;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** A pearl in the ring river, see {@link River}. It is back for every new ride. */
final class Pearl extends Entity {

    private static final float REACH = 1.25f;

    private final Vector3f at = new Vector3f();
    private final float share;
    private final float side;
    private boolean taken;

    Pearl(Session session, Level.Marker m, River river) {
        share = m.number("share", 0);
        side = m.number("side", 0);
        river.at(share, side, river.getTube() - river.getWaterDepth() + .4f, at);
        node.attachChild(Looks.model(session, "Pearl"));
        node.setLocalTranslation(at);
        river.add(this);
    }

    boolean take(Vector3f p) {
        if (taken || p.distanceSquared(at) > REACH * REACH) {
            return false;
        }
        taken = true;
        return true;
    }

    float getShare() {
        return share;
    }

    float getSide() {
        return side;
    }

    void appear() {
        taken = false;
    }

    @Override
    public void step(Session session, float dt) {
        // the river watches it
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setCullHint(taken ? CullHint.Always : CullHint.Inherit);
        node.setLocalRotation(new Quaternion().fromAngleAxis(session.getTime() * 2, Vector3f.UNIT_Y));
    }
}
