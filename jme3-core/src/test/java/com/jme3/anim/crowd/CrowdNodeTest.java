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

import com.jme3.anim.AnimComposer;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.AmbientLight;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.UserData;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.control.AbstractControl;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.shape.Box;
import com.jme3.shader.VarType;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.system.JmeSystem;
import com.jme3.system.NullRenderer;
import com.jme3.util.clone.Cloner;
import java.nio.FloatBuffer;
import java.util.EnumSet;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link CrowdNode} and its parts without a renderer.
 */
public class CrowdNodeTest {

    private static final int NUM_VERTICES = 60;

    private static final AssetManager assetManager = new DesktopAssetManager(
            JmeSystem.getPlatformAssetConfigURL());

    /**
     * A chain of 3 joints and random vertices with random weights. The first
     * vertices have no weights.
     */
    static Node createCharacter() {
        Random random = new Random(7);
        Joint[] joints = new Joint[3];
        for (int i = 0; i < joints.length; i++) {
            joints[i] = new Joint("joint" + i);
            joints[i].setLocalTranslation(new Vector3f(0f, i == 0 ? 0f : 1f, 0f));
            if (i > 0) {
                joints[i - 1].addChild(joints[i]);
            }
        }
        Armature armature = new Armature(joints);
        armature.saveBindPose();
        armature.saveInitialPose();

        float[] positions = new float[NUM_VERTICES * 3];
        float[] normals = new float[NUM_VERTICES * 3];
        byte[] indices = new byte[NUM_VERTICES * 4];
        float[] weights = new float[NUM_VERTICES * 4];
        for (int v = 0; v < NUM_VERTICES; v++) {
            for (int c = 0; c < 3; c++) {
                positions[v * 3 + c] = random.nextFloat() * 3f - 1f;
            }
            normals[v * 3 + 1] = 1f;
            if (v >= 6) {
                float weight = 0.1f + 0.9f * random.nextFloat();
                indices[v * 4] = (byte) random.nextInt(3);
                indices[v * 4 + 1] = (byte) random.nextInt(3);
                weights[v * 4] = weight;
                weights[v * 4 + 1] = 1f - weight;
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, positions);
        mesh.setBuffer(VertexBuffer.Type.Normal, 3, normals);
        mesh.setBuffer(VertexBuffer.Type.BoneIndex, 4, indices);
        mesh.setBuffer(VertexBuffer.Type.BoneWeight, 4, weights);
        VertexBuffer indicesHW = new VertexBuffer(VertexBuffer.Type.HWBoneIndex);
        indicesHW.setUsage(VertexBuffer.Usage.CpuOnly);
        mesh.setBuffer(indicesHW);
        VertexBuffer weightsHW = new VertexBuffer(VertexBuffer.Type.HWBoneWeight);
        weightsHW.setUsage(VertexBuffer.Usage.CpuOnly);
        mesh.setBuffer(weightsHW);
        mesh.setMaxNumWeights(2);
        mesh.generateBindPose();
        mesh.updateCounts();
        mesh.updateBound();

        Geometry geometry = new Geometry("body", mesh);
        geometry.setMaterial(createMaterial(ColorRGBA.Red));
        Node character = new Node("character");
        character.attachChild(geometry);
        character.addControl(new AnimComposer());
        character.addControl(new SkinningControl(armature));
        return character;
    }

    private static Material createMaterial(ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", color);
        return material;
    }

    private static void update(Spatial root) {
        root.updateLogicalState(0.1f);
        root.updateGeometricState();
    }

    private static void bend(Spatial character, float angle) {
        Joint joint = character.getControl(SkinningControl.class).getArmature().getJoint(1);
        joint.setLocalRotation(new Quaternion().fromAngleAxis(angle, Vector3f.UNIT_Z));
    }

    static InstancedGeometry findInstances(Node crowd, int which) {
        for (Spatial child : crowd.getChildren()) {
            if (child instanceof InstancedGeometry && which-- == 0) {
                return (InstancedGeometry) child;
            }
        }
        return null;
    }

    private static int[] readPoses(InstancedGeometry instances, int instance) {
        FloatBuffer skins = (FloatBuffer) instances.getGlobalUserInstanceData()[0].getData();
        return new int[]{(int) skins.get(instance * 4), (int) skins.get(instance * 4 + 1)};
    }

    private static void assertPose(Spatial character, JointPalette palette, int firstJoint) {
        Matrix4f[] expected = character.getControl(SkinningControl.class).getArmature().computeSkinningMatrices();
        for (int i = 0; i < expected.length; i++) {
            assertTrue(expected[i].isSimilar(palette.read(firstJoint + i, null), 1e-6f));
        }
    }

    @Test
    public void testPaletteKeepsContentWhenItGrows() {
        JointPalette palette = new JointPalette("JointPalette", BufferObject.AccessHint.Stream);
        Matrix4f[] matrices = {new Matrix4f(), new Matrix4f()};
        matrices[1].setTranslation(1f, 2f, 3f);
        matrices[1].setRotationQuaternion(new Quaternion().fromAngles(1f, 2f, 3f));
        int first = palette.allocate(2);
        palette.write(first, matrices);

        int capacity = palette.getCapacity();
        int second = palette.allocate(capacity);
        assertTrue(palette.getCapacity() >= capacity + 2);
        assertEquals(2, second);
        assertTrue(matrices[1].isSimilar(palette.read(first + 1, null), 0f));
        assertEquals(0, palette.getCapacity() * 3 % JointPalette.TEXTURE_WIDTH);

        palette.free(first, 2);
        assertEquals(first, palette.allocate(2));
    }

    @Test
    public void testPaletteTextureSharesTheBufferMemory() {
        JointPalette palette = new JointPalette("JointPalette", BufferObject.AccessHint.Stream);
        palette.getTexture();
        int first = palette.allocate(palette.getCapacity() + 1);
        Matrix4f matrix = new Matrix4f();
        matrix.setTranslation(4f, 5f, 6f);
        palette.write(first, new Matrix4f[]{matrix});

        com.jme3.texture.Image image = palette.getTexture().getImage();
        assertEquals(JointPalette.TEXTURE_WIDTH, image.getWidth());
        assertEquals(palette.getCapacity() * 3, image.getWidth() * image.getHeight());
        assertEquals(image.getWidth() * image.getHeight() * 16, image.getData(0).capacity());
        assertEquals(4f, image.getData(0).asFloatBuffer().get(3));
    }

    @Test
    public void testBoundContainsTheDeformedMesh() {
        Node character = createCharacter();
        Mesh mesh = ((Geometry) character.getChild(0)).getMesh();
        JointBounds bounds = new JointBounds(mesh);
        Armature armature = character.getControl(SkinningControl.class).getArmature();
        FloatBuffer positions = mesh.getFloatBuffer(VertexBuffer.Type.BindPosePosition);
        FloatBuffer weights = (FloatBuffer) mesh.getBuffer(VertexBuffer.Type.BoneWeight).getData();
        java.nio.ByteBuffer indices = (java.nio.ByteBuffer) mesh.getBuffer(VertexBuffer.Type.BoneIndex).getData();

        Random random = new Random(3);
        for (int pose = 0; pose < 50; pose++) {
            for (Joint joint : armature.getJointList()) {
                joint.setLocalRotation(new Quaternion().fromAngles(random.nextFloat() * FastMath.TWO_PI,
                        random.nextFloat() * FastMath.TWO_PI, random.nextFloat() * FastMath.TWO_PI));
                joint.setLocalScale(new Vector3f(1f, 1f + random.nextFloat(), 1f));
            }
            armature.update();
            Matrix4f[] matrices = armature.computeSkinningMatrices();
            BoundingBox bound = bounds.computeBound(matrices, null);
            Vector3f min = bound.getMin(null).subtract(1e-3f, 1e-3f, 1e-3f);
            Vector3f max = bound.getMax(null).add(1e-3f, 1e-3f, 1e-3f);
            for (int v = 0; v < NUM_VERTICES; v++) {
                Vector3f bind = new Vector3f(positions.get(v * 3), positions.get(v * 3 + 1), positions.get(v * 3 + 2));
                Vector3f deformed = new Vector3f();
                if (weights.get(v * 4) == 0f) {
                    deformed.set(bind);
                } else {
                    for (int w = 0; w < 4; w++) {
                        deformed.addLocal(matrices[indices.get(v * 4 + w)].mult(bind).mult(weights.get(v * 4 + w)));
                    }
                }
                assertTrue(deformed.x >= min.x && deformed.y >= min.y && deformed.z >= min.z);
                assertTrue(deformed.x <= max.x && deformed.y <= max.y && deformed.z <= max.z);
            }
        }
    }

    @Test
    public void testClonesShareOneDraw() {
        Node model = createCharacter();
        CrowdNode crowd = new CrowdNode("crowd");
        Node root = new Node("root");
        root.attachChild(crowd);
        assertTrue(crowd.addCharacter(model.clone()));
        assertTrue(crowd.addCharacter(model.clone()));
        Spatial light = CrowdNode.cloneCharacter(model);
        assertSame(((Geometry) model.getChild(0)).getMesh(), ((Geometry) ((Node) light).getChild(0)).getMesh());
        assertTrue(crowd.addCharacter(light));

        // An other color needs an other draw.
        Node blue = (Node) model.clone();
        ((Geometry) blue.getChild(0)).setMaterial(createMaterial(ColorRGBA.Blue));
        crowd.addCharacter(blue);

        update(root);
        assertEquals(3, findInstances(crowd, 0).getNumInstances());
        assertEquals(1, findInstances(crowd, 1).getNumInstances());
        assertNull(findInstances(crowd, 2));

        // Changing the material moves the character to the other draw.
        ((Geometry) blue.getChild(0)).setMaterial(createMaterial(ColorRGBA.Red));
        assertEquals(4, findInstances(crowd, 0).getNumInstances());
        assertNull(findInstances(crowd, 1));
        update(root);
    }

    @Test
    public void testCurrentAndPreviousPose() {
        CrowdNode crowd = new CrowdNode("crowd");
        Spatial character = createCharacter();
        crowd.addCharacter(character);
        InstancedGeometry instances = findInstances(crowd, 0);

        bend(character, 0.5f);
        update(crowd);
        instances.updateInstances(null);
        int[] first = readPoses(instances, 0);
        assertEquals(first[0], first[1], "no motion in the first frame");
        assertPose(character, crowd.getJointPalette(), first[0]);

        bend(character, 1f);
        update(crowd);
        instances.updateInstances(null);
        int[] second = readPoses(instances, 0);
        assertEquals(first[0], second[1], "the old pose is the previous one");
        assertNotSame(second[0], second[1]);
        assertPose(character, crowd.getJointPalette(), second[0]);
        assertFalse(crowd.getJointPalette().read(second[0] + 1, null)
                .isSimilar(crowd.getJointPalette().read(second[1] + 1, null), 0.01f));

        crowd.resetMotion(character);
        update(crowd);
        instances.updateInstances(null);
        int[] third = readPoses(instances, 0);
        assertEquals(third[0], third[1], "no motion after a reset");
    }

    @Test
    public void testCullingUsesTheAnimatedBound() {
        CrowdNode crowd = new CrowdNode("crowd");
        Spatial left = createCharacter();
        Spatial right = createCharacter();
        left.setLocalTranslation(0f, 0f, 0f);
        right.setLocalTranslation(100f, 0f, 0f);
        crowd.addCharacter(left);
        crowd.addCharacter(right);
        update(crowd);

        Camera camera = new Camera(100, 100);
        camera.setFrustumPerspective(45f, 1f, 0.1f, 1000f);
        camera.setLocation(new Vector3f(0f, 0f, 10f));
        camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        // The meshes are separate, so each character has its own draw.
        findInstances(crowd, 0).updateInstances(camera);
        findInstances(crowd, 1).updateInstances(camera);
        assertEquals(1, findInstances(crowd, 0).getNumVisibleInstances());
        assertEquals(0, findInstances(crowd, 1).getNumVisibleInstances());

        // The animation moves the right one into view, its node stays.
        right.getControl(SkinningControl.class).getArmature().getJoint(0)
                .setLocalTranslation(new Vector3f(-100f, 0f, 0f));
        update(crowd);
        findInstances(crowd, 1).updateInstances(camera);
        assertEquals(1, findInstances(crowd, 1).getNumVisibleInstances());
    }

    @Test
    public void testRemoveCharacter() {
        Node model = createCharacter();
        CrowdNode crowd = new CrowdNode("crowd");
        Node a = (Node) CrowdNode.cloneCharacter(model);
        Node b = (Node) CrowdNode.cloneCharacter(model);
        crowd.addCharacter(a);
        crowd.addCharacter(b);
        assertTrue(a.getControl(SkinningControl.class).isExternalSkinning());

        assertTrue(crowd.removeCharacter(a));
        assertFalse(crowd.isInstanced(a));
        assertSame(crowd, a.getParent());
        Geometry geometry = (Geometry) a.getChild(0);
        assertFalse(geometry.isGrouped());
        assertFalse(a.getControl(SkinningControl.class).isExternalSkinning());
        assertNotSame(geometry.getMesh(), ((Geometry) b.getChild(0)).getMesh());
        update(crowd);
        assertEquals(1, findInstances(crowd, 0).getNumInstances());

        b.removeFromParent();
        assertFalse(crowd.isInstanced(b));
        assertFalse(((Geometry) b.getChild(0)).isGrouped());
        assertNull(findInstances(crowd, 0));
        update(crowd);

        // It can come back.
        assertTrue(crowd.addCharacter(a));
        update(crowd);
        assertEquals(1, findInstances(crowd, 0).getNumInstances());
        crowd.detachAllChildren();
        assertEquals(0, crowd.getQuantity());
        assertEquals(0, crowd.getNumCharacters());
    }

    @Test
    public void testDetachPartOfACharacter() {
        CrowdNode crowd = new CrowdNode("crowd");
        Node character = createCharacter();
        Geometry hat = new Geometry("hat", new Box(1f, 1f, 1f));
        hat.setMaterial(createMaterial(ColorRGBA.Green));
        character.attachChild(hat);
        crowd.addCharacter(character);
        assertNotNull(findInstances(crowd, 1));

        hat.removeFromParent();
        assertFalse(hat.isGrouped());
        assertNull(findInstances(crowd, 1));
        update(crowd);
        crowd.removeCharacter(character);
        assertNull(findInstances(crowd, 0));
        update(crowd);
    }

    @Test
    public void testUnsupportedCharacterDrawsItself() {
        CrowdNode crowd = new CrowdNode("crowd");
        Node character = createCharacter();
        character.addMatParamOverride(new MatParamOverride(VarType.Vector4, "Color", ColorRGBA.Green));
        assertFalse(crowd.addCharacter(character));
        assertSame(crowd, character.getParent());
        assertFalse(((Geometry) character.getChild(0)).isGrouped());
        assertFalse(character.getControl(SkinningControl.class).isExternalSkinning());
        update(crowd);
    }

    private static void assertWorkingCopy(CrowdNode crowd, CrowdNode copy) {
        assertEquals(2, copy.getNumCharacters());
        assertEquals(crowd.getQuantity(), copy.getQuantity());
        assertEquals(2, findInstances(copy, 0).getNumInstances());
        assertNotSame(findInstances(crowd, 0), findInstances(copy, 0));
        assertNotSame(crowd.getJointPalette(), copy.getJointPalette());
        assertEquals(CrowdNode.PaletteAccess.Texture, copy.getPaletteAccess());
        update(copy);
        update(crowd);
        assertEquals(2, findInstances(crowd, 0).getNumInstances());
        copy.detachAllChildren();
        assertEquals(2, crowd.getNumCharacters());
    }

    private CrowdNode createCrowd() {
        Node model = createCharacter();
        CrowdNode crowd = new CrowdNode("crowd");
        crowd.setPaletteAccess(CrowdNode.PaletteAccess.Texture);
        crowd.addCharacter(model.clone());
        crowd.addCharacter(model.clone());
        return crowd;
    }

    @Test
    public void testClone() {
        CrowdNode crowd = createCrowd();
        Node root = new Node("root");
        root.attachChild(crowd);
        update(root);
        Node rootClone = (Node) root.clone();
        CrowdNode copy = (CrowdNode) rootClone.getChild("crowd");
        update(rootClone);
        assertWorkingCopy(crowd, copy);
    }

    @Test
    public void testCloneOfACharacterDrawsItself() {
        CrowdNode crowd = createCrowd();
        Node clone = (Node) crowd.getChild("character").clone();
        assertFalse(((Geometry) clone.getChild(0)).isGrouped());
        assertFalse(clone.getControl(SkinningControl.class).isExternalSkinning());
    }

    @Test
    public void testSaveAndLoad() {
        CrowdNode crowd = createCrowd();
        update(crowd);
        assertWorkingCopy(crowd, BinaryExporter.saveAndLoad(assetManager, crowd));
        assertNotNull(findInstances(crowd, 0));
    }

    @Test
    public void testMaxInstanceScale() {
        CrowdNode crowd = createCrowd();
        update(crowd);
        InstancedGeometry instances = findInstances(crowd, 0);
        assertEquals(1f, instances.getMaxInstanceScale(), 0.001f);
        Spatial character = crowd.getChild("character");
        character.setLocalScale(3f);
        character.getControl(SkinningControl.class).getArmature().getJoint(1).setLocalScale(new Vector3f(1f, 2f, 1f));
        update(crowd);
        assertEquals(6f, instances.getMaxInstanceScale(), 0.001f);
    }

    private static Geometry createSword(Material material) {
        Geometry sword = new Geometry("sword", new Box(1f, 1f, 1f));
        sword.setMaterial(material);
        return sword;
    }

    @Test
    public void testSettingsChangeAfterwards() {
        CrowdNode crowd = new CrowdNode("crowd");
        Node character = createCharacter();
        crowd.addCharacter(character);
        Node root = new Node("root");
        root.attachChild(crowd);
        update(root);
        assertEquals(ShadowMode.Off, findInstances(crowd, 0).getShadowMode());

        // Settings of the character, of the crowd and of its parent.
        character.setShadowMode(ShadowMode.Cast);
        update(root);
        assertEquals(ShadowMode.Cast, findInstances(crowd, 0).getShadowMode());
        character.setShadowMode(ShadowMode.Inherit);
        crowd.setShadowMode(ShadowMode.Receive);
        update(root);
        assertEquals(ShadowMode.Receive, findInstances(crowd, 0).getShadowMode());
        crowd.setShadowMode(ShadowMode.Inherit);
        root.setShadowMode(ShadowMode.CastAndReceive);
        root.setQueueBucket(RenderQueue.Bucket.Transparent);
        update(root);
        assertEquals(ShadowMode.CastAndReceive, findInstances(crowd, 0).getShadowMode());
        assertEquals(RenderQueue.Bucket.Transparent, findInstances(crowd, 0).getQueueBucket());
        assertNull(findInstances(crowd, 1));
    }

    @Test
    public void testAttachAndDetachModels() {
        CrowdNode crowd = new CrowdNode("crowd");
        Node character = createCharacter();
        crowd.addCharacter(character);
        update(crowd);

        Node hand = new Node("hand");
        Geometry sword = createSword(createMaterial(ColorRGBA.Green));
        hand.attachChild(sword);
        character.attachChild(hand);
        update(crowd);
        assertTrue(sword.isGrouped());
        assertNotNull(findInstances(crowd, 1));

        // The sword has no part in this call.
        hand.removeFromParent();
        update(crowd);
        assertFalse(sword.isGrouped());
        assertNull(findInstances(crowd, 1));
        assertTrue(crowd.isInstanced(character));

        // An animated model with its own skeleton.
        Node pet = createCharacter();
        character.attachChild(pet);
        update(crowd);
        assertTrue(pet.getControl(SkinningControl.class).isExternalSkinning());
        assertTrue(((Geometry) pet.getChild(0)).isGrouped());
        pet.removeFromParent();
        update(crowd);
        assertFalse(pet.getControl(SkinningControl.class).isExternalSkinning());
    }

    @Test
    public void testRigidModelsMayDrawThemselves() {
        CrowdNode crowd = new CrowdNode("crowd");
        Node character = createCharacter();
        Geometry sword = createSword(new Material(assetManager, "Common/MatDefs/Misc/Particle.j3md"));
        character.attachChild(sword);
        assertTrue(crowd.addCharacter(character));
        assertFalse(sword.isGrouped());
        update(crowd);
        assertTrue(crowd.isInstanced(character));
        assertNull(findInstances(crowd, 1));
    }

    @Test
    public void testLightsAndMirroredScales() {
        CrowdNode crowd = new CrowdNode("crowd");
        Node lit = createCharacter();
        Node mirrored = createCharacter();
        crowd.addCharacter(lit);
        crowd.addCharacter(mirrored);
        Node mirroredBefore = createCharacter();
        mirroredBefore.setLocalScale(1f, 1f, -1f);
        assertFalse(crowd.addCharacter(mirroredBefore));

        lit.addLight(new AmbientLight());
        update(crowd);
        assertFalse(crowd.isInstanced(lit));
        assertTrue(crowd.isInstanced(mirrored));
        mirrored.setLocalScale(-1f, 1f, 1f);
        update(crowd);
        assertFalse(crowd.isInstanced(mirrored));
    }

    @Test
    public void testMeshSharedAcrossDraws() {
        Node model = createCharacter();
        CrowdNode crowd = new CrowdNode("crowd");
        Node red = (Node) CrowdNode.cloneCharacter(model);
        Node blue = (Node) CrowdNode.cloneCharacter(model);
        ((Geometry) blue.getChild(0)).setMaterial(createMaterial(ColorRGBA.Blue));
        crowd.addCharacter(red);
        crowd.addCharacter(blue);
        assertNotNull(findInstances(crowd, 1));
        crowd.removeCharacter(blue);
        assertNotSame(((Geometry) red.getChild(0)).getMesh(), ((Geometry) blue.getChild(0)).getMesh());
    }

    @Test
    public void testMeshesWithDifferentBuffers() {
        Node model = createCharacter();
        CrowdNode crowd = new CrowdNode("crowd");
        Node a = (Node) model.clone();
        Node b = (Node) model.clone();
        ((Geometry) b.getChild(0)).getMesh().setBuffer(VertexBuffer.Type.TexCoord2, 2,
                new float[NUM_VERTICES * 2]);
        crowd.addCharacter(a);
        crowd.addCharacter(b);
        assertNotNull(findInstances(crowd, 1));
    }

    /**
     * The shadow renderers write to the material of the first character.
     */
    @Test
    public void testShadowParametersDoNotSplitTheCrowd() {
        Node model = createCharacter();
        Node a = (Node) model.clone();
        Node b = (Node) model.clone();
        CrowdNode crowd = new CrowdNode("crowd");
        crowd.addCharacter(a);
        Material material = findInstances(crowd, 0).getMaterial();
        material.setFloat("ShadowMapSize", 512f);
        material.setInt("FilterMode", 2);
        material.setMatrix4("LightViewProjectionMatrix0", new Matrix4f());
        assertTrue(crowd.addCharacter(b));
        assertNotSame(material, ((Geometry) b.getChild(0)).getMaterial());
        assertNull(findInstances(crowd, 1));

        // Everything else still counts.
        Node c = (Node) model.clone();
        ((Geometry) c.getChild(0)).getMaterial().setFloat("AlphaDiscardThreshold", 0.5f);
        crowd.addCharacter(c);
        assertNotNull(findInstances(crowd, 1));
        Node d = (Node) model.clone();
        ((Geometry) d.getChild(0)).getMaterial().getAdditionalRenderState().setWireframe(true);
        crowd.addCharacter(d);
        assertNotNull(findInstances(crowd, 2));
    }

    @Test
    public void testPhysicsIgnoresTheDraws() {
        CrowdNode crowd = createCrowd();
        assertEquals(Boolean.TRUE, findInstances(crowd, 0).getUserData(UserData.JME_PHYSICSIGNORE));
    }

    private static Camera createCamera(float x) {
        Camera camera = new Camera(100, 100);
        camera.setFrustumPerspective(45f, 1f, 0.1f, 1000f);
        camera.setLocation(new Vector3f(x, 0f, 10f));
        camera.lookAt(new Vector3f(x, 0f, 0f), Vector3f.UNIT_Y);
        return camera;
    }

    private static CrowdNode createWideCrowd(Node model) {
        CrowdNode crowd = new CrowdNode("crowd");
        for (int i = 0; i < 3; i++) {
            Spatial character = model.clone();
            character.setLocalTranslation(i * 100f, 0f, 0f);
            crowd.addCharacter(character);
        }
        return crowd;
    }

    /**
     * A reflection is collected after the main view and drawn before it.
     */
    @Test
    public void testSecondViewKeepsTheInstancesOfTheFirst() {
        CrowdNode crowd = createWideCrowd(createCharacter());
        update(crowd);
        InstancedGeometry instances = findInstances(crowd, 0);
        FloatBuffer transforms = (FloatBuffer) instances.getTransformUserInstanceData().getData();
        instances.updateInstances(createCamera(200f));
        assertEquals(1, instances.getNumVisibleInstances());
        assertEquals(200f, transforms.get(12));
        instances.updateInstances(createCamera(0f));
        assertEquals(2, instances.getNumVisibleInstances());
        assertEquals(200f, transforms.get(12));
        assertEquals(0f, transforms.get(16 + 12));
        assertEquals(32, transforms.limit());
        instances.updateInstances(createCamera(200f));
        assertEquals(2, instances.getNumVisibleInstances());

        update(crowd);
        instances.updateInstances(createCamera(0f));
        assertEquals(1, instances.getNumVisibleInstances());
        assertEquals(0f, transforms.get(12));
    }

    private static final class LimitedRenderer extends NullRenderer {
        private final EnumSet<Caps> caps;

        LimitedRenderer(EnumSet<Caps> caps) {
            this.caps = caps;
        }

        @Override
        public EnumSet<Caps> getCaps() {
            return caps;
        }
    }

    @Test
    public void testShadowsOfACrowdOutsideOfTheView() {
        CrowdNode crowd = createWideCrowd(createCharacter());
        crowd.setShadowMode(ShadowMode.Cast);
        update(crowd);
        Spatial character = crowd.getChild("character");
        crowd.removeCharacter(character);
        crowd.addCharacter(character);
        RenderManager renderManager = new RenderManager(new LimitedRenderer(EnumSet.of(Caps.MeshInstancing)));
        ViewPort viewPort = renderManager.createMainView("main", createCamera(-1000f));
        viewPort.attachScene(crowd);

        update(crowd);
        renderManager.renderScene(crowd, viewPort);
        InstancedGeometry instances = findInstances(crowd, 0);
        assertEquals(3, instances.getNumVisibleInstances());
        crowd.move(0f, 5f, 0f);
        bend(character, 1f);
        update(crowd);
        renderManager.renderScene(crowd, viewPort);
        FloatBuffer transforms = (FloatBuffer) instances.getTransformUserInstanceData().getData();
        assertEquals(5f, transforms.get(13));
        assertPose(character, crowd.getJointPalette(), readPoses(instances, 2)[0]);
    }

    @Test
    public void testRendererWithoutInstancing() {
        CrowdNode crowd = createWideCrowd(createCharacter());
        Node root = new Node("root");
        root.attachChild(crowd);
        RenderManager renderManager = new RenderManager(new LimitedRenderer(EnumSet.complementOf(EnumSet.of(Caps.MeshInstancing))));
        ViewPort viewPort = renderManager.createMainView("main", createCamera(0f));
        viewPort.attachScene(root);
        update(root);
        for (int frame = 0; frame < 2; frame++) {
            renderManager.renderScene(root, viewPort);
            assertEquals(0, crowd.getNumCharacters());
            assertNull(findInstances(crowd, 0));
            assertEquals(1, viewPort.getQueue().getList(RenderQueue.Bucket.Opaque).size());
            viewPort.getQueue().clear();
            // A second view of the same frame.
            renderManager.renderScene(root, viewPort);
            viewPort.getQueue().clear();
            update(root);
        }
    }

    private static final class Follower extends AbstractControl {
        private Spatial target;

        @Override
        protected void controlUpdate(float tpf) {
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
        }

        @Override
        public void cloneFields(Cloner cloner, Object original) {
            // Reaches the character before its crowd.
            target = cloner.clone(target);
            super.cloneFields(cloner, original);
        }
    }

    @Test
    public void testCloneThatStartsAtACharacter() {
        CrowdNode crowd = createCrowd();
        Node root = new Node("root");
        Follower follower = new Follower();
        follower.target = crowd.getChild("character");
        Node camera = new Node("camera");
        camera.addControl(follower);
        root.attachChild(camera);
        root.attachChild(crowd);
        update(root);

        Node copy = (Node) root.clone();
        assertEquals(2, crowd.getNumCharacters());
        assertTrue(((Geometry) ((Node) follower.target).getChild(0)).isGrouped());
        CrowdNode crowdCopy = (CrowdNode) copy.getChild("crowd");
        assertSame(crowdCopy, copy.getChild("camera").getControl(Follower.class).target.getParent());
        update(copy);
        assertWorkingCopy(crowd, crowdCopy);
    }
}
