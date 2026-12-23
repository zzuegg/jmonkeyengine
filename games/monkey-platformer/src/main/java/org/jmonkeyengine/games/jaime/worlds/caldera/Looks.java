package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.HashSet;
import java.util.Set;
import org.jmonkeyengine.games.jaime.Session;

/** Lets the glowing parts of the volcano swell with its heart. */
final class Looks {

    static final String VEIN = "Caldera/Vein";
    private static final String CRYSTAL = "Caldera/Crystal";

    private final Set<Material> veins = new HashSet<>();
    private final Set<Material> crystals = new HashSet<>();
    private final Set<Material> nearLava = new HashSet<>();

    /** Collects the materials that belong to the scenery. Moving things take care of their own. */
    Looks(Session session) {
        session.getScene().depthFirstTraversal(s -> {
            if (s instanceof Geometry g && g.getMaterial() != null) {
                if (VEIN.equals(g.getMaterial().getName())) {
                    veins.add(g.getMaterial());
                } else if (CRYSTAL.equals(g.getMaterial().getName())) {
                    crystals.add(g.getMaterial());
                } else if (g.getMaterial().getParam("GlowBelow") != null) {
                    nearLava.add(g.getMaterial());
                }
            }
        });
    }

    void show(Heart heart) {
        float swell = heart.getSwell();
        for (Material m : veins) {
            m.setFloat("Heat", .2f + 1.3f * swell);
        }
        for (Material m : nearLava) {
            m.setColor("GlowBelow", new ColorRGBA(5, 1.35f, .28f, 1).multLocal(.45f + 1.5f * swell));
        }
        for (Material m : crystals) {
            m.setColor("Emissive", new ColorRGBA(.55f, .16f, 1, .10f + .8f * swell));
        }
    }

    /** Gives a model the materials that its art script named. */
    static void dress(AssetManager assets, Node model) {
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry g && g.getMaterial().getName() != null && g.getMaterial().getName().indexOf('/') > 0) {
                String name = g.getMaterial().getName();
                Material m = assets.loadMaterial("Materials/" + name + ".j3m");
                m.setName(name + " of a model");
                g.setMaterial(m);
            }
        });
    }

    /** Sets how much the veins of one model glow. */
    static void heat(Spatial model, float heat) {
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry g && g.getMaterial().getMaterialDef().getName().equals("Vein") && !g.getMaterial().getName().contains("Eye")) {
                g.getMaterial().setFloat("Heat", heat);
            }
        });
    }
}
