/*
 * Copyright (c) 2026 jMonkeyEngine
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
package com.jme3.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.export.binary.BinaryImporter;
import com.jme3.export.xml.XMLExporter;
import com.jme3.export.xml.XMLImporter;
import com.jme3.math.Vector4f;
import com.jme3.scene.Mesh;
import com.jme3.scene.mesh.MeshletData;
import com.jme3.scene.shape.Quad;
import com.jme3.util.BufferUtils;
import com.jme3.util.clone.Cloner;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * Tests that {@link MeshletData} keeps its GPU layout and survives saving,
 * loading and cloning with its mesh.
 */
public class MeshletDataTest {

    /**
     * Two levels: the quad as one meshlet of two triangles, and a coarser
     * meshlet with one triangle.
     */
    private static ByteBuffer[] createBuffers() {
        ByteBuffer vertices = littleEndian(7 * 4);
        for (int i : new int[]{0, 1, 2, 3, 3, 0, 2}) {
            vertices.putInt(i);
        }
        ByteBuffer triangles = littleEndian(3 * 4);
        triangles.put(new byte[]{0, 1, 2, 0});
        triangles.put(new byte[]{0, 2, 3, 0});
        triangles.put(new byte[]{0, 1, 2, 0});
        ByteBuffer meshlets = littleEndian(2 * MeshletData.MESHLET_STRIDE);
        putMeshlet(meshlets, 0, 0, 4, 2, 0, 0f, 0.25f);
        putMeshlet(meshlets, 4, 2, 3, 1, 1, 0.25f, Float.POSITIVE_INFINITY);
        vertices.flip();
        triangles.flip();
        meshlets.flip();
        return new ByteBuffer[]{vertices, triangles, meshlets};
    }

    private static void putMeshlet(ByteBuffer out, int vertexOffset, int triangleOffset,
            int vertexCount, int triangleCount, int level, float error, float parentError) {
        out.putInt(vertexOffset).putInt(triangleOffset);
        out.putInt(vertexCount | triangleCount << 16).putInt(level);
        for (int i = 1; i <= 16; i++) {
            out.putFloat(i);
        }
        out.putFloat(error).putFloat(parentError).putFloat(0f).putFloat(0f);
    }

    private static ByteBuffer littleEndian(int size) {
        return BufferUtils.createByteBuffer(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static MeshletData create(boolean bindPoseBounds) {
        ByteBuffer[] b = createBuffers();
        return new MeshletData(b[0], b[1], b[2], bindPoseBounds);
    }

    private static Mesh createMesh() {
        Mesh mesh = new Quad(1f, 1f);
        mesh.setMeshletData(create(true));
        return mesh;
    }

    private static void assertSameContent(MeshletData expected, MeshletData actual) {
        assertNotNull(actual);
        assertEquals(expected.getVertices(), actual.getVertices());
        assertEquals(expected.getTriangles(), actual.getTriangles());
        assertEquals(expected.getMeshlets(), actual.getMeshlets());
        assertEquals(expected.isBindPoseBounds(), actual.isBindPoseBounds());
        assertEquals(expected.getNumLodLevels(), actual.getNumLodLevels());
        for (ByteBuffer buffer : new ByteBuffer[]{
            actual.getVertices(), actual.getTriangles(), actual.getMeshlets()}) {
            assertTrue(buffer.isDirect());
            assertEquals(ByteOrder.LITTLE_ENDIAN, buffer.order());
            assertEquals(0, buffer.position());
        }
    }

    private static byte[] save(JmeExporter exporter, Savable object) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.save(object, out);
        return out.toByteArray();
    }

    private static Mesh load(JmeImporter importer, byte[] data) throws IOException {
        return (Mesh) importer.load(new AssetInfo(new DesktopAssetManager(), new AssetKey<>("mesh")) {
            @Override
            public InputStream openStream() {
                return new ByteArrayInputStream(data);
            }
        });
    }

    @Test
    public void testAccessors() {
        MeshletData data = create(false);

        assertFalse(data.isBindPoseBounds());
        assertEquals(2, data.getNumMeshlets());
        assertEquals(2, data.getNumLodLevels());
        assertEquals(4, data.getVertexOffset(1));
        assertEquals(2, data.getTriangleOffset(1));
        assertEquals(4, data.getVertexCount(0));
        assertEquals(2, data.getTriangleCount(0));
        assertEquals(3, data.getVertexCount(1));
        assertEquals(1, data.getTriangleCount(1));
        assertEquals(1, data.getLodLevel(1));
        assertEquals(new Vector4f(1, 2, 3, 4), data.getBoundingSphere(1, null));
        assertEquals(new Vector4f(5, 6, 7, 8), data.getCone(1, null));
        assertEquals(new Vector4f(9, 10, 11, 12), data.getLodSphere(1, null));
        assertEquals(new Vector4f(13, 14, 15, 16), data.getParentLodSphere(1, null));
        assertEquals(0.25f, data.getLodError(1));
        assertEquals(Float.POSITIVE_INFINITY, data.getParentLodError(1));
        assertEquals(3, data.getVertexIndex(0, 1, 2));
        assertEquals(3, data.getVertexIndex(1, 0, 0));
        assertEquals(0, data.getVertexIndex(1, 0, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> data.getVertexIndex(1, 1, 0));
    }

    @Test
    public void testViewsAreIndependent() {
        MeshletData data = create(false);
        data.getMeshlets().position(8);
        assertEquals(0, data.getMeshlets().position());
    }

    @Test
    public void testBinaryRoundTrip() throws IOException {
        Mesh mesh = createMesh();
        Mesh loaded = load(BinaryImporter.getInstance(),
                save(BinaryExporter.getInstance(), mesh));
        assertSameContent(mesh.getMeshletData(), loaded.getMeshletData());
    }

    @Test
    public void testXmlRoundTrip() throws IOException {
        Mesh mesh = createMesh();
        Mesh loaded = load(XMLImporter.getInstance(), save(XMLExporter.getInstance(), mesh));
        assertSameContent(mesh.getMeshletData(), loaded.getMeshletData());
    }

    @Test
    public void testOtherFilesDoNotChange() throws IOException {
        byte[] file = save(BinaryExporter.getInstance(), new Quad(1f, 1f));
        assertFalse(new String(file, StandardCharsets.ISO_8859_1).contains("meshlet"));
        assertNull(load(BinaryImporter.getInstance(), file).getMeshletData());
    }

    @Test
    public void testCloning() {
        Mesh mesh = createMesh();
        MeshletData data = mesh.getMeshletData();

        assertSame(data, mesh.clone().getMeshletData());
        for (Mesh clone : new Mesh[]{mesh.deepClone(), Cloner.deepClone(mesh)}) {
            assertNotSame(data, clone.getMeshletData());
            assertSameContent(data, clone.getMeshletData());
            clone.getMeshletData().getVertices().putInt(0, 99);
            assertEquals(0, data.getVertices().getInt(0));
        }
    }

    @Test
    public void testDamagedDataIsRejected() {
        int second = MeshletData.MESHLET_STRIDE;
        assertRejected(0, 4, 0xffffffff);
        assertRejected(1, 8, 0x00030100);
        assertRejected(1, 8, 0x01020100);
        assertRejected(2, second + MeshletData.OFFSET_VERTEX_OFFSET, 5);
        assertRejected(2, second + MeshletData.OFFSET_VERTEX_OFFSET, -1);
        assertRejected(2, second + MeshletData.OFFSET_TRIANGLE_OFFSET, 3);
        assertRejected(2, second + MeshletData.OFFSET_COUNTS, 3);
        assertRejected(2, second + MeshletData.OFFSET_COUNTS, 65 | 1 << 16);
        assertRejected(2, second + MeshletData.OFFSET_LOD_LEVEL, 2);
        assertRejected(2, second + MeshletData.OFFSET_LOD_ERROR, Float.floatToIntBits(Float.NaN));
        assertRejected(2, second + MeshletData.OFFSET_PARENT_LOD_ERROR, Float.floatToIntBits(0.1f));

        ByteBuffer[] b = createBuffers();
        b[2].limit(second + 4);
        assertThrows(IllegalArgumentException.class,
                () -> new MeshletData(b[0], b[1], b[2], false));
    }

    private static void assertRejected(int buffer, int address, int value) {
        ByteBuffer[] b = createBuffers();
        b[buffer].putInt(address, value);
        assertThrows(IllegalArgumentException.class,
                () -> new MeshletData(b[0], b[1], b[2], false));
    }
}
