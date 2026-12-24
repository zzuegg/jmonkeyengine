package org.jmonkeyengine.games.shared.tools;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.TransformTrack;
import com.jme3.asset.AssetManager;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.bounding.BoundingBox;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.system.JmeSystem;
import com.jme3.util.BufferUtils;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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

    /** The same for a file that holds the description and the data. */
    @Test
    void keepsTheShapeOfSingleFiles() throws IOException {
        writeHill(SIZE, 1);
        byte[] data = Files.readAllBytes(folder.resolve("Hill.bin"));
        String text = Files.readString(folder.resolve("Hill.gltf")).replace("\"uri\":\"Hill.bin\",", "").strip();
        text += " ".repeat(3 - (text.length() + 3) % 4);
        ByteBuffer all = ByteBuffer.allocate(28 + text.length() + data.length).order(ByteOrder.LITTLE_ENDIAN);
        all.putInt(0x46546C67).putInt(2).putInt(all.capacity()).putInt(text.length()).putInt(0x4E4F534A);
        all.put(text.getBytes(StandardCharsets.UTF_8)).putInt(data.length).putInt(0x004E4942).put(data);
        Path file = folder.resolve("Single.glb");
        Files.write(file, all.array());
        CompressModels.main(new String[] {folder.toString()});
        long small = Files.size(file);
        assertTrue(small * 4 < all.capacity(), small + " of " + all.capacity() + " bytes");
        check(geometries(loadModel("Single.glb")).get(0));

        CompressModels.main(new String[] {folder.toString()});
        assertEquals(small, Files.size(file), "a second time changes nothing");

        CompressModels.main(new String[] {"--expand", folder.toString()});
        assertTrue(!new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).contains("meshopt"));
        check(geometries(loadModel("Single.glb")).get(0));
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

    /** The head has two parts of one material, and the hand next to it has that material too. */
    @Test
    void joinsPartsThatAreDrawnTheSameWay() throws IOException {
        writeParts("");
        CompressModels.main(new String[] {folder.toString()});
        List<Geometry> parts = loadAll();
        assertEquals(List.of("Skin", "Eye"), parts.stream().map(g -> g.getMaterial().getName()).toList());
        Geometry skin = parts.get(0);
        assertEquals(3, skin.getTriangleCount());
        assertEquals(1, parts.get(1).getTriangleCount());
        assertEquals("Head", skin.getParent().getName());
        BoundingBox box = (BoundingBox) skin.getMesh().getBound();
        assertEquals(0, box.getMin(null).x, .001f);
        assertEquals(4, box.getMax(null).x, .001f);
        Set<Integer> bones = new HashSet<>();
        Vector3f corner = new Vector3f();
        for (int i = 0; i < skin.getVertexCount(); i++) {
            BufferUtils.populateFromBuffer(corner, skin.getMesh().getFloatBuffer(Type.Position), i);
            int bone = ((ByteBuffer) skin.getMesh().getBuffer(Type.BoneIndex).getData()).get(i * 4);
            assertEquals(corner.x >= 3 ? 1 : 0, bone, "each corner keeps its bone");
            bones.add(bone);
        }
        assertEquals(Set.of(0, 1), bones);
        Spatial model = loadModel("Parts.gltf");
        SkinningControl skinning = ((Node) model).getChild("Root").getControl(SkinningControl.class);
        assertEquals(List.of("BoneA", "BoneB"), skinning.getArmature().getJointList().stream().map(j -> j.getName()).toList());
        AnimClip clip = ((Node) model).getChild("Root").getControl(AnimComposer.class).getAnimClip("Nod");
        assertEquals("BoneB", ((Joint) ((TransformTrack) clip.getTracks()[0]).getTarget()).getName());

        byte[] small = Files.readAllBytes(folder.resolve("Parts.bin"));
        CompressModels.main(new String[] {folder.toString()});
        assertArrayEquals(small, Files.readAllBytes(folder.resolve("Parts.bin")), "a second time changes nothing");
    }

    /** A part that a program hides must not take others with it, nor stay visible as a part of another. */
    @Test
    void keepsNamedPartsApart() throws IOException {
        writeParts("");
        CompressModels.main(new String[] {"--apart=Hat,Hand", folder.toString()});
        assertEquals(List.of("Head", "Eye", "Hand"), loadAll().stream().map(g -> g.getParent().getName()).toList());
    }

    /** The art scripts replace everything from the first animation on, and must not hit a mesh. */
    @Test
    void keepsAnimationsAtTheEnd() throws IOException {
        writeParts("");
        CompressModels.main(new String[] {folder.toString()});
        CompressModels.main(new String[] {"--expand", folder.toString()});
        JsonObject doc = JsonParser.parseString(Files.readString(folder.resolve("Parts.gltf"))).getAsJsonObject();
        JsonObject sampler = doc.getAsJsonArray("animations").get(0).getAsJsonObject().getAsJsonArray("samplers").get(0).getAsJsonObject();
        int first = sampler.get("input").getAsInt();
        assertEquals(doc.getAsJsonArray("accessors").size() - 2, first);
        assertEquals(first + 1, sampler.get("output").getAsInt());
        JsonArray views = doc.getAsJsonArray("bufferViews");
        int last = -1;
        for (JsonElement view : views) {
            int offset = view.getAsJsonObject().get("byteOffset").getAsInt();
            assertTrue(offset > last);
            last = offset;
        }
    }

    /** What something shines through is sorted by distance, part by part. */
    @Test
    void keepsTransparentPartsApart() throws IOException {
        writeParts(",\"alphaMode\":\"BLEND\"");
        CompressModels.main(new String[] {folder.toString()});
        assertEquals(4, loadAll().size());
    }

    /** The game's own materials take the place of those in the model, and light has no order. */
    @Test
    void joinsPartsThatOnlyAddLight() throws IOException {
        Path material = Files.createDirectory(folder.resolve("Materials")).resolve("Skin.j3m");
        writeParts("");
        Files.writeString(material, "Material Skin : Some.j3md { AdditionalRenderState { Blend Alpha } }");
        CompressModels.main(new String[] {folder.toString()});
        assertEquals(4, loadAll().size());
        Files.writeString(material, "Material Skin : Some.j3md { AdditionalRenderState { Blend Additive } }");
        CompressModels.main(new String[] {folder.toString()});
        assertEquals(2, loadAll().size());
    }

    /** With only a part of the assets, nobody knows what shines through. */
    @Test
    void keepsUnknownMaterialsApart() throws IOException {
        writeParts("");
        Path file = folder.resolve("Parts.gltf");
        Files.writeString(file, Files.readString(file).replace("\"name\":\"Skin\"", "\"name\":\"Nature/Glass\""));
        CompressModels.main(new String[] {folder.toString()});
        assertEquals(4, loadAll().size());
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
        List<Geometry> found = geometries(loadModel("Hill.gltf"));
        assertEquals(1, found.size());
        return found.get(0);
    }

    private List<Geometry> loadAll() {
        return geometries(loadModel("Parts.gltf"));
    }

    private Spatial loadModel(String name) {
        AssetManager assets = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        assets.registerLocator(folder.toString(), FileLocator.class);
        return assets.loadModel(name);
    }

    private static List<Geometry> geometries(Spatial model) {
        List<Geometry> found = new ArrayList<>();
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry geometry) {
                found.add(geometry);
            }
        });
        return found;
    }

    /**
     * Four triangles, one after the other along x: the head has two of the material Skin, then comes an eye, then a hand
     * that has Skin again and hangs on the other bone. The bones come after them in the list of nodes, so that their
     * numbers change.
     */
    private void writeParts(String skin) throws IOException {
        ByteBuffer data = ByteBuffer.allocate(4 * 140 + 128 + 8 + 24).order(ByteOrder.LITTLE_ENDIAN);
        StringBuilder accessors = new StringBuilder();
        StringBuilder views = new StringBuilder();
        for (int x = 0; x < 4; x++) {
            describe(views, accessors, data.position(), 36, 5126, 3, "VEC3", ",\"min\":[%d,0,0],\"max\":[%d,1,0]".formatted(x, x + 1));
            data.putFloat(x).putFloat(0).putFloat(0).putFloat(x + 1).putFloat(0).putFloat(0).putFloat(x).putFloat(1).putFloat(0);
            describe(views, accessors, data.position(), 36, 5126, 3, "VEC3", "");
            for (int i = 0; i < 3; i++) {
                data.putFloat(0).putFloat(0).putFloat(1);
            }
            describe(views, accessors, data.position(), 12, 5121, 3, "VEC4", "");
            for (int i = 0; i < 3; i++) {
                data.put((byte) (x == 3 ? 1 : 0)).put((byte) 0).put((byte) 0).put((byte) 0);
            }
            describe(views, accessors, data.position(), 48, 5126, 3, "VEC4", "");
            for (int i = 0; i < 3; i++) {
                data.putFloat(1).putFloat(0).putFloat(0).putFloat(0);
            }
            describe(views, accessors, data.position(), 6, 5123, 3, "SCALAR", "");
            data.putShort((short) 0).putShort((short) 1).putShort((short) 2);
            data.position(data.position() + 2);
        }
        describe(views, accessors, data.position(), 128, 5126, 2, "MAT4", "");
        for (int i = 0; i < 32; i++) {
            data.putFloat(i % 16 % 5 == 0 ? 1 : 0);
        }
        describe(views, accessors, data.position(), 8, 5126, 2, "SCALAR", ",\"min\":[0],\"max\":[1]");
        data.putFloat(0).putFloat(1);
        views.setLength(views.length() - 1);
        accessors.setLength(accessors.length() - 1);
        String track = ",{\"bufferView\":22,\"componentType\":5126,\"count\":2,\"type\":\"VEC3\"}";
        views.append(",{\"buffer\":0,\"byteOffset\":").append(data.position()).append(",\"byteLength\":24}");
        Files.write(folder.resolve("Parts.bin"), Arrays.copyOf(data.array(), data.position() + 24));
        Files.writeString(folder.resolve("Parts.gltf"), """
                {"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],
                "nodes":[{"name":"Root","children":[1,2,3,4]},{"name":"Head","mesh":0,"skin":0},{"name":"Eye","mesh":1,"skin":0},
                {"name":"Hand","mesh":2,"skin":0},{"name":"BoneA","children":[5]},{"name":"BoneB"}],
                "meshes":[{"name":"Head","primitives":[%s,%s]},{"name":"Eye","primitives":[%s]},{"name":"Hand","primitives":[%s]}],
                "materials":[{"name":"Skin"%s},{"name":"Eye"}],
                "skins":[{"joints":[4,5],"inverseBindMatrices":20}],
                "animations":[{"name":"Nod","samplers":[{"input":21,"output":22}],
                "channels":[{"sampler":0,"target":{"node":5,"path":"translation"}}]}],
                "accessors":[%s],"bufferViews":[%s],"buffers":[{"uri":"Parts.bin","byteLength":%d}]}
                """.formatted(primitive(0, 0), primitive(1, 0), primitive(2, 1), primitive(3, 0), skin,
                accessors + track, views, data.position() + 24));
    }

    private static String primitive(int number, int material) {
        int a = number * 5;
        return "{\"attributes\":{\"POSITION\":%d,\"NORMAL\":%d,\"JOINTS_0\":%d,\"WEIGHTS_0\":%d},\"indices\":%d,\"material\":%d}"
                .formatted(a, a + 1, a + 2, a + 3, a + 4, material);
    }

    private static void describe(StringBuilder views, StringBuilder accessors, int offset, int length, int component, int count, String type, String limits) {
        int number = (int) views.chars().filter(c -> c == '{').count();
        views.append("{\"buffer\":0,\"byteOffset\":%d,\"byteLength\":%d},".formatted(offset, length));
        accessors.append("{\"bufferView\":%d,\"componentType\":%d,\"count\":%d,\"type\":\"%s\"%s},".formatted(number, component, count, type, limits));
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
