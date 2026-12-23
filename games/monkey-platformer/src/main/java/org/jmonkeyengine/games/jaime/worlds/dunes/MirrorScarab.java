package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A beetle with a mirror on its back. It throws sunlight at Jaime, and where the light falls there is no shadow to stand
 * on. Its shell is too hard to hurt; in the shade it falls asleep and can be tipped over.
 */
final class MirrorScarab extends Entity {

    private static final float SIGHT = 15;
    private static final float BEAM = 11;
    private static final float START = 1.2f;
    private static final float HALF_WIDTH = 1.05f;

    private final DunesRules rules;
    private final Vector3f home;
    private final Vector3f way;
    private final Vector3f position;
    private final Vector3f previous = new Vector3f();
    private float facing;
    private float shownFacing;
    private float walked;
    private boolean back;
    private boolean shining;
    private boolean moved = true;
    private float drowsy;
    private float tipped = -1;
    private final Node model;
    private final Spatial beam;
    private final Spatial[] legs = new Spatial[6];
    private final Spatial mirror;
    private float time;
    private final Quaternion q = new Quaternion();

    MirrorScarab(DunesRules rules, Session session, Level.Marker m) {
        this.rules = rules;
        home = m.position();
        way = new Vector3f(m.number("x", 0), 0, m.number("z", 0));
        position = home.clone();
        previous.set(home);
        facing = m.yaw();
        model = rules.getProps().load("MirrorScarab");
        beam = rules.getProps().beam(START, BEAM, HALF_WIDTH);
        for (int i = 0; i < legs.length; i++) {
            legs[i] = model.getChild("Leg" + i);
        }
        mirror = model.getChild("Mirror");
        node.attachChild(model);
        node.attachChild(beam);
    }

    @Override
    public void step(Session session, float dt) {
        previous.set(position);
        if (tipped >= 0) {
            tipped += dt;
            if (tipped > .9f) {
                session.getEffects().dust(position.add(0, .4f, 0), 14, 1.6f, Props.GOLD);
                session.dropMangoes(position.add(0, .5f, 0), 4);
                remove();
            }
            return;
        }
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        float dx = p.x - position.x;
        float dz = p.z - position.z;
        float distance = FastMath.sqrt(dx * dx + dz * dz);
        boolean lit = rules.isSunny(position.add(0, 1, 0));
        drowsy = FastMath.clamp(drowsy + (lit ? -dt : dt) * 2, 0, 1);
        boolean awake = drowsy < .5f;
        float before = facing;
        if (awake) {
            if (distance < SIGHT && Math.abs(p.y - position.y) < 4 && session.isPlaying()) {
                turn(dx, dz, 1.1f, dt);
            } else if (way.lengthSquared() > .1f) {
                patrol(dt);
            }
        }
        boolean shines = awake && lit;
        moved |= shines != shining || shines && (facing != before || !position.equals(previous));
        shining = shines;
        touch(session, player, p, distance, awake);
    }

    private void patrol(float dt) {
        Vector3f to = back ? home : home.add(way);
        float dx = to.x - position.x;
        float dz = to.z - position.z;
        if (dx * dx + dz * dz < .05f) {
            back = !back;
        } else if (turn(dx, dz, 1.6f, dt) < .2f) {
            position.addLocal(FastMath.sin(facing) * dt, 0, FastMath.cos(facing) * dt);
            walked += dt;
        }
    }

    private float turn(float x, float z, float rate, float dt) {
        float diff = FastMath.normalize(FastMath.atan2(x, z) - facing, -FastMath.PI, FastMath.PI);
        facing += FastMath.clamp(diff, -rate * dt, rate * dt);
        return Math.abs(diff);
    }

    private void touch(Session session, PlayerBody player, Vector3f p, float distance, boolean awake) {
        float up = p.y - position.y;
        if (!awake && player.isAttacking() && distance < 1.7f && Math.abs(up) < 1) {
            tip(session);
            return;
        }
        if (distance > 1.15f || up < -1 || up > 1.1f || !session.isPlaying()) {
            return;
        }
        boolean stomped = player.getVelocity().y < -1 && up > .4f;
        if (!awake && stomped) {
            tip(session);
        } else if (stomped) {
            session.getSounds().pitch(Sounds.Id.BONK, position, 1.6f);
        } else if (awake) {
            player.hurt(position);
        }
        if (stomped) {
            player.bounce(session.isJumpHeld());
        }
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (tipped < 0 && from.distance(position) < radius) {
            tip(session);
        }
    }

    private void tip(Session session) {
        tipped = 0;
        moved = true;
        shining = false;
        session.getSounds().play(Sounds.Id.BONK, position);
    }

    // --- light -----------------------------------------------------------------------------------------

    /** True once after its light changed. */
    boolean takeMoved() {
        boolean m = moved;
        moved = false;
        return m;
    }

    private Vector3f corner(float along, float across) {
        float sin = FastMath.sin(facing);
        float cos = FastMath.cos(facing);
        return new Vector3f(position.x + sin * along + cos * across, position.y, position.z + cos * along - sin * across);
    }

    /** Lights up a part of a lake or of a floor. */
    void addSpot(ShadowScreen s) {
        if (!shining || s.getNormal().y < .9f || Math.abs(s.height(position)) > 2.5f) {
            return;
        }
        Vector3f[] c = {corner(START, -HALF_WIDTH * .5f), corner(BEAM, -HALF_WIDTH), corner(BEAM, HALF_WIDTH), corner(START, HALF_WIDTH * .5f)};
        float[] xy = new float[8];
        for (int i = 0; i < 4; i++) {
            xy[i * 2] = s.x(c[i]);
            xy[i * 2 + 1] = s.y(c[i]);
        }
        Shape spot = Shape.hull(xy, 4, null);
        if (spot != null) {
            s.getSpots().add(spot);
        }
    }

    /** True if its light falls on a place. */
    boolean lights(Vector3f place) {
        float dx = place.x - position.x;
        float dz = place.z - position.z;
        float along = dx * FastMath.sin(facing) + dz * FastMath.cos(facing);
        float across = dx * FastMath.cos(facing) - dz * FastMath.sin(facing);
        return shining && Math.abs(place.y - position.y) < 2.5f && along > START && along < BEAM
                && Math.abs(across) < HALF_WIDTH * (.5f + .5f * (along - START) / (BEAM - START));
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(previous, position, alpha));
        shownFacing += FastMath.normalize(facing - shownFacing, -FastMath.PI, FastMath.PI) * (1 - (float) Math.exp(-25 * tpf));
        node.setLocalRotation(q.fromAngleAxis(shownFacing, Vector3f.UNIT_Y));
        beam.setCullHint(shining ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        float roll = tipped >= 0 ? Math.min(1, tipped / .35f) * FastMath.PI : FastMath.sin(walked * 9) * .03f;
        model.setLocalRotation(q.fromAngles(0, 0, roll));
        float hop = tipped >= 0 ? Math.max(0, FastMath.sin(Math.min(1, tipped / .45f) * FastMath.PI)) * 1.1f + Math.min(1, tipped / .35f) * .7f : 0;
        model.setLocalTranslation(0, hop - drowsy * .12f, 0);
        time += tpf;
        for (int i = 0; i < legs.length; i++) {
            // three legs on the ground at any time; on its back they all kick
            float phase = i % 2 == i / 2 % 2 ? 0 : FastMath.PI;
            float swing = tipped >= 0 ? FastMath.sin(time * 25 + i) * .6f : FastMath.sin(walked * 9 + phase) * .35f;
            legs[i].setLocalRotation(q.fromAngles(0, (i % 2 == 0 ? 0 : FastMath.PI) + swing, 0));
        }
        // the mirror stands up to catch the sun, and folds down while it sleeps
        mirror.setLocalRotation(q.fromAngles(FastMath.interpolateLinear(drowsy, -.65f, -1.45f), 0, 0));
    }
}
