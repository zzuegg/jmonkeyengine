package org.jmonkeyengine.games.jaime.worlds.maestro;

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

/** A grey stage, to try the duel before it has a proper place. */
final class TestStage {

    private static final ColorRGBA WOOD = new ColorRGBA(.42f, .28f, .18f, 1);
    private static final ColorRGBA DARK = new ColorRGBA(.16f, .13f, .17f, 1);
    private static final float RADIUS = 11;

    private final AssetManager assets;
    private final Node root = new Node("Maestro test");

    TestStage(AssetManager assets) {
        this.assets = assets;
    }

    Node build() {
        marker("spawn", 0, .1f, 20);
        marker("checkpoint", 2, 0, 17);
        marker("killzone", 0, -12, 0);
        cylinder(0, -1, 0, RADIUS + 1, 2, WOOD);
        box(0, -1, 17, 4, 1, 7, WOOD);
        for (int i = 0; i < 28; i++) {
            float a = FastMath.TWO_PI * (i + .5f) / 28;
            if (Math.min(a, FastMath.TWO_PI - a) > .3f) {      // the way in
                Geometry g = box(FastMath.sin(a) * (RADIUS + .6f), .3f, FastMath.cos(a) * (RADIUS + .6f), 1.35f, .3f, .3f, DARK);
                g.setLocalRotation(new Quaternion().fromAngleAxis(a, Vector3f.UNIT_Y));
            }
        }
        for (int i = 0; i < 24; i++) {                         // places for the audience
            float a = FastMath.TWO_PI * (i + .5f) / 24;
            marker("seat", FastMath.sin(a) * 14, -1, FastMath.cos(a) * 14).setLocalRotation(new Quaternion().fromAngleAxis(a + FastMath.PI, Vector3f.UNIT_Y));
        }
        cylinder(0, 1.5f, -13.5f, 2.2f, 3, DARK);              // his desk
        marker("stage", 0, 0, 0).setUserData("radius", RADIUS);
        marker("maestro", 0, 3, -13.5f);
        Node lantern = marker("lantern", 0, 1.3f, 5);
        lantern.setUserData("id", "maestro");
        lantern.setUserData("name", "The Last Word in Music");
        lantern.setUserData("group", Maestro.GROUP);
        Node gogo = marker("friend", -2.3f, 0, 14.5f);
        gogo.setUserData("who", "Gogo");
        gogo.setUserData("teaches", "CHEST_DRUM");
        gogo.setUserData("says", "The maestro says nobody can answer him.|Watch his notes, then dance them back. And drum loud!");
        gogo.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_Y));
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
