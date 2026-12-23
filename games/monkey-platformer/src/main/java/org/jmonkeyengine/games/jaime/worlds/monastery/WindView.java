package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.texture.Texture;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Shows the wind as brush strokes in the air. The graphics card moves and ages them; here they only grow. */
final class WindView {

    private static final int STRANDS = 3;
    private static final int PARTS = 3;                        // between two points of the flight
    private static final float FAR = 1e6f;

    private final Node node = new Node("Wind");
    private final AssetManager assets;
    private final List<Ribbon> ribbons = new ArrayList<>();

    WindView(AssetManager assets) {
        this.assets = assets;
        node.setCullHint(Node.CullHint.Never);                 // the strands leave the bounds, which only know the middle
    }

    Node getNode() {
        return node;
    }

    /** One stroke. Its buffers have room for some more points than it has, and are made anew when they are full. */
    private final class Ribbon {
        private final Stroke stroke;
        private final Geometry geometry;
        private final Material material;
        private int room;
        private int shown;
        private float[] lengths = new float[128];
        private FloatBuffer positions;
        private FloatBuffer directions;
        private FloatBuffer along;
        private FloatBuffer born;
        private IntBuffer index;

        Ribbon(Stroke stroke) {
            this.stroke = stroke;
            material = new Material(assets, "MatDefs/Monastery/Wind.j3md");
            Texture brush = assets.loadTexture("Textures/Monastery/Brush.png");
            brush.setWrap(Texture.WrapAxis.S, Texture.WrapMode.Repeat);
            material.setTexture("Brush", brush);
            material.setFloat("Life", Stroke.LIFE);
            material.setFloat("Speed", Wind.SPEED);
            geometry = new Geometry("Ribbon", new Mesh());
            geometry.setMaterial(material);
            geometry.setQueueBucket(Bucket.Transparent);
            geometry.setShadowMode(ShadowMode.Off);
            node.attachChild(geometry);
        }

        /** @param points how many points of the flight have to fit */
        private void makeRoom(int points) {
            room = (points - 1) * PARTS + 1;
            positions = BufferUtils.createFloatBuffer(room * STRANDS * 6);
            directions = BufferUtils.createFloatBuffer(room * STRANDS * 6);
            along = BufferUtils.createFloatBuffer(room * STRANDS * 4);
            born = BufferUtils.createFloatBuffer(room * STRANDS * 4);
            index = BufferUtils.createIntBuffer((room - 1) * STRANDS * 6);
            for (int i = 0; i < room - 1; i++) {
                for (int k = 0; k < STRANDS; k++) {
                    int a = (i * STRANDS + k) * 2;
                    int b = a + STRANDS * 2;
                    index.put(a).put(a + 1).put(b).put(b).put(a + 1).put(b + 1);
                }
            }
            index.flip();
            Mesh mesh = new Mesh();
            mesh.setDynamic();
            mesh.setBuffer(Type.Position, 3, positions);
            mesh.setBuffer(Type.Normal, 3, directions);
            mesh.setBuffer(Type.TexCoord, 2, along);
            mesh.setBuffer(Type.TexCoord2, 2, born);
            mesh.setBuffer(Type.Index, 3, index);
            geometry.setMesh(mesh);
        }

        private void grow() {
            List<Stroke.Point> points = stroke.getPoints();
            if (points.size() == shown) {
                return;
            }
            if ((points.size() - 1) * PARTS >= room) {
                makeRoom(points.size() + 96);
                lengths[0] = 0;
                shown = 0;
            }
            if (points.size() > lengths.length) {
                lengths = Arrays.copyOf(lengths, points.size() * 2);
            }
            // the points before the new ones have got better directions since
            int from = Math.max(0, shown - 2);
            for (int i = Math.max(1, from); i < points.size(); i++) {
                lengths[i] = lengths[i - 1] + points.get(i).at.distance(points.get(i - 1).at);
            }
            Vector3f at = new Vector3f();
            Vector3f way = new Vector3f();
            for (int i = from * PARTS; i < room; i++) {
                int a = Math.min(i / PARTS, points.size() - 1);
                int b = Math.min(a + 1, points.size() - 1);
                float t = a == b ? 0 : i % PARTS / (float) PARTS;
                bend(points.get(a), points.get(b), t, at, way);
                float length = lengths[a] + (lengths[b] - lengths[a]) * t;
                float time = points.get(a).born + (points.get(b).born - points.get(a).born) * t;
                boolean exists = i <= (points.size() - 1) * PARTS;
                for (int k = 0; k < STRANDS; k++) {
                    int v = (i * STRANDS + k) * 2;
                    for (int side = 0; side < 2; side++) {
                        BufferUtils.setInBuffer(at, positions, v + side);
                        BufferUtils.setInBuffer(way, directions, v + side);
                        along.put((v + side) * 2, length).put((v + side) * 2 + 1, exists ? side * 2 - 1 : 0);
                        born.put((v + side) * 2, time).put((v + side) * 2 + 1, k);
                    }
                }
            }
            shown = points.size();
            Mesh mesh = geometry.getMesh();
            mesh.getBuffer(Type.Position).updateData(positions);
            mesh.getBuffer(Type.Normal).updateData(directions);
            mesh.getBuffer(Type.TexCoord).updateData(along);
            mesh.getBuffer(Type.TexCoord2).updateData(born);
            geometry.updateModelBound();
        }

        /** A smooth curve through two points of the flight that keeps their directions. */
        private static void bend(Stroke.Point a, Stroke.Point b, float t, Vector3f at, Vector3f way) {
            if (t == 0) {
                at.set(a.at);
                way.set(a.along);
                return;
            }
            float length = a.at.distance(b.at);
            float tt = t * t;
            float ttt = tt * t;
            float toB = 3 * tt - 2 * ttt;
            at.interpolateLocal(a.at, b.at, toB);
            float fromA = (ttt - 2 * tt + t) * length;
            float intoB = (ttt - tt) * length;
            at.addLocal(a.along.x * fromA + b.along.x * intoB, a.along.y * fromA + b.along.y * intoB, a.along.z * fromA + b.along.z * intoB);
            way.interpolateLocal(a.along, b.along, t).normalizeLocal();
        }

        void show(float now) {
            grow();
            material.setFloat("Now", now);
            material.setFloat("End", Math.min(FAR, stroke.getEnd()));
            float length = lengths[shown - 1];
            material.setFloat("Front", stroke.isFinished() ? length + 3 : length);
        }
    }

    /** @param time the clock of the wind between two steps */
    void show(Wind wind, float time) {
        ribbons.removeIf(ribbon -> {
            boolean gone = !wind.getStrokes().contains(ribbon.stroke);
            if (gone) {
                ribbon.geometry.removeFromParent();
            }
            return gone;
        });
        for (Stroke stroke : wind.getStrokes()) {
            if (stroke.getPoints().size() > 1 && ribbons.stream().noneMatch(r -> r.stroke == stroke)) {
                ribbons.add(new Ribbon(stroke));
            }
        }
        for (Ribbon ribbon : ribbons) {
            ribbon.show(time);
        }
    }
}
