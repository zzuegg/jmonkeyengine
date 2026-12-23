package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import com.jme3.util.BufferUtils;

/** Plain stand-ins for the things of this world, until they have their models. */
final class Props {

    static final ColorRGBA GOLD = new ColorRGBA(1, .8f, .3f, 1);
    static final ColorRGBA DUSK = new ColorRGBA(.35f, .22f, .7f, .8f);
    private static final ColorRGBA STONE = new ColorRGBA(.55f, .40f, .24f, 1);

    private Props() {
    }

    static Geometry shape(AssetManager assets, Mesh mesh, ColorRGBA color, float metal, float rough, float x, float y, float z) {
        Geometry g = new Geometry("Part", mesh);
        Material m = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
        m.setColor("BaseColor", color);
        m.setFloat("Metallic", metal);
        m.setFloat("Roughness", rough);
        g.setMaterial(m);
        g.setShadowMode(ShadowMode.CastAndReceive);
        g.setLocalTranslation(x, y, z);
        return g;
    }

    private static Geometry upright(Geometry cylinder) {
        cylinder.setLocalRotation(new Quaternion().fromAngleAxis(-FastMath.HALF_PI, Vector3f.UNIT_X));
        return cylinder;
    }

    static Node dial(AssetManager assets) {
        Node n = new Node("Dial");
        n.attachChild(upright(shape(assets, new Cylinder(2, 24, 1.1f, .24f, true), GOLD, .8f, .35f, 0, .12f, 0)));
        n.attachChild(shape(assets, new Box(.06f, .55f, .45f), STONE, 0, .8f, 0, .7f, 0));
        n.attachChild(shape(assets, new Box(.12f, .05f, .2f), new ColorRGBA(.6f, .08f, .05f, 1), 0, .5f, 0, .27f, .85f));
        return n;
    }

    static Node hourglass(AssetManager assets) {
        Node pivot = new Node("Hourglass");
        Node n = new Node("Turning");
        for (int s = -1; s <= 1; s += 2) {
            n.attachChild(upright(shape(assets, new Cylinder(2, 20, .5f, .1f, true), GOLD, .8f, .35f, 0, s * .7f, 0)));
            Geometry glass = shape(assets, new com.jme3.scene.shape.Dome(Vector3f.ZERO, 2, 16, .4f, false), new ColorRGBA(.9f, .7f, .35f, 1), 0, .2f, 0, s * .65f, 0);
            glass.setLocalScale(1, -s * 1.6f, 1);
            n.attachChild(glass);
        }
        n.setLocalTranslation(0, .85f, 0);
        pivot.attachChild(n);
        return pivot;
    }

    static Node eye(AssetManager assets, boolean wantsLight) {
        Node n = new Node("Eye");
        n.attachChild(shape(assets, new Box(.7f, .2f, .7f), STONE, 0, .9f, 0, .1f, 0));
        ColorRGBA iris = wantsLight ? new ColorRGBA(1, .6f, .1f, 1) : new ColorRGBA(.35f, .25f, .9f, 1);
        Geometry ball = shape(assets, new Sphere(16, 24, .5f), iris, .1f, .15f, 0, .45f, 0);
        n.attachChild(ball);
        Node lid = new Node("Lid");
        Geometry half = shape(assets, new com.jme3.scene.shape.Dome(Vector3f.ZERO, 12, 24, .54f, false), STONE, 0, .8f, 0, 0, 0);
        lid.attachChild(half);
        lid.setLocalTranslation(0, .45f, 0);
        n.attachChild(lid);
        return n;
    }

    static Node scarab(AssetManager assets) {
        Node n = new Node("Scarab");
        ColorRGBA shell = new ColorRGBA(.05f, .25f, .32f, 1);
        Geometry body = shape(assets, new Sphere(16, 24, .7f), shell, .6f, .25f, 0, .45f, 0);
        body.setLocalScale(1, .6f, 1.25f);
        n.attachChild(body);
        n.attachChild(shape(assets, new Sphere(12, 16, .33f), shell, .6f, .25f, 0, .4f, .95f));
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i < 3; i++) {
                n.attachChild(shape(assets, new Box(.32f, .05f, .05f), new ColorRGBA(.02f, .05f, .07f, 1), 0, .5f, s * .85f, .16f, -.5f + i * .5f));
            }
        }
        Geometry mirror = shape(assets, new Cylinder(2, 28, .62f, .07f, true), ColorRGBA.White, 1, .05f, 0, 1.15f, -.1f);
        mirror.setLocalRotation(new Quaternion().fromAngleAxis(-.6f, Vector3f.UNIT_X));
        n.attachChild(mirror);
        return n;
    }

    /** A flat fan of light that lies on the ground. */
    static Spatial beam(AssetManager assets, float start, float end, float halfWidth) {
        Mesh mesh = new Mesh();
        float w = halfWidth * .5f;
        mesh.setBuffer(VertexBuffer.Type.Position, 3, new float[]{0, 1.1f, 0, -w, .05f, start, w, .05f, start, -halfWidth, .05f, end, halfWidth, .05f, end});
        mesh.setBuffer(VertexBuffer.Type.Color, 4, BufferUtils.createFloatBuffer(
                1.2f, 1, .5f, .5f, 1, .85f, .4f, .4f, 1, .85f, .4f, .4f, 1, .85f, .4f, .08f, 1, .85f, .4f, .08f));
        mesh.setBuffer(VertexBuffer.Type.Index, 3, new short[]{1, 2, 4, 1, 4, 3, 0, 1, 3, 0, 4, 2, 0, 3, 4});
        mesh.updateBound();
        Geometry g = new Geometry("Beam", mesh);
        g.setMaterial(glow(assets));
        g.setQueueBucket(RenderQueue.Bucket.Transparent);
        g.setShadowMode(ShadowMode.Off);
        return g;
    }

    static Material glow(AssetManager assets) {
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setBoolean("VertexColor", true);
        m.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.AlphaAdditive);
        m.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
        m.getAdditionalRenderState().setDepthWrite(false);
        return m;
    }
}
