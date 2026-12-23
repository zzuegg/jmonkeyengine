package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Puppet;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * An ember imp. Hops once per beat, towards Jaime when it sees him, and is too hot to touch. On the fourth beat it
 * turns to stone: then it can be touched, and jumping on it breaks it. When the tempo changes it trips over its own
 * feet and lies there for a bar. The tail whip works at any time.
 *
 * <p>Marker "imp": "radius", how far it strays from home, and "again" if a new one climbs out of the ground after a
 * while, for riddles that need them.
 */
final class Imp extends Entity implements Beating {

    private static final float HOP = 1.5f;
    private static final float SIGHT = 7;
    private static final float SIZE = .38f;
    // When the feet leave the ground and land again, as shares of the beat. The clip "Hop" lasts a whole beat.
    private static final float LEAVES = .15f / .7f;
    private static final float LANDS = .5f / .7f;
    private static final Vector3f DOWN = new Vector3f(0, -1, 0);

    private final Vector3f home;
    private final float range;
    private final Vector3f from;
    private final Vector3f to;
    private final Vector3f before;
    private final Vector3f now;
    private final Puppet puppet;
    private final org.jmonkeyengine.games.shared.monkey.Glow embers;
    private boolean stone;
    private boolean racing;
    private int dizzyUntil;
    private boolean dizzy;
    private final boolean again;
    private int awayUntil = -1;
    private float yaw;
    private float shownYaw;
    private float heat = 1;
    private int shownBeat = -1;

    Imp(Session session, Level.Marker marker) {
        home = marker.position().clone();
        range = marker.number("radius", 3);
        again = marker.number("again", 0) != 0;
        from = home.clone();
        to = home.clone();
        before = home.clone();
        now = home.clone();
        puppet = new Puppet(session.getAssets(), session.getCamera(), "EmberImp");
        puppet.getModel().setLocalScale(1.1f);
        embers = new org.jmonkeyengine.games.shared.monkey.Glow(puppet.getModel());
        node.attachChild(puppet.getModel());
    }

    /** Where its feet are. */
    Vector3f getPlace() {
        return now;
    }

    boolean isAway() {
        return awayUntil >= 0;
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (isAway()) {
            return false;
        }
        burst(session);
        return true;
    }

    @Override
    public Vector3f getMiddle() {
        return now.add(0, SIZE, 0);
    }

    @Override
    public void beat(Session session, Heart heart) {
        if (isAway()) {
            if (heart.getBeat() < awayUntil) {
                return;
            }
            awayUntil = -1;
            racing = heart.isRacing();
            from.set(home);
            to.set(home);
            now.set(home);
            session.getEffects().dust(home, 8, 1.5f, new ColorRGBA(.3f, .24f, .22f, .8f));
        }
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
        float t = FastMath.clamp((heart.getPhase() - LEAVES) / (LANDS - LEAVES), 0, 1);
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
            yaw = FastMath.atan2(to.x - from.x, to.z - from.z);
        }
    }

    @Override
    public void step(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        Vector3f d = player.getPosition().subtract(now);
        float flat = FastMath.sqrt(d.x * d.x + d.z * d.z);
        if (isAway() || !session.isPlaying() || flat > SIZE + .75f || d.y > SIZE * 2 + .1f || d.y < -1.1f) {
            return;
        }
        boolean above = d.y > SIZE && player.getVelocity().y < 0;
        if (player.isAttacking() || (stone || dizzy) && above) {
            if (above) {
                player.bounce(session.isJumpHeld());
            }
            burst(session);
        } else if (!stone && !dizzy && flat < SIZE + .28f && !player.isSafe()) {
            player.hurt(now);
        }
    }

    private void burst(Session session) {
        session.getSounds().play(Sounds.Id.CRAB, now);
        session.getEffects().dust(now, 10, 2, new ColorRGBA(.2f, .18f, .18f, .9f));
        session.getEffects().sparks(now.add(0, .4f, 0), 14, 4, new ColorRGBA(1, .5f, .1f, 1));
        if (again) {
            awayUntil = ((CalderaRules) session.getRules()).getHeart().getBeat() + 2 * Heart.BAR;
        } else {
            session.dropMangoes(now.add(0, .4f, 0), 1);
            remove();
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        Heart heart = ((CalderaRules) session.getRules()).getHeart();
        node.setLocalTranslation(new Vector3f().interpolateLocal(before, now, alpha));
        shownYaw += FastMath.normalize(yaw - shownYaw, -FastMath.PI, FastMath.PI) * (1 - (float) Math.exp(-14 * tpf));
        node.setLocalRotation(new Quaternion().fromAngles(0, shownYaw, 0));
        move(heart);
        heat += ((stone || isAway() ? 0 : dizzy ? .5f : .45f + .9f * heart.getSwell()) - heat) * (1 - (float) Math.exp(-18 * tpf));
        embers.set(heat);
    }

    private void move(Heart heart) {
        float left = (1 - heart.getPhase()) * heart.getSeconds();
        if (isAway()) {
            puppet.play("Beaten", .05f);
        } else if (dizzy) {
            if (heart.getBeat() == dizzyUntil - 1 && left < .56f) {
                puppet.play("GetUp", .05f);
            } else if (!puppet.isPlaying("Trip") && !puppet.isPlaying("Dizzy")) {
                puppet.play("Trip", .05f);
            } else if (puppet.isFinished()) {
                puppet.play("Dizzy", .1f);
            }
        } else if (stone) {
            // it opens a little early, as a warning
            puppet.play(left < .2f ? "Uncurl" : "Curl", .05f);
        } else if (from.equals(to)) {
            puppet.play("Idle", .1f);
        } else if (shownBeat != heart.getBeat()) {
            puppet.replay("Hop", .06f);
            puppet.setSpeed(.7f / heart.getSeconds());
        }
        shownBeat = heart.getBeat();
    }
}
