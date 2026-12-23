package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;

/** How the shade cat looks and moves. */
final class CatView {

    private static final ColorRGBA FUR = new ColorRGBA(.03f, .02f, .08f, 1);

    private final Node root = new Node("Cat");
    private final Node head = new Node("Head");
    private final Node[] legs = new Node[4];
    private final Node[] tail = new Node[5];
    private final Quaternion q = new Quaternion();
    private float gait;
    private float time;
    private float squeeze;

    CatView(AssetManager assets) {
        Geometry body = Props.shape(assets, new Sphere(16, 20, .3f), FUR, 0, .6f, 0, .52f, 0);
        body.setLocalScale(.8f, .85f, 1.8f);
        root.attachChild(body);
        head.setLocalTranslation(0, .78f, .55f);
        head.attachChild(Props.shape(assets, new Sphere(16, 20, .27f), FUR, 0, .6f, 0, 0, 0));
        Material eyes = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        eyes.setColor("Color", new ColorRGBA(1.6f, 1.3f, .35f, 1));
        for (int s = -1; s <= 1; s += 2) {
            Geometry eye = new Geometry("Eye", new Sphere(10, 12, .075f));
            eye.setMaterial(eyes);
            eye.setLocalTranslation(s * .11f, .05f, .22f);
            head.attachChild(eye);
            Geometry ear = Props.shape(assets, new com.jme3.scene.shape.Dome(Vector3f.ZERO, 2, 4, .12f, false), FUR, 0, .6f, s * .15f, .2f, 0);
            ear.setLocalScale(1, 1.7f, .6f);
            head.attachChild(ear);
        }
        root.attachChild(head);
        for (int i = 0; i < 4; i++) {
            legs[i] = new Node("Leg");
            legs[i].setLocalTranslation(i % 2 == 0 ? .15f : -.15f, .45f, i < 2 ? .35f : -.35f);
            legs[i].attachChild(Props.shape(assets, new Box(.055f, .23f, .055f), FUR, 0, .6f, 0, -.22f, 0));
            root.attachChild(legs[i]);
        }
        Node from = root;
        for (int i = 0; i < tail.length; i++) {
            tail[i] = new Node("Tail");
            tail[i].setLocalTranslation(0, i == 0 ? .6f : 0, i == 0 ? -.5f : -.18f);
            tail[i].attachChild(Props.shape(assets, new Sphere(8, 10, .075f), FUR, 0, .6f, 0, 0, -.08f));
            tail[i].getChild(0).setLocalScale(.8f, .8f, 1.6f);
            from.attachChild(tail[i]);
            from = tail[i];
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
