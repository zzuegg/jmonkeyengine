package org.jmonkeyengine.games.shared.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.bounding.BoundingBox;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.system.JmeSystem;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A model has to look the same after {@link CompressModels}, and after the way back. */
class CompressModelsTest {

    /** Squares along one side of the model. */
    private static final int SIZE = 20;
    private static final int TRIANGLES = SIZE * SIZE * 2;

    @TempDir
    private Path folder;

    @Test
    void keepsTheShape() throws IOException {
        writeHill(SIZE, 1);
        long plain = Files.size(folder.resolve("Hill.bin"));
        CompressModels.main(new String[] {folder.toString()});
        long small = Files.size(folder.resolve("Hill.bin"));
        assertTrue(small * 4 < plain, small + " of " + plain + " bytes");
        Geometry hill = load();
        assertEquals((SIZE + 1) * (SIZE + 1), hill.getVertexCount(), "corners of neighbors are one vertex");
        check(hill);

        CompressModels.main(new String[] {folder.toString()});
        assertEquals(small, Files.size(folder.resolve("Hill.bin")), "a second time changes nothing");

        CompressModels.main(new String[] {"--expand", folder.toString()});
        assertTrue(!Files.readString(folder.resolve("Hill.gltf")).contains("meshopt"));
        check(load());
    }

    /** Data that sorting makes so short that compressing it alone would not be worth it. */
    @Test
    void keepsSmallModels() throws IOException {
        writeHill(1, 6);
        CompressModels.main(new String[] {folder.toString()});
        Geometry square = load();
        assertEquals(4, square.getVertexCount());
        BoundingBox box = (BoundingBox) square.getMesh().getBound();
        assertEquals(.125f, box.getXExtent(), .001f);
        assertEquals(.125f, box.getZExtent(), .001f);
        assertEquals(.125f, box.getCenter().x, .001f);
    }

    private static float height(float x, float z) {
        return (float) (Math.sin(x) * Math.cos(z));
    }

    private static void check(Geometry hill) {
        assertEquals(TRIANGLES, hill.getTriangleCount());
        BoundingBox box = (BoundingBox) hill.getMesh().getBound();
        assertEquals(SIZE * .25f, box.getXExtent() * 2, .001f);
        Vector3f a = new Vector3f();
        Vector3f b = new Vector3f();
        Vector3f c = new Vector3f();
        double area = 0;
        for (int i = 0; i < TRIANGLES; i++) {
            hill.getMesh().getTriangle(i, a, b, c);
            assertEquals(height(a.x, a.z), a.y, .001f);
            float up = b.subtract(a).cross(c.subtract(a)).y;
            assertTrue(up > 0, "the front stays the front");
            area += up / 2;
        }
        assertEquals(SIZE * .25 * SIZE * .25, area, .01);
    }

    private Geometry load() {
        AssetManager assets = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        assets.registerLocator(folder.toString(), FileLocator.class);
        List<Geometry> found = new ArrayList<>();
        Spatial model = assets.loadModel("Hill.gltf");
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry geometry) {
                found.add(geometry);
            }
        });
        assertEquals(1, found.size());
        return found.get(0);
    }

    /** A hill of single squares, so that every corner is there up to four times, and all of it several times. */
    private void writeHill(int size, int copies) throws IOException {
        int squares = size * size * copies;
        int vertices = squares * 4;
        int triangles = squares * 2;
        ByteBuffer data = ByteBuffer.allocate(vertices * 24 + triangles * 6).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < squares; i++) {
            for (int corner = 0; corner < 4; corner++) {
                float x = (i % size + corner % 2) * .25f;
                float z = (i / size % size + corner / 2) * .25f;
                data.putFloat(x).putFloat(height(x, z)).putFloat(z);
            }
        }
        for (int i = 0; i < vertices; i++) {
            data.putFloat(0).putFloat(1).putFloat(0);          // without normals the loader would split the corners again
        }
        for (int i = 0; i < squares; i++) {
            for (int corner : new int[] {0, 2, 1, 1, 2, 3}) {
                data.putShort((short) (i * 4 + corner));
            }
        }
        Files.write(folder.resolve("Hill.bin"), data.array());
        Files.writeString(folder.resolve("Hill.gltf"), """
                {"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
                "meshes":[{"primitives":[{"attributes":{"POSITION":0,"NORMAL":2},"indices":1}]}],
                "accessors":[{"bufferView":0,"componentType":5126,"count":%d,"type":"VEC3","min":[0,-1,0],"max":[5,1,5]},
                {"bufferView":1,"componentType":5123,"count":%d,"type":"SCALAR"},
                {"bufferView":2,"componentType":5126,"count":%d,"type":"VEC3"}],
                "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":%d},{"buffer":0,"byteOffset":%d,"byteLength":%d},
                {"buffer":0,"byteOffset":%d,"byteLength":%d}],
                "buffers":[{"uri":"Hill.bin","byteLength":%d}]}
                """.formatted(vertices, triangles * 3, vertices, vertices * 12, vertices * 24, triangles * 6,
                vertices * 12, vertices * 12, data.capacity()));
    }
}
