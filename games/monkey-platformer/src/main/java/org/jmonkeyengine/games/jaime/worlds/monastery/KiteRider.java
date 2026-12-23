package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Somebody small on a paper kite. It circles until it finds wind, and then races along the ribbon after whoever painted
 * it. It is fast but can't turn sharply, and does not look where the ribbon leads: into a wall, or into another kite.
 * Marker "kite": "radius" of its circle, "group" if it guards something.
 */
final class KiteRider extends Entity {

    private enum Mood { CIRCLE, RACE, LOOSE, CRASH, GONE }

    private static final float SENSE = 5;
    private static final float CIRCLE_SPEED = 5;
    private static final float SPEED = 11.5f;
    private static final float TURN = 1.75f;                    // radians per second
    private static final float SIZE = .55f;
    private static final float LEASH = 90;
    private static final float AWAY = 14;                       // seconds until it is back
    private static final ColorRGBA PAPER = new ColorRGBA(1, .92f, .75f, .9f);

    private final MonasteryRules rules;
    private final Vector3f home;
    private final float radius;
    private final String group;
    private final Vector3f position = new Vector3f();
    private final Vector3f before = new Vector3f();
    private final Vector3f velocity = new Vector3f();
    private final Vector3f want = new Vector3f();
    private final Vector3f axis = new Vector3f();
    private final Quaternion turn = new Quaternion();
    private final Quaternion shown = new Quaternion();
    private final Node model;
    private final Wind.Flow flow = new Wind.Flow();
    private Mood mood = Mood.CIRCLE;
    private float moodTime;
    private float angle;
    private Stroke stroke;
    private float s;
    private boolean beaten;
    private float bank;

    KiteRider(Session session, MonasteryRules rules, Level.Marker marker) {
        this.rules = rules;
        home = marker.position().clone();
        radius = marker.number("radius", 4);
        group = marker.text("group", null);
        angle = marker.number("phase", 0) * FastMath.TWO_PI;
        if (group != null) {
            session.getQuests().add(group, false);
        }
        position.set(home).addLocal(FastMath.sin(angle) * radius, 0, FastMath.cos(angle) * radius);
        before.set(position);
        velocity.set(FastMath.cos(angle), 0, -FastMath.sin(angle)).multLocal(CIRCLE_SPEED);
        model = Looks.model(session, "Kite");
        node.attachChild(model);
        node.setLocalTranslation(position);
    }

    private void set(Mood next) {
        mood = next;
        moodTime = 0;
    }

    @Override
    public void step(Session session, float dt) {
        moodTime += dt;
        before.set(position);
        switch (mood) {
            case CIRCLE -> {
                angle += CIRCLE_SPEED / radius * dt;
                want.set(home).addLocal(FastMath.sin(angle) * radius, .4f * FastMath.sin(angle * 2.3f), FastMath.cos(angle) * radius)
                        .subtractLocal(position).multLocal(2);
                float far = want.length();
                if (far > SPEED * .7f) {
                    want.multLocal(SPEED * .7f / far);
                }
                velocity.interpolateLocal(want, Math.min(1, 3 * dt));
                if (rules.getWind().find(position, SENSE, 1.2f, flow) && home.distance(flow.middle) < LEASH && moodTime > 1.5f) {
                    stroke = flow.stroke;
                    s = flow.s;
                    session.getSounds().pitch(Sounds.Id.SPIN, position, 1.5f);
                    set(Mood.RACE);
                }
            }
            case RACE -> race(session, dt);
            case LOOSE -> {
                velocity.y -= 5 * dt;
                if (moodTime > 1.6f) {
                    set(Mood.CIRCLE);
                }
            }
            case CRASH -> {
                velocity.y -= 14 * dt;
                velocity.x *= 1 - 1.5f * dt;
                velocity.z *= 1 - 1.5f * dt;
                if (moodTime > 1.3f) {
                    session.getEffects().dust(position, 14, 2, PAPER);
                    model.setCullHint(Node.CullHint.Always);
                    set(Mood.GONE);
                }
            }
            case GONE -> {
                if (group == null && moodTime > AWAY) {
                    position.set(home).addLocal(0, 6, 0);
                    before.set(position);
                    velocity.set(0, 0, 0);
                    model.setCullHint(Node.CullHint.Inherit);
                    set(Mood.CIRCLE);
                }
                return;
            }
        }
        position.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
        if (mood == Mood.CRASH) {
            return;
        }
        bump(session);
        meet(session);
    }

    private void race(Session session, float dt) {
        // looks a little ahead, and turns there as fast as it can
        s = Math.max(s, stroke.nearest(position, (int) s, (int) s + 5));
        boolean over = s >= stroke.getLast() - 1.5f && (stroke.isFinished() || rules.getWind().getPainting() != stroke);
        if (over || (int) s < stroke.getFirst() || stroke.getLeft(stroke.getFirst(), rules.getWind().getNow()) <= 0) {
            session.getSounds().pitch(Sounds.Id.JUMP, position, 1.8f);
            set(Mood.LOOSE);
            return;
        }
        stroke.place(stroke.advance(s, 3), want).subtractLocal(position).normalizeLocal();
        float speed = Math.min(SPEED, Math.max(velocity.length(), CIRCLE_SPEED) + 5 * dt);
        velocity.normalizeLocal();
        float between = FastMath.acos(FastMath.clamp(velocity.dot(want), -1, 1));
        velocity.cross(want, axis);
        if (axis.lengthSquared() > 1e-8f) {
            float rate = moodTime < 1 ? 5 : TURN * 1.6f;       // it may turn on the spot to get in
            turn.fromAngleNormalAxis(Math.min(between, rate * dt), axis.normalizeLocal());
            turn.mult(velocity, velocity);
        }
        velocity.multLocal(speed);
        stroke.place(s, want);
        if (moodTime > 1 && want.distance(position) > 3.2f) {
            set(Mood.LOOSE);                                   // the bend was too sharp
        }
    }

    /** Paper does not like walls. */
    private void bump(Session session) {
        CollisionWorld.Hit hit = session.getHit();
        if (session.getLevel().getWorld().sphere(position, SIZE, null, hit)) {
            position.addLocal(hit.normal.x * hit.distance, hit.normal.y * hit.distance, hit.normal.z * hit.distance);
            if (mood != Mood.CIRCLE && velocity.dot(hit.normal) < -3) {
                velocity.set(hit.normal).multLocal(4);
                crash(session);
            }
        }
    }

    private void meet(Session session) {
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        float dx = p.x - position.x;
        float dy = p.y + .5f - position.y;
        float dz = p.z - position.z;
        if (mood != Mood.CRASH && session.isPlaying() && dx * dx + dy * dy + dz * dz < 1.1f * 1.1f) {
            boolean above = player.getVelocity().y < -1 && dy > .5f && player.getMove() != Move.WINGS;
            if (above || player.isAttacking()) {
                if (above) {
                    player.bounce(true);                       // a kite is a fine trampoline
                }
                crash(session);
            } else if (player.hurt(position)) {
                set(Mood.LOOSE);
            }
        }
        for (KiteRider other : rules.getKites()) {
            if (other != this && !other.isBeaten() && !isBeaten() && (mood != Mood.CIRCLE || other.mood != Mood.CIRCLE)
                    && other.position.distance(position) < 1.8f) {
                other.crash(session);
                crash(session);
            }
        }
    }

    private void crash(Session session) {
        if (isBeaten()) {
            return;
        }
        set(Mood.CRASH);
        session.getSounds().pitch(Sounds.Id.BONK, position, 1.4f);
        session.getEffects().sparks(position, 16, 4, new ColorRGBA(1, .85f, .5f, 1));
        session.dropMangoes(position, 3);
        if (!beaten && group != null) {
            session.getQuests().advance(group, 0);
        }
        beaten = true;
    }

    /** True while it falls or is gone. */
    boolean isBeaten() {
        return mood == Mood.CRASH || mood == Mood.GONE;
    }

    boolean isRacing() {
        return mood == Mood.RACE;
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (isBeaten()) {
            return false;
        }
        crash(session);
        return true;
    }

    @Override
    public Vector3f getMiddle() {
        return position;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(before, position, alpha));
        if (mood == Mood.CRASH) {
            turn.fromAngles(9 * tpf, 5 * tpf, 3 * tpf);
            node.setLocalRotation(node.getLocalRotation().mult(turn));
            return;
        }
        if (velocity.lengthSquared() > .1f) {
            Vector3f nose = velocity.normalize();
            shown.lookAt(nose, Vector3f.UNIT_Y);
            Vector3f ahead = node.getLocalRotation().mult(Vector3f.UNIT_Z);
            float side = ahead.x * nose.z - ahead.z * nose.x;
            bank += (FastMath.clamp(tpf > 0 ? side / tpf * .35f : 0, -1, 1) - bank) * Math.min(1, 5 * tpf);
            turn.fromAngles(0, 0, bank);
            shown.multLocal(turn);
            Quaternion q = node.getLocalRotation().clone();
            q.slerp(shown, 1 - (float) Math.exp(-10 * tpf));
            node.setLocalRotation(q);
        }
    }
}
