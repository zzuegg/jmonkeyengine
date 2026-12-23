package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;

/** Shows the solid shadows of one screen, with a glowing rim. */
final class ShadowView {

    private static final ColorRGBA NIGHT = new ColorRGBA(.035f, .02f, .11f, .93f);
    private static final ColorRGBA SIDE = new ColorRGBA(.07f, .04f, .22f, .97f);
    private static final ColorRGBA RIM = new ColorRGBA(.55f, .38f, 1.2f, 1);
    private static final float LIFT = .02f;
    private static final float RIM_WIDTH = .16f;

    private final ShadowScreen screen;
    private final Mesh mesh = new Mesh();
    private final Geometry geometry = new Geometry("Solid shadow", mesh);
    private FloatBuffer positions = BufferUtils.createFloatBuffer(0);
    private FloatBuffer colors = BufferUtils.createFloatBuffer(0);
    private int shown = -1;

    ShadowView(AssetManager assets, ShadowScreen screen) {
        this.screen = screen;
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setBoolean("VertexColor", true);
        m.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
        geometry.setMaterial(m);
        geometry.setQueueBucket(RenderQueue.Bucket.Transparent);
        geometry.setShadowMode(RenderQueue.ShadowMode.Off);
        geometry.setCullHint(Spatial.CullHint.Never);
    }

    Geometry getGeometry() {
        return geometry;
    }

    void update() {
        if (shown == screen.getVersion()) {
            return;
        }
        shown = screen.getVersion();
        int triangles = screen.getEdges().size() * 4;
        for (Shape s : screen.getPieces()) {
            triangles += s.size() - 2;
        }
        if (positions.capacity() < triangles * 9) {
            positions = BufferUtils.createFloatBuffer(triangles * 18);
            colors = BufferUtils.createFloatBuffer(triangles * 24);
            mesh.clearBuffer(VertexBuffer.Type.Position);
            mesh.clearBuffer(VertexBuffer.Type.Color);
        }
        positions.clear();
        colors.clear();
        float top = screen.getRise() + LIFT;
        for (Shape s : screen.getPieces()) {
            float[] p = s.points;
            for (int i = 2; i < p.length - 2; i += 2) {
                put(p[0], p[1], top, NIGHT);
                put(p[i], p[i + 1], top, NIGHT);
                put(p[i + 2], p[i + 3], top, NIGHT);
            }
        }
        ColorRGBA clear = RIM.clone();
        clear.a = 0;
        for (ShadowScreen.Edge e : screen.getEdges()) {
            float dx = e.bx() - e.ax();
            float dy = e.by() - e.ay();
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            if (length < 1e-4f) {
                continue;
            }
            float ix = -dy / length * RIM_WIDTH;
            float iy = dx / length * RIM_WIDTH;
            quad(e.ax(), e.ay(), top + .004f, RIM, e.bx(), e.by(), top + .004f, RIM,
                    e.bx() + ix, e.by() + iy, top + .004f, clear, e.ax() + ix, e.ay() + iy, top + .004f, clear);
            float foot = screen.getRise() > 0 ? 0 : -.12f;
            quad(e.ax(), e.ay(), foot, SIDE, e.bx(), e.by(), foot, SIDE, e.bx(), e.by(), top, SIDE, e.ax(), e.ay(), top, SIDE);
        }
        positions.flip();
        colors.flip();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, positions);
        mesh.setBuffer(VertexBuffer.Type.Color, 4, colors);
        mesh.updateCounts();
        mesh.updateBound();
        geometry.updateModelBound();
    }

    private void quad(float ax, float ay, float ah, ColorRGBA a, float bx, float by, float bh, ColorRGBA b,
            float cx, float cy, float ch, ColorRGBA c, float dx, float dy, float dh, ColorRGBA d) {
        put(ax, ay, ah, a);
        put(bx, by, bh, b);
        put(cx, cy, ch, c);
        put(ax, ay, ah, a);
        put(cx, cy, ch, c);
        put(dx, dy, dh, d);
    }

    private void put(float x, float y, float h, ColorRGBA c) {
        Vector3f p = screen.place(x, y, h);
        positions.put(p.x).put(p.y).put(p.z);
        colors.put(c.r).put(c.g).put(c.b).put(c.a);
    }
}
