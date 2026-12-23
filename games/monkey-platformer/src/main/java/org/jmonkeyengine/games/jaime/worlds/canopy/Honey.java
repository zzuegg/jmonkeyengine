package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Spilled honey. Ants know how to walk on it; small Jaime sticks, sinks, and is back where he last stood safely.
 * Big Jaime wades through. Extras: x and z, half of its size.
 */
final class Honey extends Entity {

    private static final ColorRGBA GOLD = new ColorRGBA(1, .7f, .15f, .9f);
    private static final float DEEP = .75f;

    private final Vector3f at;
    private final float halfX;
    private final float halfZ;
    private final Vector3f safe = new Vector3f();
    private boolean known;
    private float stuck;
    private final Vector3f held = new Vector3f();              // where he sticks

    Honey(Level.Marker m) {
        at = m.position();
        halfX = m.number("x", 1);
        halfZ = m.number("z", 1);
    }

    /** One simulation step before Jaime moves, so that he can't jump out. */
    void run(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        boolean over = Math.abs(p.x - at.x) < halfX && Math.abs(p.z - at.z) < halfZ;
        if (!player.isTiny() || !session.isPlaying()) {
            stuck = 0;
            known = false;
            return;
        }
        if (stuck > 0 || over && p.y < at.y + .03f && p.y > at.y - .4f) {
            if (stuck == 0) {
                held.set(p);
                session.getSounds().pitch(Sounds.Id.SPLASH, at, .5f);
            }
            stuck += dt;
            player.getVelocity().set(0, 0, 0);
            session.getInput().clear();
            if (stuck > DEEP) {
                stuck = 0;
                session.getEffects().sparks(p, 8, 2, GOLD);
                if (!known) {
                    // the nearest edge
                    float x = Math.signum(p.x - at.x) * (halfX + .3f);
                    float z = Math.signum(p.z - at.z) * (halfZ + .3f);
                    boolean alongX = halfX - Math.abs(p.x - at.x) < halfZ - Math.abs(p.z - at.z);
                    safe.set(alongX ? at.x + x : p.x, at.y + .05f, alongX ? p.z : at.z + z);
                }
                p.set(safe);
                session.getEffects().sparks(p, 8, 2, GOLD);
            }
            return;
        }
        stuck = 0;
        // a step away from the edge, so that he does not fall back in at once
        boolean away = Math.abs(p.x - at.x) > halfX + .35f || Math.abs(p.z - at.z) > halfZ + .35f;
        if (away && player.isGrounded() && player.getGround().getVelocity().lengthSquared() == 0
                && Math.abs(p.x - at.x) < halfX + 5 && Math.abs(p.z - at.z) < halfZ + 5) {
            safe.set(p);
            known = true;
        }
    }

    /** Holds him even if he had pressed the jump button before he landed. */
    @Override
    public void step(Session session, float dt) {
        if (stuck > 0 && session.isPlaying()) {
            session.getPlayer().getPosition().set(held);
            session.getPlayer().getVelocity().set(0, 0, 0);
        }
    }

    /** How deep he has sunk, from 0 to 1. */
    float getStuck() {
        return stuck / DEEP;
    }
}
