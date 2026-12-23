package org.jmonkeyengine.games.shared.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.material.Material;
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
        Geometry geometry = new Geometry("Crown", crown);
        geometry.setMaterial(new Material(new DesktopAssetManager(true), "MatDefs/Nature/Foliage.j3md"));
        CoarseShapes.add(geometry);
        assertEquals(500, crown.getTriangleCount(1));
    }

    @Test
    void thinWallsKeepBothSidesAndHardEdgesAreNoLeaves() {
        // A wall of many separate quads, 20 wide and 0.05 thick
        int size = 40;
        Vector3f[] corners = new Vector3f[size * size * 8];
        Vector3f[] normals = new Vector3f[corners.length];
        int[] indices = new int[size * size * 12];
        for (int i = 0; i < size * size * 2; i++) {
            int side = i % 2;
            int quad = i / 2;
            for (int k = 0; k < 4; k++) {
                corners[i * 4 + k] = new Vector3f((quad % size + k % 2) * 0.5f, (quad / size + k / 2) * 0.5f, side * 0.05f);
                normals[i * 4 + k] = new Vector3f(0f, 0f, side * 2 - 1);
            }
            int[] order = side == 1 ? new int[]{0, 1, 2, 2, 1, 3} : new int[]{0, 2, 1, 2, 3, 1};
            for (int k = 0; k < 6; k++) {
                indices[i * 6 + k] = i * 4 + order[k];
            }
        }
        Mesh wall = new Mesh();
        wall.setBuffer(Type.Position, 3, BufferUtils.createFloatBuffer(corners));
        wall.setBuffer(Type.Normal, 3, BufferUtils.createFloatBuffer(normals));
        wall.setBuffer(Type.Index, 3, BufferUtils.createIntBuffer(indices));
        CoarseShapes.add(new Geometry("Wall", wall));
        int last = wall.getNumLodLevels() - 1;
        assertTrue(last > 0);
        float[] areas = new float[2];
        IntBuffer kept = (IntBuffer) wall.getLodLevel(last).getData();
        for (int i = 0; i < kept.limit(); i += 3) {
            Vector3f a = corners[kept.get(i)];
            Vector3f cross = corners[kept.get(i + 1)].subtract(a).cross(corners[kept.get(i + 2)].subtract(a));
            areas[cross.z > 0f ? 1 : 0] += Math.abs(cross.z) / 2f;
        }
        assertTrue(areas[0] > 280f && areas[1] > 280f, "of 400 each: " + areas[0] + ", " + areas[1]);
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
