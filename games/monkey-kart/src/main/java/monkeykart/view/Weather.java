package monkeykart.view;

import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Rain, snow or embers around the cameras. It is made of equal blocks, which repeat in all directions. */
final class Weather {

    /** The size of a block in metres. */
    static final float BLOCK = 14f;
    private static final int AROUND = 1;

    private final String name;
    private final Node node;
    private final Mesh drops;
    private final Material material;
    private final float speed;
    private final List<Geometry> blocks = new ArrayList<>();
    /** Where a block is already, in whole blocks. */
    private final Set<Vector3f> filled = new HashSet<>();
    private float fallen;
    /** How far wind has carried them, along x and z. */
    private float movedX;
    private float movedZ;

    /**
     * @param drops one block of them, from 0 to {@link #BLOCK} on all axes
     * @param speed metres that they fall in a second, negative if they rise
     */
    Weather(String name, Node world, Mesh drops, Material material, float speed) {
        this.name = name;
        this.drops = drops;
        this.material = material;
        this.speed = speed;
        node = new Node(name);
        world.attachChild(node);
    }

    /** @return one block of small squares, whose shader turns them to the camera */
    static Mesh flakes(int count, long seed) {
        Random random = new Random(seed);
        FloatBuffer positions = BufferUtils.createFloatBuffer(count * 12);
        FloatBuffer corners = BufferUtils.createFloatBuffer(count * 8);
        IntBuffer indices = BufferUtils.createIntBuffer(count * 6);
        for (int i = 0; i < count; i++) {
            float x = random.nextFloat() * BLOCK;
            float y = random.nextFloat() * BLOCK;
            float z = random.nextFloat() * BLOCK;
            for (int k = 0; k < 4; k++) {
                positions.put(x).put(y).put(z);
            }
            corners.put(-1f).put(-1f).put(1f).put(-1f).put(1f).put(1f).put(-1f).put(1f);
            int v = i * 4;
            indices.put(v).put(v + 1).put(v + 2).put(v).put(v + 2).put(v + 3);
        }
        positions.flip();
        corners.flip();
        indices.flip();
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.setBuffer(Type.TexCoord, 2, corners);
        mesh.setBuffer(Type.Index, 3, indices);
        mesh.updateBound();
        return mesh;
    }

    void setVisible(boolean visible) {
        node.setCullHint(visible ? CullHint.Inherit : CullHint.Always);
    }

    private Geometry addBlock() {
        Geometry block = new Geometry(name, drops);
        block.setMaterial(material);
        block.setQueueBucket(Bucket.Transparent);
        block.setShadowMode(ShadowMode.Off);
        blocks.add(block);
        node.attachChild(block);
        return block;
    }

    private void fallAround(Vector3f camera) {
        for (int x = -AROUND; x <= AROUND; x++) {
            for (int z = -AROUND; z <= AROUND; z++) {
                for (int y = 0; y < 2; y++) {
                    Vector3f place = new Vector3f(FastMath.floor((camera.x - movedX) / BLOCK) + x,
                            FastMath.floor((camera.y + fallen) / BLOCK - 0.5f) + y, FastMath.floor((camera.z - movedZ) / BLOCK) + z);
                    if (filled.add(place)) {
                        Geometry block = filled.size() > blocks.size() ? addBlock() : blocks.get(filled.size() - 1);
                        block.setCullHint(CullHint.Inherit);
                        block.setLocalTranslation(place.x * BLOCK + movedX, place.y * BLOCK - fallen, place.z * BLOCK + movedZ);
                    }
                }
            }
        }
    }

    /** Lets the wind carry them on, by some metres. */
    void blow(float x, float z) {
        movedX = (movedX + x) % BLOCK;
        movedZ = (movedZ + z) % BLOCK;
    }

    /** @param cameras where the pictures are taken from */
    void update(float tpf, List<Vector3f> cameras) {
        fallen = (fallen + speed * tpf) % BLOCK;
        filled.clear();
        cameras.forEach(this::fallAround);
        for (int i = filled.size(); i < blocks.size(); i++) {
            blocks.get(i).setCullHint(CullHint.Always);
        }
    }
}
