package org.jmonkeyengine.games.jaime.worlds.mangocove;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.CrabPuppet;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Shell;
import org.jmonkeyengine.games.jaime.entity.Walker;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;

/** What the crabs of this island that know a trick with shells have in common: walking, wearing something, and being beaten. */
abstract class CleverCrab extends Entity {

    private static final float BEATEN_TIME = .8f;

    protected final Vector3f home;
    protected final Walker walker;
    protected final CrabPuppet puppet;
    protected final float size;
    /** How fast it wants to walk in this step, in the direction of the walker. */
    protected float speed;
    protected CrabPuppet.Mood mood = CrabPuppet.Mood.CALM;
    /** Where it looks. Crabs often walk sideways. */
    protected float look;

    private final Vector3f flight = new Vector3f();
    private final int mangoes;
    private final Quaternion q = new Quaternion();
    private float previousLook;
    private float walked;
    private float beaten = -1;

    CleverCrab(Session session, Level.Marker marker, float size, String outfit, int mangoes) {
        this.size = size;
        this.mangoes = mangoes;
        home = marker.position().clone();
        look = previousLook = marker.yaw();
        walker = new Walker(home, .45f * size);
        puppet = new CrabPuppet(session.getAssets());
        puppet.getBody().attachChild(new LevelLoader(session.getAssets()).loadModel(outfit));
        node.attachChild(puppet.getModel());
        node.setLocalTranslation(home);
        node.setLocalScale(size);
    }

    /** Decides what to do in this step: sets the speed, the mood and the directions. */
    protected abstract void think(Session session, float dt);

    /** Jaime jumped on it, or hit it with his tail. */
    protected abstract void struck(Session session, boolean stomped);

    /** Called when it is beaten, so that it lets go of what it holds. */
    protected abstract void letGo(Session session);

    @Override
    public final void step(Session session, float dt) {
        previousLook = look;
        if (beaten >= 0) {
            beaten += dt;
            walker.previous.set(walker.position);
            flight.y -= 26 * dt;
            walker.position.addLocal(flight.x * dt, flight.y * dt, flight.z * dt);
            if (beaten > BEATEN_TIME) {
                session.getEffects().dust(walker.position.add(0, .3f, 0), 12, 1.8f, new ColorRGBA(.95f, .9f, .8f, .9f));
                remove();
            }
            return;
        }
        speed = 0;
        think(session, dt);
        if (isBeaten()) {
            return;
        }
        walker.walk(session, speed, dt);
        walked += speed * dt;
        touch(session);
        if (walker.position.y < session.getLevel().getKillHeight()) {
            letGo(session);
            remove();
        }
    }

    private void touch(Session session) {
        PlayerBody player = session.getPlayer();
        float distance = distanceTo(player.getPosition());
        float dy = player.getPosition().y - walker.position.y;
        float reach = .45f * size + (player.isAttacking() ? .85f : .32f);
        if (!session.isPlaying() || distance > reach || dy < -1.1f || dy > .95f * size) {
            return;
        }
        if (player.getVelocity().y < -1 && dy > .25f * size) {
            if (!player.isAttacking()) {
                player.bounce(session.isJumpHeld());
            }
            struck(session, true);
        } else if (player.isAttacking()) {
            struck(session, false);
        } else if (mood != CrabPuppet.Mood.TIRED) {
            player.hurt(walker.position);
        }
    }

    /** Beats it: it flies off, and leaves its own shell and some mangoes. */
    protected final void beat(Session session, Vector3f push) {
        if (isBeaten()) {
            return;
        }
        beaten = 0;
        flight.set(push);
        letGo(session);
        Vector3f at = walker.position;
        session.getEffects().sparks(at.add(0, .6f, 0), 16, 5, new ColorRGBA(1, .9f, .5f, 1));
        session.getSounds().play(Sounds.Id.BONK, at);
        session.dropMangoes(at.add(0, .5f, 0), mangoes);
        session.add(new Shell(session, at.add(0, .1f, 0), false));
    }

    protected final boolean isBeaten() {
        return beaten >= 0;
    }

    protected final float distanceTo(Vector3f p) {
        return FastMath.sqrt(FastMath.sqr(p.x - walker.position.x) + FastMath.sqr(p.z - walker.position.z));
    }

    /** Looks towards a place. Returns how far it still has to turn, in radians. */
    protected final float lookAt(Vector3f p, float rate, float dt) {
        float to = FastMath.atan2(p.x - walker.position.x, p.z - walker.position.z);
        float diff = FastMath.normalize(to - look, -FastMath.PI, FastMath.PI);
        look += FastMath.clamp(diff, -rate * dt, rate * dt);
        return Math.abs(diff);
    }

    /** Walks towards a place, sideways if it has to. Returns true once it is there. */
    protected final boolean walkTo(Vector3f p, float pace) {
        float distance = distanceTo(p);
        if (distance < .15f) {
            return true;
        }
        walker.facing = FastMath.atan2(p.x - walker.position.x, p.z - walker.position.z);
        speed = Math.min(pace, distance * 8);
        return false;
    }

    /** The nearest shell that lies around within reach of a place, or null. */
    protected static Shell findShell(Session session, Vector3f place, float reach) {
        Shell best = null;
        float nearest = reach * reach;
        for (Entity e : session.getEntities()) {
            if (e instanceof Shell s && !s.isRemoved() && !s.isHeld() && !s.isSliding() && s.getPosition().distanceSquared(place) < nearest) {
                nearest = s.getPosition().distanceSquared(place);
                best = s;
            }
        }
        return best;
    }

    /** True while both claws are up. */
    protected abstract boolean isCarrying();

    @Override
    public Vector3f getMiddle() {
        return walker.position;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(walker.previous, walker.position, alpha));
        float turn = FastMath.normalize(look - previousLook, -FastMath.PI, FastMath.PI);
        node.setLocalRotation(q.fromAngleAxis(previousLook + turn * alpha, Vector3f.UNIT_Y));
        puppet.show(mood, walked, session.getTime());
        if (isCarrying()) {
            puppet.raiseClaws();
        }
        if (isBeaten()) {
            node.rotate(-beaten * 13, 0, 0);
        }
    }
}
