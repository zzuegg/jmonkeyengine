package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.bounding.BoundingBox;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** A house or a string of paper lamps. Once light reaches it, somebody inside wakes up and lights the windows. */
final class Dwelling extends Entity {

    private static final String WINDOW = "Harbor/Window";
    private static final ColorRGBA PAPER = new ColorRGBA(1, .50f, .13f, 2.6f);
    private static final ColorRGBA LAMP = new ColorRGBA(13, 7, 2.8f, 1);
    private static final float DARK = .015f;

    private final LightField field;
    private final Vector3f middle = new Vector3f();
    private final Material window;
    private final float late;
    private final PointLight light;
    private float awake;
    private boolean started;

    /** With the number "light" it also lights what is around it, that far. */
    Dwelling(Session session, Level.Marker marker, LightField field) {
        this.field = field;
        middle.set(((BoundingBox) marker.node().getWorldBound()).getCenter());
        window = windows(marker.node());
        late = 1.3f + FastMath.sin(middle.x * 5 + middle.z * 3);   // not all at once
        float radius = marker.number("light", 0);
        light = radius == 0 ? null : new PointLight(middle, ColorRGBA.Black, radius);
        if (light != null) {
            session.getScene().addLight(light);
        }
    }

    /** Gives all windows below a node one material of their own. Returns null if there are none, or no materials. */
    static Material windows(Spatial model) {
        Material own = null;
        for (Geometry g : ((Node) model).descendantMatches(Geometry.class)) {
            if (g.getMaterial() != null && WINDOW.equals(g.getMaterial().getName())) {
                own = own == null ? g.getMaterial().clone() : own;
                g.setMaterial(own);
            }
        }
        return own;
    }

    static void shine(Material window, float amount, float time) {
        if (window != null) {
            float flicker = 1 + .05f * FastMath.sin(time * 3.7f) * FastMath.sin(time * 9.1f);
            ColorRGBA c = PAPER.mult(DARK + (1 - DARK) * amount * flicker);
            c.a = PAPER.a;
            window.setColor("Emissive", c);
        }
    }

    boolean isAwake() {
        return awake >= late;
    }

    @Override
    public void step(Session session, float dt) {
        boolean lit = field.isLit(middle);
        if (!started) {
            started = true;
            awake = lit ? late + 1 : 0;
        }
        awake = FastMath.clamp(awake + (lit ? dt : -dt), 0, late + 1);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float amount = FastMath.saturate(awake - late);
        shine(window, amount, session.getTime() + middle.x);
        if (light != null) {
            light.setColor(LAMP.mult(amount));
        }
    }
}
