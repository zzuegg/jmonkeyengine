package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.VertexBuffer.Type;
import java.util.Random;
import org.jmonkeyengine.games.jaime.Session;

/**
 * Blossom petals that drift on the breeze around the camera. The graphics card moves them: each has a place in a box that
 * follows the camera and repeats, so there are always the same few, wherever he flies.
 */
final class Petals {

    private static final int COUNT = 420;
    private static final float ROOF = 9;                       // no petals below something as low as this
    private static final int LOOK = 12;                        // steps between two looks upwards

    private final Geometry geometry;
    private final Material material;
    private final Vector3f head = new Vector3f();
    private int steps;
    private boolean outside = true;
    private float amount = 1;

    Petals(AssetManager assets) {
        Random random = new Random(7);
        float[] place = new float[COUNT * 12];
        float[] corner = new float[COUNT * 8];
        float[] own = new float[COUNT * 8];
        int[] index = new int[COUNT * 6];
        for (int i = 0; i < COUNT; i++) {
            float x = random.nextFloat();
            float y = random.nextFloat();
            float z = random.nextFloat();
            float phase = random.nextFloat();
            float size = random.nextFloat();
            for (int k = 0; k < 4; k++) {
                int v = i * 4 + k;
                place[v * 3] = x;
                place[v * 3 + 1] = y;
                place[v * 3 + 2] = z;
                corner[v * 2] = k % 2 * 2 - 1;
                corner[v * 2 + 1] = k / 2 * 2 - 1;
                own[v * 2] = phase;
                own[v * 2 + 1] = size;
            }
            int[] order = {0, 1, 2, 2, 1, 3};
            for (int k = 0; k < 6; k++) {
                index[i * 6 + k] = i * 4 + order[k];
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, place);
        mesh.setBuffer(Type.TexCoord, 2, corner);
        mesh.setBuffer(Type.TexCoord2, 2, own);
        mesh.setBuffer(Type.Index, 3, index);
        mesh.updateBound();
        material = new Material(assets, "MatDefs/Monastery/Petals.j3md");
        geometry = new Geometry("Petals", mesh);
        geometry.setMaterial(material);
        geometry.setQueueBucket(Bucket.Transparent);
        geometry.setShadowMode(ShadowMode.Off);
        geometry.setCullHint(CullHint.Never);                  // it is always around the camera
    }

    Geometry getGeometry() {
        return geometry;
    }

    /** Indoors there is no wind. */
    void step(Session session, float dt) {
        if (steps++ % LOOK == 0) {
            head.set(session.getPlayer().getPosition()).addLocal(0, 1.2f, 0);
            outside = !session.getLevel().getWorld().ray(head, Vector3f.UNIT_Y, ROOF, session.getHit());
        }
        amount = FastMath.clamp(amount + (outside ? dt : -dt) * .8f, 0, 1);
        material.setFloat("Amount", amount);
    }
}
