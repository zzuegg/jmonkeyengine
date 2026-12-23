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
package com.jme3.meshopt;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.ModelKey;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.effect.ParticleEmitter;
import com.jme3.effect.ParticleMesh;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.export.binary.BinaryLoader;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Format;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.scene.control.LodControl;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.scene.mesh.MeshletData;
import com.jme3.scene.mesh.MorphTarget;
import com.jme3.scene.shape.Line;
import com.jme3.system.NullRenderer;
import com.jme3.util.BufferUtils;
import com.jme3.util.clone.Cloner;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import jme3tools.optimize.GeometryBatchFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests {@link ModelOptimizer}: the surface must stay the same at full
 * detail, and stay closed at every other detail.
 */
public class ModelOptimizerTest {

    @TempDir
    Path folder;

    private static Mesh optimized(Mesh mesh) {
        assertTrue(new ModelOptimizer().optimize(mesh));
        return mesh;
    }

    // --- Lossless steps ---

    /**
     * Returns each triangle as text, starting at its smallest corner, with
     * all vertex data.
     */
    private static List<String> triangles(Mesh mesh, IndexBuffer indices) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < indices.size(); i += 3) {
            String[] corners = new String[3];
            int first = 0;
            for (int c = 0; c < 3; c++) {
                corners[c] = vertex(mesh, indices.get(i + c));
                if (corners[c].compareTo(corners[first]) < 0) {
                    first = c;
                }
            }
            result.add(corners[first] + corners[(first + 1) % 3] + corners[(first + 2) % 3]);
        }
        result.sort(null);
        return result;
    }

    private static String vertex(Mesh mesh, int index) {
        StringBuilder text = new StringBuilder();
        for (Type type : Type.values()) {
            VertexBuffer buffer = mesh.getBuffer(type);
            if (buffer != null && type != Type.Index && buffer.getData() != null) {
                text.append(type).append(':');
                for (int c = 0; c < buffer.getNumComponents(); c++) {
                    Object value = buffer.getElementComponent(index, c);
                    // 0 and -0 are the same position.
                    text.append(value.equals(-0f) ? 0f : value).append(',');
                }
            }
        }
        for (MorphTarget target : mesh.getMorphTargets()) {
            FloatBuffer data = target.getBuffer(Type.Position);
            text.append(data.get(index * 3)).append(data.get(index * 3 + 1))
                    .append(data.get(index * 3 + 2)).append(';');
        }
        return text.toString();
    }

    private static void assertFullDetailUnchanged(Mesh mesh) {
        List<String> before = triangles(mesh, mesh.getIndicesAsList());
        optimized(mesh);
        assertEquals(before, triangles(mesh, mesh.getIndicesAsList()));
        int[] meshlets = MeshletCut.selectLevel(mesh.getMeshletData(), 0);
        assertEquals(before, triangles(mesh,
                IndexBuffer.wrapIndexBuffer(BufferUtils.createIntBuffer(meshlets))));
    }

    @Test
    public void testFullDetailUnchanged() {
        assertFullDetailUnchanged(TestMeshes.bumpyTorus(60, 40));
        assertFullDetailUnchanged(TestMeshes.hills(300));
        assertFullDetailUnchanged(TestMeshes.faceted(TestMeshes.bumpyTorus(30, 20)));
    }

    @Test
    public void testIndexFormats() {
        Mesh small = optimized(TestMeshes.bumpyTorus(60, 40));
        assertEquals(Format.UnsignedShort, small.getBuffer(Type.Index).getFormat());

        Mesh large = optimized(TestMeshes.hills(300));
        assertTrue(large.getVertexCount() > 65535);
        assertEquals(Format.UnsignedInt, large.getBuffer(Type.Index).getFormat());
    }

    @Test
    public void testWelding() {
        Mesh indexed = TestMeshes.hills(20);
        Mesh mesh = TestMeshes.hills(20);
        int triangles = mesh.getTriangleCount();
        // The same mesh without sharing any vertex.
        for (Type type : new Type[]{Type.Position, Type.Normal, Type.TexCoord}) {
            VertexBuffer source = indexed.getBuffer(type);
            VertexBuffer target = new VertexBuffer(type);
            target.setupData(Usage.Static, source.getNumComponents(), Format.Float,
                    VertexBuffer.createBuffer(Format.Float, source.getNumComponents(),
                            triangles * 3));
            for (int i = 0; i < triangles * 3; i++) {
                source.copyElement(indexed.getIndexBuffer().get(i), target, i);
            }
            mesh.clearBuffer(type);
            mesh.setBuffer(target);
        }
        mesh.clearBuffer(Type.Index);

        assertFullDetailUnchanged(mesh);
        assertEquals(indexed.getVertexCount(), mesh.getVertexCount());
    }

    @Test
    public void testTriangleStrip() {
        Mesh mesh = new Mesh();
        mesh.setMode(Mesh.Mode.TriangleStrip);
        mesh.setBuffer(Type.Position, 3,
                new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0, 0, 2, 0});
        assertFullDetailUnchanged(mesh);
        assertEquals(Mesh.Mode.Triangles, mesh.getMode());
        assertEquals(3, mesh.getTriangleCount());
    }

    /**
     * Bone data in bytes on the heap, colors in normalized bytes and more
     * morph targets than meshoptimizer takes at once.
     */
    @Test
    public void testAllKindsOfVertexData() {
        Mesh mesh = TestMeshes.hills(20);
        int count = mesh.getVertexCount();
        Random random = new Random(1);
        byte[] bytes = new byte[count * 4];
        random.nextBytes(bytes);
        VertexBuffer color = new VertexBuffer(Type.Color);
        color.setupData(Usage.Static, 4, Format.UnsignedByte, BufferUtils.createByteBuffer(bytes));
        color.setNormalized(true);
        mesh.setBuffer(color);
        VertexBuffer boneIndex = new VertexBuffer(Type.BoneIndex);
        boneIndex.setupData(Usage.CpuOnly, 4, Format.UnsignedByte, ByteBuffer.wrap(bytes.clone()));
        mesh.setBuffer(boneIndex);
        VertexBuffer boneWeight = new VertexBuffer(Type.BoneWeight);
        boneWeight.setupData(Usage.CpuOnly, 4, Format.Float, FloatBuffer.allocate(count * 4));
        mesh.setBuffer(boneWeight);
        mesh.generateBindPose();
        for (int i = 0; i < 20; i++) {
            MorphTarget target = new MorphTarget("target" + i);
            FloatBuffer offsets = BufferUtils.createVector3Buffer(count);
            while (offsets.hasRemaining()) {
                offsets.put(random.nextFloat());
            }
            offsets.flip();
            target.setBuffer(Type.Position, offsets);
            mesh.addMorphTarget(target);
        }

        assertFullDetailUnchanged(mesh);

        assertTrue(mesh.getBuffer(Type.Color).isNormalized());
        assertTrue(mesh.getBuffer(Type.BoneIndex).getData().hasArray());
        assertEquals(Usage.CpuOnly, mesh.getBuffer(Type.BoneWeight).getUsage());
        assertTrue(mesh.getMeshletData().isBindPoseBounds());
    }

    @Test
    public void testSharedBuffersStayIntact() {
        Mesh mesh = TestMeshes.hills(40);
        Mesh sharing = mesh.clone();
        List<String> before = triangles(sharing, sharing.getIndicesAsList());
        optimized(mesh);
        assertEquals(before, triangles(sharing, sharing.getIndicesAsList()));
    }

    @Test
    public void testUnsupportedMeshesStayAsTheyAre() {
        ModelOptimizer optimizer = new ModelOptimizer();

        Mesh line = new Line(Vector3f.ZERO, Vector3f.UNIT_X);
        VertexBuffer positions = line.getBuffer(Type.Position);
        assertFalse(optimizer.optimize(line));
        assertSame(positions, line.getBuffer(Type.Position));

        assertFalse(optimizer.optimize(new Mesh()));

        Mesh badIndex = TestMeshes.hills(4);
        badIndex.getIndexBuffer().put(3, 5000);
        assertFalse(optimizer.optimize(badIndex));

        Mesh badPosition = TestMeshes.hills(4);
        badPosition.getFloatBuffer(Type.Position).put(4, Float.NaN);
        assertFalse(optimizer.optimize(badPosition));
        assertNull(badPosition.getMeshletData());
    }

    @Test
    public void testExistingLodsAreKept() {
        Mesh mesh = optimized(TestMeshes.bumpyTorus(60, 40));
        List<List<String>> before = new ArrayList<>();
        for (int i = 0; i < mesh.getNumLodLevels(); i++) {
            before.add(triangles(mesh, lodIndices(mesh, i)));
        }
        assertTrue(before.size() > 2);

        ModelOptimizer optimizer = new ModelOptimizer();
        optimizer.setMaxLodLevels(1);
        optimizer.setMeshlets(false);
        assertTrue(optimizer.optimize(mesh));
        assertNull(mesh.getMeshletData());
        assertEquals(before.size(), mesh.getNumLodLevels());
        for (int i = 0; i < before.size(); i++) {
            assertEquals(before.get(i), triangles(mesh, lodIndices(mesh, i)));
        }
    }

    // --- Levels of detail ---

    private static IndexBuffer lodIndices(Mesh mesh, int level) {
        return IndexBuffer.wrapIndexBuffer(mesh.getLodLevel(level).getData());
    }

    private static int[] toArray(IndexBuffer indices) {
        int[] result = new int[indices.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = indices.get(i);
        }
        return result;
    }

    /**
     * Returns the positions on open edges: for every edge, the triangles on
     * one side must match those on the other. In a closed mesh there is no
     * such position; any would be a crack.
     */
    private static Set<Vector3f> openPositions(Mesh mesh, int[] indices) {
        FloatBuffer data = mesh.getFloatBuffer(Type.Position);
        Map<Vector3f, Integer> ids = new HashMap<>();
        List<Vector3f> positions = new ArrayList<>();
        int[] idByVertex = new int[mesh.getVertexCount()];
        for (int v = 0; v < idByVertex.length; v++) {
            Vector3f position = new Vector3f();
            BufferUtils.populateFromBuffer(position, data, v);
            position.addLocal(0f, 0f, 0f);
            Integer id = ids.putIfAbsent(position, positions.size());
            if (id == null) {
                id = positions.size();
                positions.add(position);
            }
            idByVertex[v] = id;
        }
        Map<Long, Integer> balance = new HashMap<>();
        for (int i = 0; i < indices.length; i++) {
            int a = idByVertex[indices[i]];
            int b = idByVertex[indices[i % 3 == 2 ? i - 2 : i + 1]];
            if (a != b) {
                long edge = (long) Math.min(a, b) << 32 | Math.max(a, b);
                balance.merge(edge, a < b ? 1 : -1, Integer::sum);
            }
        }
        Set<Vector3f> result = new HashSet<>();
        balance.forEach((edge, count) -> {
            if (count != 0) {
                result.add(positions.get((int) (edge >>> 32)));
                result.add(positions.get(edge.intValue()));
            }
        });
        return result;
    }

    @Test
    public void testLodLevels() {
        for (Mesh mesh : new Mesh[]{TestMeshes.bumpyTorus(120, 80),
            TestMeshes.faceted(TestMeshes.bumpyTorus(120, 80))}) {
            optimized(mesh);
            assertEquals(5, mesh.getNumLodLevels());
            assertSame(mesh.getBuffer(Type.Index), mesh.getLodLevel(0));
            for (int i = 1; i < 5; i++) {
                float ratio = (float) mesh.getTriangleCount(i) / mesh.getTriangleCount(i - 1);
                assertEquals(0.5f, ratio, 0.05f);
                assertEquals(Set.of(), openPositions(mesh, toArray(lodIndices(mesh, i))));
            }
        }
    }

    @Test
    public void testLodErrorLimit() {
        ModelOptimizer optimizer = new ModelOptimizer();
        optimizer.setMaxLodError(1e-7f);
        Mesh mesh = TestMeshes.bumpyTorus(60, 40);
        assertTrue(optimizer.optimize(mesh));
        assertEquals(0, mesh.getNumLodLevels());
    }

    // --- Meshlets ---

    private static final Vector3f[] EYES = {
        new Vector3f(0f, 0f, 0f), new Vector3f(1.6f, 0.1f, 0.2f), new Vector3f(3f, 2f, -1f),
        new Vector3f(-1f, 0.5f, 1.3f), new Vector3f(0f, 20f, 0f), new Vector3f(1000f, 0f, 0f)
    };
    private static final float[] TOLERANCES = {
        1e-5f, 1e-4f, 3e-4f, 1e-3f, 3e-3f, 1e-2f, 3e-2f, 0.1f, 1f
    };

    @Test
    public void testMeshletsHaveNoCracks() {
        for (Mesh mesh : new Mesh[]{TestMeshes.bumpyTorus(200, 120),
            TestMeshes.faceted(TestMeshes.bumpyTorus(120, 80))}) {
            MeshletData data = optimized(mesh).getMeshletData();
            assertTrue(data.getNumLodLevels() > 4);
            Set<Integer> mixed = new HashSet<>();
            for (Vector3f eye : EYES) {
                for (float tolerance : TOLERANCES) {
                    int[] cut = MeshletCut.select(data, eye, tolerance);
                    assertTrue(cut.length > 0);
                    assertEquals(Set.of(), openPositions(mesh, cut));
                    mixed.add(countLevels(data, eye, tolerance));
                }
            }
            // The test means little unless levels meet each other.
            assertTrue(mixed.contains(3), mixed.toString());
        }
    }

    private static int countLevels(MeshletData data, Vector3f eye, float tolerance) {
        Set<Integer> levels = new HashSet<>();
        for (int m = 0; m < data.getNumMeshlets(); m++) {
            if (MeshletCut.isDrawn(data, m, eye, tolerance)) {
                levels.add(data.getLodLevel(m));
            }
        }
        return levels.size();
    }

    @Test
    public void testMeshletsKeepOpenBorder() {
        Mesh mesh = optimized(TestMeshes.hills(150));
        MeshletData data = mesh.getMeshletData();
        for (Vector3f eye : EYES) {
            for (float tolerance : TOLERANCES) {
                for (Vector3f position : openPositions(mesh,
                        MeshletCut.select(data, eye, tolerance))) {
                    assertEquals(2f, Math.max(Math.abs(position.x), Math.abs(position.z)));
                }
            }
        }
    }

    @Test
    public void testErrorsGrowTowardsRoot() {
        for (Mesh mesh : new Mesh[]{TestMeshes.bumpyTorus(200, 120), TestMeshes.hills(300),
            TestMeshes.faceted(TestMeshes.bumpyTorus(120, 80))}) {
            MeshletData data = optimized(mesh).getMeshletData();
            int roots = 0;
            float[] largestError = new float[data.getNumLodLevels()];
            // Meshlets simplified together must share their values exactly.
            Set<List<Float>> parents = new HashSet<>();
            Set<List<Float>> owns = new HashSet<>();
            for (int m = 0; m < data.getNumMeshlets(); m++) {
                Vector4f own = data.getLodSphere(m, null);
                Vector4f parent = data.getParentLodSphere(m, null);
                float error = data.getLodError(m);
                float parentError = data.getParentLodError(m);
                int level = data.getLodLevel(m);
                assertEquals(level == 0, error == 0f);
                assertTrue(parentError > error);
                double distance = new Vector3f(own.x, own.y, own.z)
                        .distance(new Vector3f(parent.x, parent.y, parent.z));
                assertTrue(distance + own.w <= parent.w * 1.000001f);

                largestError[level] = Math.max(largestError[level], error);
                if (parentError == Float.POSITIVE_INFINITY) {
                    roots++;
                } else {
                    parents.add(List.of(parent.x, parent.y, parent.z, parent.w, parentError));
                }
                if (level > 0) {
                    owns.add(List.of(own.x, own.y, own.z, own.w, error));
                }
                for (Vector3f eye : EYES) {
                    assertTrue(MeshletCut.project(parent, parentError, eye)
                            > MeshletCut.project(own, error, eye));
                }
            }
            assertEquals(parents, owns);
            assertTrue(roots <= 4, "roots: " + roots);
            for (int i = 1; i < largestError.length; i++) {
                assertTrue(largestError[i] > largestError[i - 1]);
            }
        }
    }

    @Test
    public void testMeshletBoundsHoldTheirTriangles() {
        Mesh mesh = optimized(TestMeshes.bumpyTorus(200, 120));
        MeshletData data = mesh.getMeshletData();
        FloatBuffer positions = mesh.getFloatBuffer(Type.Position);
        Vector3f[] p = {new Vector3f(), new Vector3f(), new Vector3f()};
        int culled = 0;
        for (int m = 0; m < data.getNumMeshlets(); m++) {
            Vector4f sphere = data.getBoundingSphere(m, null);
            Vector3f center = new Vector3f(sphere.x, sphere.y, sphere.z);
            Vector4f cone = data.getCone(m, null);
            Vector3f axis = new Vector3f(cone.x, cone.y, cone.z);
            for (int t = 0; t < data.getTriangleCount(m); t++) {
                for (int c = 0; c < 3; c++) {
                    BufferUtils.populateFromBuffer(p[c], positions, data.getVertexIndex(m, t, c));
                    assertTrue(p[c].distance(center) <= sphere.w * 1.0001f);
                }
                Vector3f normal = p[1].subtract(p[0]).crossLocal(p[2].subtract(p[0]))
                        .normalizeLocal();
                for (Vector3f eye : EYES) {
                    Vector3f view = center.subtract(eye);
                    if (view.dot(axis) >= cone.w * view.length() + sphere.w) {
                        culled++;
                        assertTrue(normal.dot(p[0].subtract(eye)) >= -1e-4f);
                    }
                }
            }
        }
        assertTrue(culled > 0);
    }

    // --- Whole models ---

    /**
     * Cuts a surface into two meshes, like a model with two materials.
     */
    private static Node createTwoPartModel() {
        Mesh whole = TestMeshes.hills(100);
        int[] indices = toArray(whole.getIndexBuffer());
        int half = indices.length / 6 * 3;
        Node model = new Node("model");
        for (int i = 0; i < 2; i++) {
            Mesh part = whole.clone();
            part.clearBuffer(Type.Index);
            part.setBuffer(Type.Index, 3, Arrays.copyOfRange(indices, i * half, (i + 1) * half));
            model.attachChild(new Geometry("part" + i, part));
        }
        model.setLocalTranslation(3f, 2f, 1f);
        return model;
    }

    @Test
    public void testPartsOfAModelStayTogether() {
        Node model = createTwoPartModel();
        new ModelOptimizer().optimize(model);

        List<List<Set<Vector3f>>> seams = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Mesh mesh = ((Geometry) model.getChild(i)).getMesh();
            assertEquals(5, mesh.getNumLodLevels());
            List<Set<Vector3f>> partSeams = new ArrayList<>();
            for (int level = 0; level < 5; level++) {
                partSeams.add(seam(mesh, toArray(lodIndices(mesh, level))));
            }
            for (float tolerance : TOLERANCES) {
                partSeams.add(seam(mesh, MeshletCut.select(
                        mesh.getMeshletData(), EYES[2], tolerance)));
            }
            seams.add(partSeams);
        }
        assertEquals(101, seams.get(0).get(0).size());
        for (List<Set<Vector3f>> partSeams : seams) {
            for (Set<Vector3f> seam : partSeams) {
                assertEquals(seams.get(0).get(0), seam);
            }
        }
    }

    /**
     * Returns the part of the border along the middle of the hills.
     */
    private static Set<Vector3f> seam(Mesh mesh, int[] indices) {
        Set<Vector3f> result = openPositions(mesh, indices);
        result.removeIf(position -> Math.abs(position.z) > 1e-6f);
        return result;
    }

    /**
     * A sheet that is modelled from both sides has no open edge.
     */
    @Test
    public void testDoubleSidedPartsStayTogether() {
        Node model = createTwoPartModel();
        for (int i = 0; i < 2; i++) {
            Mesh mesh = ((Geometry) model.getChild(i)).getMesh();
            int[] front = toArray(mesh.getIndexBuffer());
            int[] both = Arrays.copyOf(front, front.length * 2);
            for (int k = 0; k < front.length; k++) {
                both[front.length + k] = front[front.length - 1 - k];
            }
            mesh.clearBuffer(Type.Index);
            mesh.setBuffer(Type.Index, 3, both);
        }
        new ModelOptimizer().optimize(model);

        for (int i = 0; i < 2; i++) {
            Mesh mesh = ((Geometry) model.getChild(i)).getMesh();
            assertEquals(5, mesh.getNumLodLevels());
            for (int level = 0; level < 5; level++) {
                assertEquals(99, countSeam(mesh, toArray(lodIndices(mesh, level))));
            }
        }
    }

    /**
     * Counts the positions along the middle of the hills, except for the two
     * at the outer border, where a corner may be cut off.
     */
    private static int countSeam(Mesh mesh, int[] indices) {
        Set<Vector3f> result = new HashSet<>();
        for (int index : indices) {
            Vector3f position = new Vector3f();
            BufferUtils.populateFromBuffer(position, mesh.getFloatBuffer(Type.Position), index);
            if (Math.abs(position.z) < 1e-6f && Math.abs(position.x) < 1.99f) {
                result.add(position.addLocal(0f, 0f, 0f));
            }
        }
        return result.size();
    }

    /**
     * A small loose part would be pruned, if another mesh didn't touch it.
     */
    @Test
    public void testLoosePartsAtOtherMeshesStay() {
        Mesh torus = TestMeshes.bumpyTorus(120, 80);
        Mesh patch = TestMeshes.hills(4);
        FloatBuffer positions = patch.getFloatBuffer(Type.Position);
        for (int i = 0; i < positions.limit(); i++) {
            positions.put(i, positions.get(i) * 0.01f + 3f);
        }
        Mesh combined = new Mesh();
        GeometryBatchFactory.mergeGeometries(
                List.of(new Geometry("torus", torus), new Geometry("patch", patch)), combined);
        Node model = new Node("model");
        model.attachChild(new Geometry("combined", combined));
        model.attachChild(new Geometry("neighbor", patch.deepClone()));
        new ModelOptimizer().optimize(model);

        assertEquals(5, combined.getNumLodLevels());
        for (int level = 0; level < 5; level++) {
            // The torus itself is closed.
            assertEquals(16, openPositions(combined, toArray(lodIndices(combined, level))).size());
        }
    }

    @Test
    public void testClonesKeepTheirMorphTargets() {
        Mesh mesh = TestMeshes.hills(40);
        MorphTarget target = new MorphTarget("raise");
        FloatBuffer offsets = BufferUtils.createVector3Buffer(mesh.getVertexCount());
        for (int i = 0; i < offsets.limit(); i++) {
            offsets.put(i, i);
        }
        target.setBuffer(Type.Position, offsets);
        mesh.addMorphTarget(target);

        for (Mesh clone : new Mesh[]{mesh.clone(), mesh.deepClone(), Cloner.deepClone(mesh)}) {
            optimized(clone);
            assertSame(target, mesh.getMorphTargets()[0]);
            assertSame(offsets, target.getBuffer(Type.Position));
            assertEquals(1, clone.getMorphTargets().length);
            assertEquals("raise", clone.getMorphTargetNames()[0]);
        }
    }

    @Test
    public void testExistingLodControlIsUpdated() {
        Mesh mesh = optimized(TestMeshes.bumpyTorus(60, 40));
        Geometry geometry = new Geometry("torus", mesh);
        LodControl control = new LodControl();
        control.setTrisPerPixel(1e-6f);
        geometry.addControl(control);
        render(geometry);
        assertEquals(mesh.getNumLodLevels() - 1, geometry.getLodLevel());

        ModelOptimizer optimizer = new ModelOptimizer();
        optimizer.setMaxLodLevels(2);
        optimizer.optimize(geometry);
        assertSame(control, geometry.getControl(LodControl.class));
        assertEquals(0, geometry.getLodLevel());
        render(geometry);
        assertEquals(1, geometry.getLodLevel());
    }

    private static void render(Geometry geometry) {
        geometry.updateGeometricState();
        Camera camera = new Camera(640, 480);
        camera.setFrustumPerspective(45f, 640f / 480f, 1f, 1000f);
        camera.setLocation(new Vector3f(0f, 0f, 50f));
        geometry.getControl(LodControl.class).render(
                new RenderManager(new NullRenderer()), new ViewPort("view", camera));
    }

    @Test
    public void testLodsStayIfNoneCanBeMade() {
        Mesh mesh = TestMeshes.hills(5);
        VertexBuffer lod = new VertexBuffer(Type.Index);
        lod.setupData(Usage.Static, 3, Format.UnsignedShort,
                BufferUtils.createShortBuffer((short) 0, (short) 5, (short) 35));
        mesh.setLodLevels(new VertexBuffer[]{mesh.getBuffer(Type.Index), lod});
        List<String> before = triangles(mesh, lodIndices(mesh, 1));
        optimized(mesh);
        assertEquals(2, mesh.getNumLodLevels());
        assertEquals(before, triangles(mesh, lodIndices(mesh, 1)));
    }

    @Test
    public void testMeshesThatChangeStayAsTheyAre() {
        Node model = new Node("model");
        ParticleEmitter particles = new ParticleEmitter("fire", ParticleMesh.Type.Triangle, 30);
        model.attachChild(particles);
        Mesh moving = TestMeshes.hills(20);
        moving.getBuffer(Type.Position).setUsage(Usage.Stream);
        model.attachChild(new Geometry("moving", moving));
        new ModelOptimizer().optimize(model);

        assertEquals(120, particles.getMesh().getVertexCount());
        assertNull(particles.getMesh().getMeshletData());
        assertNull(moving.getMeshletData());
    }

    @Test
    public void testEmptyAndPaddedBuffers() {
        ModelOptimizer optimizer = new ModelOptimizer();
        Mesh empty = new Mesh();
        empty.setBuffer(Type.Position, 3, new float[0]);
        assertFalse(optimizer.optimize(empty));

        Mesh strip = new Mesh();
        strip.setMode(Mesh.Mode.TriangleStrip);
        strip.setBuffer(Type.Position, 3, new float[]{1f, 2f, 3f});
        assertFalse(optimizer.optimize(strip));

        Mesh padded = new Mesh();
        padded.setBuffer(Type.Position, 3, new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 9});
        padded.setBuffer(Type.Index, 3, new short[]{0, 1, 2});
        assertFullDetailUnchanged(padded);
    }

    /**
     * Triangles without an area must not pull spheres to the origin.
     */
    @Test
    public void testZeroAreaTriangles() {
        Mesh mesh = new Mesh();
        float[] positions = new float[300 * 3];
        short[] indices = new short[298 * 3];
        for (int i = 0; i < 300; i++) {
            positions[i * 3] = 1000f + i * 0.01f;
        }
        for (int i = 0; i < 298 * 3; i++) {
            indices[i] = (short) (i / 3 + i % 3);
        }
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.setBuffer(Type.Index, 3, indices);
        MeshletData data = optimized(mesh).getMeshletData();
        for (int m = 0; m < data.getNumMeshlets(); m++) {
            assertEquals(1f, data.getCone(m, null).w);
            assertEquals(1001.5f, data.getBoundingSphere(m, null).x, 1.6f);
            assertTrue(data.getParentLodSphere(m, null).w < 10f);
        }
    }

    @Test
    public void testNegativeZeroIsNoSeam() {
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3,
                new float[]{0f, 0f, 0f, 0f, 1f, 0f, -1f, 0f, 0f, -0f, 0f, 0f, 1f, 0f, 0f, -0f, 1f, 0f});
        mesh.setBuffer(Type.Index, 3, new short[]{0, 1, 2, 3, 4, 5});
        assertEquals(4, optimized(mesh).getVertexCount());
    }

    @Test
    public void testSaveAndLoad() throws Exception {
        Node model = createTwoPartModel();
        // The same mesh twice must be optimized once and stay shared.
        model.attachChild(new Geometry("copy", ((Geometry) model.getChild(0)).getMesh()));
        new ModelOptimizer().optimize(model);
        BinaryExporter.getInstance().save(model, folder.resolve("model.j3o").toFile());

        AssetManager assetManager = new DesktopAssetManager();
        assetManager.registerLoader(BinaryLoader.class, "j3o");
        assetManager.registerLocator(folder.toString(), FileLocator.class);
        Node loaded = (Node) assetManager.loadAsset(new ModelKey("model.j3o"));

        Mesh expected = ((Geometry) model.getChild(0)).getMesh();
        Mesh actual = ((Geometry) loaded.getChild(0)).getMesh();
        assertSame(actual, ((Geometry) loaded.getChild(2)).getMesh());
        assertNotNull(loaded.getChild(0).getControl(LodControl.class));
        assertEquals(5, actual.getNumLodLevels());
        assertEquals(expected.getMeshletData().getMeshlets(),
                actual.getMeshletData().getMeshlets());
        for (int i = 0; i < 5; i++) {
            assertArrayEquals(toArray(lodIndices(expected, i)), toArray(lodIndices(actual, i)));
        }
    }

    @Test
    public void testResultIsReproducible() {
        MeshletData first = optimized(TestMeshes.bumpyTorus(120, 80)).getMeshletData();
        MeshletData second = optimized(TestMeshes.bumpyTorus(120, 80)).getMeshletData();
        assertEquals(first.getMeshlets(), second.getMeshlets());
        assertEquals(first.getTriangles(), second.getTriangles());
        assertEquals(first.getVertices(), second.getVertices());
    }
}
