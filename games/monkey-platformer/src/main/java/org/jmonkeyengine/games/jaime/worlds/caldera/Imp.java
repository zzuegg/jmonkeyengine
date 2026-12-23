package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Sphere;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * An ember imp. Hops once per beat, towards Jaime when it sees him, and is too hot to touch. On the fourth beat it
 * turns to stone: then it can be touched, and jumping on it breaks it. When the tempo changes it trips over its own
 * feet and lies there for a bar. The tail whip works at any time.
 *
 * <p>Marker "imp": "radius", how far it strays from home.
 */
final class Imp extends Entity implements Beating {

    private static final float HOP = 1.5f;
    private static final float SIGHT = 7;
    private static final float SIZE = .38f;
    private static final Vector3f DOWN = new Vector3f(0, -1, 0);

    private final Vector3f home;
    private final float range;
    private final Vector3f from;
    private final Vector3f to;
    private final Vector3f before;
    private final Vector3f now;
    private final Geometry model;
    private boolean stone;
    private boolean racing;
    private int dizzyUntil;
    private boolean dizzy;

    Imp(Session session, Level.Marker marker) {
        home = marker.position().clone();
        range = marker.number("radius", 3);
        from = home.clone();
        to = home.clone();
        before = home.clone();
        now = home.clone();
        model = new Geometry("Imp", new Sphere(12, 16, SIZE));
        model.setLocalTranslation(0, SIZE, 0);
        model.setMaterial(new Material(session.getAssets(), "Common/MatDefs/Misc/Unshaded.j3md"));
        node.attachChild(model);
    }

    @Override
    public void beat(Session session, Heart heart) {
        stone = heart.getBeat() % Heart.BAR == Heart.BAR - 1;
        if (heart.isBeat()) {
            from.set(to);
            if (racing != heart.isRacing()) {
                racing = heart.isRacing();
                dizzyUntil = heart.getBeat() + Heart.BAR;
                session.getSounds().play(Sounds.Id.BONK, now, .6f, .1f);
            }
            dizzy = heart.getBeat() < dizzyUntil;
            if (!stone && !dizzy) {
                aim(session);
            }
        }
        before.set(now);
        float t = Math.min(1, heart.getPhase() * 1.6f);
        now.interpolateLocal(from, to, t);
        now.y += from.equals(to) ? 0 : 4 * t * (1 - t) * .8f;
    }

    private void aim(Session session) {
        Vector3f p = session.getPlayer().getPosition();
        Vector3f d = p.subtract(from).setY(0);
        if (d.length() > SIGHT || Math.abs(p.y - from.y) > 2 || !session.isPlaying()) {
            float a = session.random() * FastMath.TWO_PI;
            d.set(home).subtractLocal(from).setY(0).multLocal(.5f).addLocal(FastMath.sin(a), 0, FastMath.cos(a));
        }
        if (d.lengthSquared() < .01f) {
            return;
        }
        d.multLocal(Math.min(HOP, d.length()) / d.length()).addLocal(from);
        CollisionWorld.Hit hit = session.getHit();
        Vector3f high = d.add(0, 1.2f, 0);
        if (d.distance(home) <= range && session.getLevel().getWorld().ray(high, DOWN, 2.4f, hit)
                && !((CalderaRules) session.getRules()).isLava(hit.mesh)) {
            to.set(d.x, high.y - hit.distance, d.z);
        }
    }

    @Override
    public void step(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        Vector3f d = player.getPosition().subtract(now);
        float flat = FastMath.sqrt(d.x * d.x + d.z * d.z);
        if (!session.isPlaying() || flat > SIZE + .75f || d.y > SIZE * 2 + .1f || d.y < -1.1f) {
            return;
        }
        boolean above = d.y > SIZE && player.getVelocity().y < 0;
        if (player.isAttacking() || (stone || dizzy) && above) {
            if (above) {
                player.bounce(session.isJumpHeld());
            }
            session.getSounds().play(Sounds.Id.CRAB, now);
            session.getEffects().dust(now, 10, 2, new ColorRGBA(.2f, .18f, .18f, .9f));
            session.dropMangoes(now.add(0, .4f, 0), 1);
            remove();
        } else if (!stone && !dizzy && flat < SIZE + .28f && !player.isSafe()) {
            player.hurt(now);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(before, now, alpha));
        // on its back while it is dizzy
        model.setLocalScale(1, dizzy ? .55f : 1, 1);
        model.setLocalTranslation(0, dizzy ? SIZE * .55f : SIZE, 0);
        model.getMaterial().setColor("Color", stone ? new ColorRGBA(.1f, .1f, .11f, 1) : new ColorRGBA(1, .3f, .03f, 1));
    }
}
