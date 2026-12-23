package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Walker;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A storm goat. It butts Jaime off the mountain, which hurts only his pride. A gust turns it around, and then it runs with
 * the wind until something stops it, such as an old gate. Marker "goat": "radius" in which it cares.
 */
final class Goat extends Entity {

    private enum Mood { GRAZE, PAW, CHARGE, BLOWN, DIZZY, FALL }

    private static final float REACH = 3;
    private static final float WALK = 1.3f;
    private static final float CHARGE_SPEED = 10.5f;
    private static final float BLOWN_SPEED = 12;
    private static final ColorRGBA DUST = new ColorRGBA(.9f, .9f, .95f, .8f);

    private final MonasteryRules rules;
    private final Vector3f home;
    private final float radius;
    private final Walker walker;
    private final Node model;
    private final Spatial head;
    private final Spatial[] legs = new Spatial[4];
    private final Wind.Flow flow = new Wind.Flow();
    private final Vector3f middle = new Vector3f();
    private final Vector3f drop = new Vector3f();
    private final Quaternion q = new Quaternion();
    private Mood mood = Mood.GRAZE;
    private float moodTime;
    private float rest;
    private float stride;
    private float wander;

    Goat(Session session, MonasteryRules rules, Level.Marker marker) {
        this.rules = rules;
        home = marker.position().clone();
        radius = marker.number("radius", 11);
        walker = new Walker(home, .45f);
        walker.facing = marker.yaw();
        wander = walker.facing;
        model = Looks.model(session, "Goat");
        node.attachChild(model);
        head = model.getChild("Head");
        for (int i = 0; i < legs.length; i++) {
            legs[i] = model.getChild("Leg" + i);
        }
        node.setLocalTranslation(home);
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
        Vector3f p = player.getPosition();
        Vector3f at = walker.position;
        float dx = p.x - at.x;
        float dy = p.y - at.y;
        float dz = p.z - at.z;
        float distance = FastMath.sqrt(dx * dx + dz * dz);
        float homeX = home.x - at.x;
        float homeZ = home.z - at.z;
        float fromHome = FastMath.sqrt(homeX * homeX + homeZ * homeZ);
        float speed = 0;
        switch (mood) {
            case GRAZE -> {
                float cycle = moodTime % 6;
                if (fromHome > radius * .6f) {
                    wander = FastMath.atan2(homeX, homeZ);
                } else if (cycle < dt || walker.isStopped()) {
                    wander = session.random() * FastMath.TWO_PI;
                }
                if (cycle > 3) {
                    walker.turn(FastMath.sin(wander), FastMath.cos(wander), 2.5f, dt);
                    speed = WALK;
                }
                boolean sees = distance < radius && Math.abs(dy) < 1.8f && player.isGrounded() && session.isPlaying();
                if (sees && rest <= 0 && fromHome < radius * 1.5f) {
                    session.getSounds().play(Sounds.Id.BLEAT, at);
                    set(Mood.PAW);
                }
            }
            case PAW -> {
                walker.turn(dx, dz, 5, dt);
                if (moodTime > .75f) {
                    set(Mood.CHARGE);
                }
            }
            case CHARGE -> {
                speed = CHARGE_SPEED;
                walker.turn(dx, dz, .9f, dt);
                if (moodTime > 1.7f || walker.isStopped() && moodTime > .1f) {
                    rest = 1.4f;
                    set(Mood.GRAZE);
                }
                butt(session, player, distance, dy);
            }
            case BLOWN -> {
                speed = BLOWN_SPEED;
                if (rules.getWind().find(middle.set(at).addLocal(0, .7f, 0), REACH, .2f, flow)) {
                    walker.turn(flow.direction.x, flow.direction.z, 7, dt);
                }
                Gate gate = rules.findGate(middle.set(at).addLocal(0, .7f, 0), 1.9f);
                if (gate != null) {
                    gate.smash(session);
                    rest = 3;
                    set(Mood.DIZZY);
                } else if (moodTime > .3f && walker.isStopped()) {
                    // over the edge, or against a wall
                    boolean edge = !session.getLevel().getWorld().ray(middle, walkway(), 1.6f, session.getHit());
                    rest = 2;
                    drop.set(walkway()).multLocal(BLOWN_SPEED * .6f).setY(5);
                    set(edge ? Mood.FALL : Mood.DIZZY);
                } else if (moodTime > 2.6f) {
                    rest = 1;
                    set(Mood.GRAZE);
                }
            }
            case DIZZY -> {
                if (moodTime > 2.2f) {
                    set(Mood.GRAZE);
                }
            }
            case FALL -> {
                walker.previous.set(at);
                drop.y -= 18 * dt;
                at.addLocal(drop.x * dt, drop.y * dt, drop.z * dt);
                if (moodTime > 3.5f) {
                    session.getEffects().dust(home, 16, 1.6f, DUST);
                    at.set(home);
                    walker.previous.set(home);
                    walker.fall = 0;
                    set(Mood.GRAZE);
                }
                return;
            }
        }
        if (mood != Mood.BLOWN && mood != Mood.DIZZY && rules.getWind().find(middle.set(at).addLocal(0, .7f, 0), REACH, .2f, flow)) {
            session.getSounds().pitch(Sounds.Id.BLEAT, at, 1.35f);
            session.getEffects().dust(at, 8, 1.5f, DUST);
            set(Mood.BLOWN);
        }
        walker.walk(session, speed, dt);
        stride += speed * dt;
        if (speed > 5 && session.random() < .3f) {
            session.getEffects().dust(at, 1, .8f, DUST);
        }
        // its back is soft
        if (session.isPlaying() && player.getVelocity().y < -2 && distance < .8f && dy > .7f && dy < 1.5f) {
            player.bounce(true);
            session.getSounds().pitch(Sounds.Id.BONK, at, 1.2f);
            rest = 2;
            set(Mood.DIZZY);
        }
    }

    private Vector3f walkway() {
        return new Vector3f(FastMath.sin(walker.facing), 0, FastMath.cos(walker.facing));
    }

    private void butt(Session session, PlayerBody player, float distance, float dy) {
        if (distance < 1.1f && Math.abs(dy) < 1.1f && session.isPlaying()) {
            Vector3f push = walkway().multLocal(11);
            push.y = 8.5f;
            player.throwAt(push);
            session.getSounds().pitch(Sounds.Id.BONK, walker.position, .7f);
            session.getEffects().sparks(player.getPosition().add(0, .6f, 0), 10, 3, new ColorRGBA(1, .9f, .5f, 1));
            rest = 2.5f;
            set(Mood.GRAZE);
        }
    }

    boolean isBlown() {
        return mood == Mood.BLOWN;
    }

    @Override
    public Vector3f getMiddle() {
        return walker.position;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(walker.previous, walker.position, alpha));
        node.setLocalRotation(q.fromAngleAxis(walker.facing, Vector3f.UNIT_Y));
        float pitch = switch (mood) {
            case PAW -> .18f + .05f * FastMath.sin(moodTime * 26);
            case CHARGE, BLOWN -> .12f * FastMath.sin(stride * 1.6f);
            case DIZZY -> .08f * FastMath.sin(moodTime * 8);
            case FALL -> moodTime * 5;
            case GRAZE -> .03f * FastMath.sin(stride * 4);
        };
        float hop = mood == Mood.CHARGE || mood == Mood.BLOWN ? .16f * Math.abs(FastMath.sin(stride * .8f)) : 0;
        model.setLocalRotation(new Quaternion().fromAngles(pitch, 0, mood == Mood.DIZZY ? .1f * FastMath.cos(moodTime * 8) : 0));
        model.setLocalTranslation(0, hop, 0);
        boolean runs = mood == Mood.CHARGE || mood == Mood.BLOWN;
        float reach = runs ? .85f : mood == Mood.GRAZE ? .32f : .05f;
        for (int i = 0; i < legs.length; i++) {
            // a gallop moves the front and the hind legs in pairs, a walk crosses them
            float phase = runs ? i / 2 * 2.2f + i % 2 * .5f : (i == 0 || i == 3 ? 0 : FastMath.PI);
            legs[i].setLocalRotation(q.fromAngles(reach * FastMath.sin(stride * (runs ? 1.6f : 5) + phase), 0, 0));
        }
        float nod = switch (mood) {
            case PAW, CHARGE, BLOWN -> .55f;
            case DIZZY -> .25f * FastMath.sin(moodTime * 8);
            default -> .22f + .22f * FastMath.sin(moodTime * .9f);
        };
        head.setLocalRotation(q.fromAngles(nod, 0, 0));
    }
}
