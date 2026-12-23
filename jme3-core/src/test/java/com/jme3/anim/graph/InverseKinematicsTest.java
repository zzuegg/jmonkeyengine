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
package com.jme3.anim.graph;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.TransformTrack;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies inverse kinematics with a small character: 2 legs, a head on a neck,
 * and a tail with 5 joints. Its knees are slightly bent forward.
 */
public class InverseKinematicsTest {

    private final List<Joint> joints = new ArrayList<>();
    private Node model;

    @BeforeEach
    public void createModel() {
        model = createCharacter();
    }

    private Node createCharacter() {
        joints.clear();
        Joint hips = joint("hips", null, 0f, 1f, 0f);
        for (String side : new String[]{"L", "R"}) {
            Joint thigh = joint("thigh" + side, hips, side.equals("L") ? 0.1f : -0.1f, 0f, 0f);
            Joint shin = joint("shin" + side, thigh, 0f, -0.45f, 0.05f);
            Joint foot = joint("foot" + side, shin, 0f, -0.45f, -0.05f);
            joint("toes" + side, foot, 0f, -0.1f, 0.1f);
        }
        Joint neck = joint("neck", hips, 0f, 0.5f, 0f);
        // The axes of the head differ from those of the model.
        joint("head", neck, 0f, 0.2f, 0f).setLocalRotation(new Quaternion().fromAngles(0.4f, 1f, 2f));
        Joint tail = joint("tail0", hips, 0f, 0f, -0.1f);
        for (int i = 1; i < 5; ++i) {
            tail = joint("tail" + i, tail, 0f, 0f, -0.2f);
        }
        Armature armature = new Armature(joints.toArray(new Joint[0]));
        armature.saveInitialPose();
        armature.saveBindPose();
        Node result = new Node("model");
        result.addControl(new AnimComposer());
        result.addControl(new SkinningControl(armature));
        return result;
    }

    private Joint joint(String name, Joint parent, float x, float y, float z) {
        Joint result = new Joint(name);
        result.setLocalTranslation(new Vector3f(x, y, z));
        if (parent != null) {
            parent.addChild(result);
        }
        joints.add(result);
        return result;
    }

    private static Transform world(Node model, String name) {
        Armature armature = model.getControl(SkinningControl.class).getArmature();
        armature.update();
        Transform result = armature.getJoint(name).getModelTransform().clone();
        return result.combineWithParent(model.getWorldTransform());
    }

    private Vector3f position(String name) {
        return world(model, name).getTranslation();
    }

    private AnimationGraphControl play(IkNode node) {
        node.setFadeTime(0f);
        AnimationGraphControl result = new AnimationGraphControl(node);
        model.addControlAt(0, result);
        return result;
    }

    private void placeModel() {
        model.setLocalTranslation(5f, 2f, -3f);
        model.setLocalRotation(new Quaternion().fromAngles(0f, 2f, 0f));
        model.setLocalScale(1.5f);
    }

    private static void assertClose(Vector3f expected, Vector3f actual, float tolerance) {
        assertEquals(0f, expected.distance(actual), tolerance, () -> expected + " != " + actual);
    }

    private static PoseNode rest() {
        return new RestNode();
    }

    @Test
    public void testLimbReachesTargetsWithoutStretching() {
        placeModel();
        LimbIkNode node = new LimbIkNode(rest(), "footL");
        play(node);
        Random random = new Random(1);
        for (int i = 0; i < 200; ++i) {
            Vector3f thigh = position("thighL");
            Vector3f direction = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f,
                    random.nextFloat() - 0.5f).normalizeLocal();
            Vector3f target = thigh.add(direction.mult(1.5f * (0.1f + 0.75f * random.nextFloat())));
            Quaternion rotation = new Quaternion().fromAngles(random.nextFloat(), random.nextFloat(), 1f);
            node.setTarget(target);
            node.setTargetRotation(rotation);
            model.updateLogicalState(0.1f);

            assertClose(target, position("footL"), 2e-3f);
            assertClose(rotation.mult(Vector3f.UNIT_X),
                    world(model, "footL").getRotation().mult(Vector3f.UNIT_X), 1e-3f);
            assertEquals(1.5f * FastMath.sqrt(0.205f), position("shinL").distance(thigh), 1e-3f);
        }
        // The other leg stays.
        assertClose(new Vector3f(-0.1f, 0.1f, 0f), model.worldToLocal(position("footR"), null), 1e-4f);
    }

    @Test
    public void testLimbDoesNotSnapWhenTargetMovesOutOfReach() {
        LimbIkNode node = new LimbIkNode(rest(), "footL");
        play(node);
        Vector3f previousKnee = null;
        for (int i = 0; i < 100; ++i) {
            node.setTarget(new Vector3f(0.1f, 1f - 0.8f - 0.002f * i, 0f));
            model.updateLogicalState(0.02f);
            Vector3f knee = position("shinL");
            if (previousKnee != null) {
                assertTrue(knee.distance(previousKnee) < 0.012f, "step " + i);
            }
            assertTrue(knee.z > -1e-3f, "bends forward");
            previousKnee = knee;
        }
    }

    @Test
    public void testLimbBendsTowardPole() {
        LimbIkNode node = new LimbIkNode(rest(), "footL");
        play(node);
        node.setTarget(new Vector3f(0.1f, 0.4f, 0f));
        for (Vector3f side : new Vector3f[]{Vector3f.UNIT_X, Vector3f.UNIT_Z.negate(), Vector3f.UNIT_Z}) {
            node.setPole(new Vector3f(0.1f, 0.7f, 0f).addLocal(side.mult(3f)));
            model.updateLogicalState(0.1f);
            Vector3f knee = position("shinL").subtractLocal(0.1f, 0.7f, 0f);
            assertTrue(knee.normalizeLocal().dot(side) > 0.99f, side + " " + knee);
            assertClose(new Vector3f(0.1f, 0.4f, 0f), position("footL"), 1e-3f);
        }
    }

    @Test
    public void testWeightFadesInAndOut() {
        LimbIkNode node = new LimbIkNode(rest(), "footL");
        play(node);
        node.setFadeTime(0.5f);
        model.updateLogicalState(0.1f);
        Vector3f start = position("footL");
        Vector3f target = new Vector3f(0.1f, 0.5f, 0.2f);
        node.setTarget(target);
        model.updateLogicalState(0.25f);
        assertClose(start.add(target).multLocal(0.5f), position("footL"), 1e-3f);
        model.updateLogicalState(0.25f);
        assertClose(target, position("footL"), 1e-3f);
        node.setTarget(null);
        model.updateLogicalState(0.25f);
        assertClose(start.add(target).multLocal(0.5f), position("footL"), 1e-3f);
        model.updateLogicalState(0.25f);
        assertClose(start, position("footL"), 1e-4f);
    }

    private Vector3f lookDirection() {
        Quaternion rest = new Quaternion().fromAngles(0.4f, 1f, 2f);
        return world(model, "head").getRotation().mult(rest.inverse()).mult(Vector3f.UNIT_Z);
    }

    @Test
    public void testHeadLooksAtTarget() {
        placeModel();
        LookAtNode node = new LookAtNode(rest(), "head").addHelper("neck", 0.5f);
        node.setSmoothingTime(0f);
        play(node);
        Vector3f target = model.localToWorld(new Vector3f(2f, 2.5f, 3f), null);
        node.setTarget(target);
        model.updateLogicalState(0.1f);
        // Turning the neck moves the head a little.
        assertTrue(target.subtract(position("head")).normalizeLocal().dot(lookDirection()) > 0.995f);

        // Behind the back
        node.setTarget(model.localToWorld(new Vector3f(1f, 1.7f, -3f), null));
        model.updateLogicalState(0.1f);
        Vector3f forward = model.getWorldRotation().mult(Vector3f.UNIT_Z);
        assertEquals(80f, lookDirection().angleBetween(forward) * FastMath.RAD_TO_DEG, 0.5f);
    }

    @Test
    public void testHeadFollowsIndependentlyOfFrameRate() {
        float[] angles = new float[2];
        for (int i = 0; i < 2; ++i) {
            model = createCharacter();
            LookAtNode node = new LookAtNode(rest(), "head");
            play(node);
            node.setTarget(new Vector3f(0f, 1.7f, 5f));
            model.updateLogicalState(0.1f);
            node.setTarget(new Vector3f(5f, 1.7f, 5f));
            int steps = i == 0 ? 4 : 40;
            for (int step = 0; step < steps; ++step) {
                model.updateLogicalState(0.2f / steps);
            }
            angles[i] = lookDirection().angleBetween(Vector3f.UNIT_Z) * FastMath.RAD_TO_DEG;
        }
        assertTrue(angles[0] > 30f && angles[0] < 44f, "" + angles[0]);
        assertEquals(angles[0], angles[1], 0.5f);
    }

    /**
     * A step on the left side, and a slope or lower ground on the right.
     */
    private static GroundProbe ground(float left, float right, Vector3f normal) {
        return (from, maxDistance, storePoint, storeNormal) -> {
            storePoint.set(from.x, from.x > 0f ? left : right, from.z);
            storeNormal.set(normal);
            return true;
        };
    }

    @Test
    public void testFeetStandOnSteps() {
        FootPlacementNode node = new FootPlacementNode(rest(), "hips", "footL", "footR");
        AnimationGraphControl control = play(node);
        model.updateLogicalState(0.1f);
        assertClose(new Vector3f(0.1f, 0.1f, 0f), position("footL"), 1e-4f);
        assertTrue(control.canUpdateInParallel());

        node.setGroundProbe(ground(0.1f, -0.2f, Vector3f.UNIT_Y));
        assertFalse(control.canUpdateInParallel());
        model.updateLogicalState(0.1f);
        assertEquals(-0.2f, node.getHipsOffset(), 1e-5f);
        assertClose(new Vector3f(0f, 0.8f, 0f), position("hips"), 1e-4f);
        assertClose(new Vector3f(0.1f, 0.2f, 0f), position("footL"), 1e-3f);
        assertClose(new Vector3f(-0.1f, -0.1f, 0f), position("footR"), 1e-3f);
        assertTrue(position("shinL").z > 0.1f, "bends forward");
    }

    @Test
    public void testFeetLieOnSlope() {
        placeModel();
        FootPlacementNode node = new FootPlacementNode(rest(), "hips", "footL", "footR");
        play(node);
        Vector3f normal = new Vector3f(0.3f, 1f, 0.1f).normalizeLocal();
        node.setGroundProbe((from, maxDistance, storePoint, storeNormal) -> {
            float height = 2f - (normal.x * (from.x - 5f) + normal.z * (from.z + 3f)) / normal.y;
            storePoint.set(from.x, height, from.z);
            storeNormal.set(normal);
            return true;
        });
        model.updateLogicalState(0.1f);
        assertClose(normal, world(model, "footL").getRotation().mult(Vector3f.UNIT_Y), 1e-3f);

        node.setMaxFootAngle(0.1f);
        for (int i = 0; i < 50; ++i) {
            model.updateLogicalState(0.1f);
        }
        assertEquals(0.1f, world(model, "footL").getRotation().mult(Vector3f.UNIT_Y)
                .angleBetween(Vector3f.UNIT_Y), 2e-3f);
    }

    @Test
    public void testFootRisesBeforeItCutsIntoStep() {
        FootPlacementNode node = new FootPlacementNode(rest(), "hips", "footL", "footR");
        play(node);
        node.setGroundProbe((from, maxDistance, storePoint, storeNormal) -> {
            storePoint.set(from.x, from.x > 0f && from.z > 0.05f ? 0.15f : 0f, from.z);
            storeNormal.set(Vector3f.UNIT_Y);
            return true;
        });
        model.updateLogicalState(0.1f);
        assertClose(new Vector3f(0.1f, 0.25f, 0f), position("footL"), 1e-3f);
        assertClose(new Vector3f(-0.1f, 0.1f, 0f), position("footR"), 1e-3f);
    }

    @Test
    public void testSceneGroundProbe() {
        Geometry box = new Geometry("box", new Box(1f, 0.5f, 1f));
        box.setMaterial(new Material());
        box.setLocalTranslation(0f, 1f, 0f);
        Node ground = new Node("ground");
        ground.attachChild(box);
        ground.updateGeometricState();
        SceneGroundProbe probe = new SceneGroundProbe(ground);
        Vector3f point = new Vector3f();
        Vector3f normal = new Vector3f();
        assertTrue(probe.findGround(new Vector3f(0.3f, 2f, 0.4f), 1f, point, normal));
        assertClose(new Vector3f(0.3f, 1.5f, 0.4f), point, 1e-4f);
        assertClose(Vector3f.UNIT_Y, normal, 1e-4f);
        assertFalse(probe.findGround(new Vector3f(0.3f, 2f, 0.4f), 0.4f, point, normal));
        // inside of the box: its bottom isn't ground
        assertFalse(probe.findGround(new Vector3f(0.3f, 1f, 0.4f), 1f, point, normal));
        assertFalse(probe.findGround(new Vector3f(3f, 2f, 0.4f), 10f, point, normal));
    }

    @Test
    public void testChainReachesTarget() {
        placeModel();
        ChainIkNode node = new ChainIkNode(rest(), "tail0", "tail4");
        node.setIterations(50);
        play(node);
        Vector3f[] targets = {
            new Vector3f(0.3f, 1.3f, -0.4f),
            new Vector3f(0f, 1f, -0.4f), // straight toward the root
            new Vector3f(-0.2f, 0.5f, 0.1f)};
        for (Vector3f target : targets) {
            Vector3f worldTarget = model.localToWorld(target, null);
            node.setTarget(worldTarget);
            model.updateLogicalState(0.1f);
            assertClose(worldTarget, position("tail4"), 5e-3f);
            for (int i = 1; i < 5; ++i) {
                assertEquals(0.3f, position("tail" + i).distance(position("tail" + (i - 1))), 1e-3f);
            }
        }
        // Out of reach: stretched toward the target
        node.setTarget(model.localToWorld(new Vector3f(3f, 1f, -0.1f), null));
        model.updateLogicalState(0.1f);
        assertClose(new Vector3f(0.8f, 1f, -0.1f), model.worldToLocal(position("tail4"), null), 0.01f);
    }

    @Test
    public void testChainNeedsConnectedJoints() {
        play(new ChainIkNode(rest(), "tail0", "head"));
        assertThrows(IllegalArgumentException.class, () -> model.updateLogicalState(0.1f));
    }

    @Test
    public void testPoleAndRotationFade() {
        LimbIkNode node = new LimbIkNode(rest(), "footL");
        play(node);
        node.setFadeTime(1f);
        model.updateLogicalState(0.1f);
        Vector3f knee = position("shinL");
        node.setTarget(new Vector3f(0.1f, 0.12f, 0f));
        node.setPole(new Vector3f(3f, 0.5f, 0f));
        node.setTargetRotation(new Quaternion().fromAngles(0f, 0f, 1.5f));
        model.updateLogicalState(0.05f);
        assertClose(knee, position("shinL"), 0.01f);
        model.updateLogicalState(1f);
        knee = position("shinL");
        Vector3f axis = world(model, "footL").getRotation().mult(Vector3f.UNIT_X);
        assertTrue(knee.x > 0.15f, "" + knee);

        node.setTarget(null);
        node.setPole(null);
        node.setTargetRotation(null);
        model.updateLogicalState(0.05f);
        assertClose(knee, position("shinL"), 0.01f);
        assertClose(axis, world(model, "footL").getRotation().mult(Vector3f.UNIT_X), 0.03f);
    }

    @Test
    public void testRootMotionIsIncluded() {
        Joint hips = joints.get(0);
        AnimClip clip = new AnimClip("walk");
        clip.setTracks(new AnimTrack[]{new TransformTrack(hips, new float[]{0f, 1f},
            new Vector3f[]{new Vector3f(0f, 1f, 0f), new Vector3f(0f, 1f, 1f)}, null, null)});
        model.getControl(AnimComposer.class).addAnimClip(clip);
        placeModel();
        LimbIkNode node = new LimbIkNode(new ClipNode("walk"), "footL");
        AnimationGraphControl control = play(node);
        control.setRootMotion("hips", false);
        Vector3f target = model.localToWorld(new Vector3f(0.1f, 0.3f, 0.3f), null);
        node.setTarget(target);
        for (int i = 0; i < 4; ++i) {
            model.updateLogicalState(0.1f);
            assertClose(target, position("footL"), 1e-3f);
        }
        assertTrue(model.getLocalTranslation().distance(new Vector3f(5f, 2f, -3f)) > 0.4f);
    }

    @Test
    public void testLookAtSurvivesScaleOfZero() {
        LookAtNode node = new LookAtNode(rest(), "head");
        play(node);
        node.setTarget(new Vector3f(1f, 1.7f, 5f));
        model.setLocalScale(0f);
        model.updateLogicalState(0.1f);
        model.setLocalScale(1f);
        model.updateLogicalState(0.1f);
        assertTrue(lookDirection().x > 0.1f);
    }

    @Test
    public void testFeetStayWhenCharacterStepsUp() {
        FootPlacementNode node = new FootPlacementNode(rest(), "hips", "footL", "footR");
        play(node);
        node.setGroundProbe(ground(0.2f, 0f, Vector3f.UNIT_Y));
        model.updateLogicalState(0.1f);
        Vector3f hips = position("hips");
        model.setLocalTranslation(0f, 0.2f, 0f);
        model.updateLogicalState(0.01f);
        assertClose(new Vector3f(0.1f, 0.3f, 0f), position("footL"), 2e-3f);
        assertClose(new Vector3f(-0.1f, 0.1f, 0f), position("footR"), 2e-3f);
        assertClose(hips, position("hips"), 1e-3f);

        // An elevator carries the feet along.
        model.setLocalTranslation(0f, 0.5f, 0f);
        node.setGroundProbe(ground(0.5f, 0.3f, Vector3f.UNIT_Y));
        model.updateLogicalState(0.01f);
        assertClose(new Vector3f(-0.1f, 0.4f, 0f), position("footR"), 2e-3f);
        assertThrows(IllegalArgumentException.class, () -> node.setMaxStep(0f));
    }

    @Test
    public void testStraightChainStaysStraight() {
        ChainIkNode node = new ChainIkNode(rest(), "tail0", "tail4");
        play(node);
        node.setTarget(new Vector3f(0f, 1f, -0.9f));
        model.updateLogicalState(0.1f);
        assertClose(new Vector3f(0f, 1f, -0.5f), position("tail2"), 1e-4f);
        node.setTarget(new Vector3f(0f, 1f, -2f));
        model.updateLogicalState(0.1f);
        assertClose(new Vector3f(0f, 1f, -0.5f), position("tail2"), 1e-4f);
    }

    @Test
    public void testUnknownNodesDoNotRunInParallel() {
        AnimationGraphControl control = play(new LookAtNode(rest(), "head"));
        assertFalse(control.canUpdateInParallel(), "not bound yet");
        model.updateLogicalState(0.1f);
        assertTrue(control.canUpdateInParallel());
        control.addListener((c, clip, event, weight) -> { });
        assertFalse(control.canUpdateInParallel());

        model = createCharacter();
        control = play(new LookAtNode(rest(), "head") {
        });
        model.updateLogicalState(0.1f);
        assertFalse(control.canUpdateInParallel());
    }

    private static void run(Node model, float seconds, int fps, float speed) {
        for (int i = 0; i < Math.round(seconds * fps); ++i) {
            model.move(speed / fps, 0f, 0f);
            model.updateLogicalState(1f / fps);
        }
    }

    @Test
    public void testSpringTrailsAndSettles() {
        model.setLocalScale(1.5f);
        SpringNode node = new SpringNode(rest(), "tail0");
        node.setDrag(0f);
        play(node);
        model.updateLogicalState(0.02f);
        Vector3f atRest = model.worldToLocal(position("tail4"), null);
        run(model, 0.1f, 50, 3f);
        Vector3f moving = model.worldToLocal(position("tail4"), null);
        assertTrue(moving.x < atRest.x - 0.05f, "trails behind: " + moving);
        run(model, 6f, 50, 3f);
        assertClose(atRest, model.worldToLocal(position("tail4"), null), 0.01f);
        run(model, 0.15f, 50, 0f);
        assertTrue(model.worldToLocal(position("tail4"), null).x > atRest.x + 0.05f, "swings forward");
        for (int i = 1; i < 5; ++i) {
            assertEquals(0.3f, position("tail" + i).distance(position("tail" + (i - 1))), 1e-3f);
        }
        run(model, 6f, 50, 0f);
        assertClose(atRest, model.worldToLocal(position("tail4"), null), 1e-3f);
    }

    @Test
    public void testSpringDoesNotDependOnFrameRate() {
        Vector3f[] ends = new Vector3f[4];
        int[] rates = {240, 60, 30, 10};
        for (int i = 0; i < rates.length; ++i) {
            model = createCharacter();
            play(new SpringNode(rest(), "tail0"));
            model.updateLogicalState(0.01f);
            run(model, 0.4f, rates[i], 2f);
            ends[i] = model.worldToLocal(position("tail4"), null);
        }
        assertClose(ends[0], ends[1], 0.03f);
        assertClose(ends[1], ends[2], 1e-3f);
        assertClose(ends[1], ends[3], 1e-3f);
    }

    @Test
    public void testSpringAccelerationLimitAndTeleport() {
        SpringNode node = new SpringNode(rest(), "tail0");
        node.setMaxAngle(0.2f);
        play(node);
        Vector3f atRest = new Vector3f(0f, 1f, -0.9f);
        model.updateLogicalState(0.02f);
        model.move(100f, 0f, 0f);
        model.updateLogicalState(0.02f);
        assertClose(atRest, model.worldToLocal(position("tail4"), null), 1e-4f);

        node.setAcceleration(new Vector3f(0f, -1000f, 0f));
        run(model, 3f, 50, 0f);
        Vector3f hanging = position("tail1").subtractLocal(position("tail0"));
        assertEquals(0.2f, hanging.normalizeLocal().angleBetween(Vector3f.UNIT_Z.negate()), 0.01f);

        node.setMaxAngle(FastMath.PI);
        node.setAcceleration(new Vector3f(0f, -20f, 0f));
        run(model, 3f, 50, 0f);
        assertTrue(position("tail4").y < 0.8f);
        // Paused
        Vector3f before = position("tail4");
        model.updateLogicalState(0f);
        assertClose(before, position("tail4"), 1e-3f);
    }

    @Test
    public void testSpringIgnoresAnimationSpeed() {
        Vector3f[] ends = new Vector3f[3];
        float[] speeds = {1f, 0.1f, 20f};
        for (int i = 0; i < speeds.length; ++i) {
            model = createCharacter();
            play(new SpringNode(rest(), "tail0")).setSpeed(speeds[i]);
            model.updateLogicalState(0.01f);
            run(model, 0.3f, 30, 2f);
            ends[i] = model.worldToLocal(position("tail4"), null);
        }
        assertClose(ends[0], ends[1], 1e-4f);
        assertClose(ends[0], ends[2], 1e-4f);
        assertTrue(ends[0].x < -0.01f);
    }

    @Test
    public void testSpringRestartsAfterLongPause() {
        SpringNode node = new SpringNode(rest(), "tail0");
        node.setAcceleration(new Vector3f(0f, -50f, 0f));
        play(node);
        model.updateLogicalState(0.02f);
        run(model, 1f, 50, 0f);
        assertTrue(position("tail4").y < 0.95f);
        model.updateLogicalState(1000f);
        assertClose(new Vector3f(0f, 1f, -0.9f), position("tail4"), 1e-3f);
    }

    @Test
    public void testMovingColliderDoesNotPushSpring() {
        // The collider is close to the tail, on the side it moves away from.
        SpringNode node = new SpringNode(rest(), "tail0");
        node.setDrag(0f);
        node.setDamping(1f);
        play(node);
        model.updateLogicalState(0.02f);
        assertThrows(IllegalArgumentException.class,
                () -> node.addCollider("missing", Vector3f.ZERO, Vector3f.ZERO, 0.1f));
        node.addCollider("neck", new Vector3f(-0.12f, -0.5f, -0.5f), new Vector3f(-0.12f, -0.5f, -0.5f), 0.1f);
        run(model, 0.5f, 30, 6f);
        run(model, 3f, 30, 6f);
        assertClose(new Vector3f(0f, 1f, -0.9f), model.worldToLocal(position("tail4"), null), 1e-2f);
    }

    @Test
    public void testSpringStaysOutOfCollider() {
        SpringNode node = new SpringNode(rest(), "tail0");
        node.setAcceleration(new Vector3f(0f, -60f, 0f));
        node.setRadius(0.02f);
        node.addCollider("hips", new Vector3f(-1f, -0.2f, -0.5f), new Vector3f(1f, -0.2f, -0.5f), 0.15f);
        play(node);
        for (int i = 0; i < 100; ++i) {
            model.updateLogicalState(0.02f);
            for (int j = 1; j < 5; ++j) {
                Vector3f p = position("tail" + j);
                p.x = 0f;
                assertTrue(p.distance(new Vector3f(0f, 0.8f, -0.5f)) > 0.165f, i + " " + j + " " + p);
            }
        }
        Node loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(true), model);
        Node copy = (Node) model.clone();
        for (int i = 0; i < 100; ++i) {
            loaded.updateLogicalState(0.02f);
            copy.updateLogicalState(0.02f);
        }
        assertClose(position("tail4"), world(loaded, "tail4").getTranslation(), 0.01f);
        assertClose(position("tail4"), world(copy, "tail4").getTranslation(), 0.01f);
    }

    @Test
    public void testCloneAndSave() {
        LimbIkNode limb = new LimbIkNode(rest(), "footL");
        limb.setFadeTime(0f);
        LookAtNode look = new LookAtNode(limb, "head").addHelper("neck", 0.5f);
        FootPlacementNode feet = new FootPlacementNode(look, "hips", "footL", "footR");
        ChainIkNode chain = new ChainIkNode(feet, "tail0", "tail4");
        play(chain);
        model.updateLogicalState(0.1f);

        Node copy = (Node) model.clone();
        limb.setTarget(new Vector3f(0.1f, 0.5f, 0.2f));
        model.updateLogicalState(0.1f);
        copy.updateLogicalState(0.1f);
        assertClose(new Vector3f(0.1f, 0.5f, 0.2f), position("footL"), 1e-3f);
        assertClose(new Vector3f(0.1f, 0.1f, 0f), world(copy, "footL").getTranslation(), 1e-3f);

        Node loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(true), model);
        ChainIkNode loadedChain = (ChainIkNode) loaded.getControl(AnimationGraphControl.class).getRoot();
        LookAtNode loadedLook = (LookAtNode) ((FootPlacementNode) loadedChain.getInput()).getInput();
        ((LimbIkNode) loadedLook.getInput()).setTarget(new Vector3f(0.1f, 0.6f, 0.2f));
        loaded.updateLogicalState(0.1f);
        assertClose(new Vector3f(0.1f, 0.6f, 0.2f), world(loaded, "footL").getTranslation(), 1e-3f);
    }

    /**
     * Keeps the model at rest.
     */
    public static class RestNode extends PoseNode {

        @Override
        protected void bind(AnimationContext context) {
        }

        @Override
        protected void collectClips(java.util.Set<String> store) {
        }

        @Override
        protected void reset() {
        }

        @Override
        protected void update(AnimationContext context, float tpf, float weight) {
        }

        @Override
        protected void evaluate(AnimationContext context, Pose store) {
            store.setToRest();
        }

        @Override
        protected boolean canUpdateInParallel() {
            return true;
        }

        @Override
        protected float getDuration() {
            return 0f;
        }

        @Override
        protected float getProgress() {
            return 0f;
        }
    }
}
