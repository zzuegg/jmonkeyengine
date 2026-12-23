package org.jmonkeyengine.games.shared.world;

import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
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

    private final Mesh tuft;
    private final Material material;
    private float perSquareMetre = 4f;
    private float patchSize = 16f;
    private long seed = 7;

    /**
     * Creates a grass field.
     *
     * @param tuft the mesh of one tuft, growing along Y from its origin
     * @param material a material with instancing enabled
     */
    public GrassField(Mesh tuft, Material material) {
        this.tuft = tuft;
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
     * Grows the grass.
     *
     * @param terrain the geometries to grow on
     * @return a node with one instanced child per patch of ground
     */
    public Node grow(List<Geometry> terrain) {
        Node field = new Node("grass");
        field.setUserData(LevelLoader.COLLIDE, false);
        Map<Long, InstancedNode> patches = new HashMap<>();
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
        patches.values().forEach(InstancedNode::instance);
        return field;
    }

    private void plant(Node field, Map<Long, InstancedNode> patches, Random random, Vector3f[] p, float weight) {
        float u = random.nextFloat();
        float v = random.nextFloat();
        if (u + v > 1) {
            u = 1 - u;
            v = 1 - v;
        }
        Vector3f at = p[0].mult(1 - u - v).addLocal(p[1].mult(u)).addLocal(p[2].mult(v));
        long column = (long) Math.floor(at.x / patchSize);
        long row = (long) Math.floor(at.z / patchSize);
        InstancedNode patch = patches.computeIfAbsent(column << 32 ^ (row & 0xffffffffL), k -> {
            InstancedNode node = new InstancedNode("grass " + column + "," + row);
            node.setShadowMode(ShadowMode.Receive);
            field.attachChild(node);
            return node;
        });
        Geometry blade = new Geometry("tuft", tuft);
        blade.setMaterial(material);
        blade.setLocalTranslation(at);
        blade.setLocalRotation(new Quaternion().fromAngleAxis(random.nextFloat() * FastMath.TWO_PI, Vector3f.UNIT_Y));
        blade.setLocalScale((0.65f + 0.6f * random.nextFloat()) * (0.45f + 0.55f * weight));
        patch.attachChild(blade);
    }

    private static float grassWeight(Mesh mesh, int vertex) {
        Object value = mesh.getBuffer(Type.Color).getElementComponent(vertex, 0);
        return value instanceof Byte ? ((Byte) value & 0xff) / 255f : ((Number) value).floatValue();
    }
}
