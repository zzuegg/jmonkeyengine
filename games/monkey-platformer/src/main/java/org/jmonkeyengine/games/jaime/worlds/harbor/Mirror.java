package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Throws the light of the stand beside it across the town as a beam. Timber in the beam wakes up, and two beams together
 * light the lamp of the lighthouse. Jaime can turn it in eight steps.
 */
final class Mirror extends Entity {

    private static final float NEAR = 1.5f;
    private static final float WIDTH = 2.6f;
    private static final float EYE = 1.55f;
    private static final int STEPS = 8;
    private static final float SPREADS = 26;
    private static final ColorRGBA SHINE = new ColorRGBA(.60f, .34f, .13f, 1);

    private final LightField.Light beam;
    private final Vector3f at;
    private final String id;
    private final float longest;
    private final Spatial dish;
    private final Shaft shaft;
    private Stand stand;
    private Lighthouse lamp;
    private int turn;
    private float heading;
    private boolean hits;

    Mirror(Session session, Level.Marker marker, HarborRules rules) {
        at = marker.position().clone();
        id = marker.text("id", "mirror");
        longest = marker.number("reach", 30);
        String saved = session.getProgress().getNotes().get(id);
        turn = saved == null ? (int) marker.number("turn", 0) : Integer.parseInt(saved);
        heading = turn * FastMath.TWO_PI / STEPS;
        beam = rules.getField().add(at.add(0, EYE, 0), 0);
        dish = ((Node) marker.node()).getChild("Dish");
        shaft = new Shaft(session.getAssets(), .55f, 1.6f);
        node.attachChild(shaft.getGeometry());
    }

    /** Finds the stand that it belongs to. */
    void connect(List<Stand> stands, Lighthouse lighthouse) {
        stand = stands.stream().filter(s -> id.equals(s.id)).findFirst().orElseThrow();
        lamp = lighthouse;
    }

    /** True while its beam hits the lamp of the lighthouse. */
    boolean isHitting() {
        return hits;
    }

    private boolean aims() {
        if (lamp == null) {
            return false;
        }
        Vector3f to = lamp.getPosition().subtract(at);
        float off = FastMath.normalize(FastMath.atan2(to.x, to.z) - heading, -FastMath.PI, FastMath.PI);
        return Math.abs(off) < .06f && Math.sqrt(to.x * to.x + to.z * to.z) < longest;
    }

    @Override
    public void step(Session session, float dt) {
        float wanted = turn * FastMath.TWO_PI / STEPS;
        heading += FastMath.clamp(FastMath.normalize(wanted - heading, -FastMath.PI, FastMath.PI), -1.6f * dt, 1.6f * dt);
        HarborLantern lantern = stand.getLantern();
        boolean lit = lantern != null && lantern.getMoth() == null;
        beam.heading = heading;
        beam.wanted = lit ? WIDTH : 0;
        beam.length = FastMath.clamp(beam.length + (lit ? SPREADS : -SPREADS * 3) * dt, 0, longest);
        beam.reach = beam.length > .5f ? Math.max(beam.reach, .2f) : 0;
        boolean was = hits;
        hits = lit && aims() && beam.length > longest * .8f;
        if (hits != was && lamp != null) {
            lamp.hit(session, hits ? 1 : -1);
        }
        Vector3f p = session.getPlayer().getPosition();
        boolean near = Math.abs(p.y - at.y) < 1 && (p.x - at.x) * (p.x - at.x) + (p.z - at.z) * (p.z - at.z) < NEAR * NEAR;
        if (near && session.isPlaying() && session.getPlayer().isGrounded() && !session.getRules().isCarrying()) {
            session.offer("Turn the mirror", () -> {
                turn = (turn + 1) % STEPS;
                session.getProgress().getNotes().put(id, Integer.toString(turn));
                session.getSounds().pitch(Sounds.Id.CHIME, at, .55f + .04f * turn);
            });
        }
    }

    int getTurn() {
        return turn;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        dish.setLocalRotation(new Quaternion().fromAngleAxis(heading, Vector3f.UNIT_Y));
        Vector3f from = beam.at;
        Vector3f direction = new Vector3f(FastMath.sin(heading), 0, FastMath.cos(heading));
        float length = beam.length;
        if (hits) {                                            // the light goes up to the lamp
            direction.set(lamp.getPosition()).subtractLocal(from);
            length = direction.length();
            direction.normalizeLocal();
        }
        shaft.show(from, direction, length, SHINE.mult(hits ? 1.6f : 1), session.getCamera().getLocation());
    }
}
