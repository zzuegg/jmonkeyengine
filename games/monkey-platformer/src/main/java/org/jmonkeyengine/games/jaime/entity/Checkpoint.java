package org.jmonkeyengine.games.jaime.entity;

import com.jme3.effect.ParticleEmitter;
import com.jme3.light.PointLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;

/** A carved torch. Touching it lights the fire, and Jaime wakes up here when he gets too sleepy. */
public final class Checkpoint extends Entity {

    private final Vector3f at;
    private final float yaw;
    private PointLight light;
    private ParticleEmitter flame;
    private float time;

    public Checkpoint(Session session, Vector3f at, float yaw) {
        this.at = at.clone();
        this.yaw = yaw;
        Spatial model = session.getAssets().loadModel("Models/Torch/Torch.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        node.setLocalTranslation(at);
        node.setLocalRotation(new Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y));
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        if (session.getPlayer().getPosition().distanceSquared(at) > 2.2f * 2.2f || session.getCheckpoint() == this) {
            return;
        }
        light(session);
    }

    /** From now on he wakes up here. */
    public void light(Session session) {
        session.setCheckpoint(this);
        if (flame == null) {
            Vector3f top = at.add(0, 1.30f, 0);
            flame = session.getEffects().flame(top, 1);
            light = new PointLight(top.add(0, .4f, 0), new ColorRGBA(1, .5f, .18f, 1).multLocal(4), 6);
            session.getEffects().sparks(top, 14, 3, new ColorRGBA(1, .6f, .2f, 1));
            session.getSounds().play(Sounds.Id.CHECKPOINT, top);
            session.getScene().addLight(light);                // last, because the sparks need an up to date scene
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        if (light != null) {
            float flicker = 1 + .10f * FastMath.sin(time * 9) + .06f * FastMath.sin(time * 23);
            light.setColor(new ColorRGBA(1, .5f, .18f, 1).multLocal(4 * flicker));
        }
    }

    public Vector3f getPosition() {
        return at;
    }

    /** Where to stand when waking up: in front of the torch. */
    public Vector3f getWakePlace() {
        return at.add(FastMath.sin(yaw) * 1.1f, .3f, FastMath.cos(yaw) * 1.1f);
    }

    public float getYaw() {
        return yaw;
    }
}
