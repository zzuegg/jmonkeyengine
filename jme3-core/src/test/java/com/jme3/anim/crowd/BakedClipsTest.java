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

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Armature;
import com.jme3.anim.ArmatureMask;
import com.jme3.anim.Joint;
import com.jme3.anim.MorphTrack;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.TransformTrack;
import com.jme3.anim.tween.action.LinearBlendSpace;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.mesh.MorphTarget;
import com.jme3.system.JmeSystem;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link BakedClips} and how a {@link CrowdNode} plays them, compared with
 * characters that are animated by their joints.
 */
public class BakedClipsTest {

    private static final float TPF = 1f / 60f;

    /**
     * Two clips that start and end with the same pose.
     */
    public static Node createModel() {
        Node model = CrowdNodeTest.createCharacter();
        Armature armature = model.getControl(SkinningControl.class).getArmature();
        AnimComposer composer = model.getControl(AnimComposer.class);
        composer.addAnimClip(createClip(armature, "walk", 1.5f, 0.25f, 3));
        composer.addAnimClip(createClip(armature, "run", 0.8f, -0.35f, 3));
        return model;
    }

    private static AnimClip createClip(Armature armature, String name, float length, float angle, int numJoints) {
        float[] times = {0f, length * 0.25f, length * 0.75f, length};
        float[] angles = {0f, angle, -angle, 0f};
        AnimTrack<?>[] tracks = new AnimTrack<?>[numJoints];
        for (int i = 0; i < numJoints; i++) {
            Joint joint = armature.getJoint(i);
            Vector3f[] translations = new Vector3f[times.length];
            Quaternion[] rotations = new Quaternion[times.length];
            for (int k = 0; k < times.length; k++) {
                translations[k] = joint.getLocalTranslation().add(0f, angles[k] * 0.2f, 0f);
                rotations[k] = new Quaternion().fromAngles(angles[k] * 0.3f, 0f, angles[k]);
            }
            tracks[i] = new TransformTrack(joint, times, translations, rotations, null);
        }
        AnimClip clip = new AnimClip(name);
        clip.setTracks(tracks);
        return clip;
    }

    /**
     * A crowd below a root node, as in a game. The controls of the characters
     * then run after the logical update of the crowd.
     */
    static CrowdNode createCrowd(Spatial... characters) {
        CrowdNode crowd = new CrowdNode("crowd");
        new Node("root").attachChild(crowd);
        for (Spatial character : characters) {
            assertTrue(crowd.addCharacter(character));
        }
        return crowd;
    }

    static void update(CrowdNode crowd, int numFrames) {
        for (int i = 0; i < numFrames; i++) {
            crowd.getParent().updateLogicalState(TPF);
            crowd.getParent().updateGeometricState();
        }
        crowd.getParent().updateGeometricState();
    }

    static AnimComposer play(Spatial character, String clip) {
        AnimComposer composer = character.getControl(AnimComposer.class);
        composer.setCurrentAction(clip);
        return composer;
    }

    static Armature getArmature(Spatial character) {
        return character.getControl(SkinningControl.class).getArmature();
    }

    /**
     * Does what the shaders do.
     */
    static Matrix4f[] readShownPose(CrowdNode crowd, int instance, BakedClips clips) {
        return readShownPose(crowd, instance, clips, false);
    }

    static Matrix4f[] readShownPose(CrowdNode crowd, int instance, BakedClips clips, boolean isPrevious) {
        InstancedGeometry instances = CrowdNodeTest.findInstances(crowd, 0);
        instances.updateInstances(null);
        FloatBuffer skins = (FloatBuffer) instances.getGlobalUserInstanceData()[0].getData();
        int first = (int) skins.get(instance * 4 + (isPrevious ? 1 : 0));
        int kind = (int) skins.get(instance * 4 + 2);
        JointPalette palette = crowd.getJointPalette();
        Matrix4f[] result = new Matrix4f[3];
        for (int joint = 0; joint < result.length; joint++) {
            if (kind == 0) {
                result[joint] = palette.read(first + joint, null);
                continue;
            }
            Matrix4f list = palette.read(first, null);
            float[] samples = {list.m00, list.m01, list.m10, list.m11};
            float[] weights = {list.m02, list.m03, list.m12, list.m13};
            result[joint] = new Matrix4f();
            result[joint].zero();
            result[joint].m33 = 1f;
            float sum = 0f;
            for (int i = 0; i < 4; i++) {
                if (kind == 2) {
                    palette.addMatrix((int) samples[i] + joint, weights[i], result[joint]);
                } else {
                    assertEquals(0f, samples[i] % 3);
                    clips.getSkeletons().get(0).addMatrix((int) samples[i] / 3, joint, weights[i], result[joint]);
                }
                sum += weights[i];
            }
            assertEquals(1f, sum, 1e-5f);
        }
        return result;
    }

    static float getError(Matrix4f[] expected, Matrix4f[] actual) {
        float result = 0f;
        for (int joint = 0; joint < expected.length; joint++) {
            for (Vector3f point : new Vector3f[]{Vector3f.ZERO, new Vector3f(0f, 3f, 0f), Vector3f.UNIT_X}) {
                result = Math.max(result, expected[joint].mult(point).distance(actual[joint].mult(point)));
            }
        }
        return result;
    }

    @Test
    public void testSamplesMatchTheClip() {
        Node model = createModel();
        BakedClips clips = BakedClips.bake(model, 40f);
        assertEquals(2, clips.getNumClips());
        assertEquals("[run, walk]", clips.getClipNames().toString());

        AnimClip source = model.getControl(AnimComposer.class).getAnimClip("walk");
        BakedClips.Clip clip = clips.getClip(source);
        assertEquals(61, clip.numSamples);
        assertEquals((61 + 33) * 3 * 48, clips.getSize());
        Armature armature = getArmature(model);
        for (int i = 0; i < clip.numSamples; i++) {
            for (AnimTrack<?> track : source.getTracks()) {
                TransformTrack transformTrack = (TransformTrack) track;
                Transform transform = transformTrack.getTarget().getLocalTransform().clone();
                transformTrack.getDataAtTime(i / 40.0, transform);
                transformTrack.getTarget().setLocalTransform(transform);
            }
            armature.update();
            Matrix4f[] expected = armature.computeSkinningMatrices();
            for (int joint = 0; joint < 3; joint++) {
                Matrix4f sample = new Matrix4f();
                sample.zero();
                sample.m33 = 1f;
                clips.getSkeletons().get(0).addMatrix(clip.firstSample + i, joint, 1f, sample);
                assertTrue(expected[joint].isSimilar(sample, 1e-4f));
            }
        }
    }

    @Test
    public void testJointsWithoutTrack() {
        Node model = createModel();
        Armature armature = getArmature(model);
        AnimClip nod = createClip(armature, "nod", 1f, 1f, 1);
        model.getControl(AnimComposer.class).addAnimClip(nod);
        armature.getJoint(2).setLocalRotation(new Quaternion().fromAngles(1f, 0f, 0f));
        BakedClips clips = BakedClips.bake(model, 10f);
        Matrix4f[] first = new Matrix4f[2];
        for (int joint = 1; joint < 3; joint++) {
            first[joint - 1] = new Matrix4f();
            first[joint - 1].zero();
            first[joint - 1].m33 = 1f;
            clips.getSkeletons().get(0).addMatrix(clips.getClip(nod).firstSample + 3, joint, 1f, first[joint - 1]);
        }
        assertTrue(first[0].isSimilar(first[1], 1e-5f), "the last joint moves with its parent only");
    }

    @Test
    public void testBakingLeavesTheModelAlone() {
        Node model = createModel();
        play(model, "walk");
        model.updateLogicalState(0.3f);
        Quaternion before = getArmature(model).getJoint(1).getLocalRotation().clone();
        BakedClips clips = BakedClips.bake(model, 30f, "run");
        assertEquals(before, getArmature(model).getJoint(1).getLocalRotation());
        assertEquals("[run]", clips.getClipNames().toString());
        assertThrows(IllegalArgumentException.class, () -> BakedClips.bake(model, 30f, "fly"));
        assertThrows(IllegalArgumentException.class, () -> BakedClips.bake(new Node(), 30f));
        assertThrows(IllegalArgumentException.class, () -> BakedClips.bake(model, 0f));
    }

    /**
     * Compares a character with baked clips and one without, over loops, a clip
     * change and different speeds.
     */
    @Test
    public void testLooksLikeTheJoints() {
        Node model = createModel();
        Node joints = (Node) model.clone();
        Node baked = (Node) model.clone();
        CrowdNode crowd = createCrowd(joints, baked);
        BakedClips clips = BakedClips.bake(model, 60f);
        assertTrue(crowd.setBakedClips(baked, clips));
        assertSame(clips, crowd.getBakedClips(baked));
        assertNull(crowd.getBakedClips(joints));
        assertFalse(crowd.isBaked(baked));

        Matrix4f[] lastJoints = readShownPose(crowd, 0, clips);
        float[] lastSteps = new float[2];
        for (int frame = 0; frame < 400; frame++) {
            if (frame == 0 || frame == 200) {
                play(joints, frame == 0 ? "walk" : "run");
                play(baked, frame == 0 ? "walk" : "run");
            } else if (frame == 300) {
                joints.getControl(AnimComposer.class).setGlobalSpeed(-0.7f);
                baked.getControl(AnimComposer.class).setGlobalSpeed(-0.7f);
            }
            update(crowd, 1);
            assertEquals(joints.getControl(AnimComposer.class).getTime(),
                    baked.getControl(AnimComposer.class).getTime());
            if (frame > 20) {
                assertTrue(crowd.isBaked(baked), "frame " + frame);
            }
            Matrix4f[] nowJoints = readShownPose(crowd, 0, clips);
            float step = getError(lastJoints, nowJoints);
            lastJoints = nowJoints;
            float error = getError(nowJoints, readShownPose(crowd, 1, clips));
            // While clips blend, the baked character may be up to two frames late.
            assertTrue(error < Math.max(step, Math.max(lastSteps[0], lastSteps[1])) + 0.06f, "frame " + frame + " error " + error);
            lastSteps[1] = lastSteps[0];
            lastSteps[0] = step;
            if (frame > 40 && frame < 85) {
                // No transition: only the samples differ.
                assertEquals(0f, error, 0.01f);
            }
        }

        // The joints stood still all the time.
        getArmature(joints).update();
        assertTrue(baked.getControl(SkinningControl.class).isExternalSkinning());
        assertFalse(baked.getControl(SkinningControl.class).isArmatureUpdated());
        assertFalse(baked.getControl(AnimComposer.class).isClipsApplied());
    }

    @Test
    public void testUsesJointsForEverythingElse() {
        Node model = createModel();
        Node character = (Node) model.clone();
        CrowdNode crowd = createCrowd(character);
        crowd.setBakedClips(character, BakedClips.bake(model, 30f, "walk"));
        AnimComposer composer = play(character, "walk");
        update(crowd, 40);
        assertTrue(crowd.isBaked(character));

        // A clip that was not baked.
        play(character, "run");
        update(crowd, 40);
        assertFalse(crowd.isBaked(character));
        assertTrue(composer.isClipsApplied());
        play(character, "walk");
        update(crowd, 1);
        assertFalse(crowd.isBaked(character), "the transition contains a clip that was not baked");
        update(crowd, 40);
        assertTrue(crowd.isBaked(character));

        composer.actionBlended("mix", new LinearBlendSpace(0f, 1f), "walk", "run");
        play(character, "mix");
        update(crowd, 40);
        assertFalse(crowd.isBaked(character));
        play(character, "walk");
        update(crowd, 40);
        assertTrue(crowd.isBaked(character));

        composer.makeLayer("arm", ArmatureMask.createMask(getArmature(character), "joint1"));
        composer.setCurrentAction("run", "arm");
        update(crowd, 1);
        assertFalse(crowd.isBaked(character));
        composer.removeCurrentAction("arm");
        update(crowd, 40);
        assertTrue(crowd.isBaked(character));

        composer.removeCurrentAction();
        update(crowd, 1);
        assertFalse(crowd.isBaked(character), "something else may move the joints now");
    }

    /**
     * Compares each frame around the switches with the joints.
     */
    @Test
    public void testSwitchesDoNotPop() {
        Node model = createModel();
        Node joints = (Node) model.clone();
        Node baked = (Node) model.clone();
        CrowdNode crowd = createCrowd(joints, baked);
        BakedClips clips = BakedClips.bake(model, 60f);
        Matrix4f[] lastJoints = null;
        Matrix4f[] lastBaked = null;
        float[] lastSteps = new float[2];
        int numSwitches = 0;
        boolean wasBaked = false;
        for (int frame = 0; frame < 600; frame++) {
            if (frame % 70 == 0 || frame % 70 == 6) {
                // The second one interrupts the transition.
                play(joints, frame % 4 < 2 ? "walk" : "run");
                play(baked, frame % 4 < 2 ? "walk" : "run");
            }
            if (frame % 90 == 0) {
                crowd.setBakedClips(baked, frame % 180 == 0 ? clips : null);
            }
            update(crowd, 1);
            Matrix4f[] nowJoints = readShownPose(crowd, 0, clips);
            Matrix4f[] nowBaked = readShownPose(crowd, 1, clips);
            if (lastJoints != null) {
                // Clips turn around abruptly at their keys, and the baked
                // character may do so two frames later while clips blend.
                float step = getError(lastJoints, nowJoints);
                float extraStep = getError(lastBaked, nowBaked) - Math.max(step, Math.max(lastSteps[0], lastSteps[1]));
                assertTrue(extraStep < 0.06f, "frame " + frame + " moves " + extraStep + " too far");
                lastSteps[1] = lastSteps[0];
                lastSteps[0] = step;
            }
            lastJoints = nowJoints;
            lastBaked = nowBaked;
            if (crowd.isBaked(baked) != wasBaked) {
                wasBaked = !wasBaked;
                numSwitches++;
            }
        }
        assertTrue(numSwitches >= 8, numSwitches + " switches");
    }

    @Test
    public void testClipThatEnds() {
        Node model = createModel();
        Node joints = (Node) model.clone();
        Node baked = (Node) model.clone();
        AnimClip fall = createClip(getArmature(model), "fall", 1f, 1f, 3);
        // Ends in the middle, with a pose that differs from the start.
        ((TransformTrack) fall.getTracks()[1]).setKeyframesRotation(new Quaternion[]{new Quaternion(),
            new Quaternion(), new Quaternion(), new Quaternion().fromAngles(0f, 0f, 1f)});
        for (Node character : new Node[]{model, joints, baked}) {
            AnimClip clip = new AnimClip("fall");
            AnimTrack<?>[] tracks = new AnimTrack<?>[3];
            for (int i = 0; i < 3; i++) {
                TransformTrack track = (TransformTrack) fall.getTracks()[i];
                tracks[i] = new TransformTrack(getArmature(character).getJoint(i), track.getTimes(),
                        track.getTranslations(), track.getRotations(), null);
            }
            clip.setTracks(tracks);
            character.getControl(AnimComposer.class).addAnimClip(clip);
        }
        CrowdNode crowd = createCrowd(joints, baked);
        BakedClips clips = BakedClips.bake(model, 60f);
        crowd.setBakedClips(baked, clips);
        for (Node character : new Node[]{joints, baked}) {
            character.getControl(AnimComposer.class).setCurrentAction("fall", AnimComposer.DEFAULT_LAYER, false);
        }
        update(crowd, 50);
        assertTrue(crowd.isBaked(baked));
        update(crowd, 20);
        assertNull(baked.getControl(AnimComposer.class).getCurrentAction());
        assertFalse(crowd.isBaked(baked));
        assertEquals(0f, getError(readShownPose(crowd, 0, clips), readShownPose(crowd, 1, clips)), 0.001f);
    }

    /**
     * Adds a face with a morph target and a prop that a clip moves beside the
     * joints.
     */
    private static void addOtherTracks(Node character) {
        Mesh faceMesh = new Mesh();
        faceMesh.setBuffer(VertexBuffer.Type.Position, 3, new float[9]);
        MorphTarget target = new MorphTarget("smile");
        target.setBuffer(VertexBuffer.Type.Position, BufferUtils.createFloatBuffer(9));
        faceMesh.addMorphTarget(target);
        Geometry face = new Geometry("face", faceMesh);
        face.setMaterial(((Geometry) character.getChild(0)).getMaterial());
        Node prop = new Node("prop");
        character.attachChild(face);
        character.attachChild(prop);

        AnimClip clip = character.getControl(AnimComposer.class).getAnimClip("walk");
        AnimTrack<?>[] tracks = Arrays.copyOf(clip.getTracks(), clip.getTracks().length + 2);
        float[] times = {0f, 1.5f};
        tracks[tracks.length - 2] = new MorphTrack(face, times, new float[]{0f, 1f}, 1);
        tracks[tracks.length - 1] = new TransformTrack(prop, times,
                new Vector3f[]{Vector3f.ZERO, new Vector3f(3f, 0f, 0f)}, null, null);
        clip.setTracks(tracks);
    }

    @Test
    public void testClipsStillMoveOtherThings() {
        Node model = createModel();
        addOtherTracks(model);
        Node joints = (Node) model.clone();
        Node baked = (Node) model.clone();
        CrowdNode crowd = createCrowd(joints, baked);
        assertTrue(crowd.setBakedClips(baked, BakedClips.bake(model, 60f)));
        play(joints, "walk");
        play(baked, "walk");
        for (int frame = 0; frame < 120; frame++) {
            update(crowd, 1);
            float expected = ((Geometry) joints.getChild("face")).getMorphState()[0];
            assertEquals(expected, ((Geometry) baked.getChild("face")).getMorphState()[0], "frame " + frame);
            assertEquals(joints.getChild("prop").getLocalTranslation(),
                    baked.getChild("prop").getLocalTranslation(), "frame " + frame);
        }
        assertTrue(crowd.isBaked(baked));
        Quaternion before = getArmature(baked).getJoint(1).getLocalRotation().clone();
        update(crowd, 10);
        assertEquals(before, getArmature(baked).getJoint(1).getLocalRotation(), "the joints stand still");

        Vector3f position = baked.getChild("prop").getLocalTranslation().clone();
        crowd.removeCharacter(baked);
        assertEquals(position, baked.getChild("prop").getLocalTranslation());
    }

    /**
     * A second armature that the same composer moves, but that was not baked.
     */
    @Test
    public void testArmatureWithoutBakedClips() {
        Node model = createModel();
        Node character = (Node) model.clone();
        Node tail = CrowdNodeTest.createCharacter();
        tail.removeControl(AnimComposer.class);
        getArmature(tail).getJoint(0).setName("tail");
        character.attachChild(tail);
        CrowdNode crowd = createCrowd(character);
        BakedClips clips = BakedClips.bake(model, 60f);

        // The composer doesn't move it, so it doesn't matter.
        assertTrue(crowd.setBakedClips(character, clips));
        play(character, "walk");
        update(crowd, 40);
        assertTrue(crowd.isBaked(character));

        crowd.setBakedClips(character, null);
        AnimClip clip = character.getControl(AnimComposer.class).getAnimClip("walk");
        AnimTrack<?>[] tracks = Arrays.copyOf(clip.getTracks(), clip.getTracks().length + 1);
        tracks[tracks.length - 1] = createClip(getArmature(tail), "wag", 1.5f, 1f, 1).getTracks()[0];
        clip.setTracks(tracks);
        assertTrue(crowd.setBakedClips(character, clips));
        update(crowd, 40);
        assertFalse(crowd.isBaked(character));
        Quaternion before = getArmature(tail).getJoint(0).getLocalRotation().clone();
        update(crowd, 1);
        assertNotEquals(before, getArmature(tail).getJoint(0).getLocalRotation(), "the tail still moves");
    }

    @Test
    public void testAttachmentsFollow() {
        Node model = createModel();
        Node joints = (Node) model.clone();
        Node baked = (Node) model.clone();
        CrowdNode crowd = createCrowd(joints, baked);
        crowd.setBakedClips(baked, BakedClips.bake(model, 120f));
        play(joints, "walk");
        play(baked, "walk");
        update(crowd, 35);
        assertTrue(crowd.isBaked(baked));
        Node expected = joints.getControl(SkinningControl.class).getAttachmentsNode("joint2");
        Node actual = baked.getControl(SkinningControl.class).getAttachmentsNode("joint2");
        Vector3f start = null;
        for (int frame = 0; frame < 30; frame++) {
            update(crowd, 1);
            Vector3f tip = new Vector3f(0f, 1f, 0f);
            assertTrue(expected.localToWorld(tip, null).distance(actual.localToWorld(tip, null)) < 0.01f);
            start = start == null ? actual.getWorldTranslation().clone() : start;
        }
        assertTrue(start.distance(actual.getWorldTranslation()) > 0.1f);
    }

    @Test
    public void testBoundContainsAllPoses() {
        Node model = createModel();
        Node character = (Node) model.clone();
        CrowdNode crowd = createCrowd(character);
        BakedClips clips = BakedClips.bake(model, 60f);
        crowd.setBakedClips(character, clips);
        play(character, "walk");
        JointBounds jointBounds = new JointBounds(CrowdNodeTest.findInstances(crowd, 0).getMesh());
        for (int frame = 0; frame < 200; frame++) {
            if (frame == 100) {
                play(character, "run");
            }
            update(crowd, 1);
            BoundingBox exact = jointBounds.computeBound(readShownPose(crowd, 0, clips), null);
            BoundingBox bound = (BoundingBox) CrowdNodeTest.findInstances(crowd, 0).getWorldBound();
            Vector3f min = exact.getMin(null).subtract(bound.getMin(null));
            Vector3f max = bound.getMax(null).subtract(exact.getMax(null));
            for (int i = 0; i < 3; i++) {
                assertTrue(min.get(i) > -1e-3f && max.get(i) > -1e-3f, "frame " + frame);
                assertTrue(min.get(i) < 6f && max.get(i) < 6f);
            }
        }
    }

    /**
     * Texture streaming uses it, so it must not depend on the joints, which stand
     * still.
     */
    @Test
    public void testMaxInstanceScale() {
        Node model = createModel();
        Joint joint = getArmature(model).getJoint(1);
        Vector3f[] scales = {new Vector3f(1f, 1f, 1f), new Vector3f(1f, 3f, 1f), new Vector3f(1f, 1f, 1f)};
        AnimClip clip = new AnimClip("grow");
        clip.setTracks(new AnimTrack<?>[]{new TransformTrack(joint, new float[]{0f, 0.5f, 1f}, null, null, scales)});
        model.getControl(AnimComposer.class).addAnimClip(clip);
        Node character = (Node) model.clone();
        character.setLocalScale(2f);
        CrowdNode crowd = createCrowd(character);
        crowd.setBakedClips(character, BakedClips.bake(model, 60f));
        play(character, "walk");
        update(crowd, 30);
        assertTrue(crowd.isBaked(character));
        InstancedGeometry instances = CrowdNodeTest.findInstances(crowd, 0);
        assertEquals(2f, instances.getMaxInstanceScale(), 0.001f);

        play(character, "grow");
        update(crowd, 1);
        assertTrue(crowd.isBaked(character));
        assertEquals(6f, instances.getMaxInstanceScale(), 0.001f);
        update(crowd, 100);
        play(character, "walk");
        update(crowd, 2);
        assertTrue(crowd.isBaked(character));
        assertEquals(6f, instances.getMaxInstanceScale(), 0.001f, "the clip still fades out");
        update(crowd, 60);
        assertEquals(2f, instances.getMaxInstanceScale(), 0.001f);

        play(character, "grow");
        update(crowd, 30);
        crowd.setBakedClips(character, null);
        update(crowd, 1);
        assertEquals(2f * JointBounds.getMaxScale(getArmature(character).computeSkinningMatrices()),
                instances.getMaxInstanceScale(), 0.001f, "the joints move again");
    }

    @Test
    public void testLeavingTheCrowdKeepsThePose() {
        Node model = createModel();
        Node joints = (Node) model.clone();
        Node baked = (Node) model.clone();
        CrowdNode crowd = createCrowd(joints, baked);
        BakedClips clips = BakedClips.bake(model, 60f);
        crowd.setBakedClips(baked, clips);
        play(joints, "walk");
        play(baked, "walk");
        update(crowd, 50);
        assertTrue(crowd.isBaked(baked));
        crowd.removeCharacter(baked);
        assertFalse(crowd.isBaked(baked));
        assertTrue(baked.getControl(AnimComposer.class).isClipsApplied());
        assertTrue(baked.getControl(SkinningControl.class).isArmatureUpdated());
        assertEquals(0f, getError(getArmature(joints).computeSkinningMatrices(),
                getArmature(baked).computeSkinningMatrices()), 0.01f);
        update(crowd, 10);
        assertEquals(0f, getError(getArmature(joints).computeSkinningMatrices(),
                getArmature(baked).computeSkinningMatrices()), 0.01f);
        assertFalse(crowd.setBakedClips(baked, clips));
    }

    @Test
    public void testAttachingAModelKeepsBakedClips() {
        Node model = createModel();
        Node character = (Node) model.clone();
        CrowdNode crowd = createCrowd(character);
        crowd.setBakedClips(character, BakedClips.bake(model, 30f));
        play(character, "walk");
        update(crowd, 40);
        character.attachChild(CrowdNodeTest.createCharacter());
        update(crowd, 1);
        assertTrue(crowd.isBaked(character));
        update(crowd, 1);
    }

    @Test
    public void testClipsOfAnotherModel() {
        CrowdNode crowd = createCrowd(createModel());
        Node other = createModel();
        getArmature(other).getJoint(2).setName("tail");
        BakedClips clips = BakedClips.bake(other, 30f);
        assertThrows(IllegalArgumentException.class, () -> crowd.setBakedClips(crowd.getChild("character"), clips));
    }

    @Test
    public void testCloneAndSave() {
        Node model = createModel();
        Node character = (Node) model.clone();
        CrowdNode crowd = createCrowd(character);
        BakedClips clips = BakedClips.bake(model, 30f);
        crowd.setBakedClips(character, clips);
        play(character, "walk");
        update(crowd, 40);
        assertTrue(crowd.isBaked(character));

        CrowdNode copy = (CrowdNode) ((Node) crowd.getParent().clone()).getChild("crowd");
        Spatial characterCopy = copy.getChild("character");
        assertSame(clips, copy.getBakedClips(characterCopy));
        CrowdNode loaded = BinaryExporter.saveAndLoad(
                new DesktopAssetManager(JmeSystem.getPlatformAssetConfigURL()), crowd);
        new Node("root").attachChild(loaded);
        Spatial characterLoaded = loaded.getChild("character");
        assertNull(loaded.getBakedClips(characterLoaded));
        play(characterCopy, "walk");
        play(characterLoaded, "walk");
        update(copy, 40);
        update(loaded, 40);
        assertTrue(copy.isBaked(characterCopy));
        assertFalse(loaded.isBaked(characterLoaded));
        assertNotEquals(new Quaternion(), getArmature(characterLoaded).getJoint(1).getLocalRotation());
        assertTrue(crowd.isBaked(character));
    }

    /**
     * Baked characters need less space, which must not stay full of old poses.
     */
    @Test
    public void testPaletteShrinks() {
        Node model = createModel();
        Node[] characters = new Node[600];
        for (int i = 0; i < characters.length; i++) {
            characters[i] = (Node) CrowdNode.cloneCharacter(model);
        }
        CrowdNode crowd = createCrowd(characters);
        BakedClips clips = BakedClips.bake(model, 60f);
        for (Node character : characters) {
            play(character, "walk");
        }
        update(crowd, 40);
        int before = crowd.getJointPalette().getCapacity();
        for (int i = 1; i < characters.length; i++) {
            crowd.setBakedClips(characters[i], clips);
        }
        update(crowd, 1);
        Matrix4f[] last = readShownPose(crowd, 0, clips);
        update(crowd, 1);
        assertTrue(crowd.getJointPalette().getCapacity() < before / 2);
        InstancedGeometry instances = CrowdNodeTest.findInstances(crowd, 0);
        Matrix4f[] now = readShownPose(crowd, 0, clips);
        assertTrue(getError(last, now) > 0.001f);
        FloatBuffer skins = (FloatBuffer) instances.getGlobalUserInstanceData()[0].getData();
        for (int joint = 0; joint < 3; joint++) {
            assertTrue(last[joint].isSimilar(
                    crowd.getJointPalette().read((int) skins.get(1) + joint, null), 0f), "previous pose");
        }
        assertEquals(0f, getError(now, readShownPose(crowd, 599, clips)), 0.01f);
    }
}
