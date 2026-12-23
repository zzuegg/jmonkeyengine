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
import com.jme3.material.MatParamOverride;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.shader.VarType;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Draws one mesh of all characters of a {@link CrowdNode} in one call.
 */
class CrowdGeometry extends InstancedGeometry {

    private static final int TRANSFORM_SIZE = 16;
    private static final int SKIN_SIZE = 4;

    private final List<CrowdPart> parts = new ArrayList<>();
    private final float[] transform = new float[TRANSFORM_SIZE];
    private final float[] skin = new float[SKIN_SIZE];
    private final MatParamOverride paletteParam;
    private final MatParamOverride paletteMapParam;
    private final JointBounds jointBounds;
    private VertexBuffer skinData;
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
     * Tests whether a geometry can be drawn as an instance of this one.
     */
    boolean accepts(Geometry geometry, boolean skinned) {
        return skinned == (jointBounds != null)
                && geometry.getLodLevel() == getLodLevel()
                && geometry.getQueueBucket() == getQueueBucket()
                && geometry.getShadowMode() == getShadowMode()
                && isSameMesh(geometry.getMesh(), mesh)
                && (geometry.getMaterial() == material || geometry.getMaterial().contentEquals(material));
    }

    /**
     * Clones of an animated model have their own positions, normals and
     * tangents, for software skinning, but share everything else.
     */
    private static boolean isSameMesh(Mesh a, Mesh b) {
        if (a == b) {
            return true;
        }
        VertexBuffer bindPose = a.getBuffer(VertexBuffer.Type.BindPosePosition);
        return bindPose != null
                && bindPose == b.getBuffer(VertexBuffer.Type.BindPosePosition)
                && isSameBuffer(a, b, VertexBuffer.Type.Index)
                && isSameBuffer(a, b, VertexBuffer.Type.BoneIndex)
                && isSameBuffer(a, b, VertexBuffer.Type.BoneWeight)
                && isSameBuffer(a, b, VertexBuffer.Type.TexCoord)
                && isSameBuffer(a, b, VertexBuffer.Type.Color)
                && a.getMode() == b.getMode();
    }

    private static boolean isSameBuffer(Mesh a, Mesh b, VertexBuffer.Type type) {
        return a.getBuffer(type) == b.getBuffer(type);
    }

    void add(CrowdPart part) {
        part.group = this;
        part.index = parts.size();
        parts.add(part);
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
        setBoundRefresh();
    }

    void refreshBound() {
        setBoundRefresh();
    }

    void setPalette(JointPalette palette, boolean useTexture) {
        if (jointBounds == null) {
            return;
        }
        paletteParam.setValue(useTexture ? null : palette.getBufferObject());
        paletteParam.setEnabled(!useTexture);
        paletteMapParam.setValue(useTexture ? palette.getTexture() : null);
        paletteMapParam.setEnabled(useTexture);
    }

    @Override
    public void updateInstances(Camera cam) {
        FloatBuffer transforms = (FloatBuffer) getTransformUserInstanceData().getData();
        transforms.clear();
        FloatBuffer skins = null;
        if (skinData != null) {
            skins = (FloatBuffer) skinData.getData();
            skins.clear();
        }

        // The shadow passes draw the same instances as the main view. If they
        // cast shadows, those outside of the view can't be skipped.
        ShadowMode shadows = getShadowMode();
        boolean cull = cam != null && shadows != ShadowMode.Cast && shadows != ShadowMode.CastAndReceive;

        numVisible = 0;
        int planeState = cam == null ? 0 : cam.getPlaneState();
        for (CrowdPart part : parts) {
            Geometry geometry = part.geometry;
            CullHint hint = geometry.getCullHint();
            if (hint == CullHint.Always) {
                continue;
            }
            if (cull && hint != CullHint.Never) {
                cam.setPlaneState(0);
                if (cam.contains(part.getWorldBound()) == Camera.FrustumIntersect.Outside) {
                    continue;
                }
            }
            writeTransform(geometry);
            transforms.put(transform);
            if (skins != null) {
                CrowdMember member = part.member;
                skin[0] = member.getCurrentPose();
                skin[1] = member.getPreviousPose();
                skins.put(skin);
            }
            numVisible++;
        }
        if (cam != null) {
            cam.setPlaneState(planeState);
        }

        transforms.flip();
        getTransformUserInstanceData().updateData(transforms);
        if (skins != null) {
            skins.flip();
            skinData.updateData(skins);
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
