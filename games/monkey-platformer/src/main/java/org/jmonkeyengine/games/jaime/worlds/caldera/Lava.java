package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A lake of lava. It throws Jaime back to where he last stood, but on the beats of its pattern, usually the fourth,
 * it grows a crust that carries him.
 *
 * <p>Marker "lava": half sizes "x" and "z", "pattern" (default "0001", "0" never cools). With "rise" it climbs that
 * many metres, "speed" metres per second, once Jaime is "head" metres above it, and sinks when he burns or leaves.
 */
final class Lava extends Entity implements Beating {

    /** The crust comes a little early and goes a little late, as a share of the beat. */
    private static final float GRACE = .12f;

    private final Vector3f at;
    private final float halfX;
    private final float halfZ;
    private final Pattern pattern;
    private final float rise;
    private final float speed;
    private final float head;
    private final CollisionMesh collision;
    private final Geometry surface;
    private float height;
    private float before;
    private boolean rising;
    private boolean solid;
    private float crust;

    Lava(Session session, Level.Marker marker) {
        at = marker.position().clone();
        halfX = marker.number("x", 5);
        halfZ = marker.number("z", 5);
        pattern = new Pattern(marker.text("pattern", "0001"));
        rise = marker.number("rise", 0);
        speed = marker.number("speed", 1.7f);
        head = marker.number("head", 2);
        collision = new CollisionMesh(new float[] {-halfX, 0, -halfZ, -halfX, 0, halfZ, halfX, 0, halfZ,
            -halfX, 0, -halfZ, halfX, 0, halfZ, halfX, 0, -halfZ});
        collision.moveTo(at, Quaternion.IDENTITY, 0);
        collision.setEnabled(false);
        session.getLevel().getWorld().add(collision);
        surface = LavaSurface.create(session.getAssets(), halfX, halfZ);
        node.attachChild(surface);
        node.setLocalTranslation(at);
    }

    @Override
    public void beat(Session session, Heart heart) {
        int beat = heart.getBeat();
        float phase = heart.getPhase();
        boolean on = pattern.at(beat) > 0;
        boolean next = pattern.at(beat + 1) > 0;
        solid = on || next && phase > 1 - GRACE || pattern.at(beat - 1) > 0 && phase < GRACE;
        // the plates drift together during the beat before, and crack during the last third
        crust = on ? next ? 1 : 1 - .35f * Math.max(0, phase * 3 - 2) : next ? .1f + .75f * phase * phase
                : pattern.at(beat - 1) > 0 ? .65f * Math.max(0, 1 - phase * 3) : 0;
        crust = Math.max(crust, on || next ? 0 : .1f);
        before = height;
        if (rise > 0) {
            moveTide(session);
        }
        collision.setEnabled(solid || session.getPlayer().getHealth() <= 0);
        collision.moveTo(at.add(0, height, 0), Quaternion.IDENTITY, Session.STEP);
    }

    private void moveTide(Session session) {
        Vector3f p = session.getPlayer().getPosition();
        boolean inside = isAbove(p) && p.y > at.y + height - 1 && p.y < at.y + rise + 4;
        if (!inside) {
            rising = false;
        } else if (p.y > at.y + head && height < 1) {
            rising = true;
        }
        height = rising ? Math.min(rise, height + speed * Session.STEP) : Math.max(0, height - 8 * Session.STEP);
    }

    private boolean isAbove(Vector3f p) {
        return Math.abs(p.x - at.x) < halfX && Math.abs(p.z - at.z) < halfZ;
    }

    /** True if the feet are on the crust, or in the lava. */
    boolean carries(Vector3f p) {
        return isAbove(p) && Math.abs(p.y - at.y - height) < .15f;
    }

    CollisionMesh getCollision() {
        return collision;
    }

    @Override
    public void step(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        float depth = at.y + height - p.y;
        if (solid || !isAbove(p) || depth < 0 || depth > 3 || !session.isPlaying()) {
            return;
        }
        rising = false;
        ((CalderaRules) session.getRules()).burn(session, at.y + height);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(at.x, at.y + before + (height - before) * alpha, at.z);
        LavaSurface.show(surface, crust, ((CalderaRules) session.getRules()).getHeart().getSwell());
    }
}
