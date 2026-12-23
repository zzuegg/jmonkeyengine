/*
 * Copyright (c) 2009-2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.scene.plugins.gltf;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.TransformTrack;
import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetLoadException;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.system.JmeSystem;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests how the glTF loader reads accessors, using small models that are defined in the tests.
 */
public class GltfAccessorTest {

    /** A triangle in the XY plane, 3 floats per vertex. */
    private static final byte[] POSITIONS = floats(0, 0, 0, 1, 0, 0, 0, 1, 0);
    private static final String POSITION_ACCESSOR = accessor(0, 5126, 3, "VEC3");

    private AssetManager assetManager;

    @BeforeEach
    public void init() {
        assetManager = JmeSystem.newAssetManager(GltfAccessorTest.class.getResource("/com/jme3/asset/Desktop.cfg"));
    }

    /**
     * A texture transform applies to every primitive that uses the material, but not to other primitives that
     * read the same texture coordinates.
     */
    @Test
    public void appliesTextureTransformToEachPrimitive() {
        String image = "data:image/png;base64,"
                + "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";
        String shared = "{\"attributes\":{\"POSITION\":0,\"TEXCOORD_0\":1},\"material\":";
        String separate = "{\"attributes\":{\"POSITION\":0,\"TEXCOORD_0\":2},\"material\":";
        Spatial scene = load("\"nodes\":[{\"mesh\":0}],\"meshes\":[{\"primitives\":[" + shared + "0}," + shared
                + "0}," + separate + "0}," + shared + "1}]}],\"images\":[{\"uri\":\"" + image
                + "\"}],\"textures\":[{\"source\":0}],\"materials\":["
                + "{\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0,"
                + "\"extensions\":{\"KHR_texture_transform\":{\"scale\":[2,2]}}}}},"
                + "{\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0}}}]",
                POSITION_ACCESSOR + "," + accessor(1, 5126, 3, "VEC2") + "," + accessor(2, 5126, 3, "VEC2"),
                POSITIONS, floats(0, 0, 1, 0, 0, 1), floats(1, 1, 2, 1, 1, 2));
        List<Mesh> meshes = getMeshes(scene);
        assertFloats(meshes.get(0), VertexBuffer.Type.TexCoord, 0, 0, 2, 0, 0, 2);
        assertFloats(meshes.get(1), VertexBuffer.Type.TexCoord, 0, 0, 2, 0, 0, 2);
        assertFloats(meshes.get(2), VertexBuffer.Type.TexCoord, 2, 2, 4, 2, 2, 4);
        assertFloats(meshes.get(3), VertexBuffer.Type.TexCoord, 0, 0, 1, 0, 0, 1);
    }

    /**
     * An accessor without a buffer view contains zeros.
     */
    @Test
    public void readsAnimationWithoutBufferViewAsZeros() {
        Spatial scene = load("\"nodes\":[{\"mesh\":0}],\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0}}]}],"
                + "\"animations\":[{\"name\":\"move\",\"channels\":[{\"sampler\":0,"
                + "\"target\":{\"node\":0,\"path\":\"translation\"}}],\"samplers\":[{\"input\":1,\"output\":2}]}]",
                POSITION_ACCESSOR + "," + accessor(1, 5126, 2, "SCALAR")
                + ",{\"componentType\":5126,\"count\":2,\"type\":\"VEC3\"}",
                POSITIONS, floats(0, 1));
        AnimClip[] clip = new AnimClip[1];
        scene.depthFirstTraversal(spatial -> {
            AnimComposer composer = spatial.getControl(AnimComposer.class);
            if (composer != null) {
                clip[0] = composer.getAnimClip("move");
            }
        });
        TransformTrack track = (TransformTrack) clip[0].getTracks()[0];
        Assertions.assertArrayEquals(new Vector3f[]{new Vector3f(), new Vector3f()}, track.getTranslations());
    }

    /**
     * Joint indices are unsigned, also if bytes and shorts are combined.
     */
    @Test
    public void readsJointIndicesAsUnsigned() {
        Spatial scene = load("\"nodes\":[{\"mesh\":0}],\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,"
                + "\"JOINTS_0\":1,\"WEIGHTS_0\":2,\"JOINTS_1\":3,\"WEIGHTS_1\":4}}]}]",
                POSITION_ACCESSOR + "," + accessor(1, 5121, 3, "VEC4") + "," + accessor(2, 5126, 3, "VEC4")
                + "," + accessor(3, 5123, 3, "VEC4") + "," + accessor(4, 5126, 3, "VEC4"),
                POSITIONS,
                bytes(200, 1, 2, 3, 200, 1, 2, 3, 200, 1, 2, 3),
                floats(0.7f, 0, 0, 0, 0.7f, 0, 0, 0, 0.7f, 0, 0, 0),
                shorts(300, 0, 0, 0, 300, 0, 0, 0, 300, 0, 0, 0),
                floats(0.3f, 0, 0, 0, 0.3f, 0, 0, 0, 0.3f, 0, 0, 0));
        VertexBuffer joints = getMeshes(scene).get(0).getBuffer(VertexBuffer.Type.BoneIndex);
        ShortBuffer data = (ShortBuffer) joints.getData();
        Assertions.assertEquals(200, data.get(0));
        Assertions.assertEquals(300, data.get(1));
    }

    @Test
    public void appliesSparseValuesToBaseData() {
        String sparse = "\"sparse\":{\"count\":2,\"indices\":{\"bufferView\":1,\"componentType\":5123},"
                + "\"values\":{\"bufferView\":2}}";
        Spatial scene = load("\"nodes\":[{\"mesh\":0}],\"meshes\":[{\"primitives\":["
                + "{\"attributes\":{\"POSITION\":0}},{\"attributes\":{\"POSITION\":1}},{\"attributes\":{\"POSITION\":2}}]}]",
                "{\"bufferView\":0,\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"," + sparse + "},"
                + "{\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"," + sparse + "}," + POSITION_ACCESSOR,
                POSITIONS, shorts(0, 2), floats(1, 2, 3, 4, 5, 6));
        List<Mesh> meshes = getMeshes(scene);
        assertFloats(meshes.get(0), VertexBuffer.Type.Position, 1, 2, 3, 1, 0, 0, 4, 5, 6);
        assertFloats(meshes.get(1), VertexBuffer.Type.Position, 1, 2, 3, 0, 0, 0, 4, 5, 6);
        assertFloats(meshes.get(2), VertexBuffer.Type.Position, 0, 0, 0, 1, 0, 0, 0, 1, 0);
    }

    @Test
    public void rejectsSparseIndexOutOfRange() {
        Assertions.assertThrows(AssetLoadException.class, () -> load("\"nodes\":[{\"mesh\":0}],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0}}]}]",
                "{\"componentType\":5126,\"count\":3,\"type\":\"VEC3\",\"sparse\":{\"count\":1,"
                + "\"indices\":{\"bufferView\":0,\"componentType\":5123},\"values\":{\"bufferView\":1}}}",
                shorts(3), floats(1, 2, 3)));
    }

    @Test
    public void convertsQuantizedAttributesToFloats() {
        Spatial scene = load("\"extensionsRequired\":[\"KHR_mesh_quantization\"],\"nodes\":[{\"mesh\":0}],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"NORMAL\":1,\"TEXCOORD_0\":2}}]}]",
                accessor(0, 5122, 3, "VEC3") + ",{\"bufferView\":1,\"componentType\":5120,\"normalized\":true,"
                + "\"count\":3,\"type\":\"VEC3\"}," + accessor(2, 5123, 3, "VEC2"),
                shorts(0, 0, 0, 1000, 0, 0, 0, -1000, 0), bytes(0, 0, 127, 0, 0, -127, 127, 0, 0),
                shorts(0, 0, 65535, 0, 0, 40000));
        Mesh mesh = getMeshes(scene).get(0);
        assertFloats(mesh, VertexBuffer.Type.Position, 0, 0, 0, 1000, 0, 0, 0, -1000, 0);
        assertFloats(mesh, VertexBuffer.Type.Normal, 0, 0, 1, 0, 0, -1, 1, 0, 0);
        assertFloats(mesh, VertexBuffer.Type.TexCoord, 0, 0, 65535, 0, 0, 40000);
    }

    private static String accessor(int bufferView, int componentType, int count, String type) {
        return "{\"bufferView\":" + bufferView + ",\"componentType\":" + componentType + ",\"count\":" + count
                + ",\"type\":\"" + type + "\"}";
    }

    private static byte[] floats(float... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float value : values) {
            buffer.putFloat(value);
        }
        return buffer.array();
    }

    private static byte[] shorts(int... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int value : values) {
            buffer.putShort((short) value);
        }
        return buffer.array();
    }

    private static byte[] bytes(int... values) {
        byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    /**
     * Loads a model with one buffer and one tightly packed buffer view for each of the given arrays.
     */
    private Spatial load(String content, String accessors, byte[]... views) {
        StringBuilder buffers = new StringBuilder();
        StringBuilder bufferViews = new StringBuilder();
        for (int i = 0; i < views.length; i++) {
            String separator = i == 0 ? "" : ",";
            buffers.append(separator).append("{\"byteLength\":").append(views[i].length)
                    .append(",\"uri\":\"data:application/octet-stream;base64,")
                    .append(Base64.getEncoder().encodeToString(views[i])).append("\"}");
            bufferViews.append(separator).append("{\"buffer\":").append(i).append(",\"byteLength\":")
                    .append(views[i].length).append('}');
        }
        return loadJson("{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}]," + content
                + ",\"accessors\":[" + accessors + "],\"bufferViews\":[" + bufferViews + "],\"buffers\":["
                + buffers + "]}");
    }

    private Spatial loadJson(String json) {
        GltfModelKey key = new GltfModelKey("test.gltf");
        return (Spatial) assetManager.loadAssetFromStream(key,
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }

    private static List<Mesh> getMeshes(Spatial scene) {
        List<Mesh> meshes = new ArrayList<>();
        scene.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                meshes.add(((Geometry) spatial).getMesh());
            }
        });
        return meshes;
    }

    private static void assertFloats(Mesh mesh, VertexBuffer.Type type, float... expected) {
        VertexBuffer buffer = mesh.getBuffer(type);
        Assertions.assertEquals(VertexBuffer.Format.Float, buffer.getFormat());
        FloatBuffer data = (FloatBuffer) buffer.getData();
        float[] actual = new float[data.limit()];
        for (int i = 0; i < actual.length; i++) {
            actual[i] = data.get(i);
        }
        Assertions.assertArrayEquals(expected, actual, 1e-6f);
    }
}
