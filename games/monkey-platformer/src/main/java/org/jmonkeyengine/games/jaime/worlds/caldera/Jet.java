package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture.WrapMode;

/** A column of steam or hot air: two open shells, the inner one narrower and faster. It stands on the origin, 1 high. */
final class Jet {

    private static final int SIDES = 24;

    private final Node node = new Node("Jet");
    private final Material[] shells = new Material[2];

    /**
     * @param foot the radius at the ground
     * @param top the radius at the upper end
     * @param speed heights per second
     */
    Jet(AssetManager assets, float foot, float top, float speed, ColorRGBA color, ColorRGBA footColor) {
        for (int i = 0; i < shells.length; i++) {
            float wide = i == 0 ? 1 : .62f;
            Geometry g = new Geometry("Steam", shell(foot * wide, top * wide));
            Material m = new Material(assets, "MatDefs/Caldera/Jet.j3md");
            Texture noise = assets.loadTexture("Textures/Caldera/LavaNoise.png");
            noise.setWrap(WrapMode.Repeat);
            m.setTexture("Noise", noise);
            m.setColor("Color", color);
            m.setColor("Foot", footColor);
            m.setFloat("Speed", speed * (1 + .4f * i));
            g.setMaterial(m);
            g.setQueueBucket(RenderQueue.Bucket.Transparent);
            g.setShadowMode(ShadowMode.Off);
            shells[i] = m;
            node.attachChild(g);
        }
    }

    private static Mesh shell(float foot, float top) {
        float[] position = new float[(SIDES + 1) * 6];
        float[] normal = new float[(SIDES + 1) * 6];
        float[] at = new float[(SIDES + 1) * 4];
        int[] index = new int[SIDES * 6];
        for (int i = 0; i <= SIDES; i++) {
            float x = (float) Math.cos(Math.PI * 2 * i / SIDES);
            float z = (float) Math.sin(Math.PI * 2 * i / SIDES);
            for (int k = 0; k < 2; k++) {
                int v = i * 2 + k;
                float r = k == 0 ? foot : top;
                position[v * 3] = x * r;
                position[v * 3 + 1] = k;
                position[v * 3 + 2] = z * r;
                normal[v * 3] = x;
                normal[v * 3 + 2] = z;
                at[v * 2] = (float) i / SIDES;
                at[v * 2 + 1] = k;
            }
            if (i < SIDES) {
                int v = i * 2;
                System.arraycopy(new int[] {v, v + 1, v + 2, v + 2, v + 1, v + 3}, 0, index, i * 6, 6);
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, position);
        mesh.setBuffer(Type.Normal, 3, normal);
        mesh.setBuffer(Type.TexCoord, 2, at);
        mesh.setBuffer(Type.Index, 3, index);
        mesh.updateBound();
        return mesh;
    }

    Node getNode() {
        return node;
    }

    /** Adds light instead of covering what is behind, for hot air. */
    Jet glowing() {
        for (Material m : shells) {
            m.getAdditionalRenderState().setBlendMode(BlendMode.AlphaAdditive);
        }
        return this;
    }

    /** @param strength 0 hides it */
    void show(float height, float width, float strength) {
        node.setLocalScale(width, Math.max(.01f, height), width);
        node.setCullHint(strength > .01f ? Node.CullHint.Inherit : Node.CullHint.Always);
        for (Material m : shells) {
            m.setFloat("Strength", strength);
        }
    }
}
