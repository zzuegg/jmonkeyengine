package org.jmonkeyengine.games.jaime.worlds.mangocove;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.CrabPuppet;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Shell;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Catches every shell that comes from the front and bowls it back faster. Jaime can whip it back again, faster still,
 * until it is too fast to catch. Jumping on the crab makes it dizzy for a moment, and then any shell will do.
 */
final class BowlerCrab extends CleverCrab {

    private enum Plan { WATCH, HOLD, REST, DIZZY }

    private static final String OUTFIT = "Models/Cove/BowlerOutfit.gltf";
    private static final float SIGHT = 15;
    private static final float GUARDS = 4;                     // how far it leaves its place to catch one
    private static final float FETCHES = 7;                    // how far it goes for a shell that lies around
    private static final float TOO_FAST = 18.5f;
    private static final float FASTER = 2.4f;                  // what every throw adds
    private static final float FIRST_THROW = 12;

    private Plan plan = Plan.WATCH;
    private float planTime;
    private Shell held;
    private Shell thrown;                                      // on its way between the two
    private boolean returning;                                 // Jaime has sent it back
    private float throwSpeed;

    BowlerCrab(Session session, Level.Marker marker) {
        super(session, marker, 1.4f, OUTFIT, 8);
    }

    private void set(Plan next) {
        plan = next;
        planTime = 0;
    }

    @Override
    protected void think(Session session, float dt) {
        planTime += dt;
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        boolean near = distanceTo(p) < SIGHT && Math.abs(p.y - walker.position.y) < 4 && session.isPlaying();
        follow(session, player);
        switch (plan) {
            case WATCH -> {
                mood = near ? CrabPuppet.Mood.ANGRY : CrabPuppet.Mood.CALM;
                Shell coming = findComing(session);
                if (coming != null) {
                    lookAt(coming.getPosition(), 9, dt);
                    walkTo(whereItPasses(coming), 5.5f);
                    return;
                }
                if (near) {
                    lookAt(p, 5, dt);
                }
                Shell ball = near && thrown == null ? findShell(session, home, FETCHES) : null;
                if (ball == null) {
                    walkTo(home, 2);
                } else if (distanceTo(ball.getPosition()) < 1.1f) {
                    hold(session, ball, FIRST_THROW);
                } else {
                    walkTo(ball.getPosition(), 3);
                }
            }
            case HOLD -> {
                mood = CrabPuppet.Mood.ANGRY;
                held.carry(walker.position.add(0, .60f * size, 0));
                float off = lookAt(p, 7, dt);
                if (planTime > .7f && (near && off < .1f || planTime > 3)) {
                    bowl(session, p);
                }
            }
            case REST -> {
                mood = CrabPuppet.Mood.CALM;
                lookAt(p, 4, dt);
                walkTo(home, 2);
                if (planTime > 1 || findComing(session) != null) {
                    set(Plan.WATCH);
                }
            }
            case DIZZY -> {
                mood = CrabPuppet.Mood.TIRED;
                look += 1.5f * dt * FastMath.sin(planTime * 5);
                if (planTime > 4) {
                    set(Plan.WATCH);
                }
            }
        }
    }

    private void hold(Session session, Shell shell, float speed) {
        held = shell;
        thrown = null;
        throwSpeed = speed;
        shell.carry(walker.position.add(0, .60f * size, 0));
        session.getSounds().play(Sounds.Id.CRAB, walker.position);
        set(Plan.HOLD);
    }

    private void bowl(Session session, Vector3f at) {
        Vector3f way = at.subtract(walker.position).setY(0).normalizeLocal();
        held.carry(walker.position.add(way.x * 1.1f, .15f, way.z * 1.1f));
        held.step(session, 0);                                 // puts it there
        held.push(way, throwSpeed);
        session.getSounds().pitch(Sounds.Id.SPIN, walker.position, .7f);
        thrown = held;
        returning = false;
        held = null;
        set(Plan.REST);
    }

    /** Looks after the shell that it has thrown: it hurts, unless Jaime whips it back. */
    private void follow(Session session, PlayerBody player) {
        if (thrown == null) {
            return;
        }
        if (thrown.isRemoved() || !thrown.isSliding()) {
            thrown = null;
            return;
        }
        if (returning || !session.isPlaying()) {
            return;
        }
        Vector3f d = player.getPosition().subtract(thrown.getPosition());
        float distance = FastMath.sqrt(d.x * d.x + d.z * d.z);
        if (player.isAttacking() && distance < 1.7f && Math.abs(d.y) < 1.2f) {
            Vector3f v = thrown.getVelocity();
            float speed = FastMath.sqrt(v.x * v.x + v.z * v.z) + FASTER;
            thrown.push(walker.position.subtract(thrown.getPosition()).setY(0).normalizeLocal(), speed);
            returning = true;
            session.getSounds().pitch(Sounds.Id.BONK, thrown.getPosition(), 1.2f);
            session.getEffects().sparks(thrown.getPosition().add(0, .3f, 0), 12, 4, new ColorRGBA(1, .9f, .5f, 1));
        } else if (distance < .7f && d.y > -1 && d.y < Shell.HEIGHT * .7f && player.hurt(thrown.getPosition())) {
            thrown = null;
        }
    }

    /** The shell that slides towards it, or null. */
    private Shell findComing(Session session) {
        for (Entity e : session.getEntities()) {
            if (e instanceof Shell s && s.isSliding() && (s != thrown || returning) && distanceTo(s.getPosition()) < SIGHT && isComing(s)) {
                return s;
            }
        }
        return null;
    }

    private boolean isComing(Shell s) {
        Vector3f d = walker.position.subtract(s.getPosition()).setY(0).normalizeLocal();
        return d.dot(s.getVelocity()) > 3;
    }

    /** The nearest place on the way of a shell, but not too far from home. */
    private Vector3f whereItPasses(Shell s) {
        Vector3f way = s.getVelocity().clone().setY(0).normalizeLocal();
        float along = walker.position.subtract(s.getPosition()).dot(way);
        Vector3f place = s.getPosition().add(way.mult(along)).subtractLocal(home).setY(0);
        if (place.length() > GUARDS) {
            place.normalizeLocal().multLocal(GUARDS);
        }
        return place.addLocal(home);
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (isBeaten() || held != null) {
            return false;
        }
        Shell shell = null;
        for (Entity e : session.getEntities()) {
            if (e instanceof Shell s && s.isSliding() && (shell == null || distanceTo(s.getPosition()) < distanceTo(shell.getPosition()))) {
                shell = s;
            }
        }
        if (shell != null && !isComing(shell)) {
            return false;                                      // it only just threw this one
        }
        float speed = shell == null ? 0 : FastMath.sqrt(FastMath.sqr(shell.getVelocity().x) + FastMath.sqr(shell.getVelocity().z));
        Vector3f front = new Vector3f(FastMath.sin(look), 0, FastMath.cos(look));
        boolean sees = shell != null && shell.getPosition().subtract(walker.position).dot(front) > 0;
        if (plan != Plan.DIZZY && sees && speed < TOO_FAST) {
            hold(session, shell, speed + FASTER);
        } else {
            beat(session, push);
        }
        return true;
    }

    @Override
    protected void struck(Session session, boolean stomped) {
        if (plan != Plan.DIZZY) {
            letGo(session);
            session.getSounds().play(Sounds.Id.BONK, walker.position);
            session.getEffects().sparks(walker.position.add(0, 1, 0), 10, 3, new ColorRGBA(1, .9f, .5f, 1));
            set(Plan.DIZZY);
        }
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (!isBeaten() && walker.position.distance(from) < radius) {
            struck(session, false);
        }
    }

    @Override
    protected void letGo(Session session) {
        if (held != null) {
            held.push(new Vector3f(FastMath.sin(look), 0, FastMath.cos(look)), 2);
            held = null;
        }
    }

    @Override
    protected boolean isCarrying() {
        return held != null;
    }
}
