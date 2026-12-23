package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * The ticket collector. It stands in a doorway and shows Jaime out. It runs after anybody it sees, and it can't
 * tell Jaime from a double, until it catches somebody who does the same thing twice: that one is a machine and is
 * wound down. Extras: leash, how far it leaves its post; sight; speed.
 */
final class Guard extends Entity {

    private static final float VIEW = FastMath.cos(65 * FastMath.DEG_TO_RAD);
    private static final float REACH = 1.15f;

    private final Vector3f post;
    private final float postYaw;
    private final float leash;
    private final float sight;
    private final float speed;
    private final Level.Marker marker;
    private final Vector3f at = new Vector3f();
    private final Vector3f before = new Vector3f();
    private float yaw;
    private float yawBefore;
    private Actor target;
    private float unseen;
    private float dazed;
    private boolean guest;                                     // Jaime found a lantern here, and may stay until he leaves

    Guard(Level.Marker m) {
        marker = m;
        post = m.position().clone();
        postYaw = m.yaw();
        leash = m.number("leash", 14);
        sight = m.number("sight", 10);
        speed = m.number("speed", 6);
        at.set(post);
        before.set(post);
        yaw = yawBefore = postYaw;
    }

    @Override
    public void step(Session session, float dt) {
        // see run
    }

    void run(Session session, CarnivalRules rules, float dt) {
        before.set(at);
        yawBefore = yaw;
        dazed -= dt;
        if (!session.isPlaying() && session.getPlayer().getMove() == Move.CELEBRATE) {
            guest = at.distance(session.getPlayer().getPosition()) < leash;
        } else if (guest && post.distance(session.getPlayer().getPosition()) > leash) {
            guest = false;
        }
        if (dazed > 0) {
            return;
        }
        look(session, rules, dt);
        Vector3f goal = target == null ? post : target.now().position();
        float dx = goal.x - at.x;
        float dz = goal.z - at.z;
        float d = FastMath.sqrt(dx * dx + dz * dz);
        float near = target == null ? .02f : REACH * .85f;
        if (d > near) {
            float go = Math.min(d - near * .9f, speed * (target == null ? .7f : 1) * dt);
            at.addLocal(dx / d * go, 0, dz / d * go);
            turn(FastMath.atan2(dx, dz), dt);
        } else if (target == null) {
            turn(postYaw, dt);
        }
        if (target != null && at.distance(post) > leash) {
            target = null;
            dazed = .5f;                                       // it looks around, then walks home
            return;
        }
        if (target instanceof WindUpDouble twice && twice.getRounds() > 0 && twice.now().position().distance(at) < REACH * 1.2f) {
            session.getSounds().play(Sounds.Id.BONK, at);
            rules.windDown(session, twice);
            target = null;
            dazed = .8f;
            return;
        }
        PlayerBody jaime = session.getPlayer();
        Vector3f p = jaime.getPosition();
        if (!guest && session.isPlaying() && Math.abs(p.y - at.y) < 1.8f && FastMath.sqr(p.x - at.x) + FastMath.sqr(p.z - at.z) < REACH * REACH) {
            showOut(session, jaime);
        }
    }

    /** Picks whom to follow: whoever it follows already, or else the nearest it can see. */
    private void look(Session session, CarnivalRules rules, float dt) {
        if (target != null) {
            unseen = isWanted(rules, target) && sees(session, target, sight * 1.3f, -.3f) ? 0 : unseen + dt;
            if (unseen < .7f) {
                return;
            }
            target = null;
        }
        float best = sight;
        for (Actor a : rules.getActors()) {
            float d = a.now().position().distance(at);
            if (d < best && isWanted(rules, a) && sees(session, a, sight, VIEW) && a.now().position().distance(post) < leash) {
                best = d;
                target = a;
                unseen = 0;
            }
        }
        if (target != null) {
            session.getSounds().pitch(Sounds.Id.CRAB, at, 1.3f);
        }
    }

    private boolean isWanted(CarnivalRules rules, Actor a) {
        return rules.getActors().contains(a) && (a.isDouble() || !guest);
    }

    private boolean sees(Session session, Actor a, float reach, float view) {
        Vector3f eye = at.add(0, 1.3f, 0);
        Vector3f to = a.now().position().add(0, .7f, 0).subtractLocal(eye);
        float d = to.length();
        if (d > reach) {
            return false;
        }
        to.divideLocal(d);
        CollisionWorld.Hit hit = session.getHit();
        return d < 1.5f || to.x * FastMath.sin(yaw) + to.z * FastMath.cos(yaw) > view
                && !session.getLevel().getWorld().ray(eye, to, d - .3f, hit);
    }

    /** No ticket, no entry: throws him back to where visitors come from. It costs only time. */
    private void showOut(Session session, PlayerBody jaime) {
        float x = FastMath.sin(postYaw);
        float z = FastMath.cos(postYaw);
        jaime.throwAt(new Vector3f(x * 7, 9, z * 7));
        session.getSounds().play(Sounds.Id.BONK, at);
        dazed = .6f;
        target = null;
    }

    private void turn(float to, float dt) {
        float diff = FastMath.normalize(to - yaw, -FastMath.PI, FastMath.PI);
        yaw = FastMath.normalize(yaw + FastMath.clamp(diff, -7 * dt, 7 * dt), -FastMath.PI, FastMath.PI);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        marker.node().setLocalTranslation(new Vector3f().interpolateLocal(before, at, alpha));
        float turned = yawBefore + FastMath.normalize(yaw - yawBefore, -FastMath.PI, FastMath.PI) * alpha;
        marker.node().setLocalRotation(new Quaternion().fromAngleAxis(turned, Vector3f.UNIT_Y));
    }

    Vector3f getPosition() {
        return at;
    }
}
