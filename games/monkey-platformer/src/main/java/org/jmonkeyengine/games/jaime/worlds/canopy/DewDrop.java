package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A drop of dew: a trampoline for small Jaime. Big Jaime steps on it and it bursts, then it slowly fills again.
 * Extras: radius, and height, how high it throws him.
 */
final class DewDrop extends Entity {

    static final ColorRGBA WATER = new ColorRGBA(.7f, .9f, 1, .8f);
    private static final float REFILL = 4;

    private final Level.Marker marker;
    private final Vector3f at;
    private final float radius;
    private final float height;
    private float burst;                                       // seconds until it is full again
    private float squash;
    private float time;

    DewDrop(Level.Marker m) {
        marker = m;
        at = m.position();
        radius = m.number("radius", .22f);
        height = m.number("height", 1.3f);
    }

    @Override
    public Vector3f getMiddle() {
        return at;
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        burst = Math.max(0, burst - dt);
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        float flat = FastMath.sqrt(FastMath.sqr(p.x - at.x) + FastMath.sqr(p.z - at.z));
        float dy = p.y - at.y;
        if (burst > 0 || !session.isPlaying()) {
            return;
        }
        if (!player.isTiny()) {
            if (flat < radius + .25f && dy > -1 && dy < radius * 1.5f) {
                burst = REFILL;
                session.getSounds().play(Sounds.Id.SPLASH, at, .4f, .1f);
                session.getEffects().dust(at, 10, 2, WATER);
            }
            return;
        }
        if (flat < radius * 1.05f && dy < radius * 1.5f && dy > radius * .3f && player.getVelocity().y <= 0) {
            CanopyRules.toss(player, height);
            squash = 1;
            session.getSounds().pitch(Sounds.Id.JUMP, at, .6f);
            session.getEffects().dust(at.add(0, radius, 0), 5, 1.2f, WATER);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        squash *= (float) Math.exp(-3.5f * tpf);
        float full = 1 - burst / REFILL;
        float y = 1 + .03f * FastMath.sin(time * 5) - squash * .4f * FastMath.cos((1 - squash) * 14);
        float side = 1 / FastMath.sqrt(y);
        full = Math.max(.02f, full * full * (3 - 2 * full));
        marker.node().setLocalScale(side * full, y * full, side * full);
    }
}
