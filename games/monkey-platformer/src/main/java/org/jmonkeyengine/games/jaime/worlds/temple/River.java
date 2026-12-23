package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.world.Water;

/**
 * A river in a round tunnel that closes to a ring. On its way it winds around the tunnel, over the walls and the ceiling.
 * A turtle carries whoever swims in it, and pearls lie along the way.
 *
 * <p>Marker "river" in the middle of the ring: "ring" and "tube", the radii of the tunnel, "depth", "start" and "sweep",
 * angles around the ring from +Z towards +X, "turns" around the tunnel, "speed", and "need", the pearls that complete the
 * "group". Marker "pearl": "share" of the way, and "side", an angle across the river.
 */
final class River extends Entity implements Water {

    /** Half of its width, as an angle in the tunnel. */
    static final float HALF = .95f;
    private static final float EDGE = .2f;

    private final Vector3f middle;
    private final float ring;
    private final float tube;
    private final float depth;
    private final float start;
    private final float sweep;
    private final float turns;
    private final float speed;
    private final int need;
    private final String group;
    private final List<Pearl> pearls = new ArrayList<>();
    private final Turtle turtle;
    private final Vector3f out = new Vector3f();
    private int found;
    private boolean ridden;

    // where the last point was that somebody asked for
    private float share;
    private float angle;
    private float reach;

    River(Session session, Level.Marker m) {
        middle = m.position().clone();
        ring = m.number("ring", 40);
        tube = m.number("tube", 5);
        depth = m.number("depth", 1.6f);
        start = m.number("start", 0);
        sweep = m.number("sweep", 6);
        turns = m.number("turns", 2);
        speed = m.number("speed", 11);
        need = (int) m.number("need", 20);
        group = m.text("group", "river");
        session.getQuests().add(group, false);
        WaterShape.river(session, middle, ring, tube, depth, new Vector3f(start, sweep, turns))
                .light(new Vector3f(.05f, .30f, .36f), 0).setRoughness(.35f);
        session.getSounds().loop("river", middle.add(ring * FastMath.sin(start), 0, ring * FastMath.cos(start)), .5f, 14);
        turtle = new Turtle(session, this);
        session.add(turtle);
        session.getLevel().getWaters().add(this);
    }

    void add(Pearl pearl) {
        pearls.add(pearl);
    }

    /** Finds the share of the way, the angle in the tunnel (0 is down) and the distance to its axis. */
    private void locate(Vector3f p) {
        float dx = p.x - middle.x;
        float dz = p.z - middle.z;
        float around = (FastMath.atan2(dx, dz) - start) / sweep;
        float full = FastMath.TWO_PI / Math.abs(sweep);
        while (around < -.5f * (full - 1)) {
            around += full;
        }
        while (around > 1 + .5f * (full - 1)) {
            around -= full;
        }
        share = around;
        float side = FastMath.sqrt(dx * dx + dz * dz) - ring;
        float up = p.y - middle.y;
        reach = FastMath.sqrt(side * side + up * up);
        angle = FastMath.normalize(FastMath.atan2(side, -up) - bed(share), -FastMath.PI, FastMath.PI);
    }

    /** The angle in the tunnel where the middle of the river lies. It starts and ends on the floor. */
    private float bed(float s) {
        return turns * FastMath.TWO_PI * smooth(FastMath.clamp(s, 0, 1));
    }

    private static float smooth(float s) {
        // straight for a moment at both ends, and an even turn in between
        float t = FastMath.clamp((s - .06f) / .88f, 0, 1);
        return t < .1f ? t * t * 5 / .9f : t > .9f ? 1 - (1 - t) * (1 - t) * 5 / .9f : (t - .05f) / .9f;
    }

    /** A place in the tunnel. */
    Vector3f at(float s, float side, float distance, Vector3f store) {
        float a = start + sweep * s;
        float b = bed(s) + side;
        float r = ring + FastMath.sin(b) * distance;
        return store.set(middle.x + FastMath.sin(a) * r, middle.y - FastMath.cos(b) * distance, middle.z + FastMath.cos(a) * r);
    }

    float getTube() {
        return tube;
    }

    float getWaterDepth() {
        return depth;
    }

    @Override
    public void step(Session session, float dt) {
        boolean now = session.getPlayer().getWater() == this;
        if (now && !ridden) {
            found = 0;
            pearls.forEach(Pearl::appear);
        }
        ridden = now;
        if (now) {
            Vector3f p = session.getPlayer().getPosition().add(0, org.jmonkeyengine.games.jaime.player.PlayerBody.MIDDLE, 0);
            for (Pearl pearl : pearls) {
                if (pearl.take(p)) {
                    found++;
                    session.getSounds().pitch(Sounds.Id.MANGO, p, (float) Math.pow(2, found / 12.0));
                    session.getEffects().sparks(p, 5, 2, new com.jme3.math.ColorRGBA(.8f, .95f, 1, 1));
                    if (found == need && !session.getQuests().isComplete(group)) {
                        session.getQuests().advance(group, 0);
                    }
                }
            }
        }
    }

    /** How to hold the stick to get the next pearl, for a script. */
    float steerToPearl(Vector3f p) {
        float s = shareOf(p);
        float side = angleOf(p);
        Pearl next = pearls.stream().filter(q -> q.getShare() > s).min((a, b) -> Float.compare(a.getShare(), b.getShare())).orElse(null);
        return next == null ? 0 : FastMath.clamp((next.getSide() - side) * tube * 1.5f, -1, 1);
    }

    boolean isRidden() {
        return ridden;
    }

    int getFound() {
        return found;
    }

    int getNeed() {
        return need;
    }

    @Override
    public boolean contains(Vector3f p) {
        locate(p);
        return share > 0 && share < 1 && Math.abs(angle) < HALF && reach < tube + .6f && reach > tube - depth;
    }

    @Override
    public Vector3f getOut(Vector3f p) {
        locate(p);
        float a = start + sweep * share;
        float b = bed(share) + angle;
        float side = -FastMath.sin(b);
        return out.set(FastMath.sin(a) * side, FastMath.cos(b), FastMath.cos(a) * side);
    }

    @Override
    public float getDepth(Vector3f p) {
        locate(p);
        return reach - (tube - depth);
    }

    @Override
    public float getThickness() {
        return depth;
    }

    @Override
    public void hold(Vector3f p) {
        locate(p);
        if (Math.abs(angle) > HALF - EDGE) {
            at(share, FastMath.clamp(angle, -HALF + EDGE, HALF - EDGE), reach, p);
        }
    }

    @Override
    public void getFlow(Vector3f p, Vector3f store) {
        locate(p);
        float ds = speed * Session.STEP / (ring * Math.abs(sweep));
        float r = reach;
        at(share + ds, angle, r, store).subtractLocal(p).divideLocal(Session.STEP);
    }

    @Override
    public boolean isRushing() {
        return false;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        // the filter draws it
    }

    /** Places something on the river, with its back out of the water. */
    void align(com.jme3.scene.Spatial thing, float s, float side, float distance) {
        Vector3f here = at(s, side, distance, new Vector3f());
        Vector3f ahead = at(s + .002f, side, distance, new Vector3f()).subtractLocal(here);
        thing.setLocalTranslation(here);
        thing.setLocalRotation(new Quaternion().lookAt(ahead, getOut(here).clone()));
    }

    float shareOf(Vector3f p) {
        locate(p);
        return share;
    }

    float angleOf(Vector3f p) {
        locate(p);
        return angle;
    }
}
