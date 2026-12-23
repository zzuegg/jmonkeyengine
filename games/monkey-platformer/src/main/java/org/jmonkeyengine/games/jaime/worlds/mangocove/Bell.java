package org.jmonkeyengine.games.jaime.worlds.mangocove;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;

/** Hangs from a beam, low enough for a bowled shell. Jaime's hands are too soft to ring it. */
final class Bell extends Entity {

    private static final float HANGS = .85f;                   // from the beam down to the middle of the bell
    private static final float PULL = 14;
    private static final float DAMPING = .7f;

    private final Vector3f middle;
    private final Quaternion heading;
    private final Quaternion swinging = new Quaternion();
    private final String group;
    private float angle;
    private float previousAngle;
    private float speed;
    private boolean rung;

    Bell(Session session, Level.Marker marker) {
        group = marker.text("group", "bell");
        session.getQuests().add(group, false);
        heading = new Quaternion().fromAngleAxis(marker.yaw(), Vector3f.UNIT_Y);
        middle = marker.position().add(0, -HANGS, 0);
        node.attachChild(new LevelLoader(session.getAssets()).loadModel("Models/Cove/Bell.gltf"));
        node.setShadowMode(ShadowMode.CastAndReceive);
        node.setLocalTranslation(marker.position());
        node.setLocalRotation(heading);
    }

    @Override
    public Vector3f getMiddle() {
        return middle;
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        Vector3f way = heading.mult(Vector3f.UNIT_Z);
        speed = Math.copySign(4, push.dot(way));
        session.getSounds().pitch(Sounds.Id.CHIME, middle, .5f);
        session.getSounds().pitch(Sounds.Id.CHIME, middle, .75f);
        session.getEffects().sparks(middle, rung ? 8 : 30, 4, new ColorRGBA(1, .8f, .35f, 1));
        if (!rung) {
            rung = true;
            session.getQuests().advance(group, 0);
        }
        return true;
    }

    @Override
    public void step(Session session, float dt) {
        previousAngle = angle;
        speed -= (PULL * FastMath.sin(angle) + DAMPING * speed) * dt;
        angle += speed * dt;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        // a positive turn around X moves what hangs down towards -Z
        swinging.fromAngleAxis(-FastMath.interpolateLinear(alpha, previousAngle, angle), Vector3f.UNIT_X);
        node.setLocalRotation(heading.mult(swinging));
    }
}
