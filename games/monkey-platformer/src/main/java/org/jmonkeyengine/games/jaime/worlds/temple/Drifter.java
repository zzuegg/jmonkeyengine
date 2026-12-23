package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;

/** Something that floats: it rises to the surface of the water it is in, follows its current, and falls when it has none. */
abstract class Drifter extends Entity {

    private static final Vector3f DOWN = new Vector3f(0, -1, 0);

    protected final Vector3f position;
    protected final Vector3f velocity = new Vector3f();
    private final Vector3f previous;
    private final float radius;
    /** How deep it likes to float. */
    private final float draft;
    /** True if the water takes it along when it turns; otherwise it stays behind and falls. */
    private final boolean travels;
    protected Pool pool;
    private Pool.Path path;
    protected boolean onGround;

    Drifter(Vector3f at, float radius, float draft, boolean travels) {
        position = at.clone();
        previous = at.clone();
        this.radius = radius;
        this.draft = draft;
        this.travels = travels;
    }

    /** @param wish where it wants to swim, in m/s; may be null */
    protected void drift(Session session, Vector3f wish, float dt) {
        previous.set(position);
        if (pool != null && pool.isRushing() && travels) {
            if (path == null) {
                path = pool.new Path(position);
            }
            path.at(pool.getProgress(), position);
            velocity.set(position).subtractLocal(previous).divideLocal(dt).multLocal(.2f);
            return;
        }
        path = null;
        pool = ((TempleRules) session.getRules()).findPool(position);
        if (pool != null) {
            onGround = false;
            Vector3f want = new Vector3f();
            pool.getFlow(position, want);
            if (wish != null) {
                want.addLocal(wish);
            }
            Vector3f out = pool.getOut(position);
            float rise = Math.max(-2, Math.min(3, (pool.getDepth(position) - draft) * 3));
            want.addLocal(out.x * rise, out.y * rise, out.z * rise);
            velocity.interpolateLocal(want, Math.min(1, 3 * dt));
        } else {
            velocity.y = onGround ? 0 : Math.max(-20, velocity.y - 24 * dt);
            velocity.x *= 1 - 2 * dt;
            velocity.z *= 1 - 2 * dt;
        }
        position.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
        CollisionWorld world = session.getLevel().getWorld();
        CollisionWorld.Hit hit = session.getHit();
        if (pool != null) {
            pool.hold(position);
        }
        if (world.sphere(position, radius, null, hit)) {
            position.addLocal(hit.normal.x * hit.distance, hit.normal.y * hit.distance, hit.normal.z * hit.distance);
            float into = velocity.dot(hit.normal);
            if (into < 0) {
                velocity.addLocal(hit.normal.x * -into, hit.normal.y * -into, hit.normal.z * -into);
            }
        }
        onGround = pool == null && world.ray(position, DOWN, radius + .06f, hit);
    }

    Vector3f getPosition() {
        return position;
    }

    protected Vector3f shown(float alpha) {
        return new Vector3f().interpolateLocal(previous, position, alpha);
    }

    @Override
    public Vector3f getMiddle() {
        return position;
    }
}
