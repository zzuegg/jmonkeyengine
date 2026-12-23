package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;

/**
 * Shows the solid shadows of one screen: a piece of night whose outline glows like the last light of dusk, so that
 * nobody takes it for an ordinary shadow. See MatDefs/Dunes/SolidShadow for what the texture coordinates mean.
 */
final class ShadowView {

    private static final float LIFT = .02f;
    private static final float RIM_WIDTH = .55f;
    private static final float GLOW_WIDTH = .8f;
    private static final float TOP = 0;
    private static final float SIDE = 1;
    private static final float GLOW = 2;

    private final ShadowScreen screen;
    private final Node node = new Node("Solid shadows");
    private final Layer body;
    private final Layer rim;
    private final Layer glow;
    private int shown = -1;

    /** A mesh that is written anew whenever the shadows change. */
    private static final class Layer {
        final Mesh mesh = new Mesh();
        final Geometry geometry;
        FloatBuffer positions = BufferUtils.createFloatBuffer(0);
        FloatBuffer kinds = BufferUtils.createFloatBuffer(0);

        Layer(String name, Material material, RenderQueue.Bucket bucket) {
            geometry = new Geometry(name, mesh);
            geometry.setMaterial(material);
            geometry.setQueueBucket(bucket);
            geometry.setShadowMode(RenderQueue.ShadowMode.Off);
            geometry.setCullHint(Spatial.CullHint.Always);
        }

        void begin(int triangles) {
            if (positions.capacity() < triangles * 9) {
                positions = BufferUtils.createFloatBuffer(triangles * 18);
                kinds = BufferUtils.createFloatBuffer(triangles * 12);
                mesh.clearBuffer(VertexBuffer.Type.Position);
                mesh.clearBuffer(VertexBuffer.Type.TexCoord);
            }
            positions.clear();
            kinds.clear();
        }

        void end() {
            positions.flip();
            kinds.flip();
            geometry.setCullHint(positions.limit() == 0 ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
            if (positions.limit() == 0) {
                return;
            }
            mesh.setBuffer(VertexBuffer.Type.Position, 3, positions);
            mesh.setBuffer(VertexBuffer.Type.TexCoord, 2, kinds);
            mesh.updateCounts();
            mesh.updateBound();
            geometry.updateModelBound();
        }
    }

    ShadowView(Props props, ShadowScreen screen) {
        this.screen = screen;
        body = new Layer("Night", props.material("SolidShadow"), RenderQueue.Bucket.Opaque);
        rim = new Layer("Rim", props.material("ShadowRim"), RenderQueue.Bucket.Transparent);
        glow = new Layer("Afterglow", props.material("Afterglow"), RenderQueue.Bucket.Transparent);
        node.attachChild(body.geometry);
        node.attachChild(rim.geometry);
        node.attachChild(glow.geometry);
    }

    Node getNode() {
        return node;
    }

    void update() {
        if (shown == screen.getVersion()) {
            return;
        }
        shown = screen.getVersion();
        int triangles = screen.getEdges().size() * 2;
        for (Shape s : screen.getPieces()) {
            triangles += s.size() - 2;
        }
        body.begin(triangles);
        glow.begin(screen.getEdges().size() * 2);
        rim.begin(screen.getEdges().size() * screen.getPieces().size() * 6);
        float top = screen.getRise() + LIFT;
        for (Shape s : screen.getPieces()) {
            float[] p = s.points;
            for (int i = 2; i < p.length - 2; i += 2) {
                put(body, p[0], p[1], top, 0, TOP);
                put(body, p[i], p[i + 1], top, 0, TOP);
                put(body, p[i + 2], p[i + 3], top, 0, TOP);
            }
        }
        for (ShadowScreen.Edge e : screen.getEdges()) {
            float dx = e.bx() - e.ax();
            float dy = e.by() - e.ay();
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            if (length < 1e-4f) {
                continue;
            }
            float inX = -dy / length;
            float inY = dx / length;
            rim(e, top + .004f, inX, inY);
            strip(glow, e, LIFT * .5f, -inX * GLOW_WIDTH, -inY * GLOW_WIDTH, GLOW);
            float foot = screen.getRise() > 0 ? 0 : -.12f;
            put(body, e.ax(), e.ay(), foot, 0, SIDE);
            put(body, e.bx(), e.by(), foot, 0, SIDE);
            put(body, e.bx(), e.by(), top, 1, SIDE);
            put(body, e.ax(), e.ay(), foot, 0, SIDE);
            put(body, e.bx(), e.by(), top, 1, SIDE);
            put(body, e.ax(), e.ay(), top, 1, SIDE);
        }
        body.end();
        rim.end();
        glow.end();
    }

    /**
     * The band inside of an edge, cut to the shadow. Bands overlap at corners, where the material shows the brighter one,
     * so together they are as bright as the outline is near.
     */
    private void rim(ShadowScreen.Edge e, float height, float inX, float inY) {
        float x = inX * RIM_WIDTH;
        float y = inY * RIM_WIDTH;
        Shape band = new Shape(e.ax(), e.ay(), e.bx(), e.by(), e.bx() + x, e.by() + y, e.ax() + x, e.ay() + y);
        for (Shape piece : screen.getPieces()) {
            Shape seen = band.and(piece);
            if (seen == null) {
                continue;
            }
            float[] p = seen.points;
            for (int i = 2; i < p.length - 2; i += 2) {
                for (int k : new int[]{0, i, i + 2}) {
                    float away = (p[k] - e.ax()) * inX + (p[k + 1] - e.ay()) * inY;
                    put(rim, p[k], p[k + 1], height, 1 - away / RIM_WIDTH, TOP);
                }
            }
        }
    }

    /** A band along an edge that fades out sideways. */
    private void strip(Layer to, ShadowScreen.Edge e, float height, float x, float y, float kind) {
        put(to, e.ax(), e.ay(), height, 1, kind);
        put(to, e.bx(), e.by(), height, 1, kind);
        put(to, e.bx() + x, e.by() + y, height, 0, kind);
        put(to, e.ax(), e.ay(), height, 1, kind);
        put(to, e.bx() + x, e.by() + y, height, 0, kind);
        put(to, e.ax() + x, e.ay() + y, height, 0, kind);
    }

    private void put(Layer to, float x, float y, float height, float rim, float kind) {
        Vector3f p = screen.place(x, y, height);
        to.positions.put(p.x).put(p.y).put(p.z);
        to.kinds.put(rim).put(kind);
    }
}
