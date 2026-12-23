package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.util.BufferUtils;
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

    /** A bright ring on the ground with a faint column of light above it, in many shells so that its edge is soft. */
    Spatial halo(float radius, float height, ColorRGBA color) {
        int shells = 9;
        float[] outs = new float[3 + shells * 2];
        float[] ups = new float[outs.length];
        float[] alphas = new float[outs.length];
        int[][] bands = new int[2 + shells][];
        System.arraycopy(new float[]{radius * .72f, radius * .92f, radius * 1.5f}, 0, outs, 0, 3);
        System.arraycopy(new float[]{.05f, .06f, .04f}, 0, ups, 0, 3);
        alphas[1] = 1;
        bands[0] = new int[]{0, 1};
        bands[1] = new int[]{1, 2};
        for (int i = 0; i < shells; i++) {
            float inner = (float) i / (shells - 1);            // 0 for the widest and lowest, 1 for the slimmest and highest
            int k = 3 + 2 * i;
            outs[k] = radius * (.95f - .6f * inner);
            outs[k + 1] = outs[k] * 1.12f;
            ups[k] = .06f;
            ups[k + 1] = height * (.45f + .55f * inner);
            alphas[k] = .055f;
            bands[2 + i] = new int[]{k, k + 1};
        }
        int sides = 32;
        float[] position = new float[(sides + 1) * outs.length * 3];
        float[] colors = new float[(sides + 1) * outs.length * 4];
        short[] index = new short[sides * bands.length * 6];
        int next = 0;
        for (int i = 0; i <= sides; i++) {
            float a = FastMath.TWO_PI * i / sides;
            for (int k = 0; k < outs.length; k++) {
                int v = i * outs.length + k;
                System.arraycopy(new float[]{FastMath.sin(a) * outs[k], ups[k], FastMath.cos(a) * outs[k]}, 0, position, v * 3, 3);
                System.arraycopy(new float[]{color.r, color.g, color.b, alphas[k]}, 0, colors, v * 4, 4);
            }
            for (int[] band : bands) {
                if (i < sides) {
                    int v = i * outs.length + band[0];
                    int w = i * outs.length + band[1];
                    for (int corner : new int[]{v, v + outs.length, w + outs.length, v, w + outs.length, w}) {
                        index[next++] = (short) corner;
                    }
                }
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, position);
        mesh.setBuffer(VertexBuffer.Type.Color, 4, colors);
        mesh.setBuffer(VertexBuffer.Type.Index, 3, index);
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
