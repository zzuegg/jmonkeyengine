package org.jmonkeyengine.games.shared.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.util.BufferUtils;
import java.nio.Buffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import org.junit.jupiter.api.Test;

class CoarseShapesTest {

    @Test
    void solidMeshesKeepTheirShape() {
        Mesh sphere = new Sphere(200, 200, 2f);
        CoarseShapes.add(new Geometry("Sphere", sphere));
        assertEquals(3, sphere.getNumLodLevels());
        assertTrue(sphere.getTriangleCount(1) < sphere.getTriangleCount(0) / 2);
        // The volume hardly changes, and no side is turned around.
        assertEquals(1f, volume(sphere, 1) / volume(sphere, 0), 0.03f);
        assertTrue(sphere.getTriangleCount(2) < 400);
        assertEquals(1f, volume(sphere, 2) / volume(sphere, 0), 0.3f);
    }

    @Test
    void someLeavesStay() {
        int leaves = 1000;
        Vector3f[] corners = new Vector3f[leaves * 4];
        int[] indices = new int[leaves * 6];
        int[] leaf = {0, 1, 2, 2, 1, 3};
        for (int i = 0; i < leaves; i++) {
            for (int k = 0; k < 4; k++) {
                corners[i * 4 + k] = new Vector3f(i + k % 2, k / 2, 0f);
            }
            for (int k = 0; k < 6; k++) {
                indices[i * 6 + k] = i * 4 + leaf[k];
            }
        }
        Mesh crown = new Mesh();
        crown.setBuffer(Type.Position, 3, BufferUtils.createFloatBuffer(corners));
        crown.setBuffer(Type.Index, 3, BufferUtils.createIntBuffer(indices));
        CoarseShapes.add(new Geometry("Crown", crown));
        assertEquals(500, crown.getTriangleCount(1));
    }

    @Test
    void simpleMeshesStayAsTheyAre() {
        Mesh box = new Box(1f, 1f, 1f);
        CoarseShapes.add(new Geometry("Box", box));
        assertEquals(0, box.getNumLodLevels());
    }

    private static float volume(Mesh mesh, int level) {
        Buffer indices = mesh.getLodLevel(level).getData();
        Vector3f[] corner = {new Vector3f(), new Vector3f(), new Vector3f()};
        float volume = 0f;
        for (int i = 0; i < indices.limit(); i += 3) {
            for (int k = 0; k < 3; k++) {
                int index = indices instanceof IntBuffer ints ? ints.get(i + k)
                        : ((ShortBuffer) indices).get(i + k) & 0xffff;
                BufferUtils.populateFromBuffer(corner[k], mesh.getFloatBuffer(Type.Position), index);
            }
            volume += corner[0].dot(corner[1].cross(corner[2])) / 6f;
        }
        return volume;
    }
}
