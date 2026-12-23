package org.jmonkeyengine.games.jaime.worlds.circus;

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

/** Grey floors and hats, to try what hats can do before they have a proper place. */
final class TestLevel {

    private static final ColorRGBA GREY = new ColorRGBA(.45f, .47f, .5f, 1);

    private final AssetManager assets;
    private int hats;
    private final Node root = new Node("Circus test");

    TestLevel(AssetManager assets) {
        this.assets = assets;
    }

    Node build() {
        marker("spawn", 0, .1f, 6);
        marker("killzone", 0, -90, 0);
        // a short fall is a short flight
        floor(0, 2, 6);
        hat("a", "b", 0, -7, -8, "0");
        hat("b", "a", 5, .5f, -8, "45");
        floor(0, -21, 5);
        // a deep fall is a long flight
        hat("c", "d", 0, -13, -32.5f, "0");
        hat("d", "c", 5, .5f, -30, "45");
        floor(0, -56, 9);
        // a fall without an end, until the upper hat turns
        hat("e", "f", 0, -2.5f, -69, "0");
        Node upper = hat("f", "e", 0, 9, -69, "180,90");
        upper.setUserData("after", 5f);
        floor(0, -92, 9);
        // a hat that needs a whip
        hat("g", "h", 0, -5, -105, "0");
        hat("h", "g", 5, .5f, -98, "0,45");
        floor(0, -113, 6);
        // the ring of the last fight, his podium behind it, and the shaft far below
        floor(0, -122, 4);
        box(0, -.5f, -140, 14, .5f, 14, GREY);
        box(0, 2.5f, -157, 1.5f, 2.5f, 1.5f, GREY);
        marker("baron", 0, 0, -140).setUserData("radius", 13f);
        marker("podium", 0, 5, -157);
        marker("shaft", 0, -60, -140).setUserData("radius", 7f);
        for (int i = 0; i < 16; i++) {
            float a = FastMath.TWO_PI * i / 16;
            box(FastMath.sin(a) * 7.5f, -60, -140 + FastMath.cos(a) * 7.5f, 1.6f, 16, .4f, GREY)
                    .setLocalRotation(new Quaternion().fromAngleAxis(a, Vector3f.UNIT_Y));
        }
        Node last = marker("lantern", 0, 1.3f, -136);
        last.setUserData("id", "baron");
        last.setUserData("name", "The Last Trick");
        last.setUserData("group", Baron.GROUP);
        Node lantern = marker("lantern", 0, 1.3f, -115);
        lantern.setUserData("id", "hats");
        lantern.setUserData("name", "Hats Off");
        return root;
    }

    /** A flat place with its middle at z, so far in each direction. */
    private void floor(float y, float z, float half) {
        box(0, y - .5f, z, 7, .5f, half, GREY);
        marker("checkpoint", -4, y, z);
    }

    private Node hat(String id, String to, float x, float y, float z, String pitch) {
        Node hat = marker("hat", x, y, z);
        hat.setUserData("id", id);
        hat.setUserData("to", to);
        hat.setUserData("pitch", pitch);
        hat.setUserData("color", (float) (hats++ / 2));        // both hats of a pair have the same ribbon
        hat.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.PI, Vector3f.UNIT_Y));
        return hat;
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
