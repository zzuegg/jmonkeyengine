package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.anim.AnimComposer;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;

/** A second Jaime that has no will of its own. It holds itself the way a tape says. */
final class Figure {

    private final Node node = new Node("Figure");
    private final Node lean = new Node("Lean");
    private final Spatial model;
    private final Pose pose;

    Figure(Session session) {
        model = session.getAssets().loadModel("Models/Monkey/Monkey.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        model.depthFirstTraversal(s -> {
            AnimComposer composer = s.getControl(AnimComposer.class);
            if (composer != null) {
                s.removeControl(composer);
            }
        });
        lean.attachChild(model);
        node.attachChild(lean);
        pose = new Pose(node);
    }

    void hold(float[] recorded) {
        if (recorded != null) {
            pose.write(recorded);
        }
    }

    Node getNode() {
        return node;
    }

    /** What follows when he leans, such as a key in his back. */
    Node getLean() {
        return lean;
    }

    Spatial getModel() {
        return model;
    }
}
