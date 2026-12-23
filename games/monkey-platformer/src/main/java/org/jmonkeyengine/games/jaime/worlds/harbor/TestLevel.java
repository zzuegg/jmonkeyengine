package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;

/**
 * Grey boxes that prove the idea: timber that rises in the light, stones that only the fog carries, both on one way,
 * and a lighthouse that shows how much was hidden.
 */
final class TestLevel {

    private static final ColorRGBA STONE = new ColorRGBA(.34f, .35f, .37f, 1);
    private static final ColorRGBA WOOD = new ColorRGBA(.34f, .22f, .13f, 1);
    private static final ColorRGBA HOUSE = new ColorRGBA(.42f, .40f, .38f, 1);
    private static final ColorRGBA FOG = new ColorRGBA(.36f, .44f, .58f, 1);

    private final AssetManager assets;
    private final Node root = new Node("Harbor test");

    TestLevel(AssetManager assets) {
        this.assets = assets;
    }

    Node build() {
        marker("spawn", 0, .1f, -4);
        marker("killzone", 0, -5, 0);
        // 1. The lantern wakes the first planks of the pier. The others need it closer.
        quay(-5, -6, 5, 6);
        stand(3, 1, 8, true);
        pier(0, 6, 18);
        // 2. A second stand. With the lantern in his hands the stones of fog melt, so it has to stay behind.
        quay(-5, 18, 5, 30);
        stand(3, 22, 7.5f, false);
        for (int i = 0; i < 3; i++) {
            fogStone(i % 2 == 0 ? -1 : 1, 0, 32.8f + i * 3.5f);
        }
        marker("hushling", 5, 1.4f, 37);
        marker("hushling", -6, 1.4f, 40);
        // 3. The next lantern is carried over timber to the lighthouse.
        quay(-5, 43, 5, 55);
        stand(3, 47, 6, true);
        pier(-1, 55, 69);
        quay(-6, 69, 6, 81);
        block(-2, 0, 74, 2, 2.2f, 78, STONE);
        block(-2, 0, 72, 2, .75f, 74, STONE);
        block(-2, .75f, 73, 2, 1.5f, 74, STONE);
        Node light = marker("stand", 0, 2.2f, 76);
        light.setUserData("radius", 75f);
        block(-.25f, 2.2f, 75.75f, .25f, 3.1f, 76.25f, WOOD);
        town();
        annex();
        return root;
    }

    /** Far away from the way: a rack where great lanterns arrive, a moth, and a ray of mist that crosses the gap. */
    private void annex() {
        quay(-60, 0, -50, 10);
        stand(-55, 6, 8, true);
        stand(-58, 2, 5, false).setUserData("rack", 1);
        stand(-52, 2, 5, false).setUserData("id", "corner");
        marker("wickmoth", -55, 3, 17);
        Node ray = fogStone(-55, 0, 17);
        ray.setUserData("kind", "mistray");
        ray.setUserData("z", 12);
        ray.setUserData("period", 8);
        quay(-60, 31, -50, 40);
    }

    /** Houses on stilts that nobody sees before the end. */
    private void town() {
        float[][] houses = {{-17, 4, 3}, {-24, 18, 5}, {-15, 34, 4}, {-20, 50, 6}, {-16, 66, 4}, {17, 10, 4}, {23, 26, 6}, {16, 42, 3},
                {20, 58, 5}, {15, 72, 4}, {-28, 74, 8}, {29, 78, 9}, {-8, 96, 6}, {9, 100, 8}};
        for (float[] h : houses) {
            float x = h[0];
            float z = h[1];
            block(x - 4, -.4f, z - 4, x + 4, 0, z + 4, WOOD);
            for (int i = 0; i < 4; i++) {
                float px = x + (i % 2 * 2 - 1) * 3.4f;
                float pz = z + (i / 2 * 2 - 1) * 3.4f;
                block(px - .2f, -6, pz - .2f, px + .2f, -.4f, pz + .2f, WOOD);
            }
            block(x - 2.8f, 0, z - 2.8f, x + 2.8f, h[2], z + 2.8f, HOUSE);
            block(x - 3.4f, h[2], z - 3.4f, x + 3.4f, h[2] + .5f, z + 3.4f, WOOD);
            block(x - 2, h[2] + .5f, z - 2, x + 2, h[2] + 1.3f, z + 2, WOOD);
        }
    }

    private void quay(float x0, float z0, float x1, float z1) {
        block(x0, -7, z0, x1, 0, z1, STONE);
    }

    private void pier(float x, float from, float to) {
        for (float z = from; z < to - .1f; z++) {
            Node n = marker("timber", x, 0, z + .5f);
            n.setUserData("collide", false);
            Geometry g = shape(new Box(1.3f, .12f, .46f), WOOD);
            g.setLocalTranslation(0, -.12f, 0);
            n.attachChild(g);
        }
    }

    private Node fogStone(float x, float y, float z) {
        Node n = marker("fogstone", x, y, z);
        n.setUserData("collide", false);
        Geometry g = shape(new Sphere(14, 20, 1), FOG);
        g.setLocalTranslation(0, -.45f, 0);
        g.setLocalScale(1.9f, .5f, 1.9f);
        g.setShadowMode(ShadowMode.Receive);
        n.attachChild(g);
        Geometry solid = new Geometry("Solid", new Cylinder(2, 18, 1.75f, .5f, true));   // flat, so that he does not slip
        solid.rotate(FastMath.HALF_PI, 0, 0);
        solid.setLocalTranslation(0, -.25f, 0);
        n.attachChild(solid);
        return n;
    }

    private Node stand(float x, float z, float radius, boolean lantern) {
        Node n = marker("stand", x, 0, z);
        n.setUserData("radius", radius);
        n.setUserData("lantern", lantern ? 1 : 0);
        block(x - .22f, 0, z - .22f, x + .22f, .85f, z + .22f, WOOD);
        return n;
    }

    private Node marker(String kind, float x, float y, float z) {
        Node n = new Node(kind);
        n.setLocalTranslation(x, y, z);
        n.setUserData("kind", kind);
        root.attachChild(n);
        return n;
    }

    private void block(float x0, float y0, float z0, float x1, float y1, float z1, ColorRGBA color) {
        Geometry g = shape(new Box((x1 - x0) / 2, (y1 - y0) / 2, (z1 - z0) / 2), color);
        g.setLocalTranslation((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2);
        root.attachChild(g);
    }

    private Geometry shape(Mesh mesh, ColorRGBA color) {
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
