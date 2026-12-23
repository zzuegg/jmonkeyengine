package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;

/** Grey boxes that show each idea of the temple once: a wall, a ceiling, a key, a column, and a ride with the water. */
final class TestLevel {

    private static final ColorRGBA STONE = new ColorRGBA(.36f, .37f, .36f, 1);
    private static final ColorRGBA LIGHT = new ColorRGBA(.52f, .51f, .47f, 1);
    private static final ColorRGBA DARK = new ColorRGBA(.18f, .22f, .24f, 1);

    private final AssetManager assets;
    private final Node root = new Node("Temple test");

    TestLevel(AssetManager assets) {
        this.assets = assets;
    }

    Node build() {
        marker("spawn", 0, .1f, -5);
        marker("killzone", 0, -14, 0);
        walls(-9, 6, -4, 5);
        walls(6, 40, -4, 13);
        walls(40, 62, -4, 13);
        walls(62, 98, 4, 17);
        walls(98, 144, 4, 27);
        // 1. The wall: a basin whose water has to stand up
        block(-8, -4, -9, 8, 0, 6, STONE);
        block(-8, -4, 6, 8, -1.8f, 22, DARK);
        block(-8, -4, 22, 8, 8, 33, LIGHT);
        pool("wall", -7, -1.8f, 6, 7, 8, 22, 1.7f, "down");
        gong("wall", "north,down", 0, 1, 3.6f, 0);
        lantern("wall", "Water Stands Up", null, -4, 9.4f, 29);
        // 2. The ceiling: across a chasm, past two jellies
        block(-3, 8, 33, 3, 9.2f, 36, STONE);
        block(-8, -4, 33, 8, 8, 36, STONE);
        block(-8, -4, 36, 8, 2, 58, DARK);
        block(-7, 2, 36, -4, 4.2f, 39, LIGHT);
        block(-3, 2, 36, 0, 6.2f, 38, LIGHT);
        block(-8, 13, 26, 8, 14, 62, STONE);
        pool("ceiling", -7, 2, 34, 7, 13, 61, 2.4f, "up");
        gong("ceiling", "down,up", 5.5f, 9, 31, 0);
        marker("jelly", -1, 11.5f, 44);
        marker("jelly", 2, 11.5f, 51);
        block(-8, -4, 58, 8, 8, 70, LIGHT);
        lantern("ceiling", "Under the Upper Sea", null, 4.5f, 9.4f, 65);
        // 3. The key: up, along with the current, and down on the other side of the wall
        block(-8, 4, 70, 8, 6.2f, 84, DARK);
        block(-1, 6, 70, 0, 12, 84, LIGHT);
        block(-7, 8, 69.4f, 0, 12, 70, LIGHT);
        block(-7, 8, 84, 0, 12, 84.6f, LIGHT);
        block(-8, 4, 84, 8, 8, 98, STONE);
        block(-8, 16, 62, 8, 17, 98, STONE);
        Node key = pool("key", -7, 6.2f, 70, 7, 16, 84, 1.7f, "down");
        key.setUserData("flow_up", "1.6 0 0");
        gong("key", "up,down", 3.5f, 9, 67.4f, 0);
        marker("key", -4, 7.6f, 77).setUserData("group", "gate");
        Node gate = marker("gate", 0, 8, 89);
        gate.setUserData("group", "gate");
        gate.setUserData("collide", false);
        gate.setUserData("y", 4.5f);
        Geometry leaf = shape(2, 2.5f, .3f, DARK);
        leaf.setLocalTranslation(0, 2.5f, 0);
        gate.attachChild(leaf);
        block(-8, 8, 88.5f, -2, 16, 89.5f, LIGHT);
        block(2, 8, 88.5f, 8, 16, 89.5f, LIGHT);
        block(-2, 13, 88.4f, 2, 16, 89.6f, LIGHT);
        lantern("key", "Key on the Current", null, 4, 9.4f, 91.5f);
        // 4. The column of the archerfish
        block(-8, 4, 98, 8, 6.2f, 106, DARK);
        pool("fish", -7, 6.2f, 98, 7, 12, 106, 1.7f, "down");
        marker("archerfish", 0, 7.4f, 102).setUserData("radius", 10f);
        block(-8, 4, 106, 8, 8, 113, STONE);
        block(-8, 4, 113, 8, 14.5f, 123, LIGHT);
        lantern("column", "Spat Upstairs", null, -4.5f, 15.9f, 118);
        // 5. The ride: the water comes down for a moment and takes him along on its way back
        block(-8, 4, 123, 8, 12.7f, 136, DARK);
        block(-8, 26, 113, 8, 27, 144, STONE);
        block(-8, 4, 136, 8, 21, 144, LIGHT);
        pool("ride", -7, 12.7f, 123, 7, 26, 139, 2, "up");
        gong("ride", "down", 0, 15.5f, 121.4f, 3.2f);
        lantern("ride", "Rising Tide", null, 0, 22.4f, 141.5f);
        return root;
    }

    private void walls(float z0, float z1, float low, float high) {
        block(-9, low, z0, -7, high, z1, STONE);
        block(7, low, z0, 9, high, z1, STONE);
    }

    private Node pool(String name, float x0, float y0, float z0, float x1, float y1, float z1, float depth, String side) {
        Node n = marker("pool", (x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2);
        n.setUserData("pool", name);
        n.setUserData("x", x1 - x0);
        n.setUserData("y", y1 - y0);
        n.setUserData("z", z1 - z0);
        n.setUserData("depth", depth);
        n.setUserData("side", side);
        return n;
    }

    private void gong(String pool, String to, float x, float y, float z, float back) {
        Node n = marker("gong", x, y, z);
        n.setUserData("pool", pool);
        n.setUserData("to", to);
        n.setUserData("back", back);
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
