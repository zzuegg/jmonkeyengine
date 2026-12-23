package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import java.util.Random;

/** Flakes in a box around the camera. The shader lets them fall, and brings those that leave the box in on its other side. */
final class Snowfall {

    static final float BOX = 26;
    private static final int FLAKES = 1500;

    private final Geometry geometry;

    /** @param shelter a room where it does not snow, or null */
    Snowfall(AssetManager assets, Zone shelter) {
        Random random = new Random(4);
        float[] position = new float[FLAKES * 12];
        float[] corner = new float[FLAKES * 12];
        int[] index = new int[FLAKES * 6];
        for (int i = 0; i < FLAKES; i++) {
            float x = random.nextFloat() * BOX;
            float y = random.nextFloat() * BOX;
            float z = random.nextFloat() * BOX;
            float kind = random.nextFloat();
            for (int k = 0; k < 4; k++) {
                int v = i * 4 + k;
                position[v * 3] = x;
                position[v * 3 + 1] = y;
                position[v * 3 + 2] = z;
                corner[v * 3] = k == 1 || k == 2 ? 1 : -1;
                corner[v * 3 + 1] = k > 1 ? 1 : -1;
                corner[v * 3 + 2] = kind;
            }
            System.arraycopy(new int[] {i * 4, i * 4 + 1, i * 4 + 2, i * 4, i * 4 + 2, i * 4 + 3}, 0, index, i * 6, 6);
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, position);
        mesh.setBuffer(Type.TexCoord, 3, corner);
        mesh.setBuffer(Type.Index, 3, index);
        mesh.setBound(new BoundingBox(Vector3f.ZERO, 1000, 1000, 1000));
        geometry = new Geometry("Snowfall", mesh);
        Material m = new Material(assets, "MatDefs/Frost/Snowfall.j3md");
        m.setFloat("Box", BOX);
        if (shelter != null) {
            m.setVector3("ShelterMin", shelter.middle().subtract(shelter.x(), shelter.y(), shelter.z()));
            m.setVector3("ShelterMax", shelter.middle().add(shelter.x(), shelter.y(), shelter.z()));
        }
        geometry.setMaterial(m);
        geometry.setQueueBucket(RenderQueue.Bucket.Transparent);
        geometry.setShadowMode(RenderQueue.ShadowMode.Off);
        geometry.setIgnoreTransform(true);
    }

    Geometry getGeometry() {
        return geometry;
    }
}
