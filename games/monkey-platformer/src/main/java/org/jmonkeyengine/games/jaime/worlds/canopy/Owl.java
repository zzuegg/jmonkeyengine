package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * The owl hunts only what is small. It sees small Jaime wherever no roof is above him, and dives at where he was a moment
 * before it strikes. Its beak breaks lids of bark. If he has grown meanwhile, it bumps into him and drops what it holds.
 * Extras: radius, how far it sees; floor, below which height it does not follow him, such as into a pit; group, the lantern that it drops.
 */
final class Owl extends Entity {

    private enum Mood { SITTING, WATCHING, DIVING, STUCK, DAZED, RETURNING }

    private static final float WATCH = 1.3f;                   // seconds from seeing him to the dive
    private static final float DIVE = 1.1f;
    private static final float LOCK = .42f;                    // the end of the dive, in which it no longer turns
    private static final float ROOF = 5;
    private static final ColorRGBA SHADOW = new ColorRGBA(.05f, .03f, .1f, .55f);

    private final CanopyRules rules;
    private final Level.Marker marker;
    private final Vector3f perch;
    private final float perchYaw;
    private final float radius;
    private final String group;
    private final Vector3f at = new Vector3f();
    private final Vector3f before = new Vector3f();
    private final Vector3f from = new Vector3f();
    private final Vector3f goal = new Vector3f();
    private Mood mood = Mood.SITTING;
    private float moodTime;
    private float warned;
    private float yaw;
    private float pitch;
    private boolean robbed;
    private final float lowest;

    Owl(Session session, CanopyRules rules, Level.Marker m) {
        this.rules = rules;
        marker = m;
        perch = m.position().clone();
        perchYaw = yaw = m.yaw();
        radius = m.number("radius", 9);
        group = m.text("group", null);
        lowest = m.number("floor", perch.y - 12);
        if (group != null) {
            session.getQuests().add(group, false);
        }
        at.set(perch);
        before.set(perch);
    }

    private void set(Mood next) {
        mood = next;
        moodTime = 0;
        from.set(at);
    }

    /** True if it can see him from the air. */
    private boolean sees(Session session) {
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        if (!player.isTiny() || !session.isPlaying() || FastMath.sqr(p.x - perch.x) + FastMath.sqr(p.z - perch.z) > radius * radius
                || p.y > perch.y || p.y < lowest) {
            return false;
        }
        return !session.getLevel().getWorld().ray(p.add(0, .15f, 0), Vector3f.UNIT_Y, ROOF, session.getHit());
    }

    @Override
    public void step(Session session, float dt) {
        before.set(at);
        moodTime += dt;
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        switch (mood) {
            case SITTING -> {
                if (sees(session)) {
                    set(Mood.WATCHING);
                    session.getSounds().pitch(Sounds.Id.SLEEP, at, 1.3f);
                }
            }
            case WATCHING -> {
                turnTo(p.subtract(at), 5, dt);
                if (!sees(session)) {
                    set(Mood.SITTING);
                } else if (moodTime > WATCH) {
                    set(Mood.DIVING);
                    goal.set(p);
                    warned = 0;
                    session.getSounds().pitch(Sounds.Id.SPIN, at, .5f);
                }
            }
            case DIVING -> dive(session, player, p, dt);
            case STUCK, DAZED -> {
                if (moodTime > (mood == Mood.STUCK ? .9f : 3)) {
                    set(Mood.RETURNING);
                }
            }
            case RETURNING -> {
                float t = Math.min(1, moodTime / 1.8f);
                float s = t * t * (3 - 2 * t);
                at.interpolateLocal(from, perch, s);
                at.y += 1.2f * FastMath.sin(t * FastMath.PI);
                turnTo(t < .8f ? perch.subtract(from) : new Vector3f(FastMath.sin(perchYaw), 0, FastMath.cos(perchYaw)), 4, dt);
                if (t >= 1) {
                    set(Mood.SITTING);
                    moodTime = 0;
                }
            }
        }
    }

    private void dive(Session session, PlayerBody player, Vector3f p, float dt) {
        if (moodTime < DIVE - LOCK && (player.isTiny() || p.distance(goal) < 1.5f)) {
            goal.set(p);
        }
        warned -= dt;
        if (warned < 0) {
            warned = .16f;
            session.getEffects().ring(goal, .75f, .3f, SHADOW);
        }
        float t = Math.min(1, moodTime / DIVE);
        Vector3f way = goal.subtract(from);
        // first a little up, then down on a curve that gets steeper
        at.set(from).addLocal(way.x * t, way.y * t * t * t + 1.1f * FastMath.sin(t * FastMath.PI), way.z * t);
        turnTo(way, 9, dt);
        if (t < 1) {
            return;
        }
        if (!player.isTiny() && session.isPlaying() && p.distance(goal) < 1.1f) {
            bump(session, player);
            return;
        }
        session.getSounds().play(Sounds.Id.POUND_HIT, at, .7f, .1f);
        session.getEffects().dust(at, 14, 2, new ColorRGBA(.9f, .85f, .75f, .8f));
        if (player.isTiny() && p.distance(goal) < .38f && session.isPlaying()) {
            player.hurt(at.add(way.normalize().multLocal(-.2f)));
        }
        for (Lid lid : rules.getLids()) {
            if (lid.isUnder(goal)) {
                lid.smash(session);
            }
        }
        set(Mood.STUCK);
    }

    /** What looked like a snack has turned into a monkey. */
    private void bump(Session session, PlayerBody player) {
        session.getSounds().play(Sounds.Id.BONK, at);
        session.getEffects().sparks(at.add(0, .6f, 0), 16, 3, new ColorRGBA(1, .9f, .4f, 1));
        at.y = goal.y;
        if (!robbed) {
            robbed = true;
            session.dropMangoes(at.add(0, .6f, 0), 5);
            if (group != null) {
                session.getQuests().advance(group, 0);
            }
        }
        set(Mood.DAZED);
    }

    private void turnTo(Vector3f way, float rate, float dt) {
        float diff = FastMath.normalize(FastMath.atan2(way.x, way.z) - yaw, -FastMath.PI, FastMath.PI);
        yaw = FastMath.normalize(yaw + FastMath.clamp(diff, -rate * dt, rate * dt), -FastMath.PI, FastMath.PI);
    }

    /** True at the end of a dive, when it no longer turns. */
    boolean isLocked() {
        return mood == Mood.DIVING && moodTime >= DIVE - LOCK;
    }

    boolean isDazed() {
        return mood == Mood.DAZED;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float wanted = switch (mood) {
            case DIVING -> 1.0f * moodTime / DIVE;
            case STUCK -> 1.1f;
            case DAZED -> -1.2f;
            default -> 0;
        };
        pitch += (wanted - pitch) * (1 - (float) Math.exp(-10 * tpf));
        marker.node().setLocalTranslation(new Vector3f().interpolateLocal(before, at, alpha));
        Quaternion turn = new Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y);
        marker.node().setLocalRotation(turn.multLocal(new Quaternion().fromAngleAxis(pitch, Vector3f.UNIT_X)));
        // the feet of a sitting owl are at its place; it looks bigger while its wings are open
        float spread = mood == Mood.DIVING || mood == Mood.RETURNING ? 1.25f : 1;
        marker.node().setLocalScale(spread, 1, 1);
    }
}
