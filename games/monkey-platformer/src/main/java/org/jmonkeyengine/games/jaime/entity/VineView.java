package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.world.Vine;

/** Shows a vine as one-metre pieces that follow its swing. */
public final class VineView extends Entity {

    private final Vine vine;
    private final Quaternion q = new Quaternion();

    public VineView(Session session, Vine vine) {
        this.vine = vine;
        int count = Math.max(1, Math.round(vine.length));
        float piece = vine.length / count;
        for (int i = 0; i < count; i++) {
            Spatial s = session.getAssets().loadModel("Models/Vine/Vine.gltf");
            s.setLocalScale(1, piece, 1);
            s.setLocalTranslation(0, -i * piece, 0);
            node.attachChild(s);
        }
        node.setShadowMode(ShadowMode.CastAndReceive);
        node.setLocalTranslation(vine.top);
    }

    @Override
    public void step(Session session, float dt) {
        // the level steps its vines
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        Vector3f d = vine.point(1, new Vector3f()).subtractLocal(vine.top);
        // turn "down" into the direction of the vine
        Vector3f axis = new Vector3f(0, -1, 0).cross(d);
        float s = axis.length();
        if (s > 1e-4f) {
            q.fromAngleAxis((float) Math.atan2(s, -d.y), axis);
        } else {
            q.loadIdentity();
        }
        node.setLocalRotation(q);
    }
}
