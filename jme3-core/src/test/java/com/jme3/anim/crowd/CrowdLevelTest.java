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
import com.jme3.anim.SkinningControl;
import com.jme3.bounding.BoundingBox;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

import static com.jme3.anim.crowd.BakedClipsTest.createCrowd;
import static com.jme3.anim.crowd.BakedClipsTest.createModel;
import static com.jme3.anim.crowd.BakedClipsTest.getArmature;
import static com.jme3.anim.crowd.BakedClipsTest.getError;
import static com.jme3.anim.crowd.BakedClipsTest.play;
import static com.jme3.anim.crowd.BakedClipsTest.readShownPose;
import static com.jme3.anim.crowd.BakedClipsTest.update;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link CrowdLevel}: characters that update their joints less often have
 * to move as smoothly as the others.
 */
public class CrowdLevelTest {

    private static final CrowdLevel[] LEVELS = {new CrowdLevel(0f, 1, false), new CrowdLevel(20f, 2, false),
        new CrowdLevel(40f, 4, false), new CrowdLevel(80f, 8, false)};

    private final Camera camera = new Camera(100, 100);

    private void setDistance(float distance) {
        camera.setLocation(new Vector3f(0f, 0f, distance));
    }

    /**
     * Moves the camera away and back, and compares a character with levels in
     * each frame with one that is always updated.
     *
     * @param numFrames the time that the camera takes
     * @param maxLag the most frames that the pose may be late
     */
    private void checkMotion(CrowdNode crowd, CrowdNode reference, BakedClips clips, int numFrames,
            int maxLag, float tolerance) {
        JointBounds jointBounds = new JointBounds(CrowdNodeTest.findInstances(crowd, 0).getMesh());
        List<Matrix4f[]> expected = new ArrayList<>();
        Matrix4f[] last = null;
        for (int frame = 0; frame < numFrames; frame++) {
            setDistance(120f - Math.abs(frame - numFrames / 2f) * 240f / numFrames);
            update(crowd, 1);
            update(reference, 1);
            expected.add(readShownPose(reference, 0, null));
            Matrix4f[] shown = readShownPose(crowd, 0, clips);

            String message = "frame " + frame + " interval " + crowd.getUpdateInterval(crowd.getChild(0));
            float error = Float.POSITIVE_INFINITY;
            float maxStep = 0f;
            for (int i = Math.max(1, frame - 2 * maxLag); i <= frame; i++) {
                maxStep = Math.max(maxStep, getError(expected.get(i - 1), expected.get(i)));
            }
            for (int i = Math.max(0, frame - maxLag); i <= frame; i++) {
                error = Math.min(error, getError(expected.get(i), shown));
            }
            // Where a clip turns around abruptly, blending cuts the corner.
            float corner = Math.max(2f, crowd.getUpdateInterval(crowd.getChild(0))) / 4f;
            assertTrue(error < maxStep * corner + tolerance, message + ": no such pose, error " + error);
            if (last != null) {
                float step = getError(last, shown);
                assertTrue(step < maxStep * 2f + tolerance, message + ": step " + step + " of " + maxStep);
                boolean isJumpHidden = crowd.getUpdateInterval(crowd.getChild(0)) == 0;
                if (!isJumpHidden && clips == null) {
                    assertEquals(0f, getError(last, readShownPose(crowd, 0, clips, true)), 1e-4f,
                            message + ": wrong previous pose");
                }
            }
            last = shown;

            BoundingBox exact = jointBounds.computeBound(shown, null);
            BoundingBox bound = (BoundingBox) CrowdNodeTest.findInstances(crowd, 0).getWorldBound();
            Vector3f min = exact.getMin(null).subtract(bound.getMin(null));
            Vector3f max = bound.getMax(null).subtract(exact.getMax(null));
            for (int i = 0; i < 3; i++) {
                assertTrue(min.get(i) > -1e-3f && max.get(i) > -1e-3f, message + ": outside of the bound");
            }
        }
    }

    @Test
    public void testMotionIsSmooth() {
        Node model = createModel();
        for (int numFrames : new int[]{600, 60}) {
            Node character = (Node) model.clone();
            Node other = (Node) model.clone();
            CrowdNode crowd = createCrowd(character);
            CrowdNode reference = createCrowd(other);
            crowd.setLevels(camera, LEVELS);
            play(character, "walk");
            play(other, "walk");
            // Let the first transition end, since it depends on the interval.
            update(crowd, 30);
            update(reference, 30);
            checkMotion(crowd, reference, null, numFrames, 8, 0.03f);
        }
    }

    @Test
    public void testMotionIsSmoothWithBakedClips() {
        Node model = createModel();
        Node character = (Node) model.clone();
        Node other = (Node) model.clone();
        CrowdNode crowd = createCrowd(character);
        CrowdNode reference = createCrowd(other);
        BakedClips clips = BakedClips.bake(model, 60f);
        crowd.setBakedClips(character, clips);
        crowd.setLevels(camera, LEVELS[0], LEVELS[1], LEVELS[2], new CrowdLevel(80f, 4, true));
        play(character, "walk");
        play(other, "walk");
        update(crowd, 30);
        update(reference, 30);
        assertFalse(crowd.isBaked(character));
        checkMotion(crowd, reference, clips, 600, 8, 0.05f);

        setDistance(200f);
        update(crowd, 10);
        assertTrue(crowd.isBaked(character));
        assertEquals(0, crowd.getUpdateInterval(character));
        setDistance(0f);
        update(crowd, 2);
        assertFalse(crowd.isBaked(character));
    }

    /**
     * A character that stops playing baked clips at a distance must not show
     * the pose that its joints had before it started to play them.
     */
    @Test
    public void testLeavingBakedClipsShowsNoOldPose() {
        Node model = createModel();
        BakedClips clips = BakedClips.bake(model, 60f);
        for (int numFrames = 30; numFrames < 46; numFrames++) {
            Node character = (Node) model.clone();
            Node other = (Node) model.clone();
            CrowdNode crowd = createCrowd(character);
            CrowdNode reference = createCrowd(other);
            crowd.setBakedClips(character, clips);
            crowd.setLevels(camera, LEVELS[0], LEVELS[1], LEVELS[2], new CrowdLevel(80f, 4, true));
            setDistance(0f);
            play(character, "walk");
            play(other, "walk");
            update(crowd, 30);
            update(reference, 30);
            setDistance(200f);
            update(crowd, numFrames);
            update(reference, numFrames);
            assertTrue(crowd.isBaked(character));
            List<Matrix4f[]> recent = new ArrayList<>();
            recent.add(readShownPose(reference, 0, null));

            setDistance(50f);
            for (int i = 0; i < 4; i++) {
                update(crowd, 1);
                update(reference, 1);
                recent.add(readShownPose(reference, 0, null));
                Matrix4f[] shown = readShownPose(crowd, 0, clips);
                float error = Float.POSITIVE_INFINITY;
                for (Matrix4f[] pose : recent) {
                    error = Math.min(error, getError(pose, shown));
                }
                assertTrue(error < 0.05f, "frame " + i + " after " + numFrames + ", error " + error);
            }
            assertFalse(crowd.isBaked(character));
        }
    }

    @Test
    public void testIntervalFollowsTheDistance() {
        Node character = createModel();
        CrowdNode crowd = createCrowd(character);
        play(character, "walk");
        crowd.setLevels(camera, LEVELS);
        for (CrowdLevel level : LEVELS) {
            setDistance(level.getStartDistance() + 1f);
            update(crowd, 30);
            assertEquals(level.getUpdateInterval(), crowd.getUpdateInterval(character));
        }
        // Slightly inside of a nearer level is not enough.
        setDistance(78f);
        update(crowd, 30);
        assertEquals(8, crowd.getUpdateInterval(character));
        setDistance(70f);
        update(crowd, 30);
        assertEquals(4, crowd.getUpdateInterval(character));
        setDistance(0f);
        update(crowd, 30);
        assertEquals(1, crowd.getUpdateInterval(character));

        setDistance(100f);
        update(crowd, 30);
        crowd.setLevels(null);
        update(crowd, 30);
        assertEquals(1, crowd.getUpdateInterval(character));
        assertEquals(0, crowd.getUpdateInterval(new Node()));
    }

    /**
     * Counts how often the joints move, and in how many characters at once.
     */
    @Test
    public void testUpdatesAreSpread() {
        Node model = createModel();
        Node[] characters = new Node[16];
        for (int i = 0; i < characters.length; i++) {
            characters[i] = (Node) model.clone();
            play(characters[i], "walk");
        }
        CrowdNode crowd = createCrowd(characters);
        crowd.setLevels(camera, LEVELS);
        setDistance(50f);
        update(crowd, 40);
        int total = 0;
        for (int frame = 0; frame < 20; frame++) {
            Quaternion[] before = new Quaternion[characters.length];
            for (int i = 0; i < before.length; i++) {
                before[i] = getArmature(characters[i]).getJoint(1).getLocalRotation().clone();
            }
            update(crowd, 1);
            int count = 0;
            for (int i = 0; i < before.length; i++) {
                if (!before[i].equals(getArmature(characters[i]).getJoint(1).getLocalRotation())) {
                    count++;
                }
            }
            assertEquals(4, count, "frame " + frame);
            total += count;
        }
        assertEquals(20 * 16 / 4, total);
    }

    /**
     * Compares the joints with those of a character without a crowd, whenever
     * they are updated, through transitions between clips and at loops.
     */
    @Test
    public void testTransitionsTakeTheSameTime() {
        Node model = createModel();
        for (boolean isForward : new boolean[]{true, false}) {
            Node character = (Node) model.clone();
            Node other = (Node) model.clone();
            CrowdNode crowd = createCrowd(character);
            crowd.setLevels(camera, LEVELS);
            setDistance(50f);
            Node[] both = {character, other};
            float worst = 0f;
            int numUpdates = 0;
            for (int frame = 0; frame < 400; frame++) {
                if (frame % 80 == 0) {
                    for (Node node : both) {
                        play(node, frame % 160 == 0 ? "walk" : "run").setGlobalSpeed(isForward ? 1f : -1f);
                    }
                }
                Quaternion before = getArmature(character).getJoint(1).getLocalRotation().clone();
                update(crowd, 1);
                other.updateLogicalState(1f / 60f);
                if (frame > 10 && !before.equals(getArmature(character).getJoint(1).getLocalRotation())) {
                    numUpdates++;
                    worst = Math.max(worst, getError(getArmature(other).computeSkinningMatrices(),
                            getArmature(character).computeSkinningMatrices()));
                }
            }
            assertTrue(numUpdates > 90 && numUpdates < 130, numUpdates + " updates");
            assertTrue(worst < 0.2f, "forward " + isForward + ", worst error " + worst);
        }
    }

    @Test
    public void testAttachmentsFollowTheShownPose() {
        Node character = createModel();
        CrowdNode crowd = createCrowd(character);
        play(character, "walk");
        crowd.setLevels(camera, LEVELS);
        setDistance(50f);
        Node hand = character.getControl(SkinningControl.class).getAttachmentsNode("joint2");
        update(crowd, 40);
        TreeSet<Float> heights = new TreeSet<>();
        for (int frame = 0; frame < 12; frame++) {
            update(crowd, 1);
            Matrix4f shown = readShownPose(crowd, 0, null)[2];
            Vector3f bindPosition = getArmature(character).getJoint(2).getInverseModelBindMatrix().invert()
                    .toTranslationVector();
            assertTrue(shown.mult(bindPosition).distance(hand.getLocalTranslation()) < 1e-3f);
            heights.add(hand.getLocalTranslation().y);
        }
        assertEquals(12, heights.size(), "moves in each frame");
    }

    @Test
    public void testLeavingTheCrowdRestoresTheControls() {
        Node character = createModel();
        CrowdNode crowd = createCrowd(character);
        play(character, "walk");
        crowd.setLevels(camera, LEVELS);
        setDistance(100f);
        update(crowd, 45);
        AnimComposer composer = character.getControl(AnimComposer.class);
        SkinningControl skinning = character.getControl(SkinningControl.class);
        assertFalse(composer.isClipsApplied());
        assertFalse(skinning.isArmatureUpdated());
        crowd.removeCharacter(character);
        assertTrue(composer.isClipsApplied());
        assertTrue(skinning.isArmatureUpdated());
    }

    @Test
    public void testResetMotionShowsTheNewPoseAtOnce() {
        Node character = createModel();
        Node other = (Node) character.clone();
        CrowdNode crowd = createCrowd(character);
        CrowdNode reference = createCrowd(other);
        AnimComposer composer = play(character, "walk");
        play(other, "walk");
        crowd.setLevels(camera, LEVELS);
        setDistance(100f);
        update(crowd, 45);
        update(reference, 45);
        composer.setTime(0.9);
        other.getControl(AnimComposer.class).setTime(0.9);
        crowd.resetMotion(character);
        update(crowd, 1);
        update(reference, 1);
        Matrix4f[] shown = readShownPose(crowd, 0, null);
        assertEquals(0f, getError(readShownPose(reference, 0, null), shown), 1e-3f);
        assertEquals(0f, getError(shown, readShownPose(crowd, 0, null, true)), 1e-4f);
        update(crowd, 45);
        assertEquals(8, crowd.getUpdateInterval(character));
    }

    /**
     * Removing many characters makes the palette move the poses of the others.
     */
    @Test
    public void testPosesSurviveCompaction() {
        Node model = createModel();
        Node[] characters = new Node[600];
        for (int i = 0; i < characters.length; i++) {
            characters[i] = (Node) CrowdNode.cloneCharacter(model);
            play(characters[i], "walk");
        }
        CrowdNode crowd = createCrowd(characters);
        crowd.setLevels(camera, LEVELS);
        setDistance(50f);
        update(crowd, 40);
        for (int i = 0; i < 590; i++) {
            crowd.removeCharacter(characters[i]);
        }
        assertTrue(crowd.getJointPalette().isSparse());
        List<Matrix4f[]> before = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            before.add(readShownPose(crowd, i, null));
        }
        update(crowd, 1);
        assertFalse(crowd.getJointPalette().isSparse());
        for (int i = 0; i < 10; i++) {
            assertEquals(0f, getError(before.get(i), readShownPose(crowd, i, null, true)), 1e-5f);
            assertTrue(getError(before.get(i), readShownPose(crowd, i, null)) < 0.2f);
        }
    }

    @Test
    public void testClonesKeepTheLevels() {
        Node character = createModel();
        CrowdNode crowd = createCrowd(character);
        play(character, "walk");
        crowd.setLevels(camera, LEVELS);
        setDistance(100f);
        update(crowd, 45);
        CrowdNode clone = (CrowdNode) crowd.clone();
        new Node("root").attachChild(clone);
        Spatial copy = clone.getChild(0);
        update(clone, 1);
        assertEquals(1, clone.getUpdateInterval(copy));
        assertTrue(copy.getControl(AnimComposer.class).isClipsApplied());
        update(clone, 45);
        assertEquals(8, clone.getUpdateInterval(copy));
        assertEquals(8, crowd.getUpdateInterval(character));
    }

    @Test
    public void testWrongLevelsAreRefused() {
        CrowdNode crowd = new CrowdNode("crowd");
        assertThrows(IllegalArgumentException.class, () -> new CrowdLevel(-1f, 1, false));
        assertThrows(IllegalArgumentException.class, () -> new CrowdLevel(Float.NaN, 1, false));
        assertThrows(IllegalArgumentException.class, () -> new CrowdLevel(0f, 0, false));
        assertThrows(IllegalArgumentException.class, () -> new CrowdLevel(0f, 3, false));
        assertThrows(IllegalArgumentException.class, () -> crowd.setLevels(null, LEVELS));
        assertThrows(IllegalArgumentException.class, () -> crowd.setLevels(camera, LEVELS[1], LEVELS[0]));
        assertEquals(0, crowd.getLevels().length);
        crowd.setLevels(camera, LEVELS);
        assertSame(LEVELS[2], crowd.getLevels()[2]);
    }
}
