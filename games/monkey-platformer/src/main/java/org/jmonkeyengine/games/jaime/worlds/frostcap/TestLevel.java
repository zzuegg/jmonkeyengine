package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.asset.AssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;

/** Grey boxes that show each idea of the snowball once. White is snow, brown is warm, and dark is bare rock. */
final class TestLevel {

    private static final ColorRGBA SNOW = new ColorRGBA(.80f, .85f, .92f, 1);
    private static final ColorRGBA ROCK = new ColorRGBA(.24f, .26f, .32f, 1);
    private static final ColorRGBA WARM = new ColorRGBA(.42f, .25f, .17f, 1);
    private static final ColorRGBA ICE = new ColorRGBA(.45f, .78f, .95f, .6f);

    private final AssetManager assets;
    private final Node root = new Node("Frost test");

    TestLevel(AssetManager assets) {
        this.assets = assets;
    }

    Node build() {
        marker("spawn", 0, .1f, 0);
        marker("killzone", 0, -14, 0);
        block(-12, -4, -6, 12, 0, 36, SNOW);
        walls(-6, 34, -4, 7);
        // 1. The wall of ice: only a big ball breaks it
        block(-12, 0, 34, -2.6f, 7, 36, ROCK);
        block(2.6f, 0, 34, 12, 7, 36, ROCK);
        block(-2.6f, 5, 34, 2.6f, 7, 36, ROCK);
        ice(-2.6f, 0, 34.5f, 2.6f, 5, 35.5f, 1.0f, 0, "wall");
        lantern("wall", "Roll With It", "wall", -5, 1.4f, 39);
        // 2. Three steam holes on one pipe
        block(-12, -4, 36, 12, 0, 68, SNOW);
        walls(36, 68, -4, 12);
        vent(-6, 0, 52, .62f, "three", 1.9f);
        vent(6, 0, 52, .62f, "three", 1.9f);
        vent(0, 0, 64.5f, .62f, "three", 1.9f);
        block(-12, 0, 66, 12, 7, 74, ROCK);
        lantern("steam", "Under Pressure", null, 5, 8.4f, 71);
        // a ramp of rock around the ledge, for those who go on without the lantern
        // 3. The boiling lake: the boat melts
        block(-12, 3, 74, 12, 7, 96, SNOW);
        walls(68, 146, -4, 16);
        block(-12, -4, 96, 12, 2, 124, ROCK);
        kettle(0, 6.4f, 110, 24, 28);
        block(-12, -4, 124, 12, 7, 148, SNOW);
        lantern("lake", "A Boat for One Trip", null, -5, 8.4f, 128);
        // 4. Imps: bigger balls swallow smaller ones
        for (int i = 0; i < 3; i++) {
            Node imp = marker("imp", -6 + 6 * i, 7, 141 - (i == 1 ? 0 : 3));
            imp.setUserData("group", "imps");
            imp.setUserData("radius", 11f);
            imp.setLocalRotation(new com.jme3.math.Quaternion().fromAngleAxis(FastMath.PI, com.jme3.math.Vector3f.UNIT_Y));
        }
        lantern("imps", "Rolled Up", "imps", 5, 8.4f, 130);
        // 5. Too big for the gate: the warm floor makes it smaller, and the hole behind it wants what is left
        block(-12, 7, 146, -1.0f, 15, 148, ROCK);
        block(1.0f, 7, 146, 12, 15, 148, ROCK);
        block(-1.0f, 10.5f, 146, 1.0f, 15, 148, ROCK);
        block(-12, -4, 148, 12, 7, 166, ROCK);
        bare(0, 7, 157, 24, 4, 20);
        warm(0, 7, 143.5f, 8, 3, 6, .16f);
        block(-4, 7, 140.5f, 4, 7.01f, 146.5f, WARM);
        walls(146, 200, -4, 24);
        vent(-5, 7, 156, .62f, "two", 2.7f);
        vent(5, 7, 158.5f, .62f, "two", 2.7f);
        block(-12, 7, 160, 12, 13, 166, ROCK);
        lantern("gate", "Slim Fit", null, 0, 14.4f, 163);
        // 6. The snow monkey throws him up
        block(-12, 5, 166, 12, 13, 184, SNOW);
        block(-12, 5, 184, 12, 21.5f, 190, ROCK);
        lantern("friend", "A Friend of Snow", null, 0, 23, 187);
        // 7. The hot porcupine opens a door of ice, and frozen it is a step
        Node porcupine = marker("porcupine", 8, 13, 181);
        porcupine.setUserData("radius", 8f);
        block(9, 13, 170.8f, 12, 17, 172, ROCK);
        block(9, 13, 176, 12, 17, 177.2f, ROCK);
        block(8.6f, 16, 170.8f, 12, 17, 177.2f, ROCK);
        ice(8.6f, 13, 172, 9, 16, 176, 0, 2.5f, "door");
        lantern("door", "Warm Welcome", "door", 4, 14.4f, 169);
        return root;
    }

    private void walls(float z0, float z1, float low, float high) {
        block(-14, low, z0, -12, high, z1, ROCK);
        block(12, low, z0, 14, high, z1, ROCK);
    }

    private void vent(float x, float y, float z, float radius, String pipe, float height) {
        Node n = marker("vent", x, y, z);
        n.setUserData("radius", radius);
        n.setUserData("pipe", pipe);
        n.setUserData("height", height);
    }

    private void kettle(float x, float y, float z, float sx, float sz) {
        Node n = marker("kettle", x, y, z);
        n.setUserData("x", sx);
        n.setUserData("z", sz);
        n.setUserData("deep", 5f);
    }

    private void bare(float x, float y, float z, float sx, float sy, float sz) {
        size(marker("bare", x, y, z), sx, sy, sz);
    }

    private void warm(float x, float y, float z, float sx, float sy, float sz, float heat) {
        size(marker("warm", x, y, z), sx, sy, sz).setUserData("heat", heat);
    }

    private static Node size(Node n, float x, float y, float z) {
        n.setUserData("x", x);
        n.setUserData("y", y);
        n.setUserData("z", z);
        return n;
    }

    private void ice(float x0, float y0, float z0, float x1, float y1, float z1, float breaks, float melts, String group) {
        Node n = marker("ice", (x0 + x1) / 2, y0, (z0 + z1) / 2);
        n.setUserData("breaks", breaks);
        n.setUserData("melts", melts);
        n.setUserData("group", group);
        n.setUserData("collide", false);
        Geometry g = Shapes.of(assets, "Ice", new Box((x1 - x0) / 2, (y1 - y0) / 2, (z1 - z0) / 2), ICE);
        g.setLocalTranslation(0, (y1 - y0) / 2, 0);
        n.attachChild(g);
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
        Geometry g = Shapes.of(assets, "Block", new Box((x1 - x0) / 2, (y1 - y0) / 2, (z1 - z0) / 2), color);
        g.setLocalTranslation((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2);
        root.attachChild(g);
    }
}
