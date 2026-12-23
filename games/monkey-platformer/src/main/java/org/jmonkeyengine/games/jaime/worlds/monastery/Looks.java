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

    private Looks() {
    }

    /** A new copy with materials of its own, so that {@link #glow} only changes this one. */
    static Node model(Session session, String name) {
        Node model = new LevelLoader(session.getAssets()).loadModel("Models/Monastery/" + name + ".gltf");
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry g) {
                g.setMaterial(g.getMaterial().clone());
                if (g.getLocalShadowMode() != ShadowMode.Off) {
                    g.setShadowMode(ShadowMode.CastAndReceive);
                }
            }
        });
        return model;
    }

    /** Lets a model shine. @param strength from 0 to 1 */
    static void glow(Spatial model, float strength) {
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry g) {
                Material m = g.getMaterial();
                if (strength > .01f) {
                    ColorRGBA base = m.getParamValue("BaseColor");
                    m.setColor("Emissive", new ColorRGBA(base.r * strength, base.g * strength, base.b * strength, 1));
                } else if (m.getParam("Emissive") != null) {
                    m.clearParam("Emissive");
                }
            }
        });
    }
}
