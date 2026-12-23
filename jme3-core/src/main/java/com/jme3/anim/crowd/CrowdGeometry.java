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
package com.jme3.anim.crowd;

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingVolume;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.Technique;
import com.jme3.material.TechniqueDef;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.UserData;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.shader.VarType;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Draws one mesh of all characters of a {@link CrowdNode} in one call.
 */
class CrowdGeometry extends InstancedGeometry {

    private static final int TRANSFORM_SIZE = 16;
    private static final int SKIN_SIZE = 4;
    /**
     * Set by the subclasses of AbstractShadowRenderer, beside the shadow maps
     * and their matrices.
     */
    private static final Set<String> SHADOW_PARAMS = new HashSet<>(Arrays.asList("HardwareShadows",
            "FilterMode", "PCFEdge", "ShadowIntensity", "BackfaceShadows", "FadeInfo", "Splits",
            "LightDir", "LightPos"));

    private final List<CrowdPart> parts = new ArrayList<>();
    private final float[] transform = new float[TRANSFORM_SIZE];
    private final float[] skin = new float[SKIN_SIZE];
    private final MatParamOverride paletteParam;
    private final MatParamOverride paletteMapParam;
    private final JointBounds jointBounds;
    /**
     * For each clip, a box that contains the mesh all the time.
     */
    private final Map<BakedClips.Clip, BoundingBox> clipBounds = new IdentityHashMap<>();
    private MatParamOverride bakedParam;
    private MatParamOverride bakedMapParam;
    private VertexBuffer skinData;
    private final List<Geometry> visible = new ArrayList<>();
    private int numVisible = 0;

    /**
     * @param first the geometry to take the mesh and the material from
     * @param skinned true if the mesh is deformed by an armature
     */
    CrowdGeometry(Geometry first, boolean skinned) {
        super("crowd-" + first.getName());
        setRequiresUpdates(false);
        Mesh mesh = first.getMesh();
        setMesh(mesh);
        setMaterial(first.getMaterial());
        if (first.getLodLevel() > 0) {
            setLodLevel(first.getLodLevel());
        }
        setQueueBucket(first.getQueueBucket());
        setShadowMode(first.getShadowMode());
        setUserData(UserData.JME_PHYSICSIGNORE, true);
        addMatParamOverride(new MatParamOverride(VarType.Boolean, "UseInstancing", true));

        if (skinned) {
            mesh.prepareForAnim(false);
            jointBounds = new JointBounds(mesh);
            paletteParam = new MatParamOverride(VarType.ShaderStorageBufferObject, "JointPalette", null);
            paletteMapParam = new MatParamOverride(VarType.Texture2D, "JointPaletteMap", null);
            addMatParamOverride(paletteParam);
            addMatParamOverride(paletteMapParam);

            skinData = new VertexBuffer(VertexBuffer.Type.InstanceSkin);
            skinData.setInstanced(true);
            skinData.setupData(VertexBuffer.Usage.Stream, SKIN_SIZE, VertexBuffer.Format.Float,
                    BufferUtils.createFloatBuffer(getMaxNumInstances() * SKIN_SIZE));
            setGlobalUserInstanceData(new VertexBuffer[]{skinData});
        } else {
            jointBounds = null;
            paletteParam = null;
            paletteMapParam = null;
        }
    }

    JointBounds getJointBounds() {
        return jointBounds;
    }

    /**
     * Blending samples of a clip can't move a vertex out of the box of all its
     * samples, because the weights add up to 1.
     */
    BoundingBox getClipBound(BakedClips.Skeleton skeleton, BakedClips.Clip clip) {
        BoundingBox result = clipBounds.get(clip);
        if (result == null) {
            Matrix4f[] matrices = new Matrix4f[skeleton.getNumJoints()];
            for (int joint = 0; joint < matrices.length; joint++) {
                matrices[joint] = new Matrix4f();
            }
            BoundingBox sampleBound = new BoundingBox();
            for (int i = 0; i < clip.numSamples; i++) {
                for (int joint = 0; joint < matrices.length; joint++) {
                    matrices[joint].zero();
                    skeleton.addMatrix(clip.firstSample + i, joint, 1f, matrices[joint]);
                }
                jointBounds.computeBound(matrices, sampleBound);
                if (result == null) {
                    result = (BoundingBox) sampleBound.clone();
                } else {
                    result.mergeLocal(sampleBound);
                }
            }
            clipBounds.put(clip, result);
        }
        return result;
    }

    /**
     * Tests whether a geometry can be drawn as an instance of this one.
     */
    boolean accepts(Geometry geometry, boolean skinned) {
        return skinned == (jointBounds != null)
                && isSameState(geometry.getShadowMode(), geometry.getQueueBucket(), geometry.getLodLevel())
                && isSameMesh(geometry.getMesh(), mesh)
                && isSameMaterial(geometry.getMaterial(), material);
    }

    /**
     * Tests the settings that can change without any notice.
     */
    boolean isSameState(ShadowMode shadows, Bucket bucket, int lodLevel) {
        return shadows == getShadowMode() && bucket == getQueueBucket() && lodLevel == getLodLevel();
    }

    /**
     * Compares two materials, except for the parameters that the shadow
     * renderers write into the materials that they draw.
     */
    private static boolean isSameMaterial(Material a, Material b) {
        if (a == b) {
            return true;
        }
        return a.getMaterialDef() == b.getMaterialDef()
                && getTechniqueName(a).equals(getTechniqueName(b))
                && a.getAdditionalRenderState().equals(b.getAdditionalRenderState())
                && containsParams(a, b)
                && containsParams(b, a);
    }

    private static String getTechniqueName(Material material) {
        Technique technique = material.getActiveTechnique();
        return technique == null ? TechniqueDef.DEFAULT_TECHNIQUE_NAME : technique.getDef().getName();
    }

    private static boolean containsParams(Material material, Material other) {
        for (MatParam param : other.getParams()) {
            if (!isShadowParam(param.getName()) && !param.equals(material.getParam(param.getName()))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isShadowParam(String name) {
        return SHADOW_PARAMS.contains(name) || name.startsWith("ShadowMap")
                || name.startsWith("LightViewProjectionMatrix");
    }

    /**
     * Clones of an animated model have their own positions, normals and
     * tangents, for software skinning, but share everything else.
     */
    private static boolean isSameMesh(Mesh a, Mesh b) {
        if (a == b) {
            return true;
        }
        if (a.getBuffer(VertexBuffer.Type.BindPosePosition) == null
                || a.getMode() != b.getMode()
                || a.getNumLodLevels() != b.getNumLodLevels()) {
            return false;
        }
        for (int i = 0; i < a.getNumLodLevels(); i++) {
            if (a.getLodLevel(i) != b.getLodLevel(i)) {
                return false;
            }
        }
        return containsBuffers(a, b) && containsBuffers(b, a);
    }

    private static boolean containsBuffers(Mesh mesh, Mesh other) {
        for (VertexBuffer buffer : other.getBufferList().getArray()) {
            VertexBuffer.Type type = buffer.getBufferType();
            if (type == VertexBuffer.Type.HWBoneIndex || type == VertexBuffer.Type.HWBoneWeight) {
                continue; // copies of the other two bone buffers
            }
            boolean isDeformed = type == VertexBuffer.Type.Position
                    || type == VertexBuffer.Type.Normal && other.getBuffer(VertexBuffer.Type.BindPoseNormal) != null
                    || type == VertexBuffer.Type.Tangent && other.getBuffer(VertexBuffer.Type.BindPoseTangent) != null;
            if (!isDeformed && mesh.getBuffer(type) != buffer) {
                return false;
            }
        }
        return true;
    }

    void add(CrowdPart part) {
        part.group = this;
        part.index = parts.size();
        parts.add(part);
        clearInstances();
        if (parts.size() > getMaxNumInstances()) {
            setMaxNumInstances(getMaxNumInstances() * 2);
            if (skinData != null) {
                BufferUtils.destroyDirectBuffer(skinData.getData());
                skinData.updateData(BufferUtils.createFloatBuffer(getMaxNumInstances() * SKIN_SIZE));
            }
        }
        setBoundRefresh();
    }

    void remove(CrowdPart part) {
        CrowdPart last = parts.remove(parts.size() - 1);
        if (last != part) {
            parts.set(part.index, last);
            last.index = part.index;
        }
        part.group = null;
        clearInstances();
        setBoundRefresh();
    }

    void refreshBound() {
        setBoundRefresh();
    }

    /**
     * Tells the shaders where to find the poses.
     *
     * @param baked the samples of baked clips, or null if there are none
     * @param useTexture true to use the textures, false to use the buffers
     */
    void setPalette(JointPalette palette, JointPalette baked, boolean useTexture) {
        if (jointBounds == null) {
            return;
        }
        setPalette(paletteParam, paletteMapParam, palette, useTexture);
        if (bakedParam != null) {
            setPalette(bakedParam, bakedMapParam, baked, useTexture);
        }
    }

    private static void setPalette(MatParamOverride bufferParam, MatParamOverride textureParam,
            JointPalette palette, boolean useTexture) {
        boolean useBuffer = !useTexture && palette != null;
        useTexture &= palette != null;
        bufferParam.setValue(useBuffer ? palette.getBufferObject() : null);
        bufferParam.setEnabled(useBuffer);
        textureParam.setValue(useTexture ? palette.getTexture() : null);
        textureParam.setEnabled(useTexture);
    }

    /**
     * Prepares for characters with baked clips. Without them, the shaders are
     * simpler.
     */
    void enableBakedClips() {
        if (jointBounds != null && bakedParam == null) {
            bakedParam = new MatParamOverride(VarType.ShaderStorageBufferObject, "BakedJoints", null);
            bakedMapParam = new MatParamOverride(VarType.Texture2D, "BakedJointsMap", null);
            addMatParamOverride(bakedParam);
            addMatParamOverride(bakedMapParam);
        }
    }

    /**
     * Starts the instances of a new frame, after all transforms and poses were
     * updated.
     */
    void beginFrame() {
        clearInstances();
        ShadowMode shadows = getShadowMode();
        if (shadows == ShadowMode.Cast || shadows == ShadowMode.CastAndReceive) {
            // The shadow passes draw the same instances as the views. They need
            // those outside of the view too, even if no view shows the crowd.
            updateInstances(null);
        }
    }

    private void clearInstances() {
        numVisible = 0;
        visible.clear();
        for (CrowdPart part : parts) {
            part.included = false;
        }
    }

    /**
     * Adds the instances that a camera sees to those of the current frame.
     *
     * <p>Several views may be collected before the first one is drawn, for
     * example the main view and a reflection. So this never takes away or moves
     * what an earlier camera needs.
     *
     * @param cam the camera, or null to add all instances
     */
    @Override
    public void updateInstances(Camera cam) {
        int numBefore = numVisible;
        if (numBefore == parts.size()) {
            return;
        }
        FloatBuffer transforms = (FloatBuffer) getTransformUserInstanceData().getData();
        transforms.clear();
        transforms.position(numBefore * TRANSFORM_SIZE);
        FloatBuffer skins = null;
        if (skinData != null) {
            skins = (FloatBuffer) skinData.getData();
            skins.clear();
            skins.position(numBefore * SKIN_SIZE);
        }

        int planeState = cam == null ? 0 : cam.getPlaneState();
        for (CrowdPart part : parts) {
            if (part.included) {
                continue;
            }
            Geometry geometry = part.geometry;
            CullHint hint = geometry.getCullHint();
            if (hint == CullHint.Always) {
                continue;
            }
            if (cam != null && hint != CullHint.Never) {
                cam.setPlaneState(0);
                if (cam.contains(part.getWorldBound()) == Camera.FrustumIntersect.Outside) {
                    continue;
                }
            }
            part.included = true;
            writeTransform(geometry);
            transforms.put(transform);
            if (skins != null) {
                CrowdMember member = part.member;
                skin[0] = member.getCurrentPose();
                skin[1] = member.getPreviousPose();
                skin[2] = member.isBaked() ? 1f : 0f;
                skins.put(skin);
            }
            visible.add(geometry);
            numVisible++;
        }
        if (cam != null) {
            cam.setPlaneState(planeState);
        }

        transforms.flip();
        if (skins != null) {
            skins.flip();
        }
        if (numVisible != numBefore) {
            getTransformUserInstanceData().updateData(transforms);
            if (skins != null) {
                skinData.updateData(skins);
            }
        }
    }

    /**
     * Writes the layout that Instancing.glsllib expects: the columns of the
     * world matrix, with a quaternion for the normals in the unused last row.
     */
    private void writeTransform(Geometry geometry) {
        Matrix4f m = geometry.getWorldMatrix();
        // The shader applies the inverse of this quaternion.
        Quaternion q = geometry.getWorldRotation();
        float scale = 1f / (float) Math.sqrt(q.norm());
        transform[0] = m.m00;
        transform[1] = m.m10;
        transform[2] = m.m20;
        transform[3] = -q.getX() * scale;
        transform[4] = m.m01;
        transform[5] = m.m11;
        transform[6] = m.m21;
        transform[7] = -q.getY() * scale;
        transform[8] = m.m02;
        transform[9] = m.m12;
        transform[10] = m.m22;
        transform[11] = -q.getZ() * scale;
        transform[12] = m.m03;
        transform[13] = m.m13;
        transform[14] = m.m23;
        transform[15] = q.getW() * scale;
    }

    @Override
    public float getMaxInstanceScale() {
        float result = 0f;
        for (CrowdPart part : parts) {
            Vector3f scale = part.geometry.getWorldScale();
            float partScale = Math.max(Math.abs(scale.x), Math.max(Math.abs(scale.y), Math.abs(scale.z)));
            if (part.member != null) {
                partScale *= JointBounds.getMaxScale(part.member.getSkinningMatrices());
            }
            result = Math.max(result, partScale);
        }
        return result;
    }

    @Override
    protected void updateWorldBound() {
        refreshFlags &= ~RF_BOUND;
        BoundingVolume result = null;
        for (CrowdPart part : parts) {
            BoundingVolume bound = part.updateWorldBound();
            if (bound == null) {
                continue;
            }
            if (result == null) {
                result = bound.clone(worldBound);
            } else {
                result.mergeLocal(bound);
            }
        }
        if (result == null) {
            result = new BoundingBox(Vector3f.ZERO, 0f, 0f, 0f);
        }
        worldBound = result;
    }

    @Override
    public int getNumVisibleInstances() {
        return numVisible;
    }

    @Override
    public Geometry getVisibleInstance(int index) {
        return visible.get(index);
    }

    @Override
    public int getNumInstances() {
        return parts.size();
    }

    @Override
    public boolean isEmpty() {
        return parts.isEmpty();
    }

    @Override
    public void addInstance(Geometry geometry) {
        throw new UnsupportedOperationException("Use CrowdNode.addCharacter()");
    }

    @Override
    public void deleteInstance(Geometry geometry) {
        throw new UnsupportedOperationException("Use CrowdNode.removeCharacter()");
    }

    @Override
    protected void cleanup() {
        super.cleanup();
        if (skinData != null) {
            BufferUtils.destroyDirectBuffer(skinData.getData());
            skinData = null;
        }
    }

    /**
     * Frees the instance data once nothing is left to draw.
     */
    void dispose() {
        numVisible = 0;
        cleanup();
    }
}
