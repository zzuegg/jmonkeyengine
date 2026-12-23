package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** A bed of glowing weed on a wall or a ceiling. It opens when a school of fish has nibbled at it. Marker "feeder": "group". */
final class Feeder extends Entity {

    private static final float REACH = 2.6f;

    private final Vector3f at;
    private final String group;
    private final Spatial light;
    private float eaten;
    private boolean done;

    Feeder(Session session, Level.Marker m) {
        at = m.position().clone();
        group = m.text("group", "school");
        session.getQuests().add(group, false);
        Spatial model = Looks.model(session, "Weed");
        light = Looks.model(session, "WeedOpen");
        node.attachChild(model);
        node.attachChild(light);
        node.setLocalTranslation(at);
        node.setLocalRotation(Looks.upright(Side.of(m.text("side", "down")).out));
        light.setLocalScale(.01f);
    }

    @Override
    public void step(Session session, float dt) {
        if (done) {
            return;
        }
        boolean near = false;
        for (Entity e : session.getEntities()) {
            near |= e instanceof School s && s.pool != null && s.getMiddle().distance(at) < REACH;
        }
        eaten = Math.max(0, eaten + (near ? dt : -dt));
        if (eaten > 1.2f) {
            done = true;
            session.getQuests().advance(group, 0);
            session.getSounds().play(Sounds.Id.CHECKPOINT, at);
            session.getEffects().sparks(at, 30, 4, new ColorRGBA(.4f, 1, .8f, 1));
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float wanted = done ? 1 : Math.max(.01f, eaten * .6f);
        light.setLocalScale(light.getLocalScale().x + (wanted - light.getLocalScale().x) * Math.min(1, 6 * tpf));
    }
}
