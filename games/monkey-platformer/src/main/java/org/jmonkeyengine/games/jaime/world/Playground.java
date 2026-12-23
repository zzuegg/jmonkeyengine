package org.jmonkeyengine.games.jaime.world;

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

/** A plain level with one of everything, for tuning the movement and for automated tests. */
public final class Playground {

    private final AssetManager assets;
    private final Node root = new Node("Playground");

    /** @param assets may be null, then the level has no materials and can only be simulated */
    private Playground(AssetManager assets) {
        this.assets = assets;
    }

    public static Node build(AssetManager assets) {
        return new Playground(assets).build();
    }

    private Node build() {
        box(0, -1, 0, 40, 1, 40, new ColorRGBA(.16f, .30f, .12f, 1));                          // ground, top at 0
        ColorRGBA stone = new ColorRGBA(.45f, .38f, .28f, 1);
        for (int i = 0; i < 6; i++) {
            box(-10, .1f + i * .2f, 8 + i * .5f, 2, .1f, .25f, stone);                         // stairs with .2 m steps
        }
        box(-10, .55f, 13, 2, .55f, 2.25f, stone);
        box(10, 1, 8, 2, 1, 2, stone);                                                        // 2 m: a single jump
        box(15, 1.3f, 8, 2, 1.3f, 2, stone);
        box(15, 2.1f, 14, 2, 2.1f, 2, stone);                                                 // 4.2 m: a triple jump or backflip
        box(-16, 4, -10, .5f, 4, 4, stone);                                                   // two walls to climb by wall jumps
        box(-12.5f, 4, -10, .5f, 4, 4, stone);
        Geometry ramp = box(0, 1.2f, 16, 2, .2f, 5, stone);
        ramp.setLocalRotation(new Quaternion().fromAngleAxis(-25 * FastMath.DEG_TO_RAD, Vector3f.UNIT_X));
        Geometry steep = box(6, 1.6f, 18, 1.5f, .2f, 4, new ColorRGBA(.4f, .2f, .15f, 1));
        steep.setLocalRotation(new Quaternion().fromAngleAxis(-60 * FastMath.DEG_TO_RAD, Vector3f.UNIT_X));

        Node platform = new Node("Lift");
        platform.attachChild(shape("Lift", new Box(1.5f, .2f, 1.5f), new ColorRGBA(.15f, .35f, .5f, 1)));
        marker(platform, "platform", 18, 1, -8);
        platform.setUserData("y", 4f);
        platform.setUserData("z", -6f);
        platform.setUserData("period", 8f);

        Node vine = marker(new Node("Vine"), "vine", -4, 9, -14);
        vine.setUserData("length", 7f);
        box(-4, 9.5f, -14, .3f, .5f, .3f, stone);
        box(-4, 3.5f, -20, 3, 3.5f, 2, stone);

        marker(new Node("Spawn"), "spawn", 0, .5f, 0);
        Node sea = marker(new Node("Sea"), "sea", 0, -2, 0);
        sea.setUserData("height", -2f);
        marker(new Node("Kill"), "killzone", 0, -25, 0);
        marker(new Node("Checkpoint"), "checkpoint", 10, 2, 8);
        for (int i = 0; i < 8; i++) {
            marker(new Node("Mango"), "mango", 0, .6f, 4 + i * 1.5f);
            marker(new Node("Mango"), "mango", 15 + FastMath.cos(i * FastMath.TWO_PI / 8) * 1.4f, 4.8f,
                    14 + FastMath.sin(i * FastMath.TWO_PI / 8) * 1.4f);
        }
        marker(new Node("Glow flower"), "glowflower", -14, 0, -4);
        for (int i = 0; i < 4; i++) {
            Node ring = marker(new Node("Ring"), "ring", -14 - i * 3, 5 - i * .7f, -20 - i * 9);
            ring.setUserData("group", "flight");
            ring.setUserData("order", i + 1);
            ring.setUserData("radius", 2.2f);
            ring.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.PI + .32f, Vector3f.UNIT_Y));
        }
        for (int i = 0; i < 3; i++) {
            Node totem = marker(new Node("Totem"), "totem", 26 + i * 9, 0, 22);
            totem.setUserData("group", "echo");
            totem.setUserData("order", i + 1);
            totem.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.PI, Vector3f.UNIT_Y));
        }
        for (int i = 0; i < 4; i++) {
            marker(new Node("Hook"), "hook", -26, 6.5f, 2 + i * 8);
        }
        for (int i = 0; i < 3; i++) {
            marker(new Node("Shell"), "shell", 12 + i * 2.5f, 0, 28);
        }
        marker(new Node("Toucan"), "toucan", 30, 5, 6);
        marker(new Node("Snapvine"), "snapvine", 26, 0, -8);
        marker(new Node("Scrap"), "scrap", 24, 0, -30);
        marker(new Node("Scrap"), "scrap", 30, 0, -30);
        marker(new Node("Metal"), "metal", 30, .7f, -22);
        box(30, 3, -36, 2, 3, 2, stone);                                                       // the crate helps up here
        box(-40, 3, 10, .3f, 3, 14, stone);                                                   // a wall to run along
        box(-34, 2.5f, -8, 2, 2, 2, stone);                                                   // a gap for a small monkey
        marker(new Node("Bandit"), "bandit", 16, 0, -18);
        marker(new Node("Chime"), "chime", 6, 1.2f, -2);
        lantern("echo", "Three stone sleepers", "echo", 35, 1.2f, 16);
        lantern("flight", "First flight", "flight", -27, 1.5f, -58);
        Node lantern = marker(new Node("Lantern"), "lantern", -4, 8.4f, -20);
        lantern.setUserData("id", "vine");
        lantern.setUserData("name", "Up the vine");
        Node second = marker(new Node("Lantern"), "lantern", 15, 6, 14);
        second.setUserData("id", "tower");
        second.setUserData("name", "Three jumps high");
        Node friend = marker(new Node("Friend"), "friend", -10, 0, 20);
        friend.setUserData("who", "Gogo");
        friend.setUserData("says", "Oo! You woke me from the best dream.|There was a banana in it. As big as a boat.|Here, take my mask. Beat your chest, and the whole island will hear you!");
        friend.setUserData("teaches", "CHEST_DRUM");
        friend.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.PI, Vector3f.UNIT_Y));
        for (int i = 0; i < 2; i++) {
            Node travel = marker(new Node("Travel"), "travel", -4 + i * 7, 0, 32);
            travel.setUserData("world", i == 0 ? "MangoCove" : "CloudMonastery");
            travel.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.PI, Vector3f.UNIT_Y));
        }
        for (int i = 0; i < 3; i++) {
            Node crab = marker(new Node("Crab"), "crab", -6 + i * 6, 0, -6);
            crab.setUserData("radius", 3f);
        }
        return root;
    }

    private void lantern(String id, String name, String group, float x, float y, float z) {
        Node node = marker(new Node("Lantern"), "lantern", x, y, z);
        node.setUserData("id", id);
        node.setUserData("name", name);
        node.setUserData("group", group);
    }

    private Node marker(Node node, String kind, float x, float y, float z) {
        node.setLocalTranslation(x, y, z);
        node.setUserData("kind", kind);
        root.attachChild(node);
        return node;
    }

    private Geometry box(float x, float y, float z, float hx, float hy, float hz, ColorRGBA color) {
        Geometry g = shape("Block", new Box(hx, hy, hz), color);
        g.setLocalTranslation(x, y, z);
        root.attachChild(g);
        return g;
    }

    private Geometry shape(String name, com.jme3.scene.Mesh mesh, ColorRGBA color) {
        Geometry g = new Geometry(name, mesh);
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

    /** A simple rope for vines that the level has no model for. */
    public static Geometry rope(AssetManager assets, float length) {
        Geometry g = new Geometry("Rope", new Cylinder(8, 8, .045f, length));
        Material m = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
        m.setColor("BaseColor", new ColorRGBA(.10f, .24f, .04f, 1));
        m.setFloat("Metallic", 0);
        m.setFloat("Roughness", .8f);
        g.setMaterial(m);
        g.setShadowMode(ShadowMode.CastAndReceive);
        return g;
    }
}
