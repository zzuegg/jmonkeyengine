package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;

/** The feet of a creature: walks over the ground, along walls, and never off an edge. */
public final class Walker {

    private static final Vector3f DOWN = new Vector3f(0, -1, 0);

    public final Vector3f position;
    public final Vector3f previous = new Vector3f();
    public float facing;
    public float fall;
    private final float size;
    private final float scale;
    private boolean stopped;

    public Walker(Vector3f at, float size) {
        this(at, size, 1);
    }

    /** @param scale less than 1 for something that also fits below low ceilings */
    public Walker(Vector3f at, float size, float scale) {
        this.scale = scale;
        position = at.clone();
        previous.set(at);
        this.size = size;
    }

    /** Turns towards a direction. Returns how far it still is, in radians. */
    public float turn(float x, float z, float rate, float dt) {
        float diff = FastMath.normalize(FastMath.atan2(x, z) - facing, -FastMath.PI, FastMath.PI);
        facing += FastMath.clamp(diff, -rate * dt, rate * dt);
        return Math.abs(diff);
    }

    public void walk(Session session, float speed, float dt) {
        previous.set(position);
        stopped = false;
        CollisionWorld world = session.getLevel().getWorld();
        CollisionWorld.Hit hit = session.getHit();
        fall -= 24 * dt;
        position.addLocal(FastMath.sin(facing) * speed * dt, fall * dt, FastMath.cos(facing) * speed * dt);
        if (world.sphere(position.add(0, size + .3f * scale, 0), size, n -> n.y < .6f && n.y > -.5f, hit)) {
            position.addLocal(hit.normal.x * hit.distance, 0, hit.normal.z * hit.distance);
            stopped = true;
        }
        if (world.ray(position.add(0, .7f * scale, 0), DOWN, (fall > 0 ? .7f : 1.1f) * scale, hit) && hit.normal.y > .6f) {
            position.y += .7f * scale - hit.distance;
            fall = 0;
        } else if (fall <= 0 && fall > -3) {
            position.set(previous);
            fall = 0;
            stopped = true;
        }
    }

    /** True if a wall or an edge was in the way of the last step. */
    public boolean isStopped() {
        return stopped;
    }

    public boolean isOnGround() {
        return fall == 0;
    }
}
