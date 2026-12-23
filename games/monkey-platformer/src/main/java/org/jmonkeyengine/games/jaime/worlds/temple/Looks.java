package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import org.jmonkeyengine.games.jaime.Session;

/** Loads the models of the temple, see assets-src/sunken-temple/temple_models.py. */
final class Looks {

    private Looks() {
    }

    /** A new copy of a model, with the materials that its art script named. */
    static Node model(Session session, String name) {
        Node model = (Node) session.getAssets().loadModel("Models/Temple/" + name + ".gltf");
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry g && g.getMaterial().getName() != null && g.getMaterial().getName().indexOf('/') > 0) {
                String material = g.getMaterial().getName();
                Material m = session.getAssets().loadMaterial("Materials/" + material + ".j3m");
                m.setName(material);
                g.setMaterial(m);
                g.setShadowMode(ShadowMode.CastAndReceive);
            }
        });
        return model;
    }

    /** Turns a model so that its head points in a direction. */
    static Quaternion upright(Vector3f up) {
        float angle = FastMath.acos(FastMath.clamp(up.y, -1, 1));
        return new Quaternion().fromAngleAxis(angle, Math.abs(up.y) > .9f ? Vector3f.UNIT_X : Vector3f.UNIT_Y.cross(up).normalizeLocal());
    }
}
