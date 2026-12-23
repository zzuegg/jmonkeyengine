package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;

/** A plain level that tries out solid shadows: a bridge, a gate, a ride and a lift, one after the other along +Z. */
final class DunesPlayground {

    private static final ColorRGBA SAND = new ColorRGBA(.52f, .36f, .19f, 1);
    private static final ColorRGBA STONE = new ColorRGBA(.40f, .30f, .22f, 1);
    private static final ColorRGBA PALE = new ColorRGBA(.80f, .72f, .58f, 1);
    private static final ColorRGBA GATE = new ColorRGBA(.10f, .28f, .32f, 1);
    private static final ColorRGBA LIGHT = new ColorRGBA(.95f, .72f, .30f, 1);

    private final AssetManager assets;
    private final Node root = new Node("Dunes test");

    private DunesPlayground(AssetManager assets) {
        this.assets = assets;
    }

    static Node build(AssetManager assets) {
        return new DunesPlayground(assets).build();
    }

    private Node build() {
        marker("spawn", 0, .1f, -4);
        marker("killzone", 0, -30, 0);

        // 1. The bridge: turn the dial until the shadow of the obelisk reaches the other side.
        bank(-8, 6, 34);
        lake("lake one", 6, 20.5f, 34);
        caster("Obelisk", box(6, 6, 4, 1, 6, 1, STONE));
        caster("Statue", box(-9, 2.5f, 3, .8f, 2.5f, .8f, STONE));
        look(marker("dial", 0, 0, 2), 0, 0, 18);
        marker("cat", 1.7f, 0, 13);
        mangoes(4.6f, 6.9f, -1.6f, 19.3f, 6);
        marker("checkpoint", 9, 0, 22);

        // 2. The gate: the eye sleeps only in the shade. A scarab guards the bank.
        bank(20.5f, 32, 34);
        look(marker("dial", 4, 0, 24.5f), -14, 1, 2);
        caster("Statue", box(-4, 2.5f, 22, .9f, 2.5f, .9f, STONE));
        Node eye = marker("eye", -10.2f, 0, 25.2f);
        eye.setUserData("group", "gate");
        solid(box(-10, 2, 30, 7, 2, .5f, STONE));
        solid(box(10, 2, 30, 7, 2, .5f, STONE));
        Node gate = marker("gate", 0, 0, 30);
        gate.setUserData("group", "gate");
        gate.setUserData("collide", false);
        gate.setUserData("height", 4f);
        gate.attachChild(box(0, 2, 0, 3, 2, .4f, GATE));
        Node scarab = marker("scarab", -5, 0, 27.5f);
        scarab.setUserData("x", 2f);

        // 3. The ride: the shadow of a floating disc carries him over a lake that is too wide.
        lake("lake two", 32, 54.6f, 70);
        marker("hourglass", 9, 0, 30.9f).setUserData("seconds", 11f);
        solid(box(11.8f, -1, 32, 2.4f, 1, 1.2f, SAND));
        Geometry disc = shape(new Cylinder(2, 20, 3.2f, .3f, true), STONE);
        disc.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_X));
        disc.setLocalTranslation(6, 10, 37);
        caster("Disc", disc);
        mangoes(9, 46, 3, 49.5f, 4);

        // 4. The lift: shadows on the pale wall rise while the sun sinks.
        bank(54.6f, 72, 34);
        solid(box(0, 4, 74, 17, 4, 2, PALE));
        Node wall = marker("screen", 0, 4, 72);
        wall.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.PI, Vector3f.UNIT_Y));
        wall.setUserData("width", 34f);
        wall.setUserData("height", 8f);
        wall.setUserData("rise", 1.5f);
        wall.setUserData("sink", .2f);
        caster("Slab", box(0, 12.2f, 67, 1.8f, .2f, .7f, STONE));
        Node glass = marker("hourglass", 4, 0, 69);
        glass.setUserData("from", .17f);
        glass.setUserData("to", .66f);
        glass.setUserData("seconds", 8f);
        marker("checkpoint", 2, 0, 60);
        Node lantern = marker("lantern", 0, 9.2f, 74.6f);
        lantern.setUserData("id", "wall");
        lantern.setUserData("name", "Carried by the Sunset");
        // 5. The lamp: lower it, and a small figure throws a shadow across the hall. The cat sleeps on its cushion.
        solid(box(60, -2, -4, 8, 2, 4, SAND));
        solid(box(60, -2, 19, 8, 2, 3, SAND));
        lake("lamp lake", 60, 8, 16, 16).setUserData("light", "lamp");
        Node lamp = marker("lamp", 60, 5, -4.5f);
        lamp.setUserData("id", "lamp");
        lamp.setUserData("y", -2.2f);
        Node figure = caster("Figure", box(60, 1.2f, -1.4f, .45f, 1.2f, .25f, STONE));
        figure.setUserData("light", "lamp");
        look(marker("dial", 56, 0, -4), 4, 0, 14).setUserData("light", "lamp");
        Node cat = marker("cat", 60, 0, 8);
        cat.setUserData("group", "cat");
        cat.setUserData("z", -5.5f);

        // 6. The kite: its shadow is a ferry.
        solid(box(102, -2, 0, 8, 2, 8, SAND));
        solid(box(138, -2, 0, 8, 2, 8, SAND));
        lake("kite lake", 120, 0, 20, 16);
        Node kite = caster("Kite", box(0, 0, 0, 1.6f, .05f, 1.6f, STONE));
        kite.setLocalTranslation(104, 8, 0);
        kite.setUserData("collide", false);
        kite.setUserData("x", 26f);
        kite.setUserData("period", 16f);
        return root;
    }

    private Node lake(String name, float x, float z, float width, float depth) {
        Geometry surface = box(x, -.05f, z, width / 2, .02f, depth / 2, LIGHT);
        surface.setUserData("collide", false);
        surface.setName(name);
        root.attachChild(surface);
        Node screen = marker("screen", x, 0, z);
        screen.setLocalRotation(new Quaternion().fromAngleAxis(-FastMath.HALF_PI, Vector3f.UNIT_X));
        screen.setUserData("width", width);
        screen.setUserData("height", depth);
        return screen;
    }

    private void bank(float from, float to, float width) {
        solid(box(0, -2, (from + to) / 2, width / 2, 2, (to - from) / 2, SAND));
    }

    private void lake(String name, float from, float to, float width) {
        lake(name, 0, (from + to) / 2, width, to - from);
    }

    private void mangoes(float x0, float z0, float x1, float z1, int count) {
        for (int i = 0; i < count; i++) {
            float t = i / (count - 1f);
            marker("mango", x0 + (x1 - x0) * t, .7f, z0 + (z1 - z0) * t);
        }
    }

    private Node caster(String name, Geometry shape) {
        Node node = new Node(name);
        node.setUserData("kind", "caster");
        node.attachChild(shape);
        root.attachChild(node);
        return node;
    }

    private void solid(Geometry g) {
        root.attachChild(g);
    }

    private static Node look(Node dial, float x, float y, float z) {
        dial.setUserData("lookX", x);
        dial.setUserData("lookY", y);
        dial.setUserData("lookZ", z);
        return dial;
    }

    private Node marker(String kind, float x, float y, float z) {
        Node node = new Node(kind);
        node.setLocalTranslation(x, y, z);
        node.setUserData("kind", kind);
        root.attachChild(node);
        return node;
    }

    private Geometry box(float x, float y, float z, float hx, float hy, float hz, ColorRGBA color) {
        Geometry g = shape(new Box(hx, hy, hz), color);
        g.setLocalTranslation(x, y, z);
        return g;
    }

    private Geometry shape(com.jme3.scene.Mesh mesh, ColorRGBA color) {
        Geometry g = new Geometry("Block", mesh);
        if (assets != null) {
            Material m = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
            m.setColor("BaseColor", color);
            m.setFloat("Metallic", 0);
            m.setFloat("Roughness", .9f);
            g.setMaterial(m);
            g.setShadowMode(ShadowMode.CastAndReceive);
        }
        return g;
    }
}
