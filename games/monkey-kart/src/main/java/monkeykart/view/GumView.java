package monkeykart.view;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/** Gum between two karts. It gets thinner the farther they are apart, and sags when they are close. */
final class GumView {

    private static final int RINGS = 21;
    private static final int SIDES = 12;

    private final Node node = new Node("Gum");
    private final Spatial[] lumps = new Spatial[2];
    private final Geometry strand;
    private final Vector3f[] points = new Vector3f[RINGS];
    private float time;

    GumView(Models models) {
        for (int i = 0; i < 2; i++) {
            lumps[i] = models.load("Models/Items/Gum.glb");
            node.attachChild(lumps[i]);
        }
        for (int i = 0; i < RINGS; i++) {
            points[i] = new Vector3f();
        }
        strand = new Geometry("Strand", tube());
        strand.setMaterial(models.material("Strand"));
        node.attachChild(strand);
        node.setShadowMode(ShadowMode.CastAndReceive);
        node.setCullHint(CullHint.Always);
    }

    private static Mesh tube() {
        Mesh mesh = new Mesh();
        for (Type type : new Type[] {Type.Position, Type.Normal}) {
            VertexBuffer buffer = new VertexBuffer(type);
            buffer.setupData(VertexBuffer.Usage.Stream, 3, VertexBuffer.Format.Float,
                    BufferUtils.createFloatBuffer(RINGS * SIDES * 3));
            mesh.setBuffer(buffer);
        }
        ShortBuffer indices = BufferUtils.createShortBuffer((RINGS - 1) * SIDES * 6);
        for (int ring = 0; ring < RINGS - 1; ring++) {
            for (int i = 0; i < SIDES; i++) {
                int a = ring * SIDES + i;
                int b = ring * SIDES + (i + 1) % SIDES;
                indices.put((short) a).put((short) b).put((short) (b + SIDES));
                indices.put((short) a).put((short) (b + SIDES)).put((short) (a + SIDES));
            }
        }
        indices.flip();
        mesh.setBuffer(Type.Index, 3, indices);
        mesh.setBound(new BoundingBox());
        return mesh;
    }

    Node node() {
        return node;
    }

    void hide() {
        node.setCullHint(CullHint.Always);
        time = 0f;
    }

    /** @param a the picture of a kart. @param b the one that it is tied to */
    void update(float tpf, Spatial a, Spatial b) {
        node.setCullHint(CullHint.Inherit);
        time += tpf;
        boolean first = a.getLocalRotation().mult(Vector3f.UNIT_Z)
                .dot(b.getLocalTranslation().subtract(a.getLocalTranslation())) < 0f;
        // From the nose of the kart behind to the back of the one in front.
        Vector3f from = end(first ? b : a, 1.02f);
        Vector3f to = end(first ? a : b, -1.12f);
        float length = from.distance(to);
        float thickness = FastMath.clamp(0.22f / FastMath.sqrt(Math.max(1f, length)), 0.035f, 0.13f);
        float sag = Math.min(0.3f, 1.5f / Math.max(1f, length));
        for (int i = 0; i < RINGS; i++) {
            float t = i / (RINGS - 1f);
            points[i].interpolateLocal(from, to, t);
            points[i].y += 4f * t * (1f - t) * (-sag + 0.10f * FastMath.sin(time * 23f) * FastMath.exp(-time * 2f));
        }
        float grow = FastMath.clamp(time * 6f, 0.05f, 1f);
        shape(thickness * grow);
        lumps[0].setLocalTranslation(from);
        lumps[1].setLocalTranslation(to);
        lumps[0].setLocalScale(0.75f * grow);
        lumps[1].setLocalScale(0.75f * grow);
    }

    /** Puts rings around the points. */
    private void shape(float thickness) {
        Mesh mesh = strand.getMesh();
        FloatBuffer positions = mesh.getFloatBuffer(Type.Position);
        FloatBuffer normals = mesh.getFloatBuffer(Type.Normal);
        positions.clear();
        normals.clear();
        BoundingBox bound = new BoundingBox(points[0].clone(), 0f, 0f, 0f);
        Vector3f along = new Vector3f();
        Vector3f left = new Vector3f();
        Vector3f up = new Vector3f();
        for (int ring = 0; ring < RINGS; ring++) {
            points[Math.min(RINGS - 1, ring + 1)].subtract(points[Math.max(0, ring - 1)], along).normalizeLocal();
            left.set(Vector3f.UNIT_Y).crossLocal(along).normalizeLocal();
            up.set(along).crossLocal(left);
            // Wider where it sticks to the karts.
            float radius = thickness * (1f + 1.2f * FastMath.pow(Math.abs(2f * ring / (RINGS - 1f) - 1f), 5f));
            for (int i = 0; i < SIDES; i++) {
                float angle = FastMath.TWO_PI * i / SIDES;
                float x = FastMath.cos(angle);
                float y = FastMath.sin(angle);
                float nx = left.x * x + up.x * y;
                float ny = left.y * x + up.y * y;
                float nz = left.z * x + up.z * y;
                normals.put(nx).put(ny).put(nz);
                Vector3f p = points[ring];
                positions.put(p.x + nx * radius).put(p.y + ny * radius).put(p.z + nz * radius);
            }
            bound.mergeLocal(new BoundingBox(points[ring], 0.4f, 0.4f, 0.4f));
        }
        positions.flip();
        normals.flip();
        mesh.getBuffer(Type.Position).updateData(positions);
        mesh.getBuffer(Type.Normal).updateData(normals);
        mesh.setBound(bound);
        strand.updateModelBound();
    }

    private static Vector3f end(Spatial kart, float along) {
        return kart.getLocalRotation().mult(new Vector3f(0f, 0.42f, along)).addLocal(kart.getLocalTranslation());
    }
}
