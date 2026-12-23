package org.jmonkeyengine.games.jaime.worlds.circus;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;

/** A cage that hangs from a balloon. A ball from the cannon breaks its lock, and then it falls. */
final class Cage extends Entity {

    private static final float REACH = 1.7f;

    private final Vector3f home;
    private final String group;
    private boolean isOpen;
    private float time;

    Cage(Session session, Level.Marker m) {
        home = m.position().clone();
        group = m.text("group", "cage");
        session.getQuests().add(group, false);
        Spatial model = new LevelLoader(session.getAssets()).loadModel("Models/Circus/Cage.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        node.setLocalTranslation(home);
    }

    boolean isHitBy(Vector3f ball) {
        return !isOpen && ball.distance(home) < REACH;
    }

    void open(Session session) {
        isOpen = true;
        time = 0;
        session.getSounds().play(Sounds.Id.POUND_HIT, home);
        session.getSounds().play(Sounds.Id.CHIME, home);
        session.getQuests().advance(group, 1);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        if (isOpen && time > 3) {
            remove();
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float fall = isOpen ? 10 * time * time : 0;
        node.setLocalTranslation(home.x, home.y + .15f * FastMath.sin(time * 1.3f) - fall, home.z);
        node.setLocalRotation(new Quaternion().fromAngles(isOpen ? time * 2 : .06f * FastMath.sin(time), 0, isOpen ? time * 1.4f : .06f * FastMath.cos(time * .8f)));
    }
}
