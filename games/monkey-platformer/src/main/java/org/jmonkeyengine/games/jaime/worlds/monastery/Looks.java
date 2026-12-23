package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import org.jmonkeyengine.games.jaime.Session;

/** Makes the models of everything that moves. For now they are plain shapes. */
final class Looks {

    private static final ColorRGBA BRONZE = new ColorRGBA(.72f, .48f, .16f, 1);
    private static final ColorRGBA PAPER = new ColorRGBA(.95f, .88f, .72f, 1);
    private static final ColorRGBA RED = new ColorRGBA(.75f, .16f, .10f, 1);
    private static final ColorRGBA WHITE = new ColorRGBA(.95f, .96f, 1, 1);
    private static final ColorRGBA GREY = new ColorRGBA(.30f, .32f, .42f, 1);
    private static final ColorRGBA DARK = new ColorRGBA(.05f, .05f, .08f, 1);

    private Looks() {
    }

    static Node model(Session session, String name) {
        AssetManager assets = session.getAssets();
        Node n = new Node(name);
        switch (name) {
            case "Bell" -> {
                ball(assets, n, BRONZE, .7f, 0, -.9f, 0, 1, 1.15f, 1);
                box(assets, n, RED, .07f, .5f, .07f, 0, 0, 0);
                box(assets, n, PAPER, .22f, .4f, .02f, 0, -2.1f, 0);
            }
            case "Boat" -> {
                box(assets, n, PAPER, 1.1f, .15f, 2.2f, 0, 0, 0);
                box(assets, n, PAPER, .08f, .35f, 2.2f, 1.1f, .3f, 0);
                box(assets, n, PAPER, .08f, .35f, 2.2f, -1.1f, .3f, 0);
                box(assets, n, RED, .3f, .5f, .1f, 0, .6f, 2.2f);
            }
            case "Storm" -> {
                ball(assets, n, GREY, 1.3f, 0, 0, 0, 1.4f, .8f, 1.1f);
                ball(assets, n, GREY, 1, 1.3f, .3f, .3f, 1, .8f, 1);
                ball(assets, n, GREY, 1, -1.3f, .2f, -.2f, 1, .8f, 1);
            }
            case "Kite" -> {
                box(assets, n, RED, 1, .03f, .55f, 0, 0, 0);
                box(assets, n, PAPER, .08f, .05f, .9f, 0, 0, 0);
                box(assets, n, PAPER, .05f, .02f, .8f, 0, 0, -1.6f);
                ball(assets, n, GREY, .22f, 0, .3f, 0, 1, 1.2f, 1);
            }
            case "Goat" -> {
                box(assets, n, WHITE, .32f, .3f, .55f, 0, .75f, 0);
                box(assets, n, WHITE, .2f, .2f, .22f, 0, 1.15f, .65f);
                box(assets, n, BRONZE, .08f, .08f, .28f, .2f, 1.42f, .5f);
                box(assets, n, BRONZE, .08f, .08f, .28f, -.2f, 1.42f, .5f);
                for (int i = 0; i < 4; i++) {
                    box(assets, n, GREY, .08f, .24f, .08f, i % 2 == 0 ? .2f : -.2f, .24f, i < 2 ? .38f : -.38f);
                }
            }
            case "Cloudlet" -> cloud(assets, n, WHITE);
            case "CloudChild" -> {
                cloud(assets, n, new ColorRGBA(1, .86f, .90f, 1));
                ball(assets, n, DARK, .09f, .22f, .15f, .95f, 1, 1.5f, 1);
                ball(assets, n, DARK, .09f, -.22f, .15f, .95f, 1, 1.5f, 1);
                n.scale(.75f);
                Node outer = new Node(name);
                outer.attachChild(n);
                return outer;
            }
            case "Pinwheel" -> {
                box(assets, n, RED, .5f, .1f, .02f, 0, 0, 0);
                box(assets, n, PAPER, .1f, .5f, .02f, 0, 0, 0);
            }
            default -> throw new IllegalArgumentException(name);
        }
        return n;
    }

    private static void cloud(AssetManager assets, Node n, ColorRGBA color) {
        ball(assets, n, color, .9f, 0, 0, 0, 1.1f, .9f, 1);
        ball(assets, n, color, .6f, .8f, -.1f, .1f, 1, .9f, 1);
        ball(assets, n, color, .6f, -.8f, -.15f, 0, 1, .9f, 1);
        ball(assets, n, color, .55f, .1f, .5f, -.2f, 1, .9f, 1);
    }

    private static void ball(AssetManager assets, Node to, ColorRGBA color, float radius, float x, float y, float z, float sx, float sy, float sz) {
        Geometry g = add(assets, to, new Sphere(12, 18, radius), color, x, y, z);
        g.setLocalScale(sx, sy, sz);
    }

    private static void box(AssetManager assets, Node to, ColorRGBA color, float hx, float hy, float hz, float x, float y, float z) {
        add(assets, to, new Box(hx, hy, hz), color, x, y, z);
    }

    private static Geometry add(AssetManager assets, Node to, Mesh mesh, ColorRGBA color, float x, float y, float z) {
        Geometry g = new Geometry("Part", mesh);
        Material m = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
        m.setColor("BaseColor", color);
        m.setFloat("Metallic", 0);
        m.setFloat("Roughness", .8f);
        g.setMaterial(m);
        g.setShadowMode(ShadowMode.CastAndReceive);
        g.setLocalTranslation(x, y, z);
        to.attachChild(g);
        return g;
    }

    /** Lets a model shine. @param strength from 0 to 1 */
    static void glow(Spatial model, float strength) {
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry g) {
                Material m = g.getMaterial();
                if (strength > .01f) {
                    ColorRGBA base = m.getParamValue("BaseColor");
                    m.setColor("Emissive", new ColorRGBA(base.r * strength, base.g * strength, base.b * strength, 1));
                } else if (m.getParam("Emissive") != null) {
                    m.clearParam("Emissive");
                }
            }
        });
    }
}
