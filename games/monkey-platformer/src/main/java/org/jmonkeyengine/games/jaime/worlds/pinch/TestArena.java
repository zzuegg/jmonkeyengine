package org.jmonkeyengine.games.jaime.worlds.pinch;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;

/** A grey beach, to try the fight before it has a proper place. */
final class TestArena {

    private static final ColorRGBA SAND = new ColorRGBA(.60f, .52f, .38f, 1);
    private static final ColorRGBA ROCK = new ColorRGBA(.25f, .27f, .30f, 1);
    private static final float RADIUS = 16;

    private final AssetManager assets;
    private final Node root = new Node("Pinch test");

    TestArena(AssetManager assets) {
        this.assets = assets;
    }

    Node build() {
        marker("spawn", 0, .1f, -25);
        marker("checkpoint", 2, 0, -22);
        marker("killzone", 0, -12, 0);
        cylinder(0, -1, 0, RADIUS + 1, 2, SAND);
        box(0, -1, -23, 4, 1, 7, SAND);
        for (int i = 0; i < 28; i++) {
            float a = FastMath.TWO_PI * (i + .5f) / 28;
            if (Math.abs(a - FastMath.PI) > .2f) {              // the way in
                Geometry g = box(FastMath.sin(a) * (RADIUS + .6f), .4f, FastMath.cos(a) * (RADIUS + .6f), 1.9f, .4f + .08f * (i % 3), .6f, ROCK);
                g.setLocalRotation(new Quaternion().fromAngleAxis(a, Vector3f.UNIT_Y));
            }
        }
        for (int i = 0; i < 5; i++) {
            float a = FastMath.TWO_PI * i / 5;
            float x = FastMath.sin(a) * 10.5f;
            float z = FastMath.cos(a) * 10.5f;
            cylinder(x, 1.6f, z, 1.1f, 3.2f, ROCK);
            marker("rock", x, 0, z).setUserData("radius", 1.1f);
        }
        Node pinch = marker("bigpinch", 0, 0, 2);
        pinch.setUserData("radius", RADIUS);
        pinch.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.PI, Vector3f.UNIT_Y));
        Node lantern = marker("lantern", 0, 1.3f, -11);
        lantern.setUserData("id", "pinch");
        lantern.setUserData("name", "Too Big for His Shell");
        lantern.setUserData("group", BigPinch.GROUP);
        Node pip = marker("friend", -2.3f, 0, -21);
        pip.setUserData("who", "Pip");
        pip.setUserData("teaches", "ACORN_COPTER");
        pip.setUserData("says", "That crab says the whole beach is his.|He never looks down, though. Small is good!");
        pip.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_Y));
        return root;
    }

    private Node marker(String kind, float x, float y, float z) {
        Node node = new Node(kind);
        node.setUserData("kind", kind);
        node.setLocalTranslation(x, y, z);
        root.attachChild(node);
        return node;
    }

    private Geometry box(float x, float y, float z, float hx, float hy, float hz, ColorRGBA color) {
        return shape(new Box(hx, hy, hz), x, y, z, color);
    }

    private void cylinder(float x, float y, float z, float radius, float height, ColorRGBA color) {
        shape(new Cylinder(2, 40, radius, height, true), x, y, z, color)
                .setLocalRotation(new Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_X));
    }

    private Geometry shape(Mesh mesh, float x, float y, float z, ColorRGBA color) {
        Geometry g = new Geometry("Block", mesh);
        g.setLocalTranslation(x, y, z);
        Material m = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
        m.setColor("BaseColor", color);
        m.setFloat("Metallic", 0);
        m.setFloat("Roughness", .9f);
        g.setMaterial(m);
        g.setShadowMode(ShadowMode.CastAndReceive);
        root.attachChild(g);
        return g;
    }
}
