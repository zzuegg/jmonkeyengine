package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Walker;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * The soldier ant. Big Jaime only sees something small that runs away from him. For small Jaime it is an armoured giant:
 * hitting it does nothing, and it charges. It tips over when he lands on it from high up, or grows right next to it.
 * On its back it is harmless for a while, and its belly throws him higher than any drop of dew.
 * Extras: radius, how far it goes from its place; bounce, how high its belly throws him.
 */
final class Soldier extends Entity {

    private enum Mood { PATROL, ALARM, CHARGE, TIRED, FLIPPED, FLEE }

    private static final float SIGHT = 2.6f;
    private static final float SIZE = .13f;
    private static final float LENGTH = .24f;                  // from its middle to its jaws
    private static final float FROM_HIGH = 9;                  // in his own meters per second, more than after a jump
    private static final float ON_BACK = 7;

    private final Level.Marker marker;
    private final Walker walker;
    private final Vector3f home;
    private final float range;
    private final float bounce;
    private Mood mood = Mood.PATROL;
    private float moodTime;
    private float goalX;
    private float goalZ;
    private float tilt;

    Soldier(Session session, Level.Marker m) {
        marker = m;
        home = m.position().clone();
        walker = new Walker(home, SIZE, .25f);
        walker.facing = m.yaw();
        range = m.number("radius", 1);
        bounce = m.number("bounce", 1.9f);
        chooseGoal(session);
    }

    private void chooseGoal(Session session) {
        float a = session.random() * FastMath.TWO_PI;
        float r = range * FastMath.sqrt(session.random());
        goalX = home.x + FastMath.sin(a) * r;
        goalZ = home.z + FastMath.cos(a) * r;
    }

    private void set(Mood next) {
        mood = next;
        moodTime = 0;
    }

    @Override
    public void step(Session session, float dt) {
        moodTime += dt;
        PlayerBody player = session.getPlayer();
        Vector3f d = player.getPosition().subtract(walker.position);
        float flat = FastMath.sqrt(d.x * d.x + d.z * d.z);
        boolean tiny = player.isTiny();
        boolean near = session.isPlaying() && Math.abs(d.y) < (tiny ? .5f : 1.5f);
        float speed = 0;
        if (mood != Mood.FLIPPED && mood != Mood.FLEE && !tiny && near && flat < 2) {
            set(Mood.FLEE);
        }
        switch (mood) {
            case PATROL -> {
                speed = moodTime < .8f ? 0 : .45f;
                float gx = goalX - walker.position.x;
                float gz = goalZ - walker.position.z;
                walker.turn(gx, gz, 3, dt);
                if (gx * gx + gz * gz < .02f || moodTime > 5 || moodTime > 1 && walker.isStopped()) {
                    chooseGoal(session);
                    set(Mood.PATROL);
                }
                if (tiny && near && flat < SIGHT && home.distance(player.getPosition()) < range + 1.5f) {
                    set(Mood.ALARM);
                    session.getSounds().pitch(Sounds.Id.CRAB, walker.position, 1.5f);
                }
            }
            case ALARM -> {
                walker.turn(d.x, d.z, 9, dt);
                if (moodTime > .5f) {
                    set(Mood.CHARGE);
                }
            }
            case CHARGE -> {
                speed = 2.1f;                                  // a little slower than he runs
                walker.turn(d.x, d.z, 2.4f, dt);
                if (moodTime > 1.6f || moodTime > .2f && walker.isStopped() || home.distance(walker.position) > range + 1.5f) {
                    set(Mood.TIRED);
                }
            }
            case TIRED -> {
                if (moodTime > 1.2f) {
                    goalX = home.x;
                    goalZ = home.z;
                    set(Mood.PATROL);
                }
            }
            case FLIPPED -> {
                if (moodTime > ON_BACK) {
                    set(Mood.TIRED);
                }
            }
            case FLEE -> {
                speed = 2.8f;
                walker.turn(-d.x, -d.z, 12, dt);
                if (tiny || flat > 3.5f || moodTime > 1.5f) {
                    set(Mood.PATROL);
                }
            }
        }
        walker.walk(session, speed, dt);
        if (tiny && session.isPlaying()) {
            touch(session, player, d, flat);
        }
    }

    private void touch(Session session, PlayerBody player, Vector3f d, float flat) {
        boolean falling = player.getVelocity().y < -.1f && d.y > .1f;
        if (flat > LENGTH + .06f || d.y > .3f || d.y < -.2f) {
            return;
        }
        if (falling) {
            boolean hard = player.toOwnSpeed(-player.getVelocity().y) > FROM_HIGH && !player.isAttacking() || player.getMove() == org.jmonkeyengine.games.jaime.player.Move.POUND_FALL;
            if (mood == Mood.FLIPPED) {
                CanopyRules.toss(player, bounce);
                session.getSounds().pitch(Sounds.Id.JUMP, walker.position, .5f);
            } else if (hard) {
                flip(session);
                player.bounce(true);
            } else {
                clang(session, player, d, flat);
            }
        } else if (mood != Mood.FLIPPED && player.isAttacking()) {
            clang(session, player, d, flat);
        } else if (mood == Mood.CHARGE && player.hurt(walker.position)) {
            set(Mood.TIRED);
        }
    }

    /** Armour: he bounces off, and nothing else happens. */
    private void clang(Session session, PlayerBody player, Vector3f d, float flat) {
        session.getSounds().pitch(Sounds.Id.BONK, walker.position, 1.8f);
        session.getEffects().sparks(walker.position.add(0, .2f, 0), 5, 1, new ColorRGBA(.8f, .9f, 1, 1));
        float k = 1.4f / Math.max(flat, .05f);
        player.throwAt(new Vector3f(d.x * k, 1.2f, d.z * k));
    }

    private void flip(Session session) {
        set(Mood.FLIPPED);
        session.getSounds().play(Sounds.Id.BONK, walker.position);
        session.getEffects().dust(walker.position, 8, .8f, new ColorRGBA(.9f, .85f, .7f, .9f));
    }

    /** Jaime has grown somewhere. */
    void grown(Session session, Vector3f where) {
        if (mood != Mood.FLIPPED && where.distance(walker.position) < 1.3f) {
            flip(session);
        }
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (from.distance(walker.position) < radius) {
            flip(session);
        }
    }

    boolean isFlipped() {
        return mood == Mood.FLIPPED;
    }

    Vector3f getPosition() {
        return walker.position;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        tilt += ((mood == Mood.FLIPPED ? FastMath.PI : 0) - tilt) * (1 - (float) Math.exp(-14 * tpf));
        Vector3f at = new Vector3f().interpolateLocal(walker.previous, walker.position, alpha);
        at.y += .22f * FastMath.sin(tilt * .5f);
        if (mood == Mood.ALARM) {
            at.y += .08f * Math.abs(FastMath.sin(moodTime * 14));
        }
        Quaternion turn = new Quaternion().fromAngleAxis(walker.facing, Vector3f.UNIT_Y);
        float wiggle = mood == Mood.FLIPPED ? .12f * FastMath.sin(moodTime * 17) : 0;
        turn.multLocal(new Quaternion().fromAngleAxis(tilt + wiggle, Vector3f.UNIT_Z));
        marker.node().setLocalTranslation(at);
        marker.node().setLocalRotation(turn);
    }
}
