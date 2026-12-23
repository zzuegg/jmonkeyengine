package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import java.util.Locale;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** A white flower that bees paint. Extra: wants, the color that its pot shows. */
final class Blossom extends Entity {

    private static final String PETALS = "Canopy/Petal";

    private final Vector3f at;
    private final Paint.Hue wants;
    private Paint.Hue has;
    private Material petals;
    private final ColorRGBA base = new ColorRGBA(.80f, .76f, .68f, 1);
    private final ColorRGBA tip = new ColorRGBA(.95f, .93f, .90f, 1);

    Blossom(Level.Marker m) {
        at = m.position().add(0, .65f, 0);
        wants = Paint.Hue.valueOf(m.text("wants", "yellow").toUpperCase(Locale.ROOT));
        petals = own(m.node(), PETALS);
    }

    /** Gives a part of a model a material of its own, so that its colors can change. */
    static Material own(Spatial model, String name) {
        Material[] found = new Material[1];
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry g && name.equals(g.getMaterial().getName())) {
                Material m = g.getMaterial().clone();
                m.setName(name);
                g.setMaterial(m);
                found[0] = m;
            }
        });
        return found[0];
    }

    /** Bees are here, with their color. */
    void paint(Session session, Paint.Hue hue) {
        if (has == hue) {
            return;
        }
        has = hue;
        session.getSounds().pitch(Sounds.Id.MANGO, at, .8f + .2f * hue.ordinal());
        session.getEffects().sparks(at, 14, 1.5f, hue.color);
        if (isRight()) {
            session.getSounds().pitch(Sounds.Id.CHIME, at, 1 + .12f * hue.ordinal());
            session.getEffects().ring(at, 1.2f, .5f, hue.color);
        }
    }

    boolean isRight() {
        return has == wants;
    }

    Paint.Hue getWants() {
        return wants;
    }

    @Override
    public Vector3f getMiddle() {
        return at;
    }

    @Override
    public void step(Session session, float dt) {
        // bees come to it
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        if (has == null || petals == null) {
            return;
        }
        float k = 1 - (float) Math.exp(-3 * tpf);
        ColorRGBA c = has.color;
        base.interpolateLocal(new ColorRGBA(c.r * .75f, c.g * .75f, c.b * .75f, 1), k);
        tip.interpolateLocal(new ColorRGBA(c.r + .05f, c.g + .05f, c.b + .05f, 1), k);
        petals.setColor("BaseColor", base);
        petals.setColor("TipColor", tip);
        petals.setColor("Transmission", tip);
    }
}
