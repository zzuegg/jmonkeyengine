package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.Level;

/** A key that floats wherever the water takes it. Marker "key": the "group" of the gate that it opens. */
final class Key extends Drifter {

    private static final float REACH = 1.25f;

    private final String group;

    Key(Session session, Level.Marker m) {
        super(m.position(), .35f, .35f, true);
        group = m.text("group", "key");
        session.getQuests().add(group, false);
        node.attachChild(Looks.model(session, "Key"));
        node.setLocalTranslation(position);
    }

    @Override
    public void step(Session session, float dt) {
        drift(session, null, dt);
        if (session.isPlaying() && session.getPlayer().getPosition().add(0, .55f, 0).distance(position) < REACH) {
            session.getQuests().advance(group, 0);
            session.getSounds().play(Sounds.Id.CHECKPOINT, position);
            session.getEffects().sparks(position, 24, 4, new ColorRGBA(1, .8f, .35f, 1));
            remove();
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(shown(alpha));
        node.setLocalRotation(new Quaternion().fromAngles(0, session.getTime() * 1.5f, 0));
    }
}
