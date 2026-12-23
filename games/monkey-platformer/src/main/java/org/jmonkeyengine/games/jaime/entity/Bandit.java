package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/**
 * The bandit macaque. Grabs mangoes from Jaime and runs away with them in a zigzag, stopping now and then to
 * laugh at him. Any attack makes it drop twice as many.
 */
public final class Bandit extends Entity {

    private enum Mood { WAIT, CHASE, GRAB, FLEE, LAUGH, GO_HOME, CAUGHT }

    private static final float SIGHT = 9;
    private static final int LOOT = 10;

    private final Vector3f home;
    private final float range;
    private final Walker walker;
    private final Puppet puppet;
    private final Quaternion q = new Quaternion();
    private Mood mood = Mood.WAIT;
    private float moodTime;
    private float rest;
    private float swerve;
    private float swerveTime;
    private int loot;

    /** @param range how far it runs from its home */
    public Bandit(Session session, Vector3f at, float yaw, float range) {
        home = at.clone();
        this.range = range;
        walker = new Walker(at, .25f);
        walker.facing = yaw;
        puppet = new Puppet(session.getAssets(), session.getCamera(), "Bandit");
        node.attachChild(puppet.getModel());
        node.setLocalTranslation(at);
    }

    private void set(Mood next) {
        mood = next;
        moodTime = 0;
    }

    @Override
    public void step(Session session, float dt) {
        moodTime += dt;
        rest -= dt;
        PlayerBody player = session.getPlayer();
        Vector3f position = walker.position;
        Vector3f p = player.getPosition();
        float dx = p.x - position.x;
        float dy = p.y - position.y;
        float dz = p.z - position.z;
        float distance = FastMath.sqrt(dx * dx + dz * dz);
        float fromHome = FastMath.sqrt(FastMath.sqr(position.x - home.x) + FastMath.sqr(position.z - home.z));
        boolean near = distance < SIGHT && Math.abs(dy) < 2.5f && session.isPlaying();
        float speed = 0;
        switch (mood) {
            case WAIT -> {
                puppet.play(moodTime % 8 > 5 ? "IdleScratch" : "Idle", .25f);
                if (near && rest <= 0) {
                    set(Mood.CHASE);
                }
            }
            case CHASE -> {
                puppet.play("Run", .15f);
                speed = 6.9f;
                walker.turn(dx, dz, 7, dt);
                if (distance < .75f && Math.abs(dy) < 1 && session.isPlaying()) {
                    loot = session.stealMangoes(LOOT);
                    session.getSounds().pitch(Sounds.Id.HURT, position, 1.5f);
                    puppet.playFirst(.08f, "Ability_Snatch_Grab", "PunchR");
                    set(Mood.GRAB);
                } else if (!near && distance > SIGHT + 3 || fromHome > range || moodTime > 6) {
                    set(Mood.GO_HOME);
                }
            }
            case GRAB -> {
                if (moodTime > .4f) {
                    swerveTime = 0;
                    set(loot > 0 ? Mood.FLEE : Mood.LAUGH);
                }
            }
            case FLEE -> {
                puppet.playFirst(.12f, "Ability_Snatch_RunWithSack", "Run");
                speed = 6.4f;
                swerveTime -= dt;
                if (swerveTime < 0 || walker.isStopped()) {
                    swerveTime = .5f + session.random() * .6f;
                    swerve = (session.random() * 2 - 1) * (walker.isStopped() ? 2.4f : .9f);
                }
                // away from him, but around its home rather than out of the world
                float pull = FastMath.clamp(fromHome / range, 0, 1.5f);
                float away = FastMath.atan2(-dx / Math.max(distance, .1f) + (home.x - position.x) / range * pull,
                        -dz / Math.max(distance, .1f) + (home.z - position.z) / range * pull) + swerve;
                walker.turn(FastMath.sin(away), FastMath.cos(away), 9, dt);
                if (distance > 11) {
                    set(Mood.LAUGH);
                }
            }
            case LAUGH -> {
                puppet.play("Victory", .15f);
                walker.turn(dx, dz, 9, dt);
                if (moodTime < dt * 1.5f) {
                    session.getSounds().pitch(Sounds.Id.JUMP, position, 1.7f);
                }
                if (loot > 0 && distance < 6) {
                    set(Mood.FLEE);
                } else if (loot == 0 && moodTime > 1.6f) {
                    rest = 5;
                    set(Mood.GO_HOME);
                }
            }
            case GO_HOME -> {
                puppet.play("Walk", .2f);
                speed = 2.2f;
                walker.turn(home.x - position.x, home.z - position.z, 6, dt);
                if (fromHome < .6f || moodTime > 12) {
                    set(Mood.WAIT);
                } else if (near && rest <= 0 && fromHome < range * .6f) {
                    set(Mood.CHASE);
                }
            }
            case CAUGHT -> {
                if (moodTime > 1.1f) {
                    session.getEffects().dust(position.add(0, .4f, 0), 14, 1.6f, new ColorRGBA(.95f, .9f, .85f, .9f));
                    remove();
                    return;
                }
            }
        }
        if (mood == Mood.CHASE || mood == Mood.FLEE || mood == Mood.GO_HOME) {
            puppet.setSpeed(speed / (mood == Mood.GO_HOME ? 1.45f : 6.3f));
        }
        walker.walk(session, speed, dt);
        boolean stomped = player.getVelocity().y < -1 && dy > .5f && dy < 1.2f && distance < .6f;
        if (mood != Mood.CAUGHT && (stomped || player.isAttacking() && distance < 1.2f && Math.abs(dy) < 1.1f)) {
            caught(session);
            if (stomped && !player.isAttacking()) {
                player.bounce(session.isJumpHeld());
            }
        }
        if (position.y < session.getLevel().getKillHeight()) {
            remove();
        }
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (mood != Mood.CAUGHT && loot > 0 && walker.position.distance(from) < radius) {
            caught(session);                                   // so frightened that it drops everything
        }
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (mood == Mood.CAUGHT) {
            return false;
        }
        caught(session);
        return true;
    }

    private void caught(Session session) {
        puppet.playFirst(.06f, "Ability_Snatch_Caught", "Defeat");
        session.getSounds().play(Sounds.Id.BONK, walker.position);
        session.getEffects().sparks(walker.position.add(0, .7f, 0), 14, 4, new ColorRGBA(1, .9f, .5f, 1));
        session.dropMangoes(walker.position.add(0, .6f, 0), Math.max(3, loot * 2));
        loot = 0;
        set(Mood.CAUGHT);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(walker.previous, walker.position, alpha));
        node.setLocalRotation(q.fromAngleAxis(walker.facing, Vector3f.UNIT_Y));
    }
}
