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
package com.jme3.renderer.framegraph.technique;

import com.jme3.asset.AssetManager;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.TechniqueDef;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.shape.Box;
import com.jme3.shader.Shader;
import com.jme3.shader.Uniform;
import com.jme3.shader.VarType;
import com.jme3.system.NullRenderer;
import com.jme3.system.TestUtil;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests which objects share a draw call in shadow maps.
 */
public class ShadowCasterBatchesTest {

    /** What a mesh was drawn with. */
    private static final class Draw {
        Mesh mesh;
        int lod;
        int count;
        String defines;
        final List<Vector3f> places = new ArrayList<>();
    }

    private static final class RecordingRenderer extends NullRenderer {
        final List<Draw> draws = new ArrayList<>();
        int uploads;
        private Shader shader;

        @Override
        public void setShader(Shader shader) {
            this.shader = shader;
        }

        @Override
        public void renderMesh(Mesh mesh, int lod, int count, VertexBuffer[] instanceData) {
            Draw draw = new Draw();
            draw.mesh = mesh;
            draw.lod = lod;
            draw.count = count;
            draw.defines = shader.getSources().iterator().next().getDefines();
            if (instanceData != null) {
                assertEquals(1, instanceData.length);
                FloatBuffer data = (FloatBuffer) instanceData[0].getData();
                assertEquals(count * 16, data.limit());
                for (int i = 0; i < count; i++) {
                    draw.places.add(new Vector3f(data.get(i * 16 + 12), data.get(i * 16 + 13), data.get(i * 16 + 14)));
                }
                uploads += instanceData[0].isUpdateNeeded() ? 1 : 0;
                instanceData[0].clearUpdateNeeded();
            } else {
                // The camera is at the origin, so the matrix of the view is the identity.
                Uniform uniform = shader.getUniform("g_WorldViewProjectionMatrix");
                FloatBuffer matrix = uniform.getMultiData();
                draw.places.add(new Vector3f(matrix.get(12), matrix.get(13), matrix.get(14)));
            }
            draws.add(draw);
        }
    }

    private final AssetManager assetManager = TestUtil.createAssetManager();
    private final RecordingRenderer renderer = new RecordingRenderer();
    private final RenderManager renderManager = new RenderManager(renderer);
    private final ShadowCasterBatches batches = new ShadowCasterBatches(assetManager);
    private final Mesh box = new Box(1f, 1f, 1f);

    ShadowCasterBatchesTest() {
        Camera camera = new Camera(256, 256);
        camera.setParallelProjection(true);
        camera.setFrustum(-1f, 1f, -1f, 1f, 1f, -1f);
        camera.lookAtDirection(new Vector3f(0f, 0f, -1f), Vector3f.UNIT_Y);
        renderManager.setCamera(camera, false);
    }

    private Material createMaterial() {
        return new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
    }

    private Geometry createObject(Mesh mesh, Material material, float x) {
        Geometry geometry = new Geometry("object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, 0f, 0f);
        geometry.updateGeometricState();
        return geometry;
    }

    private void draw(Geometry... geometries) {
        renderer.draws.clear();
        renderer.uploads = 0;
        batches.begin();
        for (Geometry geometry : geometries) {
            assertTrue(batches.add(geometry));
        }
        batches.draw(renderManager);
    }

    private Mesh createSkinnedMesh() {
        Mesh mesh = new Box(1f, 1f, 1f);
        int count = mesh.getVertexCount();
        VertexBuffer index = new VertexBuffer(Type.HWBoneIndex);
        index.setupData(VertexBuffer.Usage.Static, 4, VertexBuffer.Format.UnsignedByte,
                BufferUtils.createByteBuffer(count * 4));
        VertexBuffer weight = new VertexBuffer(Type.HWBoneWeight);
        weight.setupData(VertexBuffer.Usage.Static, 4, VertexBuffer.Format.Float,
                BufferUtils.createFloatBuffer(count * 4));
        mesh.setBuffer(index);
        mesh.setBuffer(weight);
        return mesh;
    }

    private static void setBones(Geometry geometry, Matrix4f... bones) {
        geometry.addMatParamOverride(new MatParamOverride(VarType.Int, "NumberOfBones", bones.length));
        geometry.addMatParamOverride(new MatParamOverride(VarType.Matrix4Array, "BoneMatrices", bones));
        geometry.updateGeometricState();
    }

    @Test
    public void sameMeshesAreDrawnTogether() {
        Mesh other = new Box(2f, 2f, 2f);
        // Materials make no difference.
        draw(createObject(box, createMaterial(), 1f), createObject(other, createMaterial(), 2f),
                createObject(box, createMaterial(), 3f));
        assertEquals(2, renderer.draws.size());
        Draw single = renderer.draws.get(0);
        assertSame(other, single.mesh);
        assertEquals(1, single.count);
        assertEquals(2f, single.places.get(0).x, 1e-5f);
        assertFalse(single.defines.contains("INSTANCING"));
        Draw together = renderer.draws.get(1);
        assertSame(box, together.mesh);
        assertEquals(List.of(new Vector3f(1f, 0f, 0f), new Vector3f(3f, 0f, 0f)), together.places);
        assertTrue(together.defines.contains("INSTANCING"));
    }

    @Test
    public void onlyChangesAreUploaded() {
        Geometry[] objects = new Geometry[20];
        for (int i = 0; i < objects.length; i++) {
            objects[i] = createObject(box, createMaterial(), i);
        }
        draw(objects);
        assertEquals(1, renderer.uploads);
        assertEquals(20, renderer.draws.get(0).places.size());
        draw(objects);
        assertEquals(0, renderer.uploads);
        objects[19].setLocalTranslation(50f, 0f, 0f);
        objects[19].updateGeometricState();
        draw(objects);
        assertEquals(1, renderer.uploads);
        assertEquals(50f, renderer.draws.get(0).places.get(19).x);
        draw(objects[0], objects[1], objects[2]);
        assertEquals(1, renderer.uploads);
        assertEquals(3, renderer.draws.get(0).count);
    }

    @Test
    public void partsOfTheMapsHaveTheirOwnObjects() {
        Geometry a = createObject(box, createMaterial(), 1f);
        Geometry b = createObject(box, createMaterial(), 2f);
        Geometry c = createObject(box, createMaterial(), 3f);
        for (int frame = 0; frame < 3; frame++) {
            renderer.draws.clear();
            renderer.uploads = 0;
            batches.begin();
            batches.add(a);
            batches.add(b);
            batches.draw(renderManager);
            batches.draw(renderManager);
            batches.add(b);
            batches.add(c);
            batches.draw(renderManager);
            assertEquals(2, renderer.draws.size());
            assertEquals(2f, renderer.draws.get(0).places.get(1).x);
            assertEquals(3f, renderer.draws.get(1).places.get(1).x);
            assertEquals(frame == 0 ? 2 : 0, renderer.uploads);
        }
    }

    @Test
    public void levelsOfDetailAreSeparate() {
        Mesh mesh = new Box(1f, 1f, 1f);
        VertexBuffer[] levels = new VertexBuffer[2];
        for (int i = 0; i < 2; i++) {
            levels[i] = new VertexBuffer(Type.Index);
            levels[i].setupData(VertexBuffer.Usage.Static, 3, VertexBuffer.Format.UnsignedShort,
                    BufferUtils.createShortBuffer(new short[12 / (i + 1)]));
        }
        mesh.setLodLevels(levels);
        Geometry[] objects = new Geometry[4];
        for (int i = 0; i < 4; i++) {
            objects[i] = createObject(mesh, createMaterial(), i);
            objects[i].setLodLevel(i % 2);
        }
        draw(objects);
        assertEquals(2, renderer.draws.size());
        for (int lod = 0; lod < 2; lod++) {
            assertEquals(lod, renderer.draws.get(lod).lod);
            assertEquals(List.of(new Vector3f(lod, 0f, 0f), new Vector3f(lod + 2f, 0f, 0f)),
                    renderer.draws.get(lod).places);
        }
    }

    @Test
    public void partsOfACharacterShareItsBones() {
        Matrix4f[] bones = {new Matrix4f(), new Matrix4f()};
        Matrix4f[] otherBones = {new Matrix4f(), new Matrix4f(), new Matrix4f()};
        Geometry body = createObject(createSkinnedMesh(), createMaterial(), 1f);
        Geometry head = createObject(createSkinnedMesh(), createMaterial(), 1f);
        Geometry other = createObject(body.getMesh(), createMaterial(), 5f);
        Geometry hat = createObject(box, createMaterial(), 7f);
        setBones(body, bones);
        setBones(other, otherBones);
        setBones(head, bones);
        setBones(hat, bones);
        draw(body, other, head, hat);
        assertEquals(4, renderer.draws.size());
        assertSame(box, renderer.draws.get(0).mesh);
        assertFalse(renderer.draws.get(0).defines.contains("NUM_BONES"));
        assertSame(body.getMesh(), renderer.draws.get(1).mesh);
        assertSame(head.getMesh(), renderer.draws.get(2).mesh);
        assertTrue(renderer.draws.get(2).defines.contains("NUM_BONES 2"));
        assertEquals(5f, renderer.draws.get(3).places.get(0).x, 1e-5f);
        assertTrue(renderer.draws.get(3).defines.contains("NUM_BONES 3"));
    }

    @Test
    public void ownShapesKeepTheirMaterial() {
        batches.begin();
        Material leaves = createMaterial();
        leaves.setTexture("BaseColorMap", new Texture2D(4, 4, Image.Format.RGBA8));
        assertTrue(batches.add(createObject(box, leaves, 0f)));
        batches.draw(renderManager);
        batches.begin();
        leaves.setFloat("AlphaDiscardThreshold", 0.5f);
        assertFalse(batches.add(createObject(box, leaves, 0f)));

        // Without a technique for shadows, nothing is known about the shape.
        assertFalse(batches.add(createObject(box,
                new Material(assetManager, "Common/MatDefs/Shadow/PreShadow.j3md"), 0f)));
        Mesh lines = new Box(1f, 1f, 1f);
        lines.setMode(Mesh.Mode.Lines);
        assertFalse(batches.add(createObject(lines, createMaterial(), 0f)));
        Geometry changed = createObject(box, createMaterial(), 0f);
        changed.addMatParamOverride(new MatParamOverride(VarType.Float, "AlphaDiscardThreshold", 0.5f));
        changed.updateGeometricState();
        assertFalse(batches.add(changed));
    }

    @Test
    public void fixedDefinesCanChangeTheShape() {
        // It can be loaded in GLSL or Slang, whose names for the color map differ.
        Material unshaded = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        unshaded.setTexture("ColorMap", new Texture2D(4, 4, Image.Format.RGBA8));
        batches.begin();
        assertTrue(batches.add(createObject(box, unshaded, 0f)));
        batches.draw(renderManager);

        for (TechniqueDef technique : unshaded.getMaterialDef().getTechniqueDefs("PreShadow")) {
            technique.setShaderPrologue("#define SMALLER 1\n");
        }
        batches.begin();
        assertFalse(batches.add(createObject(box, unshaded, 0f)));
    }
}
