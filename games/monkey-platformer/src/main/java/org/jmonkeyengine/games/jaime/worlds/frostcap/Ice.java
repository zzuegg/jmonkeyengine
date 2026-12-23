package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Ice that breaks below or in front of a big ball, or melts next to somebody warm.
 *
 * <p>Marker "ice" with the ice as its shape and the extra "collide" = false: "breaks" is the radius of the smallest ball
 * that breaks it (0 if none does), "melts" the seconds that it lasts next to a hot porcupine (0 if it does not melt),
 * and "group" the quest that advances when it is gone.
 */
final class Ice extends Entity {

    private static final ColorRGBA SPLINTERS = new ColorRGBA(.7f, .92f, 1, .95f);
    private static final float SPEED = 2.6f;                    // how fast a ball has to run into a wall of ice

    private final Spatial shape;
    private final CollisionMesh collision;
    private final Vector3f middle;
    private final Vector3f extent;
    private final float breaks;
    private final float melts;
    private final String group;
    private float left = 1;
    private float load;
    private float shake;

    Ice(Session session, FrostRules rules, Level.Marker m) {
        breaks = m.number("breaks", 1);
        melts = m.number("melts", 0);
        group = m.text("group", null);
        shape = m.node();
        shape.removeFromParent();
        node.setLocalTransform(shape.getWorldTransform());
        shape.setLocalTransform(com.jme3.math.Transform.IDENTITY);
        shape.setUserData("collide", true);
        node.attachChild(shape);
        node.updateGeometricState();
        Matrix4f toMesh = new Matrix4f();
        toMesh.setTranslation(m.position().negate());
        collision = CollisionMesh.of(node, toMesh);
        collision.moveTo(m.position(), Quaternion.IDENTITY, 0);
        session.getLevel().getWorld().add(collision);
        rules.addBuilt(collision);
        middle = collision.getBounds().getCenter().add(m.position());
        extent = collision.getBounds().getExtent(null);
        if (group != null) {
            session.getQuests().add(group, false);
        }
    }

    boolean is(CollisionMesh mesh) {
        return mesh == collision;
    }

    boolean isGone() {
        return isRemoved();
    }

    @Override
    public Vector3f getMiddle() {
        return middle;
    }

    /** Returns true if the ball breaks it. */
    boolean bump(Session session, Snowball ball, Vector3f normal, float speed) {
        boolean below = normal.y > .6f;
        if (breaks <= 0 || !below && speed < SPEED && !ball.isPushed() && !ball.isRidden()) {
            return false;
        }
        if (ball.getRadius() < breaks) {
            if (speed > SPEED) {
                shake = Math.max(shake, .5f);
                session.getSounds().pitch(Sounds.Id.BONK, ball.getPosition(), 1.7f);
            }
            return false;
        }
        boolean fast = !below && speed >= SPEED;
        if (!fast && load < .4f) {                              // it cracks first, so that he sees what happens
            if (load == 0) {
                session.getSounds().pitch(Sounds.Id.BONK, ball.getPosition(), 1.9f);
            }
            load += Session.STEP * 2;
            shake = 1;
            return false;
        }
        shatter(session, ball.getVelocity());
        ball.getVelocity().multLocal(.85f);
        return true;
    }

    /** Somebody hot is near. */
    void warm(Session session, float dt) {
        if (melts > 0 && !isRemoved()) {
            left -= dt / melts;
            if (session.random(dt * 14)) {
                session.getEffects().dust(middle.add((session.random() - .5f) * extent.x * 2, 0, (session.random() - .5f) * extent.z * 2),
                        1, 1.5f, new ColorRGBA(1, 1, 1, .5f));
            }
            if (left <= 0) {
                shatter(session, Vector3f.ZERO);
            }
        }
    }

    /** How far away its surface is. */
    float distance(Vector3f p) {
        float dx = Math.max(0, Math.abs(p.x - middle.x) - extent.x);
        float dy = Math.max(0, Math.abs(p.y - middle.y) - extent.y);
        float dz = Math.max(0, Math.abs(p.z - middle.z) - extent.z);
        return FastMath.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private void shatter(Session session, Vector3f push) {
        session.getLevel().getWorld().remove(collision);
        session.getSounds().pitch(Sounds.Id.POUND_HIT, middle, 1.8f);
        session.getSounds().pitch(Sounds.Id.CHIME, middle, .7f);
        for (int i = 0; i < 10; i++) {
            Vector3f at = middle.add((session.random() * 2 - 1) * extent.x, (session.random() * 2 - 1) * extent.y,
                    (session.random() * 2 - 1) * extent.z);
            session.getEffects().dust(at, 4, 2.5f, SPLINTERS);
        }
        session.add(new Shards(session.getAssets(), middle, extent, push));
        if (group != null) {
            session.getQuests().advance(group, 0);
        }
        remove();
    }

    @Override
    public void step(Session session, float dt) {
        load = Math.max(0, load - dt);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        shake *= (float) Math.exp(-6 * tpf);
        float s = .03f * shake * FastMath.sin(session.getTime() * 70);
        shape.setLocalTranslation(s, 0, s);
        shape.setLocalScale(1, .25f + .75f * Math.max(0, left), 1);
    }
}
