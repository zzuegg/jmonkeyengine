package org.jmonkeyengine.games.jaime.entity;

import com.jme3.light.PointLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;

/**
 * Fills the glow and throws Jaime into the air, where he can fly with the Lantern Wings. He has to jump in it, so that
 * nobody who only walks past is thrown into the sea.
 */
public final class GlowFlower extends Entity {

    private static final ColorRGBA GLOW = new ColorRGBA(1, .75f, .25f, 1);

    private final Vector3f at;
    private final Spatial model;
    private final PointLight light;
    private float squash;
    private float rest;
    private float time;

    public GlowFlower(Session session, Vector3f at) {
        this.at = at.clone();
        model = session.getAssets().loadModel("Models/GlowFlower/GlowFlower.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        node.setLocalTranslation(at);
        light = new PointLight(at.add(0, .8f, 0), GLOW.mult(3), 5);
        session.getScene().addLight(light);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        rest -= dt;
        Vector3f p = session.getPlayer().getPosition();
        float dx = p.x - at.x;
        float dz = p.z - at.z;
        float dy = p.y - at.y;
        boolean here = rest <= 0 && session.isPlaying() && dx * dx + dz * dz < .8f && dy > -.3f && dy < 1.1f;
        if (here && session.getPlayer().isGrounded()) {
            squash = Math.max(squash, .3f);
            session.offer("Jump, and the glow flower throws you up", null);
        } else if (here) {
            rest = 1;
            squash = 1;
            session.getPlayer().launch(17);
            session.getEffects().sparks(at.add(0, .7f, 0), 26, 5, GLOW);
            session.getSounds().play(Sounds.Id.CHECKPOINT, at);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        squash *= (float) Math.exp(-3 * tpf);
        float bounce = squash * FastMath.cos(time * 22) * .35f + .03f * FastMath.sin(time * 2);
        model.setLocalScale(1 - bounce * .5f, 1 + bounce, 1 - bounce * .5f);
        light.setColor(GLOW.mult(3 + .5f * FastMath.sin(time * 3) + squash * 5));
    }
}
