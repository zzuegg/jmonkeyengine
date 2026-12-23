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
package com.jme3.anim.util;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.MorphTrack;
import com.jme3.anim.PropertyTrack;
import com.jme3.anim.TransformTrack;
import com.jme3.anim.interpolator.KeyframeInterpolation;
import com.jme3.anim.property.LightProperty;
import com.jme3.anim.property.MaterialProperty;
import com.jme3.anim.property.VisibilityProperty;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.system.JmeSystem;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link ClipRetargeter} and {@link KeyframeReducer}.
 */
public class ClipToolsTest {

    private static final Quaternion TWIST = new Quaternion().fromAngles(0.5f, 1f, -2f);

    /**
     * Creates hips, spine, 2 arms with 2 joints each, and hands.
     *
     * @param armDirection where the left arm points at rest
     * @param axes how the axes of all joints are turned, which must not matter
     */
    private static Armature createArmature(String prefix, float size, Vector3f armDirection, Quaternion axes) {
        List<Joint> joints = new ArrayList<>();
        Joint hips = add(joints, prefix + "Hips", null, new Vector3f(0f, size, 0f), axes);
        Joint spine = add(joints, prefix + "Spine", hips, new Vector3f(0f, 1.5f * size, 0f), axes);
        for (int side = 1; side >= -1; side -= 2) {
            String suffix = side > 0 ? "_L" : "_R";
            Vector3f position = new Vector3f(0.2f * side * size, 1.5f * size, 0f);
            Vector3f direction = armDirection.mult(size);
            direction.x *= side;
            Joint upper = add(joints, prefix + "upperArm" + suffix, spine, position, axes);
            Joint lower = add(joints, prefix + "lowerArm" + suffix, upper, position.add(direction), axes);
            add(joints, prefix + "hand" + suffix, lower, position.add(direction.mult(2f)), axes);
        }
        Armature result = new Armature(joints.toArray(new Joint[0]));
        result.saveInitialPose();
        result.saveBindPose();
        return result;
    }

    private static Joint add(List<Joint> joints, String name, Joint parent, Vector3f position, Quaternion axes) {
        Joint joint = new Joint(name);
        Transform transform = new Transform(position, axes);
        if (parent != null) {
            parent.addChild(joint);
            Transform parentTransform = parent.getLocalTransform().clone();
            for (Joint j = parent.getParent(); j != null; j = j.getParent()) {
                parentTransform.combineWithParent(j.getLocalTransform());
            }
            transform.combineWithParent(parentTransform.invert());
        }
        joint.setLocalTransform(transform);
        joints.add(joint);
        return joint;
    }

    private static AnimClip createClip(Armature armature, String prefix) {
        armature.applyInitialPose();
        int numKeys = 31;
        float[] times = new float[numKeys];
        for (int i = 0; i < numKeys; ++i) {
            times[i] = i / 30f;
        }
        List<AnimTrack> tracks = new ArrayList<>();
        for (Joint joint : armature.getJointList()) {
            Vector3f[] translations = new Vector3f[numKeys];
            Quaternion[] rotations = new Quaternion[numKeys];
            for (int i = 0; i < numKeys; ++i) {
                float t = times[i] * FastMath.TWO_PI;
                translations[i] = joint.getLocalTranslation().clone();
                if (joint.getName().equals(prefix + "Hips")) {
                    translations[i].addLocal(times[i], 0.1f * FastMath.sin(t), 0f);
                }
                rotations[i] = joint.getLocalRotation().mult(
                        new Quaternion().fromAngles(0.4f * FastMath.sin(t), 0.3f * times[i], 0.5f - 0.5f * FastMath.cos(t)));
            }
            tracks.add(new TransformTrack(joint, times, translations, rotations, null));
        }
        AnimClip clip = new AnimClip("clip");
        clip.setTracks(tracks.toArray(new AnimTrack[0]));
        clip.addEvent(0.5f, "step");
        return clip;
    }

    private static void pose(Armature armature, AnimClip clip, float time) {
        armature.applyInitialPose();
        for (AnimTrack<?> track : clip.getTracks()) {
            Joint joint = (Joint) ((TransformTrack) track).getTarget();
            Transform transform = joint.getLocalTransform().clone();
            ((TransformTrack) track).getDataAtTime(time, transform);
            joint.setLocalTransform(transform);
        }
        armature.update();
    }

    private static Vector3f position(Armature armature, String name) {
        return armature.getJoint(name).getModelTransform().getTranslation();
    }

    private static void assertClose(Vector3f expected, Vector3f actual, float tolerance) {
        assertEquals(0f, expected.distance(actual), tolerance, () -> expected + " != " + actual);
    }

    @Test
    public void testRetargetToOtherSizeAxesAndRestPose() {
        Armature source = createArmature("mixamorig:", 1f, new Vector3f(0.5f, 0f, 0f), Quaternion.IDENTITY);
        // Rests with its arms down
        Armature target = createArmature("", 2f, new Vector3f(0.1f, -0.489898f, 0f), TWIST);
        AnimClip clip = createClip(source, "mixamorig:");
        ClipRetargeter retargeter = new ClipRetargeter(source, target);
        assertEquals("mixamorig:upperArm_L", retargeter.getMappedName("upperArm_L"));
        AnimClip result = retargeter.retarget(clip);

        assertEquals("clip", result.getName());
        assertEquals(clip.getLength(), result.getLength(), 1e-5);
        assertEquals("step", result.getEventName(0));
        for (float time : new float[]{0f, 0.21f, 0.5f, 0.77f, 1f}) {
            pose(source, clip, time);
            pose(target, result, time);
            for (Joint joint : target.getJointList()) {
                // Everything is twice as large, and otherwise the same.
                Vector3f expected = position(source, "mixamorig:" + joint.getName()).mult(2f);
                assertClose(expected, joint.getModelTransform().getTranslation(), 6e-3f);
            }
        }
    }

    @Test
    public void testRetargetTurnsAround() {
        Quaternion around = new Quaternion().fromAngles(0f, FastMath.PI, 0f);
        Armature source = createArmature("", 1f, new Vector3f(0.5f, 0f, 0f), Quaternion.IDENTITY);
        Armature target = createArmature("", 1f, new Vector3f(0.5f, 0f, 0f), TWIST);
        ClipRetargeter retargeter = new ClipRetargeter(source, target);
        retargeter.setSourceToTarget(around);
        // The left side of the source is on the right of the target.
        for (String name : new String[]{"upperArm", "lowerArm", "hand"}) {
            retargeter.map(name + "_L", name + "_R").map(name + "_R", name + "_L");
        }
        AnimClip clip = createClip(source, "");
        AnimClip result = retargeter.retarget(clip);
        pose(source, clip, 0.3f);
        pose(target, result, 0.3f);
        assertClose(around.mult(position(source, "hand_L")), position(target, "hand_R"), 5e-3f);
        assertClose(around.mult(position(source, "Hips")), position(target, "Hips"), 5e-3f);
    }

    @Test
    public void testUnmappedJointsStayAtRest() {
        Armature source = createArmature("", 1f, new Vector3f(0.5f, 0f, 0f), Quaternion.IDENTITY);
        Armature target = createArmature("", 1f, new Vector3f(0.5f, 0f, 0f), TWIST);
        ClipRetargeter retargeter = new ClipRetargeter(source, target).map(null, "Spine");
        assertNull(retargeter.getMappedName("Spine"));
        AnimClip clip = createClip(source, "");
        AnimClip result = retargeter.retarget(clip);
        assertEquals(target.getJointCount(), result.getTracks().length);
        // Another clip bent the joint before.
        target.getJoint("Spine").setLocalRotation(new Quaternion().fromAngles(1f, 0f, 0f));
        // The arms still turn like those of the source.
        pose(source, clip, 0.4f);
        pose(target, result, 0.4f);
        Vector3f expected = position(source, "lowerArm_L").subtract(position(source, "upperArm_L"));
        assertClose(expected, position(target, "lowerArm_L").subtract(position(target, "upperArm_L")), 3e-3f);

        assertThrows(IllegalArgumentException.class, () -> retargeter.map("tail", "Spine"));
        assertThrows(IllegalArgumentException.class, () -> retargeter.retarget(result));
    }

    @Test
    public void testRootAboveHipsAndTwistJoints() {
        Armature[] armatures = new Armature[2];
        for (int i = 0; i < 2; ++i) {
            float size = i + 1f;
            // The target rests with its arm down.
            Vector3f arm = i == 0 ? new Vector3f(0.5f, 0f, 0f) : new Vector3f(0f, -1f, 0f);
            List<Joint> joints = new ArrayList<>();
            Joint root = add(joints, "Root", null, new Vector3f(), Quaternion.IDENTITY);
            Joint hips = add(joints, "Hips", root, new Vector3f(0f, size, 0f), Quaternion.IDENTITY);
            Vector3f shoulder = new Vector3f(0.2f * size, 1.5f * size, 0f);
            Joint upper = add(joints, "upperarm_l", hips, shoulder, Quaternion.IDENTITY);
            add(joints, "upperarm_twist_l", upper, shoulder.add(arm.mult(0.5f)), Quaternion.IDENTITY);
            Joint lower = add(joints, "lowerarm_l", upper, shoulder.add(arm), Quaternion.IDENTITY);
            Joint hand = add(joints, "hand_l", lower, shoulder.add(arm.mult(2f)), Quaternion.IDENTITY);
            // Nearly at the same position, in another direction
            Vector3f noise = i == 0 ? new Vector3f(1e-6f, 0f, 0f) : new Vector3f(0f, 0f, 1e-6f);
            add(joints, "grip", hand, shoulder.add(arm.mult(2f)).add(noise), Quaternion.IDENTITY);
            // Eyes at another angle must not turn the head.
            Joint head = add(joints, "head", hips, new Vector3f(0f, 2f * size, 0f), Quaternion.IDENTITY);
            add(joints, "eye_l", head, new Vector3f(0.1f, 2f * size, i == 0 ? 0.2f : 0.05f), Quaternion.IDENTITY);
            add(joints, "eye_r", head, new Vector3f(-0.1f, 2f * size, i == 0 ? 0.2f : 0.05f), Quaternion.IDENTITY);
            armatures[i] = new Armature(joints.toArray(new Joint[0]));
            armatures[i].saveInitialPose();
            armatures[i].saveBindPose();
        }
        AnimClip clip = new AnimClip("crouch");
        clip.setTracks(new AnimTrack[]{new TransformTrack(armatures[0].getJoint("Hips"), new float[]{0f, 1f},
            new Vector3f[]{new Vector3f(0f, 1f, 0f), new Vector3f(0.3f, 0.6f, 0f)}, null, null)});
        AnimClip result = new ClipRetargeter(armatures[0], armatures[1]).retarget(clip);
        pose(armatures[1], result, 1f);
        assertClose(new Vector3f(0.6f, 1.2f, 0f), position(armatures[1], "Hips"), 2e-3f);
        assertClose(new Vector3f(3f, 2.2f, 0f), position(armatures[1], "hand_l"), 4e-3f);
        assertClose(Vector3f.UNIT_Z, armatures[1].getJoint("head").getModelTransform().getRotation()
                .mult(Vector3f.UNIT_Z), 1e-3f);
        Quaternion handRotation = armatures[1].getJoint("hand_l").getModelTransform().getRotation();
        assertClose(Vector3f.UNIT_X, handRotation.mult(Vector3f.UNIT_Y.negate()), 1e-2f);
    }

    @Test
    public void testNamesOfOtherLanguagesAndNumbers() {
        Armature[] armatures = new Armature[2];
        for (int i = 0; i < 2; ++i) {
            List<Joint> joints = new ArrayList<>();
            for (String name : new String[]{"\u8170", "\u982d", "Bone.1.1", "Bone.11", "...", null}) {
                add(joints, name, null, new Vector3f(), Quaternion.IDENTITY);
            }
            armatures[i] = new Armature(joints.toArray(new Joint[0]));
        }
        ClipRetargeter retargeter = new ClipRetargeter(armatures[0], armatures[1]);
        for (String name : new String[]{"\u8170", "\u982d", "Bone.1.1", "Bone.11"}) {
            assertEquals(name, retargeter.getMappedName(name));
        }
        assertNull(retargeter.getMappedName("..."));
    }

    @Test
    public void testBindPoseAndUpAxis() {
        Armature source = createArmature("", 1f, new Vector3f(0.5f, 0f, 0f), Quaternion.IDENTITY);
        Armature target = createArmature("", 1f, new Vector3f(0.5f, 0f, 0f), TWIST);
        AnimClip clip = createClip(source, "");
        // Saved in the middle of a movement
        pose(source, clip, 0.4f);
        source.saveInitialPose();
        ClipRetargeter retargeter = new ClipRetargeter(source, target);
        retargeter.setUsingBindPose(true);
        AnimClip result = retargeter.retarget(clip);
        pose(source, clip, 0.7f);
        pose(target, result, 0.7f);
        assertClose(position(source, "hand_L"), position(target, "hand_L"), 5e-3f);

        // Z is up, and the characters differ a lot in Y.
        Armature[] armatures = new Armature[2];
        for (int i = 0; i < 2; ++i) {
            List<Joint> joints = new ArrayList<>();
            Joint hips = add(joints, "hips", null, new Vector3f(0f, i == 0 ? 0.002f : 0.05f, 1f), Quaternion.IDENTITY);
            add(joints, "head", hips, new Vector3f(0f, i == 0 ? 0.3f : 0.4f, 2f), Quaternion.IDENTITY);
            armatures[i] = new Armature(joints.toArray(new Joint[0]));
            armatures[i].saveInitialPose();
        }
        AnimClip walk = new AnimClip("walk");
        walk.setTracks(new AnimTrack[]{new TransformTrack(armatures[0].getJoint("hips"), new float[]{0f, 1f},
            new Vector3f[]{new Vector3f(0f, 0.002f, 1f), new Vector3f(1f, 0.002f, 1f)}, null, null)});
        retargeter = new ClipRetargeter(armatures[0], armatures[1]);
        retargeter.setUp(Vector3f.UNIT_Z);
        pose(armatures[1], retargeter.retarget(walk), 1f);
        assertEquals(1f, position(armatures[1], "hips").x, 1e-3f);
    }

    @Test
    public void testReducerIncludesScaleAndDistance() {
        List<Joint> joints = new ArrayList<>();
        Joint root = add(joints, "root", null, new Vector3f(), Quaternion.IDENTITY);
        root.setLocalScale(new Vector3f(100f, 100f, 100f));
        Joint child = new Joint("child");
        root.addChild(child);
        joints.add(child);
        Armature armature = new Armature(joints.toArray(new Joint[0]));
        armature.saveInitialPose();
        int numKeys = 21;
        float[] times = new float[numKeys];
        Vector3f[] translations = new Vector3f[numKeys];
        Quaternion[] rotations = new Quaternion[numKeys];
        for (int i = 0; i < numKeys; ++i) {
            times[i] = i / 20f;
            translations[i] = new Vector3f(0.2f, 0.001f * FastMath.sin(6f * times[i]), 0f);
            rotations[i] = new Quaternion().fromAngles(0f, 0.01f * FastMath.sin(6f * times[i]), 0f);
        }
        AnimTrack[] original = {new TransformTrack(root, times, null, rotations, null),
            new TransformTrack(child, times, translations, null, null)};
        AnimClip clip = new AnimClip("clip");
        clip.setTracks(original);
        Vector3f[] expected = new Vector3f[numKeys];
        for (int i = 0; i < numKeys; ++i) {
            pose(armature, clip, times[i]);
            expected[i] = position(armature, "child").clone();
        }
        KeyframeReducer reducer = new KeyframeReducer();
        reducer.setTolerance(0.02f);
        assertTrue(reducer.reduce(clip) > 0);
        for (int i = 0; i < numKeys; ++i) {
            pose(armature, clip, times[i]);
            assertClose(expected[i], position(armature, "child"), 0.021f);
        }
    }

    @Test
    public void testReducerKeepsToleranceAndLength() {
        Armature armature = createArmature("", 1f, new Vector3f(0.5f, 0f, 0f), TWIST);
        AnimClip original = createClip(armature, "");
        for (float tolerance : new float[]{0.05f, 0.005f, 0.0005f}) {
            AnimClip reduced = createClip(armature, "");
            KeyframeReducer reducer = new KeyframeReducer();
            reducer.setTolerance(tolerance);
            int removed = reducer.reduce(reduced);
            assertTrue(removed > 0 || tolerance < 0.001f, "removed " + removed);
            assertEquals(original.getLength(), reduced.getLength(), 0.0);
            for (int i = 0; i <= 100; ++i) {
                pose(armature, original, i / 100f);
                Vector3f left = position(armature, "hand_L").clone();
                Vector3f right = position(armature, "hand_R").clone();
                pose(armature, reduced, i / 100f);
                assertClose(left, position(armature, "hand_L"), tolerance * 1.05f);
                assertClose(right, position(armature, "hand_R"), tolerance * 1.05f);
            }
        }
    }

    @Test
    public void testReducerKeepsJumpsAndOtherInterpolations() {
        Joint joint = new Joint("joint");
        float[] times = {0f, 1f, 2f, 2f, 3f, 4f};
        Vector3f zero = new Vector3f();
        Vector3f one = new Vector3f(1f, 0f, 0f);
        Vector3f[] jump = {zero, zero, zero, one, one, one};
        TransformTrack track = new TransformTrack(joint, times, jump, null, null);
        TransformTrack step = new TransformTrack(joint, times, jump, null, null);
        step.setTranslationInterpolation(KeyframeInterpolation.Step);
        float[] weights = {0f, 1f, 0.25f, 0.5f, 0.5f, 0f, 0.5f, 0f, 0.5f, 0f, 0.5f, 0f};
        MorphTrack morph = new MorphTrack(new Geometry(), new float[]{0f, 1f, 2f, 3f, 4f, 5f}, weights, 2);
        AnimClip clip = new AnimClip("clip");
        clip.setTracks(new AnimTrack[]{track, step, morph});

        assertEquals(2 + 3, new KeyframeReducer().reduce(clip));
        assertArrayEquals(new float[]{0f, 2f, 2f, 4f}, track.getTimes());
        assertEquals(6, step.getTimes().length);
        assertArrayEquals(new float[]{0f, 2f, 5f}, morph.getTimes());
        assertArrayEquals(new float[]{0f, 1f, 0.5f, 0f, 0.5f, 0f}, morph.getWeights());
        assertEquals(0, new KeyframeReducer().reduce(clip), Arrays.toString(track.getTimes()));
    }

    @Test
    public void testReduceProperties() {
        PropertyTrack color = new PropertyTrack(new LightProperty(new PointLight(), LightProperty.Type.Color),
                new float[]{0f, 1f, 2f, 3f},
                new float[]{0f, 0f, 0f, 50.1f, 0f, 10f, 100f, 0f, 20f, 100f, 40f, 20f});
        PropertyTrack constant = new PropertyTrack(new LightProperty(new PointLight(), LightProperty.Type.Range),
                new float[]{0f, 1f, 2f}, new float[]{7f, 7f, 7f});
        PropertyTrack visible = new PropertyTrack(new VisibilityProperty(new Geometry()),
                new float[]{0f, 1f, 2f}, new float[]{1f, 1f, 1f});
        // A small change of alpha next to very bright colors.
        Material material = new Material(JmeSystem.newAssetManager(
                ClipToolsTest.class.getResource("/com/jme3/asset/Desktop.cfg")), "Common/MatDefs/Misc/Unshaded.j3md");
        PropertyTrack alpha = new PropertyTrack(new MaterialProperty("Color", 4, material),
                new float[]{0f, 1f, 2f}, new float[]{0f, 0f, 0f, 1f, 50f, 50f, 50f, 0.95f, 100f, 100f, 100f, 1f});
        AnimClip clip = new AnimClip("clip");
        clip.setTracks(new AnimTrack[]{color, constant, visible, alpha});

        assertEquals(1 + 1 + 1, new KeyframeReducer().reduce(clip));
        assertArrayEquals(new float[]{0f, 2f, 3f}, color.getTimes());
        assertArrayEquals(new float[]{0f, 0f, 0f, 100f, 0f, 20f, 100f, 40f, 20f}, color.getValues());
        assertArrayEquals(new float[]{0f, 2f}, constant.getTimes());
        assertEquals(2, visible.getTimes().length);
        assertEquals(3, alpha.getTimes().length);
    }
}
