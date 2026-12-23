package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.world.Water;

/**
 * The water of one hall. It lies against one face of the hall, and a gong turns it to another one. What is in the water
 * goes along with it.
 *
 * <p>Marker "pool" in the middle of the hall: "pool", its name, the size of the hall "x", "y", "z", the "depth" of the water, the
 * "side" where it starts, and a current for a side, such as "flow_up" = "1.2 0 0".
 * "tint" is the light in the water, and "sky" is 1 if the hall has no roof.
 */
final class Pool extends Entity implements Water {

    /** How long the water needs to turn, in seconds. */
    static final float TURN = 1.1f;
    /** How long it trembles before that, as a warning. */
    static final float WARNING = .8f;
    private static final float EDGE = .3f;

    private final String name;
    private final Vector3f min;
    private final Vector3f max;
    private final float depth;
    private final Vector3f[] flows = new Vector3f[Side.values().length];
    private final PoolView view;
    private Side side;
    private Side before;
    private float time = TURN;
    private Side next;
    private float warning;
    private Path rider;
    private final Vector3f tmp = new Vector3f();

    Pool(Session session, Level.Marker m) {
        name = m.text("pool", "pool");
        Vector3f half = new Vector3f(m.number("x", 10), m.number("y", 6), m.number("z", 10)).multLocal(.5f);
        min = m.position().subtract(half);
        max = m.position().add(half);
        depth = m.number("depth", 1.6f);
        side = Side.of(m.text("side", "down"));
        before = side;
        for (Side s : Side.values()) {
            String[] flow = m.text("flow_" + s.name().toLowerCase(java.util.Locale.ROOT), "0 0 0").split(" ");
            flows[s.ordinal()] = new Vector3f(Float.parseFloat(flow[0]), Float.parseFloat(flow[1]), Float.parseFloat(flow[2]));
        }
        String[] tint = m.text("tint", "0.05 0.42 0.44").split(" ");
        view = new PoolView(session, this, new Vector3f(Float.parseFloat(tint[0]), Float.parseFloat(tint[1]),
                Float.parseFloat(tint[2])), m.number("sky", 0));
        session.getLevel().getWaters().add(this);
    }

    /** The way of something that the water carries from one face to another. */
    final class Path {
        private final Vector3f from;
        private final Vector3f to;
        private final Vector3f bend;

        Path(Vector3f start) {
            from = start.clone();
            to = turned(start);
            bend = min.add(max).multLocal(.5f).subtractLocal(from.add(to).multLocal(.5f)).multLocal(.25f);
        }

        /** Where it is after a share of the turn. */
        Vector3f at(float share, Vector3f store) {
            float t = FastMath.clamp(share, 0, 1);
            float eased = t * t * (3 - 2 * t);
            store.interpolateLocal(from, to, eased);
            float b = FastMath.sin(t * FastMath.PI);
            return store.addLocal(bend.x * b, bend.y * b, bend.z * b);
        }
    }

    /** Where a point of the water ends up: it keeps its distance to the bed, and turns around the edge between the faces. */
    private Vector3f turned(Vector3f p) {
        Vector3f q = p.clone();
        float height = FastMath.clamp(distance(p, before), EDGE, depth);
        if (before.axis != side.axis) {
            float share = distance(p, side) / size(side.axis);
            put(q, before, share * size(before.axis));
        }
        put(q, side, height);
        hold(q);
        return q;
    }

    private float size(int axis) {
        return max.get(axis) - min.get(axis);
    }

    private float distance(Vector3f p, Side s) {
        return s.far ? max.get(s.axis) - p.get(s.axis) : p.get(s.axis) - min.get(s.axis);
    }

    private void put(Vector3f p, Side s, float distance) {
        p.set(s.axis, s.far ? max.get(s.axis) - distance : min.get(s.axis) + distance);
    }

    /** Sends the water to another face, after a warning. Returns false while it is busy. */
    boolean turn(Session session, Side to, float delay) {
        if (time < TURN || next != null || to == side) {
            return false;
        }
        next = to;
        warning = Math.max(WARNING, delay);
        session.getSounds().pitch(Sounds.Id.SPLASH, session.getPlayer().getPosition(), .4f);
        return true;
    }

    private void leave(Session session) {
        before = side;
        side = next;
        next = null;
        time = 0;
        PlayerBody player = session.getPlayer();
        rider = player.getWater() == this ? new Path(player.getPosition().add(0, PlayerBody.MIDDLE, 0)) : null;
        session.getSounds().pitch(Sounds.Id.SPLASH, player.getPosition(), .55f);
    }

    /** Before anything that swims in it moves. */
    void run(Session session, float dt) {
        time = Math.min(TURN, time + dt);
        if (next != null) {
            warning -= dt;
            if (warning <= 0) {
                leave(session);
            }
        }
    }

    @Override
    public void step(Session session, float dt) {
        // see run()
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        view.show(session, tpf);
    }

    @Override
    public boolean contains(Vector3f p) {
        if (isRushing()) {
            // only for who was in the water when it began to turn; anybody else gets wet when it has settled
            return rider != null && rider.at(getProgress(), tmp).distanceSquared(p) < 6.25f;
        }
        return distance(p, side) <= depth && inside(p, -.05f);
    }

    private boolean inside(Vector3f p, float margin) {
        return p.x > min.x + margin && p.x < max.x - margin && p.y > min.y + margin && p.y < max.y - margin
                && p.z > min.z + margin && p.z < max.z - margin;
    }

    @Override
    public Vector3f getOut(Vector3f p) {
        return side.out;
    }

    @Override
    public float getDepth(Vector3f p) {
        return depth - distance(p, side);
    }

    @Override
    public float getThickness() {
        return depth;
    }

    @Override
    public void hold(Vector3f p) {
        for (int i = 0; i < 3; i++) {
            if (i != side.axis) {
                p.set(i, FastMath.clamp(p.get(i), min.get(i) + EDGE, max.get(i) - EDGE));
            }
        }
    }

    @Override
    public void getFlow(Vector3f p, Vector3f store) {
        if (isRushing() && rider != null) {
            rider.at((time + Session.STEP) / TURN, store).subtractLocal(p).divideLocal(Session.STEP);
            float speed = store.length();
            if (speed > 40) {
                store.multLocal(40 / speed);
            }
        } else {
            store.set(flows[side.ordinal()]);
        }
    }

    @Override
    public boolean isRushing() {
        return time < TURN;
    }

    /** True in the moment before it turns. */
    boolean isTrembling() {
        return next != null;
    }

    /** From 0 to 1 while the water turns. */
    float getProgress() {
        return time / TURN;
    }

    /** The box that the water fills against a face, for a share of its depth. */
    void box(Side s, float share, Vector3f low, Vector3f high) {
        low.set(min);
        high.set(max);
        if (s.far) {
            low.set(s.axis, max.get(s.axis) - depth * share);
        } else {
            high.set(s.axis, min.get(s.axis) + depth * share);
        }
    }

    String getName() {
        return name;
    }

    Side getSide() {
        return side;
    }

    /** Where the water comes from while it turns. */
    Side getBefore() {
        return before;
    }
}
