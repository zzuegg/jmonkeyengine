package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * The lighthouse. One lantern is too weak for its lamp; the beams of two mirrors light it, and from then on it burns by
 * itself. It takes away all fog, so a lever can cover it for whoever needs the dark.
 */
final class Lighthouse extends Entity {

    private static final String NOTE = "lighthouse";
    private static final int NEEDED = 2;
    private static final ColorRGBA GLASS = new ColorRGBA(1, .72f, .35f, 1);
    private static final ColorRGBA SWEEP = new ColorRGBA(.50f, .36f, .18f, 1);

    private final LightField.Light light;
    private final float reach;
    private final String group;
    private final Material lens;
    private final Material windows;
    private final Shaft[] sweeps = new Shaft[2];
    private int hits;
    private boolean found;
    private boolean burning;
    private float glow;

    Lighthouse(Session session, Level.Marker marker, LightField field) {
        reach = marker.number("reach", 90);
        group = marker.text("group", "beams");
        light = field.add(marker.position().add(0, marker.number("height", 20), 0), 0);
        lens = own(((Node) marker.node()).getChild("Lens"));
        windows = Dwelling.windows(marker.node());
        session.getQuests().add(group, false);
        for (int i = 0; i < sweeps.length; i++) {
            sweeps[i] = new Shaft(session.getAssets(), .6f, 5);
            node.attachChild(sweeps[i].getGeometry());
        }
        String saved = session.getProgress().getNotes().get(NOTE);
        if (saved != null) {
            found = true;
            burning = saved.equals("on");
            session.getQuests().advance(group, 0);
        }
    }

    private static Material own(com.jme3.scene.Spatial part) {
        Geometry g = ((Node) part).descendantMatches(Geometry.class).get(0);
        if (g.getMaterial() == null) {
            return null;
        }
        g.setMaterial(g.getMaterial().clone());
        return g.getMaterial();
    }

    Vector3f getPosition() {
        return light.at;
    }

    boolean isFound() {
        return found;
    }

    boolean isBurning() {
        return burning;
    }

    /** A beam found the lamp, or left it. */
    void hit(Session session, int change) {
        hits += change;
        if (change > 0) {
            session.getSounds().pitch(Sounds.Id.CHIME, light.at, hits == 1 ? .75f : 1.12f);
            session.getEffects().sparks(light.at, 30, 5, GLASS);
        }
        if (hits >= NEEDED && !found) {
            found = true;
            session.getQuests().advance(group, 0);
            session.getSounds().play(Sounds.Id.LANTERN, session.getPlayer().getPosition(), 1, 0);
            session.getEffects().sparks(light.at, 80, 11, GLASS);
            toggle(session);
        }
    }

    /** Covers the lamp or uncovers it. */
    void toggle(Session session) {
        burning = !burning;
        session.getProgress().getNotes().put(NOTE, burning ? "on" : "off");
        session.getSounds().play(burning ? Sounds.Id.CHECKPOINT : Sounds.Id.MENU, session.getPlayer().getPosition());
    }

    @Override
    public void step(Session session, float dt) {
        light.wanted = burning ? reach : 0;
        float wanted = burning ? 1 : .18f * Math.min(hits, 1);
        glow += FastMath.clamp(wanted - glow, -1.2f * dt, .7f * dt);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float t = session.getTime();
        if (lens != null) {
            ColorRGBA c = GLASS.mult(.02f + 1.6f * glow);
            c.a = 1;
            lens.setColor("Emissive", c);
        }
        Dwelling.shine(windows, burning ? 1 : 0, t);
        for (int i = 0; i < sweeps.length; i++) {
            float a = t * .35f + i * FastMath.PI;
            sweeps[i].show(light.at, new Vector3f(FastMath.sin(a), -.03f, FastMath.cos(a)), 80, SWEEP.mult(Math.max(0, glow - .2f) * 1.2f),
                    session.getCamera().getLocation());
        }
    }
}
