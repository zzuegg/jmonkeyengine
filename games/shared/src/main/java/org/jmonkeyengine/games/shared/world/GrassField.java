package org.jmonkeyengine.games.shared.world;

import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.jmonkeyengine.games.shared.level.LevelLoader;

/**
 * Grows tufts of grass on terrain meshes, wherever their red vertex color (the grass weight) is high and the ground is
 * not too steep. The result only depends on the seed and the terrain.
 */
public class GrassField {

    private static final float STEEPEST = 0.80f;

    private static final float PATCH_SIZE = 12f;
    /** The share of tufts that is left in the distance, where each one covers more ground on the screen. */
    private static final float FAR_SHARE = 0.65f;

    private final List<Vector3f> free = new ArrayList<>();      // y is the radius
    private final Mesh tuft;
    private final Mesh farTuft;
    private final Material material;
    private float perSquareMetre = 4f;
    private Camera camera;
    private float detailDistance;
    private float distance;
    private long seed = 7;

    /**
     * Creates a grass field.
     *
     * @param tuft the mesh of one tuft, growing along Y from its origin
     * @param farTuft a lighter mesh for the distance
     * @param material a material of the type Foliage with instancing enabled
     */
    public GrassField(Mesh tuft, Mesh farTuft, Material material) {
        this.tuft = tuft;
        this.farTuft = farTuft;
        this.material = material;
    }

    /**
     * Sets how dense the grass grows.
     *
     * @param perSquareMetre tufts per square metre of pure grass
     */
    public void setDensity(float perSquareMetre) {
        this.perSquareMetre = perSquareMetre;
    }

    /**
     * Makes the grass lighter in the distance and lets it end somewhere. Without this all grass is drawn in full.
     *
     * @param camera the camera of the player
     * @param detailDistance how far away the full mesh is used
     * @param distance where the grass ends; it gets shorter on the last quarter of the way
     */
    public void setDistances(Camera camera, float detailDistance, float distance) {
        this.camera = camera;
        this.detailDistance = detailDistance;
        this.distance = distance;
        material.setVector2("FadeDistance", new Vector2f(distance * 0.74f, distance));
    }

    /**
     * Keeps a round place free of grass, for something that stands on the ground and has a floor of its own.
     *
     * @param place the middle, of which only x and z count
     * @param radius the radius in world units
     */
    public void keepFree(Vector3f place, float radius) {
        free.add(new Vector3f(place.x, radius, place.z));
    }

    /**
     * Grows the grass.
     *
     * @param terrain the geometries to grow on
     * @return a node with one instanced child per patch of ground
     */
    public Node grow(List<Geometry> terrain) {
        Node field = new Node("grass");
        field.setUserData(LevelLoader.COLLIDE, false);
        Map<Long, Patch> patches = new HashMap<>();
        Random random = new Random(seed);
        Vector3f[] p = {new Vector3f(), new Vector3f(), new Vector3f()};
        Vector3f normal = new Vector3f();
        Vector3f edge = new Vector3f();
        for (Geometry geometry : terrain) {
            Mesh mesh = geometry.getMesh();
            FloatBuffer positions = mesh.getFloatBuffer(Type.Position);
            IndexBuffer index = mesh.getIndicesAsList();
            for (int i = 0; i + 2 < index.size(); i += 3) {
                float weight = 0;
                for (int k = 0; k < 3; k++) {
                    int v = index.get(i + k);
                    BufferUtils.populateFromBuffer(p[k], positions, v);
                    geometry.localToWorld(p[k], p[k]);
                    weight += grassWeight(mesh, v) / 3f;
                }
                p[1].subtract(p[0], normal);
                p[2].subtract(p[0], edge);
                normal.crossLocal(edge);
                float area = normal.length() * 0.5f;
                if (area < 1e-6f || normal.y / (2 * area) < STEEPEST || weight < 0.35f) {
                    continue;
                }
                float expected = area * perSquareMetre * FastMath.clamp((weight - 0.35f) * 2f, 0f, 1f);
                int count = (int) expected + (random.nextFloat() < expected % 1f ? 1 : 0);
                for (int n = 0; n < count; n++) {
                    plant(field, patches, random, p, weight);
                }
            }
        }
        patches.values().forEach(Patch::finish);
        return field;
    }

    private void plant(Node field, Map<Long, Patch> patches, Random random, Vector3f[] p, float weight) {
        float u = random.nextFloat();
        float v = random.nextFloat();
        if (u + v > 1) {
            u = 1 - u;
            v = 1 - v;
        }
        Vector3f at = p[0].mult(1 - u - v).addLocal(p[1].mult(u)).addLocal(p[2].mult(v));
        float angle = random.nextFloat() * FastMath.TWO_PI;
        float size = random.nextFloat();
        boolean detailOnly = camera == null || random.nextFloat() >= FAR_SHARE;
        for (Vector3f f : free) {
            if (FastMath.sqr(at.x - f.x) + FastMath.sqr(at.z - f.z) < f.y * f.y) {
                return;                                        // after the random numbers, so that the rest stays as it was
            }
        }
        long column = (long) Math.floor(at.x / PATCH_SIZE);
        long row = (long) Math.floor(at.z / PATCH_SIZE);
        Patch patch = patches.computeIfAbsent(column << 32 ^ (row & 0xffffffffL), k -> {
            Patch created = new Patch("grass " + column + "," + row);
            field.attachChild(created);
            return created;
        });
        Quaternion turn = new Quaternion().fromAngleAxis(angle, Vector3f.UNIT_Y);
        float scale = (0.65f + 0.6f * size) * (0.45f + 0.55f * weight);
        patch.near.attachChild(blade(tuft, at, turn, scale));
        if (!detailOnly) {
            patch.far.attachChild(blade(farTuft, at, turn, scale * 1.1f));
        }
    }

    private Geometry blade(Mesh mesh, Vector3f at, Quaternion turn, float scale) {
        Geometry blade = new Geometry("tuft", mesh);
        blade.setMaterial(material);
        blade.setLocalTranslation(at);
        blade.setLocalRotation(turn);
        blade.setLocalScale(scale);
        blade.setUserData(InstanceCulling.DETAIL, InstanceCulling.GROUND_COVER);
        return blade;
    }

    /** A square of grass in two versions, of which at most one is drawn. */
    private final class Patch extends Node {
        private final InstancedNode near = new InstancedNode("near");
        private final InstancedNode far = new InstancedNode("far");

        Patch(String name) {
            super(name);
            setShadowMode(ShadowMode.Receive);
            attachChild(near);
        }

        void finish() {
            near.instance();
            if (camera != null) {
                far.instance();
                attachChild(far);
                far.setCullHint(CullHint.Always);
            }
        }

        @Override
        public void updateLogicalState(float tpf) {
            super.updateLogicalState(tpf);
            if (camera != null && getWorldBound() != null) {
                float d = getWorldBound().distanceTo(camera.getLocation());
                float middle = Math.max(0, d + PATCH_SIZE * 0.5f);
                setCullHint(d > distance + PATCH_SIZE ? CullHint.Always : CullHint.Inherit);
                near.setCullHint(middle < detailDistance ? CullHint.Inherit : CullHint.Always);
                far.setCullHint(middle < detailDistance ? CullHint.Always : CullHint.Inherit);
            }
        }
    }

    private static float grassWeight(Mesh mesh, int vertex) {
        Object value = mesh.getBuffer(Type.Color).getElementComponent(vertex, 0);
        return value instanceof Byte ? ((Byte) value & 0xff) / 255f : ((Number) value).floatValue();
    }
}
