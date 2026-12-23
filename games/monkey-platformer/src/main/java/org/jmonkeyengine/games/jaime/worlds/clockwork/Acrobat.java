package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Puppet;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;
import org.jmonkeyengine.games.shared.monkey.Fur;

/**
 * A vain clockwork performer. It comes to meet Jaime, blocks his way, and copies every jump it sees, in the same
 * direction and without looking where it lands. Walking, it never leaves its floor; jumping, it does.
 * Gives its signal while it is broken. Extras: signal; radius, how close to its home Jaime wakes it up.
 */
final class Acrobat extends Entity {

    private static final Vector3f DOWN = new Vector3f(0, -1, 0);
    private static final ColorRGBA SUIT = new ColorRGBA(.75f, .03f, .10f, 1);
    private static final float SEES_JUMPS = 18;
    private static final float KEEPS = 2.6f;                    // the distance at which it stands and poses
    private static final float DEEP = 7;                        // a fall this deep breaks it, even over the sea
    private static final float HARD = 3;                        // so does landing this far below its home

    private final Vector3f home;
    private final float homeYaw;
    private final float radius;
    private final String signal;
    private final Puppet puppet;
    private final Node key = new Node("Key");
    private final Vector3f at = new Vector3f();
    private final Vector3f before = new Vector3f();
    private final Vector3f velocity = new Vector3f();
    private float yaw;
    private float yawBefore;
    private Actor leader;
    private boolean flying;
    private boolean broken;
    private boolean walking;
    private float landed = 9;
    private float time;

    Acrobat(Session session, Level.Marker m) {
        home = m.position().clone();
        homeYaw = m.yaw();
        radius = m.number("radius", 12);
        signal = m.text("signal", "");
        puppet = new Puppet(session.getAssets(), session.getCamera(), "Bandit");
        Fur fur = puppet.getModel().getControl(Fur.class);
        fur.setEnabled(false);
        puppet.getModel().removeControl(fur);
        puppet.getModel().depthFirstTraversal(s -> {
            if (s instanceof Geometry g) {
                g.setMaterial(WindUpDouble.clockwork(g.getMaterial(), SUIT));
            }
        });
        node.attachChild(puppet.getModel());
        key.attachChild(new LevelLoader(session.getAssets()).loadModel("Models/Carnival/Key.gltf"));
        key.setLocalTranslation(0, .50f, -.14f);
        node.attachChild(key);
        repair();
    }

    /** Puts it back where it belongs, wound up again. */
    void repair() {
        broken = false;
        flying = false;
        at.set(home);
        before.set(home);
        velocity.set(0, 0, 0);
        yaw = yawBefore = homeYaw;
    }

    boolean isBroken() {
        return broken;
    }

    @Override
    public void step(Session session, float dt) {
        // see run
    }

    void run(Session session, CarnivalRules rules, float dt) {
        time += dt;
        if (broken) {
            rules.signal(signal);
            return;
        }
        before.set(at);
        yawBefore = yaw;
        landed += dt;
        copyJumps(session, rules);
        if (flying) {
            fly(session, dt);
        } else {
            walk(session, dt);
        }
        if (at.y < home.y - DEEP || !flying && at.y < home.y - HARD) {
            broken = true;
            session.getSounds().play(Sounds.Id.BONK, at);
            session.getEffects().sparks(before, 30, 6, new ColorRGBA(1, .8f, .3f, 1));
            session.dropMangoes(home.add(0, .6f, 0), 5);
            return;
        }
        touch(session);
    }

    private void copyJumps(Session session, CarnivalRules rules) {
        if (flying || landed < .15f) {
            return;
        }
        float nearest = SEES_JUMPS;
        Actor jumper = null;
        for (Actor a : rules.getActors()) {
            float d = a.now().position().distance(at);
            if (a.now().jumps() && d < nearest) {
                nearest = d;
                jumper = a;
            }
        }
        if (jumper != null) {
            flying = true;
            leader = jumper;
            velocity.set(jumper.now().velocity());
            puppet.play("Jump", .05f);
            session.getSounds().pitch(Sounds.Id.JUMP, at, .7f);
        }
    }

    private void fly(Session session, float dt) {
        if (leader != null && !leader.now().grounded()) {
            velocity.x = leader.now().velocity().x;            // it copies the whole jump, not only how it begins
            velocity.z = leader.now().velocity().z;
            if (velocity.x * velocity.x + velocity.z * velocity.z > 4) {
                turn(FastMath.atan2(velocity.x, velocity.z), dt);
            }
        } else {
            leader = null;
        }
        velocity.y -= 32 * dt;
        at.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
        CollisionWorld world = session.getLevel().getWorld();
        CollisionWorld.Hit hit = session.getHit();
        if (world.sphere(at.add(0, .6f, 0), .3f, n -> n.y < .6f, hit)) {
            at.addLocal(hit.normal.x * hit.distance, 0, hit.normal.z * hit.distance);
            leader = null;
            velocity.x = velocity.z = 0;
        }
        if (velocity.y < 0) {
            puppet.play("Fall", .2f);
            if (world.ray(at.add(0, .6f, 0), DOWN, .62f - velocity.y * dt, hit) && hit.normal.y > .6f) {
                at.y += .6f - hit.distance;
                flying = false;
                landed = 0;
                velocity.set(0, 0, 0);
                puppet.play("Land", .05f);
                session.getSounds().play(Sounds.Id.LAND, at);
            }
        }
    }

    private void walk(Session session, float dt) {
        Vector3f p = session.getPlayer().getPosition();
        boolean awake = session.isPlaying() && flat(p, home) < radius && Math.abs(p.y - home.y) < 4;
        Vector3f goal = awake ? p : home;
        float d = flat(goal, at);
        float want = awake ? KEEPS : .1f;
        float go = 0;
        if (d > want) {
            go = Math.min(3.2f, (d - want) * 4);
            turn(FastMath.atan2(goal.x - at.x, goal.z - at.z), dt);
        } else {
            turn(awake ? FastMath.atan2(goal.x - at.x, goal.z - at.z) : homeYaw, dt);
        }
        float x = at.x + FastMath.sin(yaw) * go * dt;
        float z = at.z + FastMath.cos(yaw) * go * dt;
        boolean floor = session.getLevel().getWorld().ray(new Vector3f(x, at.y + .6f, z), DOWN, 1, session.getHit());
        if (floor) {
            at.set(x, at.y + .6f - session.getHit().distance, z);
        }
        walking = floor && go > .3f;
        if (landed > .3f) {
            puppet.play(walking ? "Walk" : awake ? "Wave" : "Idle", .15f);
            puppet.setSpeed(walking ? go / 1.45f : 1);
        }
    }

    private void touch(Session session) {
        PlayerBody jaime = session.getPlayer();
        Vector3f p = jaime.getPosition();
        if (!session.isPlaying() || flat(p, at) > .8f || Math.abs(p.y - at.y) > 1) {
            return;
        }
        if (jaime.isAttacking()) {
            Vector3f away = at.subtract(p).setY(0).normalizeLocal();
            velocity.set(away.x * 6, 7, away.z * 6);
            leader = null;
            flying = true;
            puppet.play("Hurt", .05f);
            session.getSounds().play(Sounds.Id.BONK, at);
        } else {
            jaime.hurt(at);
        }
    }

    private static float flat(Vector3f a, Vector3f b) {
        return FastMath.sqrt((a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z));
    }

    private void turn(float to, float dt) {
        float diff = FastMath.normalize(to - yaw, -FastMath.PI, FastMath.PI);
        yaw += FastMath.clamp(diff, -8 * dt, 8 * dt);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setCullHint(broken ? CullHint.Always : CullHint.Inherit);
        node.setLocalTranslation(new Vector3f().interpolateLocal(before, at, alpha));
        float turned = yawBefore + FastMath.normalize(yaw - yawBefore, -FastMath.PI, FastMath.PI) * alpha;
        node.setLocalRotation(new Quaternion().fromAngleAxis(turned, Vector3f.UNIT_Y));
        key.getChild(0).setLocalRotation(new Quaternion().fromAngleAxis(-time * 4, Vector3f.UNIT_Z));
    }
}
