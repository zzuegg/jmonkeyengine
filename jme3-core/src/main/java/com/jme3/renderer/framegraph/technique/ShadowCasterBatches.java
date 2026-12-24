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
import com.jme3.light.LightList;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.Material.BindUnits;
import com.jme3.material.MaterialDef;
import com.jme3.material.TechniqueDef;
import com.jme3.material.logic.DefaultTechniqueDefLogic;
import com.jme3.math.Matrix4f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderType;
import com.jme3.shader.VarType;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Draws many solid objects into shadow maps with little work for each. A shadow map holds
 * nothing but depth, so the materials of solid objects make no difference. All of them can
 * use the same one: it is prepared once, and then only the places of the objects change.
 * Rigid objects with the same mesh are drawn together, and the parts of an animated model
 * share its bones.
 */
final class ShadowCasterBatches {

    private static final int MATRIX_SIZE = 16;
    private static final int MAX_UNUSED = 256;
    private static final Set<String> SOLID_VERTEX_SHADERS = Set.of(
            "Common/MatDefs/Shadow/PreShadow.vert", "Common/MatDefs/Shadow/PreShadow.slang");
    private static final Set<String> SOLID_FRAGMENT_SHADERS = Set.of(
            "Common/MatDefs/Shadow/PreShadow.frag", "Common/MatDefs/Shadow/PreShadowPBR.frag",
            "Common/MatDefs/Shadow/PreShadow.slang");
    /** What changes nothing in these shaders, as long as nothing is cut out. */
    private static final Set<String> HARMLESS_DEFINES = Set.of("BOUND_DRAW_BUFFER", "COLOR_MAP", "HAS_COLORMAP",
            "DIFFUSEMAP", "BASECOLORMAP", "TEXTURE_TRANSFORMS", "IGNORE_ALPHA", "NUM_TARGETS_BUFFERS");
    /** Stands for materials whose shaders decide about the shape. */
    static final List<String> OWN_SHAPE = List.of("*");
    private static final String BONE_COUNT = "NumberOfBones";
    private static final String BONES = "BoneMatrices";

    /** Rigid objects with the same mesh in one part of the shadow maps. */
    private static final class Batch {

        private final VertexBuffer transforms = new VertexBuffer(VertexBuffer.Type.InstanceData);
        private final VertexBuffer[] instanceData = {transforms};
        private float[] matrices = new float[MATRIX_SIZE * 4];
        private float[] uploaded = new float[0];
        private Mesh mesh;
        private int lod;
        private Geometry first;
        private int count;
        /** The same mesh with another level of detail. */
        private Batch next;

        Batch() {
            transforms.setInstanced(true);
            transforms.setupData(VertexBuffer.Usage.Stream, MATRIX_SIZE, VertexBuffer.Format.Float,
                    BufferUtils.createFloatBuffer(matrices.length));
        }

        void add(Geometry geometry) {
            if (count == 0) {
                first = geometry;
            } else {
                if (count == 1) {
                    write(first, 0);
                }
                write(geometry, count);
            }
            count++;
        }

        private void write(Geometry geometry, int index) {
            int offset = index * MATRIX_SIZE;
            if (offset == matrices.length) {
                matrices = Arrays.copyOf(matrices, 2 * offset);
            }
            // The fourth row stays 0. It would hold the rotation of normals.
            Matrix4f m = geometry.getWorldMatrix();
            matrices[offset] = m.m00;
            matrices[offset + 1] = m.m10;
            matrices[offset + 2] = m.m20;
            matrices[offset + 4] = m.m01;
            matrices[offset + 5] = m.m11;
            matrices[offset + 6] = m.m21;
            matrices[offset + 8] = m.m02;
            matrices[offset + 9] = m.m12;
            matrices[offset + 10] = m.m22;
            matrices[offset + 12] = m.m03;
            matrices[offset + 13] = m.m13;
            matrices[offset + 14] = m.m23;
        }

        /** Objects that stand still need no upload. */
        void upload() {
            int size = count * MATRIX_SIZE;
            if (Arrays.equals(matrices, 0, size, uploaded, 0, uploaded.length)) {
                return;
            }
            FloatBuffer data = (FloatBuffer) transforms.getData();
            if (data.capacity() < size) {
                BufferUtils.destroyDirectBuffer(data);
                data = BufferUtils.createFloatBuffer(matrices.length);
            }
            data.clear();
            data.put(matrices, 0, size).flip();
            transforms.updateData(data);
            uploaded = uploaded.length == size ? uploaded : new float[size];
            System.arraycopy(matrices, 0, uploaded, 0, size);
        }

        void clear() {
            first = null;
            count = 0;
        }
    }

    /** The parts of models that follow the same bones. */
    private static final class SkinnedParts {
        private final List<Geometry> parts = new ArrayList<>();
        private Matrix4f[] bones;
        private Object boneCount;
    }

    /** Draws everything that waits, after the material has been prepared for a stand-in. */
    private final class Logic extends DefaultTechniqueDefLogic {

        Logic(TechniqueDef techniqueDef) {
            super(techniqueDef);
        }

        @Override
        public void render(RenderManager renderManager, Shader shader, Geometry geometry, LightList lights,
                BindUnits lastBindUnits) {
            Renderer renderer = renderManager.getRenderer();
            if (geometry == batchStandIn) {
                renderer.setShader(shader);
                for (int i = 0; i < filled.size(); i++) {
                    Batch batch = filled.get(i);
                    if (batch.count > 1) {
                        batch.upload();
                        renderer.renderMesh(batch.mesh, batch.lod, batch.count, batch.instanceData);
                    }
                }
                return;
            }
            for (int i = 0; i < waiting.size(); i++) {
                Geometry object = waiting.get(i);
                renderManager.setWorldMatrix(object.getWorldMatrix());
                renderManager.updateUniformBindings(shader);
                renderer.setShader(shader);
                renderer.renderMesh(object.getMesh(), object.getLodLevel(), 1, null);
            }
        }
    }

    private final Material material;
    private final Material batchMaterial;
    private final Material skinnedMaterial;
    private final LightList noLights = new LightList(new Geometry("Shadow casters"));
    private final Geometry standIn = new Geometry("Shadow casters");
    private final Geometry batchStandIn = new Geometry("Shadow casters with the same mesh");
    private final Map<Material, Boolean> solidMaterials = new IdentityHashMap<>();
    private final Function<Material, Boolean> solidTest = this::isSolid;
    private final Map<MaterialDef, List<String>> shapingParams = new IdentityHashMap<>();
    /** The batches of every part of the shadow maps, in the order of drawing. */
    private final List<Map<Mesh, Batch>> parts = new ArrayList<>();
    private final ArrayDeque<Batch> unused = new ArrayDeque<>();
    private final Function<Mesh, Batch> creator = this::createBatch;
    private int part;

    // What the next part shows.
    private final List<Batch> filled = new ArrayList<>();
    private final List<SkinnedParts> skinned = new ArrayList<>();
    private int skinnedCount;
    /** What the logic draws. */
    private List<Geometry> waiting = new ArrayList<>();

    ShadowCasterBatches(AssetManager assetManager) {
        material = new Material(assetManager, "Common/MatDefs/FrameGraph/ShadowCasters.j3md");
        batchMaterial = material.clone();
        batchMaterial.setBoolean("UseInstancing", true);
        skinnedMaterial = material.clone();
    }

    /**
     * Starts with the first part of the shadow maps.
     */
    void begin() {
        // Forgets the parts that were not drawn the last time.
        while (parts.size() > part) {
            removeEmpty(parts.remove(parts.size() - 1));
        }
        part = 0;
        // Materials can change between frames.
        solidMaterials.clear();
        shapingParams.clear();
        // The definition is shared with other shadow maps, and can be loaded again.
        for (TechniqueDef technique : material.getMaterialDef()
                .getTechniqueDefs(TechniqueDef.DEFAULT_TECHNIQUE_NAME)) {
            technique.setLogic(new Logic(technique));
        }
    }

    /**
     * Adds an object to the part that {@link #draw} draws next.
     *
     * @return false if the object has to be drawn with its own material
     */
    boolean add(Geometry geometry) {
        Mesh mesh = geometry.getMesh();
        if (geometry instanceof InstancedGeometry || geometry.isIgnoreTransform() || !isSimple(mesh)
                || !solidMaterials.computeIfAbsent(geometry.getMaterial(), solidTest)) {
            return false;
        }
        Object boneCount = null;
        Object bones = null;
        for (MatParamOverride override : geometry.getWorldMatParamOverrides().getArray()) {
            if (!override.isEnabled()) {
                continue;
            } else if (override.getName().equals(BONE_COUNT)) {
                boneCount = override.getValue();
            } else if (override.getName().equals(BONES)) {
                bones = override.getValue();
            } else {
                return false;
            }
        }
        // Things that a character holds have its overrides too, but no bones.
        if (boneCount != null && mesh.getBuffer(VertexBuffer.Type.HWBoneIndex) != null) {
            if (!(bones instanceof Matrix4f[])) {
                return false;
            }
            findParts((Matrix4f[]) bones, boneCount).add(geometry);
        } else {
            findBatch(mesh, geometry.getLodLevel()).add(geometry);
        }
        return true;
    }

    private List<Geometry> findParts(Matrix4f[] bones, Object boneCount) {
        // Parts of the same model follow each other.
        for (int i = skinnedCount - 1; i >= 0; i--) {
            SkinnedParts candidate = skinned.get(i);
            if (candidate.bones == bones && candidate.boneCount.equals(boneCount)) {
                return candidate.parts;
            }
        }
        if (skinnedCount == skinned.size()) {
            skinned.add(new SkinnedParts());
        }
        SkinnedParts added = skinned.get(skinnedCount++);
        added.bones = bones;
        added.boneCount = boneCount;
        return added.parts;
    }

    private Batch findBatch(Mesh mesh, int lod) {
        while (parts.size() <= part) {
            parts.add(new IdentityHashMap<>());
        }
        Batch batch = parts.get(part).computeIfAbsent(mesh, creator);
        while (batch.count > 0 && batch.lod != lod) {
            if (batch.next == null) {
                batch.next = createBatch(mesh);
            }
            batch = batch.next;
        }
        if (batch.count == 0) {
            batch.lod = lod;
            filled.add(batch);
        }
        return batch;
    }

    /**
     * Draws the objects that were added, and continues with the next part.
     */
    void draw(RenderManager renderManager) {
        boolean together = false;
        for (int i = 0; i < filled.size(); i++) {
            Batch batch = filled.get(i);
            if (batch.count == 1) {
                waiting.add(batch.first);
            } else {
                together = true;
            }
        }
        if (!waiting.isEmpty()) {
            render(material, standIn, renderManager);
            waiting.clear();
        }
        if (together) {
            render(batchMaterial, batchStandIn, renderManager);
        }
        List<Geometry> own = waiting;
        for (int i = 0; i < skinnedCount; i++) {
            SkinnedParts model = skinned.get(i);
            skinnedMaterial.setParam(BONE_COUNT, VarType.Int, model.boneCount);
            skinnedMaterial.setParam(BONES, VarType.Matrix4Array, model.bones);
            waiting = model.parts;
            render(skinnedMaterial, standIn, renderManager);
            waiting.clear();
            model.bones = null;
        }
        waiting = own;
        skinnedCount = 0;
        if (part < parts.size()) {
            removeEmpty(parts.get(part));
        }
        part++;
        filled.forEach(Batch::clear);
        filled.clear();
    }

    private void render(Material used, Geometry geometry, RenderManager renderManager) {
        noLights.clear();
        used.render(geometry, noLights, renderManager);
    }

    /** Lets go of meshes that are not there any more, but keeps the buffers for others. */
    private void removeEmpty(Map<Mesh, Batch> batches) {
        for (Iterator<Batch> i = batches.values().iterator(); i.hasNext();) {
            Batch batch = i.next();
            if (batch.count == 0) {
                i.remove();
                while (batch != null) {
                    Batch next = batch.next;
                    batch.next = null;
                    batch.mesh = null;
                    if (unused.size() < MAX_UNUSED) {
                        unused.add(batch);
                    }
                    batch = next;
                }
            }
        }
    }

    private Batch createBatch(Mesh mesh) {
        Batch batch = unused.isEmpty() ? new Batch() : unused.poll();
        batch.mesh = mesh;
        return batch;
    }

    private static boolean isSimple(Mesh mesh) {
        switch (mesh.getMode()) {
            case Triangles:
            case TriangleStrip:
            case TriangleFan:
                return !mesh.hasMorphTargets() && mesh.getInstanceCount() <= 1;
            default:
                return false;
        }
    }

    /** Tests whether a material draws nothing but the shape of a mesh into shadow maps. */
    private boolean isSolid(Material material) {
        List<String> shaping = shapingParams.computeIfAbsent(material.getMaterialDef(),
                ShadowCasterBatches::findShapingParams);
        if (shaping == OWN_SHAPE) {
            return false;
        }
        for (int i = 0; i < shaping.size(); i++) {
            MatParam param = material.getParam(shaping.get(i));
            if (param != null && !Boolean.FALSE.equals(param.getValue())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Finds the parameters that change what a material draws into shadow maps.
     *
     * @return their names, or OWN_SHAPE if the material has shaders of its own for it
     */
    static List<String> findShapingParams(MaterialDef definition) {
        List<TechniqueDef> techniques = definition.getTechniqueDefs(ShadowCasterRenderer.CASTER_TECHNIQUE);
        if (techniques == null) {
            return OWN_SHAPE;
        }
        List<String> result = new ArrayList<>();
        for (TechniqueDef technique : techniques) {
            // The prologue holds the defines that are always set.
            String prologue = technique.getShaderPrologue();
            if (technique.isUsingShaderNodes() || (prologue != null && !prologue.isBlank())
                    || !SOLID_VERTEX_SHADERS.contains(technique.getShaderProgramName(ShaderType.Vertex))
                    || !SOLID_FRAGMENT_SHADERS.contains(technique.getShaderProgramName(ShaderType.Fragment))
                    || technique.getShaderProgramNames().size() > 2) {
                return OWN_SHAPE;
            }
            for (MatParam param : definition.getMaterialParams()) {
                String define = technique.getShaderParamDefine(param.getName());
                if (define != null && !HARMLESS_DEFINES.contains(define) && !result.contains(param.getName())) {
                    result.add(param.getName());
                }
            }
        }
        return result;
    }
}
