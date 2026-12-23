package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;

/** Grey boxes that show each idea of the caldera once: crust, columns, melody, and the race against the lava. */
final class TestLevel {

    private static final ColorRGBA STONE = new ColorRGBA(.30f, .29f, .30f, 1);
    private static final ColorRGBA LIGHT = new ColorRGBA(.45f, .43f, .42f, 1);
    private static final ColorRGBA COLUMN = new ColorRGBA(.12f, .14f, .20f, 1);

    private final AssetManager assets;
    private final Node root = new Node("Ember test");

    TestLevel(AssetManager assets) {
        this.assets = assets;
    }

    Node build() {
        marker("spawn", 0, .1f, -5);
        marker("killzone", 0, -12, 0);
        // 1. The crust: one lake to learn it, then a longer one with an island
        block(-9, -4, -8, 9, 0, 6, STONE);
        lava(0, -1, 26, 9, 20, "0001");
        block(-9, -4, 16, 9, 0, 22, STONE);
        block(-2, -4, 29.5f, 2, -.5f, 34.5f, LIGHT);
        block(-9, -4, 42, 9, 0, 54, STONE);
        for (int i = 0; i < 3; i++) {
            marker("imp", -2.5f + i * 2.5f, 0, 49).setUserData("radius", 5f);
        }
        // 2. Columns: a calm one reaches the first ledge, a racing one the second
        piston(-4.5f, .15f, 52, 1.2f, 2, 1.2f, 0, 2, 0, "01");
        piston(4.5f, .15f, 52, 1.2f, 2, 1.2f, 0, 2, 0, "01");
        block(-9, -4, 54, 0, 4.8f, 60, LIGHT);
        block(-9, -4, 60, 9, 8.4f, 78, STONE);
        block(0, -4, 54, 9, 8.4f, 60, STONE);
        lantern("ledge", "Off the beat", null, -7, 5.8f, 58.5f);
        // 3. The melody of the geysers
        for (int i = 0; i < 4; i++) {
            Node stop = marker("stop", 6 - i * 4, 8.6f, 73);
            stop.setUserData("group", "melody");
            stop.setUserData("order", i + 1);
            block(5 - i * 4, 8.4f, 72, 7 - i * 4, 8.6f, 74, LIGHT);
            float y = 8.4f + i * 2.2f;
            block(-1, 4, 81 + i * 5.6f, 1, y, 83 + i * 5.6f, COLUMN);
            Node geyser = marker("geyser", 0, y, 82 + i * 5.6f);
            geyser.setUserData("group", "melody");
            geyser.setUserData("order", i + 1);
            geyser.setUserData("beat", new int[] {3, 2, 2, 4}[i]);
        }
        lava(0, 7, 91.5f, 9, 13.5f, "0");
        block(-9, 4, 105, 9, 16, 111, STONE);
        lantern("melody", "Song of the Geysers", "melody", 5, 17, 108);
        // 4. The shaft: slabs come out of the walls for two beats each, and the lava climbs
        block(-9, 4, 111, 9, 15, 123, STONE);
        block(-11, 15, 111, -5, 40, 123, LIGHT);
        block(5, 15, 111, 11, 40, 123, LIGHT);
        block(-5, 15, 121, 5, 34.3f, 126, STONE);
        block(-5, 21, 106.5f, 5, 40, 111, LIGHT);
        Node tide = lava(0, 15.6f, 116, 5, 5, "0");
        tide.setUserData("rise", 16.5f);
        tide.setUserData("speed", 1.6f);
        tide.setUserData("head", 1.6f);
        block(-5, 15, 111, 5, 16, 121, STONE);
        for (int i = 0; i < 10; i++) {
            // right, back, left, front
            float x = new float[] {1, 0, -1, 0}[i % 4];
            float z = new float[] {0, 1, 0, -1}[i % 4];
            piston(x * 7.1f, 17.8f + i * 1.8f, 116 + z * 7.1f, 1.8f + .2f * Math.abs(x), .3f, 1.8f + .2f * Math.abs(z), -x * 4.4f, 0, -z * 4.4f,
                    i % 2 == 0 ? "1100" : "0011");
        }
        lantern("shaft", "Outrun the Mountain", null, 0, 35.5f, 123.5f);
        return root;
    }

    private Node lava(float x, float y, float z, float hx, float hz, String pattern) {
        Node n = marker("lava", x, y, z);
        n.setUserData("x", hx);
        n.setUserData("z", hz);
        n.setUserData("pattern", pattern);
        return n;
    }

    private void lantern(String id, String name, String group, float x, float y, float z) {
        Node n = marker("lantern", x, y, z);
        n.setUserData("id", id);
        n.setUserData("name", name);
        if (group != null) {
            n.setUserData("group", group);
        }
    }

    /** A box whose top is at y, with the way it moves. */
    private void piston(float x, float y, float z, float hx, float hy, float hz, float mx, float my, float mz, String pattern) {
        Node n = marker("piston", x, y, z);
        n.setUserData("collide", false);
        n.setUserData("x", mx);
        n.setUserData("y", my);
        n.setUserData("z", mz);
        n.setUserData("pattern", pattern);
        Geometry g = shape(hx, hy, hz, COLUMN);
        g.setLocalTranslation(0, -hy, 0);
        n.attachChild(g);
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
