package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;

/** Grey islands in the sky that show each idea of the monastery once. */
final class TestLevel {

    private static final ColorRGBA STONE = new ColorRGBA(.36f, .37f, .36f, 1);
    private static final ColorRGBA LIGHT = new ColorRGBA(.52f, .51f, .47f, 1);
    private static final ColorRGBA DARK = new ColorRGBA(.18f, .22f, .24f, 1);
    private static final ColorRGBA SAND = new ColorRGBA(.70f, .64f, .48f, 1);

    private final AssetManager assets;
    private final Node root = new Node("Monastery test");

    TestLevel(AssetManager assets) {
        this.assets = assets;
    }

    Node build() {
        marker("spawn", 0, .1f, -5);
        marker("killzone", 0, -24, 0);
        // 1. Four bells in one stroke
        block(-8, -4, -8, 8, 0, 10, STONE);
        marker("glowflower", 0, 0, 5);
        bell(0, 6.5f, 16, 0);
        bell(9, 7, 26, 4);
        bell(0, 7.5f, 36, 7);
        bell(-9, 8, 26, 12);
        lantern("bells", "Four Bells, One Breath", 4, 1.4f, 0);
        // 2. Wind through the bamboo: too narrow for him, so he paints from the outside, and rides inside when he is small
        block(-8, -4, 42, 13, 0, 56, STONE);
        block(9.5f, -.4f, 56, 10.5f, 0, 62, STONE);
        marker("glowflower", 11.6f, 0, 47);
        for (int i = 0; i < 44; i++) {
            float z = 56.2f + i * .5f;
            block(9.5f, -4, z, 9.68f, 8, z + .32f, LIGHT);
            block(10.32f, -4, z, 10.5f, 8, z + .32f, LIGHT);
        }
        block(8, 1.1f, 55.6f, 11, 8, 56, DARK);               // the way in is only high enough for small Jaime
        block(8, 0, 55.6f, 9.7f, 1.1f, 56, DARK);
        block(10.3f, 0, 55.6f, 11, 1.1f, 56, DARK);
        block(9.5f, 8, 55.6f, 10.5f, 8.4f, 84, DARK);
        for (int i = 0; i < 4; i++) {
            marker("pinwheel", 9.2f, 2.2f + i * .7f, 59 + i * 5);
        }
        block(6, -4, 78.2f, 10.9f, 2, 86, STONE);
        block(6, 2, 78.2f, 6.3f, 8, 86, LIGHT);
        block(10.6f, 2, 78.2f, 10.9f, 8, 86, LIGHT);
        block(6, 2, 85.7f, 10.9f, 8, 86, LIGHT);
        block(6, 2, 78.2f, 9.5f, 8, 78.5f, LIGHT);
        block(10.5f, 2, 78.2f, 10.9f, 8, 78.5f, LIGHT);
        block(6, 8, 78.2f, 10.9f, 8.4f, 86, DARK);
        lantern("bamboo", "Through the Bamboo", null, 8.4f, 3.4f, 83);
        // 3. The ferry
        block(-14, -4, 90, 6, 0, 106, STONE);
        marker("glowflower", -4, 0, 95);
        marker("boat", -4, 1, 111).setUserData("group", "ferry");
        block(-14, -4, 146, 6, 0, 160, STONE);
        marker("dock", -4, 1, 142).setUserData("group", "ferry");
        lantern("ferry", "The Paper Ferry", 0, 1.4f, 149);
        // 4. The island that overslept
        marker("glowflower", -4, 0, 155);
        Node island = marker("sleeper", -4, -13, 186);
        island.setUserData("collide", false);
        island.setUserData("rise", 13f);
        island.setUserData("radius", 15f);
        island.setUserData("turns", 1.75f);
        Geometry body = shape(6, 1.5f, 6, SAND);
        body.setLocalTranslation(0, -1.5f, 0);
        island.attachChild(body);
        lantern("sleeper", "The Island That Overslept", -4, 1.4f, 186);
        // 5. The storm and the garden
        block(-14, -4, 212, 6, 0, 224, STONE);
        marker("glowflower", -4, 0, 217);
        block(-12, -4, 232, 4, 0, 248, SAND);
        marker("garden", -4, 0, 240).setUserData("radius", 8f);
        marker("storm", -22, 7, 240).setUserData("group", "storm");
        block(10, -4, 236, 18, 0, 244, DARK);
        marker("basin", 14, 0, 240);
        lantern("storm", "Rain in the Right Place", -4, 1.4f, 221);
        // 6. The goat and the old gate, and two kites that do not want him to fly there
        block(-16, -4, 270, 8, 0, 300, STONE);
        marker("glowflower", -4, 0, 274);
        marker("goat", -4, 0, 288).setUserData("radius", 8f);
        block(-16, 0, 300, -6, 7, 301, LIGHT);
        block(-2, 0, 300, 8, 7, 301, LIGHT);
        block(-6, 4, 300, -2, 7, 301, LIGHT);
        block(-16, -4, 300, 8, 0, 312, STONE);
        block(-16, 7, 300, 8, 7.4f, 312, DARK);
        block(-16, 0, 311.6f, 8, 7, 312, LIGHT);
        block(-16, 0, 301, -15.6f, 7, 312, LIGHT);
        block(7.6f, 0, 301, 8, 7, 312, LIGHT);
        Node gate = marker("oldgate", -4, 0, 300.5f);
        gate.setUserData("group", "gate");
        gate.setUserData("collide", false);
        gate.setUserData("width", 1.6f);
        Geometry leaf = shape(2, 2, .2f, DARK);
        leaf.setLocalTranslation(0, 2, 0);
        gate.attachChild(leaf);
        lantern("gate", "Knock, Goat, Knock", null, -4, 1.4f, 307);
        kite("kites", -12, 8, 285, 0);
        kite("kites", 5, 8, 285, .5f);
        lantern("kites", "Two Kites, One Wind", 4, 1.4f, 276);
        // 7. Hide and seek, beside the others
        block(-94, -4, 100, -74, 0, 114, STONE);
        marker("glowflower", -84, 0, 108);
        marker("cloudchild", -84, 5, 120).setUserData("group", "cloud");
        float[][] clouds = {{-94, 7, 126}, {-84, 9, 132}, {-74, 6, 126}, {-98, 10, 146}, {-88, 7, 152}, {-78, 11, 152}, {-68, 8, 146}};
        for (int i = 0; i < clouds.length; i++) {
            marker("hideout", clouds[i][0], clouds[i][1], clouds[i][2]).setUserData("round", i < 3 ? 1 : 2);
        }
        lantern("cloud", "Caught a Cloud", -78, 1.4f, 104);
        return root;
    }

    private void bell(float x, float y, float z, int note) {
        Node n = marker("windbell", x, y, z);
        n.setUserData("group", "bells");
        n.setUserData("note", note);
    }

    private void kite(String group, float x, float y, float z, float phase) {
        Node n = marker("kite", x, y, z);
        n.setUserData("group", group);
        n.setUserData("phase", phase);
    }

    /** A lantern that appears when the quest with its own name is done. */
    private void lantern(String id, String name, float x, float y, float z) {
        lantern(id, name, id, x, y, z);
    }

    private void lantern(String id, String name, String group, float x, float y, float z) {
        Node n = marker("lantern", x, y, z);
        n.setUserData("id", id);
        n.setUserData("name", name);
        if (group != null) {
            n.setUserData("group", group);
        }
    }

    private Node marker(String kind, float x, float y, float z) {
        Node n = new Node(kind);
        n.setLocalTranslation(x, y, z);
        n.setUserData("kind", kind);
        root.attachChild(n);
        return n;
    }

    private void block(float x0, float y0, float z0, float x1, float y1, float z1, ColorRGBA color) {
        Geometry g = shape((x1 - x0) / 2, (y1 - y0) / 2, (z1 - z0) / 2, color);
        g.setLocalTranslation((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2);
        root.attachChild(g);
    }

    private Geometry shape(float hx, float hy, float hz, ColorRGBA color) {
        Geometry g = new Geometry("Block", new Box(hx, hy, hz));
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
