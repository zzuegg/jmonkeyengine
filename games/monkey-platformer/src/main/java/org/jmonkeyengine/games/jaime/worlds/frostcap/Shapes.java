package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import org.jmonkeyengine.games.jaime.Session;

/** Plain shapes for things that have no model yet. */
final class Shapes {

    private Shapes() {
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
