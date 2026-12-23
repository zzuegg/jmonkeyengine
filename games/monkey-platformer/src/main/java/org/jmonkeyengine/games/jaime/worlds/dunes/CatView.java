package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;

/** How the shade cat looks and moves. */
final class CatView {

    private final Node root;
    private final Node head;
    private final Node[] legs = new Node[4];
    private final Node[] tail = new Node[5];
    private final Quaternion q = new Quaternion();
    private float gait;
    private float time;
    private float squeeze;

    CatView(Props props) {
        Node model = props.load("ShadeCat");
        root = (Node) model.getChild("Cat");
        head = (Node) model.getChild("Head");
        for (int i = 0; i < legs.length; i++) {
            legs[i] = (Node) model.getChild("Leg" + i);
        }
        for (int i = 0; i < tail.length; i++) {
            tail[i] = (Node) model.getChild("Tail" + i);
        }
    }

    Node getNode() {
        return root;
    }

    /** @param melt 0 while it is whole, 1 once the light has taken it */
    void show(float speed, boolean crouching, boolean leaping, boolean asleep, float melt, float tpf) {
        time += tpf;
        gait += speed * tpf * 3.2f;
        float low = asleep ? .55f : crouching ? .72f : 1;
        squeeze += (low - squeeze) * (1 - (float) Math.exp(-14 * tpf));
        root.setLocalScale(1 + melt * .7f, Math.max(.04f, squeeze * (1 - melt)), 1 + melt * .7f);
        for (int i = 0; i < 4; i++) {
            float phase = i == 0 || i == 3 ? 0 : FastMath.PI;
            float swing = leaping ? (i < 2 ? -1.1f : 1.1f) : FastMath.sin(gait + phase) * Math.min(.7f, speed * .16f);
            legs[i].setLocalRotation(q.fromAngleAxis(swing, Vector3f.UNIT_X));
        }
        for (int i = 0; i < tail.length; i++) {
            float wave = FastMath.sin(time * (asleep ? 1 : 3) - i * .7f) * .22f;
            tail[i].setLocalRotation(q.fromAngles(asleep ? 0 : i == 0 ? .5f : .28f, wave + (asleep ? .5f : 0), 0));
        }
        head.setLocalRotation(q.fromAngles(asleep ? .5f : crouching ? .15f : FastMath.sin(time * 1.3f) * .06f, 0, 0));
    }
}
