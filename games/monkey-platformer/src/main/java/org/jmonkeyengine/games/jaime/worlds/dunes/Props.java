package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import org.jmonkeyengine.games.shared.level.LevelLoader;

/** Loads the models of this world, which assets-src/shifting-dunes makes, and builds the few that are only light. */
final class Props {

    static final ColorRGBA GOLD = new ColorRGBA(1, .8f, .3f, 1);
    static final ColorRGBA DUSK = new ColorRGBA(.35f, .22f, .7f, .8f);

    private final AssetManager assets;
    private final LevelLoader loader;

    Props(AssetManager assets) {
        this.assets = assets;
        loader = new LevelLoader(assets);
    }

    AssetManager getAssets() {
        return assets;
    }

    /** A new copy of a model that moves or changes. Those that stand still are part of the level. */
    Node load(String name) {
        Node model = loader.loadModel("Models/Dunes/" + name + ".gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        return model;
    }

    /** The shared material, so that a change shows everywhere. */
    Material material(String name) {
        return loader.material("Dunes/" + name, false);
    }

    /** The light that a mirror throws over the ground, from the height of the mirror. */
    Spatial beam(float start, float end, float halfWidth) {
        Mesh mesh = new Mesh();
        float w = halfWidth * .5f;
        mesh.setBuffer(VertexBuffer.Type.Position, 3, new float[]{0, 1.2f, 0, -w, .05f, start, w, .05f, start, -halfWidth, .05f, end, halfWidth, .05f, end});
        mesh.setBuffer(VertexBuffer.Type.Color, 4, BufferUtils.createFloatBuffer(
                1.2f, 1, .5f, .5f, 1, .85f, .4f, .4f, 1, .85f, .4f, .4f, 1, .85f, .4f, .08f, 1, .85f, .4f, .08f));
        mesh.setBuffer(VertexBuffer.Type.Index, 3, new short[]{1, 2, 4, 1, 4, 3, 0, 1, 3, 0, 4, 2, 0, 3, 4});
        mesh.updateBound();
        return glowing("Beam", mesh);
    }

    /** A soft upright column of light that can be seen over dunes. */
    Geometry pillar(float radius, float height) {
        int sides = 20;
        float[] position = new float[(sides + 1) * 6];
        float[] color = new float[(sides + 1) * 8];
        short[] index = new short[sides * 6];
        for (int i = 0; i <= sides; i++) {
            double a = i * Math.PI * 2 / sides;
            for (int k = 0; k < 2; k++) {
                int v = i * 2 + k;
                position[v * 3] = (float) Math.sin(a) * radius;
                position[v * 3 + 1] = k * height;
                position[v * 3 + 2] = (float) Math.cos(a) * radius;
                color[v * 4] = 1;
                color[v * 4 + 1] = .72f;
                color[v * 4 + 2] = .28f;
                color[v * 4 + 3] = k == 0 ? .5f : 0;
            }
            if (i < sides) {
                int v = i * 2;
                int[] q = {v, v + 2, v + 3, v, v + 3, v + 1};
                for (int k = 0; k < 6; k++) {
                    index[i * 6 + k] = (short) q[k];
                }
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, position);
        mesh.setBuffer(VertexBuffer.Type.Color, 4, color);
        mesh.setBuffer(VertexBuffer.Type.Index, 3, index);
        mesh.updateBound();
        return glowing("Pillar of light", mesh);
    }

    /** A bright ring on the ground with a soft column of light above it. */
    Spatial halo(float radius, float height, ColorRGBA color) {
        float[] outs = {radius * .78f, radius * .92f, radius * 1.35f, radius * .92f, radius * 1.02f};
        float[] ups = {.05f, .06f, .04f, .06f, height};
        float[] alphas = {0, .9f, 0, .5f, 0};
        int[][] bands = {{0, 1}, {1, 2}, {3, 4}};
        int sides = 32;
        FloatBuffer position = BufferUtils.createFloatBuffer((sides + 1) * outs.length * 3);
        FloatBuffer colors = BufferUtils.createFloatBuffer((sides + 1) * outs.length * 4);
        ShortBuffer index = BufferUtils.createShortBuffer(sides * bands.length * 6);
        for (int i = 0; i <= sides; i++) {
            double a = i * Math.PI * 2 / sides;
            for (int k = 0; k < outs.length; k++) {
                position.put((float) Math.sin(a) * outs[k]).put(ups[k]).put((float) Math.cos(a) * outs[k]);
                colors.put(color.r).put(color.g).put(color.b).put(alphas[k]);
            }
            for (int[] band : bands) {
                if (i < sides) {
                    int v = i * outs.length + band[0];
                    int w = i * outs.length + band[1];
                    int next = outs.length;
                    index.put((short) v).put((short) (v + next)).put((short) (w + next)).put((short) v).put((short) (w + next)).put((short) w);
                }
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, position.flip());
        mesh.setBuffer(VertexBuffer.Type.Color, 4, colors.flip());
        mesh.setBuffer(VertexBuffer.Type.Index, 3, index.flip());
        mesh.updateBound();
        return glowing("Halo", mesh);
    }

    private Geometry glowing(String name, Mesh mesh) {
        Geometry g = new Geometry(name, mesh);
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setBoolean("VertexColor", true);
        m.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.AlphaAdditive);
        m.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
        m.getAdditionalRenderState().setDepthWrite(false);
        g.setMaterial(m);
        g.setQueueBucket(RenderQueue.Bucket.Transparent);
        g.setShadowMode(ShadowMode.Off);
        return g;
    }
}
