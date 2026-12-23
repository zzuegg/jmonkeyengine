package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/** The old turtle of the ring river. Waits at the beginning, and swims under Jaime while he rides. */
final class Turtle extends Entity {

    private static final float HOME = .012f;

    private final River river;
    private final Spatial[] flippers = new Spatial[4];
    private float share = HOME;
    private float side;
    private float time;

    Turtle(Session session, River river) {
        this.river = river;
        Node model = (Node) Looks.model(session, "Turtle");
        for (int i = 0; i < 4; i++) {
            flippers[i] = model.getChild("Flipper" + i);
        }
        node.attachChild(model);
    }

    @Override
    public void step(Session session, float dt) {
        if (!river.isRidden() && share > HOME) {
            share = Math.max(HOME, share - .25f * dt);         // swims back for the next guest
            side *= 1 - dt;
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        time += tpf * (river.isRidden() ? 2.2f : 1);
        if (river.isRidden()) {
            Vector3f p = session.getView().getNode().getLocalTranslation().add(0, PlayerBody.MIDDLE, 0);
            share = river.shareOf(p);
            side = river.angleOf(p);
        }
        river.align(node, share, side, river.getTube() - river.getWaterDepth() + .95f);
        for (int i = 0; i < 4; i++) {
            float beat = FastMath.sin(time * 3.2f - (i > 1 ? 1.2f : 0));
            flippers[i].setLocalRotation(new Quaternion().fromAngles(0, (i % 2 == 0 ? 1 : -1) * .35f * FastMath.cos(time * 3.2f), (i % 2 == 0 ? 1 : -1) * .5f * beat));
        }
    }
}
