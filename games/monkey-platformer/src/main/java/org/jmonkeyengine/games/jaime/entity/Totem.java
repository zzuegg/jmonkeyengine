package org.jmonkeyengine.games.jaime.entity;

import com.jme3.light.PointLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/** A sleeping stone face. The Chest Drum wakes it; the totems of one group want to be woken in their order. */
public final class Totem extends Entity {

    private static final ColorRGBA GLOW = new ColorRGBA(1, .5f, .12f, 1);

    private final Vector3f at;
    private final float yaw;
    private final String group;
    private final int order;
    private final Spatial eyes;
    private final PointLight light;
    private final Quaternion q = new Quaternion();
    private boolean awake;
    private boolean answered;
    private float awakeTime;
    private float shake;
    private boolean shining;
    private float shown;
    private float time;

    public Totem(Session session, Level.Marker marker) {
        at = marker.position().clone();
        yaw = marker.yaw();
        group = marker.text("group", "totems");
        order = (int) marker.number("order", 1);
        session.getQuests().add(group, true);
        Spatial model = session.getAssets().loadModel("Models/Creatures/Totem/Totem.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        eyes = ((com.jme3.scene.Node) model).getChild("Eyes");
        node.attachChild(model);
        node.setLocalTranslation(at);
        node.setLocalRotation(q.fromAngleAxis(yaw, Vector3f.UNIT_Y));
        node.setLocalScale(marker.number("height", 2.5f) / 2.5f);
        node.updateGeometricState();
        session.getLevel().getWorld().add(CollisionMesh.of(node, Matrix4f.IDENTITY));
        light = new PointLight(at.add(FastMath.sin(yaw), 1.6f, FastMath.cos(yaw)), ColorRGBA.Black.clone(), 6);
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (awake || from.distance(at) > radius) {
            return;
        }
        if (session.getQuests().advance(group, order)) {
            awake = true;
            awakeTime = 0;
            answered = false;
        } else {
            shake = 1;
            session.getQuests().reset(group);
            session.getSounds().pitch(Sounds.Id.BONK, at, .6f);
        }
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        awakeTime += dt;
        if (awake && !answered && awakeTime > .35f) {
            answered = true;                                   // the echo gives away that it worked
            session.getSounds().pitch(Sounds.Id.CHIME, at, .5f + order * .125f);
            session.getEffects().sparks(at.add(0, 2, 0), 20, 4, GLOW);
        }
        if (awake && session.getQuests().getDone(group) < order) {
            awake = false;                                     // another one was woken at the wrong time
            shake = 1;
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        shown += ((awake ? 1 : 0) - shown) * (1 - (float) Math.exp(-8 * tpf));
        shake *= (float) Math.exp(-3 * tpf);
        eyes.setLocalScale(1, Math.max(.02f, shown), 1);
        float hop = awake && awakeTime < .5f ? FastMath.sin(awakeTime / .5f * FastMath.PI) * .35f : 0;
        node.setLocalTranslation(at.x, at.y + hop, at.z);
        node.setLocalRotation(q.fromAngles(0, yaw, shake * .07f * FastMath.sin(time * 50)));
        boolean lit = shown > .01f;
        if (lit != shining) {
            shining = lit;
            if (lit) {
                session.getScene().addLight(light);
            } else {
                session.getScene().removeLight(light);
            }
        }
        light.setColor(GLOW.mult(shown * (4 + .4f * FastMath.sin(time * 4))));
    }
}
