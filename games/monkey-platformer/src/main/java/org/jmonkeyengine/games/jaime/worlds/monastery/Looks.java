package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.shared.level.LevelLoader;

/** Loads the models of everything that moves in the monastery. */
final class Looks {

    private static final String OWN = "ownGlow";

    private Looks() {
    }

    /** A new copy with materials of its own, so that {@link #glow} only changes this one. */
    static Node model(Session session, String name) {
        Node model = new LevelLoader(session.getAssets()).loadModel("Models/Monastery/" + name + ".gltf");
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry g) {
                g.setMaterial(g.getMaterial().clone());
                ColorRGBA own = g.getMaterial().getParamValue("Emissive");
                if (own != null) {
                    g.setUserData(OWN, own.clone());
                }
                if (g.getLocalShadowMode() != ShadowMode.Off) {
                    g.setShadowMode(ShadowMode.CastAndReceive);
                }
            }
        });
        return model;
    }

    /**
     * Lets a model shine. Parts that glow by themselves, such as eyes, always do, and get brighter with it.
     *
     * @param strength from 0 to 1
     */
    static void glow(Spatial model, float strength) {
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry g) {
                Material m = g.getMaterial();
                ColorRGBA own = g.getUserData(OWN);
                if (own != null) {
                    m.setColor("Emissive", new ColorRGBA(own.r, own.g, own.b, own.a * (1 + strength)));
                } else if (strength > .01f) {
                    ColorRGBA base = m.getParamValue("BaseColor");
                    m.setColor("Emissive", new ColorRGBA(base.r * strength, base.g * strength, base.b * strength, 1));
                } else if (m.getParam("Emissive") != null) {
                    m.clearParam("Emissive");
                }
            }
        });
    }
}
