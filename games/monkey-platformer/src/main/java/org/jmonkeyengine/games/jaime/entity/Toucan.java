package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * The toucan bomber. Flies loops around its place and drops a gourd whenever it passes over Jaime. Landing on its
 * back throws him high up, so it is also a way to places above; after a while it returns.
 */
public final class Toucan extends Entity {

    private static final float SPEED = 4;
    private static final float SIGHT = 11;
    private static final float RELOAD = 2.2f;
    private static final float AWAY = 9;

    private final Vector3f home;
    private final float radius;
    private final Vector3f middle;                              // of the loop; drifts towards Jaime
    private final Vector3f position = new Vector3f();
    private final Vector3f previous = new Vector3f();
    private final Vector3f velocity = new Vector3f();
    private float angle;
    private float facing;
    private float bank;
    private float reload;
    private float beaten = -1;                                  // seconds since he was hit, or below zero
    private float time;
    private final Spatial[] wings = new Spatial[2];
    private final Spatial head;
    private final Spatial load;

    public Toucan(Session session, Level.Marker marker) {
        home = marker.position();
        middle = home.clone();
        radius = marker.number("radius", 4);
        Node model = (Node) session.getAssets().loadModel("Models/Creatures/Toucan/Toucan.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        wings[0] = model.getChild("WingL");
        wings[1] = model.getChild("WingR");
        head = model.getChild("Head");
        load = model.getChild("Load");
        angle = session.random() * FastMath.TWO_PI;
        position.set(home).addLocal(FastMath.sin(angle) * radius, 0, FastMath.cos(angle) * radius);
        previous.set(position);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        previous.set(position);
        PlayerBody player = session.getPlayer();
        if (beaten >= 0) {
            beaten += dt;
            velocity.y -= 22 * dt;
            position.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
            if (beaten > 1.1f) {
                node.setCullHint(Spatial.CullHint.Always);
            }
            if (beaten > AWAY) {
                beaten = -1;
                middle.set(home);
                position.set(home).addLocal(0, 9, 0);
                previous.set(position);
                node.setCullHint(Spatial.CullHint.Inherit);
            }
            return;
        }
        Vector3f p = player.getPosition();
        boolean seen = session.isPlaying() && FastMath.sqr(p.x - home.x) + FastMath.sqr(p.z - home.z) < SIGHT * SIGHT && p.y < home.y + 1;
        float k = 1 - (float) Math.exp(-1.2f * dt);
        middle.x += ((seen ? p.x : home.x) - middle.x) * k;
        middle.z += ((seen ? p.z : home.z) - middle.z) * k;
        // an eight whose middle is over him, so that he passes it twice in every round
        angle += SPEED / (radius * 1.5f) * dt;
        Vector3f goal = new Vector3f(middle.x + FastMath.sin(angle) * radius, home.y + FastMath.sin(time * 1.3f) * .25f,
                middle.z + FastMath.sin(angle * 2) * radius * .6f);
        Vector3f way = goal.subtractLocal(position);
        float far = way.length();
        way.multLocal(Math.min(1, SPEED * 1.6f * dt / Math.max(far, 1e-4f)) * Math.min(1, far * 3));
        position.addLocal(way);
        velocity.set(way).divideLocal(dt);
        float turn = FastMath.normalize(FastMath.atan2(way.x, way.z) - facing, -FastMath.PI, FastMath.PI);
        facing = FastMath.normalize(facing + turn * Math.min(1, 7 * dt), -FastMath.PI, FastMath.PI);
        bank += (FastMath.clamp(-turn * 1.4f, -.7f, .7f) - bank) * Math.min(1, 6 * dt);

        reload -= dt;
        float dx = p.x - position.x;
        float dy = p.y - position.y;
        float dz = p.z - position.z;
        // drops it early enough that it flies the last bit
        float ahead = FastMath.sqrt(Math.max(0, -dy) * 2 / Gourd.GRAVITY) * .35f;
        float ox = dx - velocity.x * ahead;
        float oz = dz - velocity.z * ahead;
        if (seen && reload <= 0 && dy < -2 && ox * ox + oz * oz < 1.4f) {
            reload = RELOAD;
            session.add(new Gourd(session, position.add(0, -.3f, 0), new Vector3f(velocity.x * .35f, -.5f, velocity.z * .35f)));
            session.getSounds().pitch(Sounds.Id.SPIN, position, 1.5f);
        }
        float flat = dx * dx + dz * dz;
        if (session.isPlaying() && flat < 1.1f && dy > -1.3f && dy < .6f) {
            if (player.getVelocity().y < 0 && dy > -.1f) {
                hit(session, new Vector3f(0, -5, 0));
                player.throwAt(new Vector3f(player.getVelocity().x, session.isJumpHeld() ? 19 : 14, player.getVelocity().z));
            } else if (player.isAttacking()) {
                hit(session, new Vector3f(-dx * 6, 5, -dz * 6));
            }
        }
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (beaten >= 0) {
            return false;
        }
        beaten = 0;
        velocity.set(push);
        session.getSounds().play(Sounds.Id.BONK, position);
        session.getEffects().sparks(position, 14, 4, new ColorRGBA(1, .8f, .3f, 1));
        session.dropMangoes(position, 2);
        return true;
    }

    @Override
    public void drummed(Session session, Vector3f from, float reach) {
        if (beaten < 0 && from.distance(position) < reach) {
            reload = 3.5f;                                     // too shaken to aim
            session.add(new Gourd(session, position.add(0, -.3f, 0), new Vector3f()));
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(previous, position, alpha));
        node.setLocalRotation(new Quaternion().fromAngles(beaten >= 0 ? beaten * 11 : .12f, facing, bank));
        // flaps a few times, then glides
        float cycle = time * .55f % 1;
        float beat = cycle < .7f ? FastMath.sin(time * 15) * .75f : .18f + .05f * FastMath.sin(time * 5);
        for (int s = 0; s < 2; s++) {
            wings[s].setLocalRotation(new Quaternion().fromAngles(0, 0, (s == 0 ? 1 : -1) * beat));
        }
        head.setLocalRotation(new Quaternion().fromAngles(.18f + .06f * FastMath.sin(time * 3), .25f * FastMath.sin(time * 1.1f), 0));
        load.setLocalScale(FastMath.clamp(1.2f - Math.max(0, reload), .01f, 1));
    }
}
