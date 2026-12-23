package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;

/** The common treasure. Heals a little, and a hundred of them earn a lantern. */
public final class Mango extends Entity {

    private static final float SEEN = 90;
    private static final float SHADOW = 35;

    private final Vector3f home;
    private final Vector3f velocity = new Vector3f();
    private final Spatial model;
    private boolean loose;
    private float time;
    private boolean taken;

    public Mango(Session session, Vector3f at) {
        home = at.clone();
        model = session.getAssets().loadModel("Models/Mango/Mango.gltf");
        model.setShadowMode(ShadowMode.Cast);
        node.attachChild(model);
        node.setLocalTranslation(at);
        time = (at.x + at.z) * .35f;
    }

    /** A mango that jumps out of something and disappears after a while. */
    public static Mango loose(Session session, Vector3f at, Vector3f speed) {
        Mango m = new Mango(session, at);
        m.loose = true;
        m.velocity.set(speed);
        m.time = 0;
        return m;
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        Vector3f body = session.getPlayer().getPosition();
        float dx = body.x - home.x;
        boolean tiny = session.getPlayer().isTiny();
        float dy = body.y + (tiny ? .1f : .6f) - home.y;
        float dz = body.z - home.z;
        float d2 = dx * dx + dy * dy + dz * dz;
        if (taken) {
            // flies the last bit to him
            float k = Math.min(1, 16 * dt);
            home.addLocal(dx * k, dy * k, dz * k);
            if (d2 < .16f || time > .3f) {
                session.addMango(home);
                remove();
            }
            return;
        }
        if (loose) {
            velocity.y -= 22 * dt;
            CollisionWorld.Hit hit = session.getHit();
            if (session.getLevel().getWorld().sphere(home, .2f, null, hit)) {
                home.addLocal(hit.normal.mult(hit.distance));
                float into = velocity.dot(hit.normal);
                if (into < 0) {
                    velocity.subtractLocal(hit.normal.mult(into * 1.45f)).multLocal(.82f);
                }
            }
            home.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
            if (time > 9) {
                remove();
                return;
            }
        }
        if (d2 < (tiny ? .2f : 1) && (!loose || time > .35f)) {
            taken = true;
            time = 0;
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(home.x, home.y + (loose || taken ? 0 : .07f * FastMath.sin(time * 2.6f)), home.z);
        node.setLocalRotation(new Quaternion().fromAngles(0, time * 2.4f, .22f));
        node.setLocalScale(taken ? .7f : 1.05f);
        boolean visible = !loose || time < 6.5f || time % .2f < .12f;
        // far away it is only a few pixels, and its shadow long before that; a world has more than a hundred of them
        float distance = home.distanceSquared(session.getCamera().getLocation());
        visible &= distance < SEEN * SEEN;
        model.setShadowMode(distance < SHADOW * SHADOW ? ShadowMode.Cast : ShadowMode.Off);
        model.setCullHint(visible ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
    }

    /** The color of its sparks. */
    public static ColorRGBA glow() {
        return new ColorRGBA(1, .75f, .2f, 1);
    }
}
