package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import org.jmonkeyengine.games.jaime.Session;

/** Makes models and plain shapes for the things of this world. */
final class Shapes {

    private Shapes() {
    }

    /** Gives a model made by the art scripts its materials. */
    static void dress(AssetManager assets, Spatial model) {
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry g && g.getMaterial().getName() != null && g.getMaterial().getName().indexOf('/') > 0) {
                String name = g.getMaterial().getName();
                Material m = assets.loadMaterial("Materials/" + name + ".j3m");
                m.setName(name);
                g.setMaterial(m);
            }
        });
        model.setShadowMode(ShadowMode.CastAndReceive);
    }

    /** A model of this world with its materials. */
    static Node model(AssetManager assets, String name) {
        Node n = (Node) assets.loadModel("Models/Frost/" + name + ".gltf");
        dress(assets, n);
        return n;
    }

    /** A mesh for Nature/Solid, whose vertex colors say how much ambient light there is. */
    static <T extends Mesh> T open(T mesh) {
        float[] color = new float[mesh.getVertexCount() * 4];
        for (int i = 0; i < color.length; i += 4) {
            color[i] = color[i + 3] = 1;
            color[i + 2] = .5f;
        }
        mesh.setBuffer(VertexBuffer.Type.Color, 4, color);
        return mesh;
    }

    static Geometry of(Session session, String name, Mesh mesh, ColorRGBA color) {
        return of(session.getAssets(), name, mesh, color);
    }

    static Geometry of(AssetManager assets, String name, Mesh mesh, ColorRGBA color) {
        Geometry g = new Geometry(name, mesh);
        Material m = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
        m.setColor("BaseColor", color);
        m.setFloat("Metallic", 0);
        m.setFloat("Roughness", color.a < 1 ? .15f : .8f);
        if (color.a < 1) {
            m.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
            g.setQueueBucket(RenderQueue.Bucket.Transparent);
        }
        g.setMaterial(m);
        g.setShadowMode(color.a < 1 ? ShadowMode.Receive : ShadowMode.CastAndReceive);
        return g;
    }
}
