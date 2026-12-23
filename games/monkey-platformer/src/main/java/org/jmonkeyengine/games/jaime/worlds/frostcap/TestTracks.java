package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/** Shows in the grey test level where balls have rolled: the newest flat marks on the ground. */
final class TestTracks {

    private static final int MARKS = 1500;

    private final FloatBuffer places = BufferUtils.createFloatBuffer(MARKS * 12);
    private final Mesh mesh = new Mesh();
    private final Geometry geometry;
    private int next;
    private float lastX;
    private float lastZ;
    private boolean changed;

    TestTracks(AssetManager assets) {
        ShortBuffer corners = BufferUtils.createShortBuffer(MARKS * 6);
        for (int i = 0; i < MARKS; i++) {
            for (int k : new int[] {0, 1, 2, 0, 2, 3}) {
                corners.put((short) (i * 4 + k));
            }
        }
        mesh.setBuffer(Type.Position, 3, places);
        mesh.setBuffer(Type.Index, 3, corners);
        geometry = new Geometry("Tracks", mesh);
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setColor("Color", new ColorRGBA(.40f, .52f, .66f, .10f));
        m.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        m.getAdditionalRenderState().setDepthWrite(false);
        geometry.setMaterial(m);
        geometry.setQueueBucket(RenderQueue.Bucket.Transparent);
        geometry.setCullHint(CullHint.Never);
        geometry.setShadowMode(RenderQueue.ShadowMode.Off);
    }

    void add(float x, float y, float z, float radius) {
        if (Math.abs(x - lastX) + Math.abs(z - lastZ) < .25f) {
            return;
        }
        lastX = x;
        lastZ = z;
        places.position(next * 12);
        float h = y + .015f;
        places.put(x - radius).put(h).put(z + radius).put(x + radius).put(h).put(z + radius);
        places.put(x + radius).put(h).put(z - radius).put(x - radius).put(h).put(z - radius);
        next = (next + 1) % MARKS;
        changed = true;
    }

    void update() {
        if (changed) {
            changed = false;
            places.clear();
            mesh.getBuffer(Type.Position).updateData(places);
        }
    }

    Geometry getGeometry() {
        return geometry;
    }
}
