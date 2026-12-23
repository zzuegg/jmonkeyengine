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
import com.jme3.anim.MorphTrack;
import com.jme3.anim.PropertyTrack;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.TransformTrack;
import com.jme3.anim.property.AnimatedProperty;
import com.jme3.anim.interpolator.KeyframeInterpolation;
import com.jme3.anim.property.LightProperty;
import com.jme3.anim.property.MaterialProperty;
import com.jme3.anim.property.VisibilityProperty;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.mesh.MorphTarget;
import com.jme3.system.JmeSystem;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the animation graph with a small armature: hips, spine and arm, one
 * above the other.
 */
public class AnimationGraphTest {

    private Node model;
    private AnimComposer composer;
    private Armature armature;
    private Joint hips;
    private Joint spine;
    private Joint arm;

    @BeforeEach
    public void createModel() {
        // The parents come last, to check that no order is assumed.
        arm = new Joint("arm");
        spine = new Joint("spine");
        hips = new Joint("hips");
        hips.addChild(spine);
        spine.addChild(arm);
        spine.setLocalTranslation(new Vector3f(0f, 1f, 0f));
        arm.setLocalTranslation(new Vector3f(0f, 1f, 0f));
        armature = new Armature(new Joint[]{arm, spine, hips});
        armature.saveInitialPose();
        armature.saveBindPose();

        model = new Node("model");
        composer = new AnimComposer();
        model.addControl(composer);
        model.addControl(new SkinningControl(armature));
    }

    private static Quaternion turn(float degrees) {
        return new Quaternion().fromAngles(0f, degrees * FastMath.DEG_TO_RAD, 0f);
    }

    /**
     * Adds a clip that moves joints along X, from one position to another.
     */
    private AnimClip addClip(String name, float length, float from, float to, Joint... joints) {
        AnimTrack[] tracks = new AnimTrack[joints.length];
        for (int i = 0; i < tracks.length; ++i) {
            float y = joints[i] == hips ? 0f : 1f;
            tracks[i] = new TransformTrack(joints[i], new float[]{0f, length},
                    new Vector3f[]{new Vector3f(from, y, 0f), new Vector3f(to, y, 0f)}, null, null);
        }
        AnimClip clip = new AnimClip(name);
        clip.setTracks(tracks);
        composer.addAnimClip(clip);
        return clip;
    }

    private AnimationGraphControl play(PoseNode root) {
        AnimationGraphControl control = new AnimationGraphControl(root);
        model.addControlAt(0, control);
        return control;
    }

    private static float x(Joint joint) {
        return joint.getLocalTranslation().x;
    }

    private static void assertClose(Vector3f expected, Vector3f actual) {
        assertEquals(0f, expected.distance(actual), 1e-3f, () -> expected + " != " + actual);
    }

    @Test
    public void testClipLoopsAndStops() {
        addClip("clip", 1f, 0f, 1f, hips);
        ClipNode node = new ClipNode("clip");
        play(node);
        for (int i = 0; i < 10; ++i) {
            model.updateLogicalState(0.325f);
        }
        assertEquals(0.25f, x(hips), 1e-5f);
        assertEquals(3.25f, node.getProgress(), 1e-5f);

        node.setLooping(false);
        node.reset();
        for (int i = 0; i < 10; ++i) {
            model.updateLogicalState(0.325f);
        }
        assertEquals(1f, x(hips), 1e-5f);

        node.setLooping(true).setSpeed(-1f);
        node.reset();
        model.updateLogicalState(0.25f);
        assertEquals(0.75f, x(hips), 1e-5f);
        model.updateLogicalState(1f);
        assertEquals(0.75f, x(hips), 1e-5f);
    }

    @Test
    public void testJointsWithoutTrackAreAtRest() {
        addClip("clip", 1f, 0f, 1f, hips);
        arm.setLocalTranslation(new Vector3f(9f, 9f, 9f));
        play(new ClipNode("clip"));
        model.updateLogicalState(0.5f);
        assertClose(new Vector3f(0f, 1f, 0f), arm.getLocalTranslation());
    }

    @Test
    public void testUnknownClip() {
        play(new ClipNode("nothing"));
        assertThrows(IllegalArgumentException.class, () -> model.updateLogicalState(0.1f));
    }

    /**
     * The mesh must show the new pose, no matter which control comes first.
     */
    @Test
    public void testControlAfterSkinning() {
        addClip("clip", 1f, 0f, 1f, hips);
        model.addControl(new AnimationGraphControl(new ClipNode("clip")));
        model.updateLogicalState(0.5f);
        assertEquals(0.5f, hips.getModelTransform().getTranslation().x, 1e-5f);
    }

    /**
     * Walking takes 1 s for a cycle, and running 0.5 s. Halfway between them,
     * both must be at the same point of the cycle, however long it plays.
     */
    @Test
    public void testBlendSpaceKeepsInputsInStep() {
        addClip("walk", 1f, 0f, 1f, hips);
        addClip("run", 0.5f, 0f, 1f, hips);
        ClipNode walk = new ClipNode("walk");
        ClipNode run = new ClipNode("run");
        AnimationGraphControl control = play(new BlendSpace1D("speed").add(1f, walk).add(3f, run));
        for (int i = 0; i < 1000; ++i) {
            control.setParameter("speed", 1f + 2f * (i % 100) / 100f);
            model.updateLogicalState(0.0167f);
            double difference = Math.abs(walk.getTime() - 2.0 * run.getTime());
            assertTrue(difference < 1e-3 || difference > 1.0 - 1e-3, "difference " + difference);
        }

        control.setParameter("speed", 2f);
        walk.reset();
        run.reset();
        model.updateLogicalState(0.75f);
        assertEquals(0f, FastMath.abs(x(hips) - FastMath.floor(x(hips) + 0.5f)), 1e-4f);
    }

    @Test
    public void testBlendSpaceFollowsGradually() {
        addClip("a", 1f, 0f, 0f, hips);
        addClip("b", 1f, 1f, 1f, hips);
        BlendNode node = new BlendSpace1D("p").add(0f, "a").add(1f, "b").setSmoothingTime(0.3f);
        AnimationGraphControl control = play(node);
        model.updateLogicalState(0.1f);
        control.setParameter("p", 1f);
        for (int i = 0; i < 30; ++i) {
            float before = x(hips);
            model.updateLogicalState(0.01f);
            assertTrue(x(hips) > before && x(hips) - before < 0.11f);
        }
        assertEquals(0.95f, x(hips), 0.01f);
    }

    @Test
    public void testBlendSpace2D() {
        addClip("idle", 1f, 0f, 0f, hips);
        addClip("left", 1f, -1f, -1f, hips);
        addClip("right", 1f, 1f, 1f, hips);
        addClip("forward", 1f, 0f, 0f, hips);
        BlendSpace2D node = new BlendSpace2D("x", "y")
                .add(0f, 0f, "idle").add(-1f, 0f, "left").add(1f, 0f, "right").add(0f, 1f, "forward");
        AnimationGraphControl control = play(node);

        control.setParameter("x", 1f);
        model.updateLogicalState(0.1f);
        assertEquals(1f, node.getInputWeight(2), 1e-6f);
        assertEquals(1f, x(hips), 1e-5f);

        control.setParameter("x", 0f);
        control.setParameter("y", 1f);
        model.updateLogicalState(0.1f);
        assertEquals(1f, node.getInputWeight(3), 1e-6f);

        control.setParameter("x", -0.5f);
        control.setParameter("y", 0f);
        model.updateLogicalState(0.1f);
        assertEquals(-0.5f, x(hips), 1e-5f);
    }

    private StateMachineNode createStates() {
        addClip("a", 1f, 0f, 0f, hips);
        addClip("b", 1f, 1f, 1f, hips);
        addClip("c", 1f, -1f, -1f, hips);
        return new StateMachineNode()
                .addState("a", "a", true).addState("b", "b", true).addState("c", "c", false);
    }

    /**
     * A transition must take the same time and follow the same curve at any
     * frame rate, and must not start again when the clip loops.
     */
    @Test
    public void testTransitionIsFrameRateIndependent() {
        for (int steps : new int[]{4, 32}) {
            createModel();
            StateMachineNode states = createStates();
            states.addTransition("a", "b", 0.5f).when("go");
            AnimationGraphControl control = play(states);
            model.updateLogicalState(0.01f);
            control.trigger("go");
            model.updateLogicalState(0f);
            assertEquals("b", states.getCurrentState());
            assertEquals(0f, control.getParameter("go").get());
            for (int i = 0; i < steps / 4; ++i) {
                model.updateLogicalState(0.5f / steps);
            }
            assertEquals(0.15625f, x(hips), 1e-4f);
            for (int i = 0; i < 3 * steps / 4; ++i) {
                model.updateLogicalState(0.5f / steps);
            }
            assertFalse(states.isInTransition());
            for (int i = 0; i < 100; ++i) {
                model.updateLogicalState(0.03f);
                assertEquals(1f, x(hips), 1e-6f);
            }
        }
    }

    @Test
    public void testInterruptedTransitionDoesNotJump() {
        StateMachineNode states = createStates();
        play(states);
        model.updateLogicalState(0.01f);
        String[] targets = {"b", "a", "b", "c", "c", "a"};
        for (String target : targets) {
            states.enter(target, 0.3f);
            for (int i = 0; i < 11; ++i) {
                float before = x(hips);
                model.updateLogicalState(0.01f);
                assertTrue(Math.abs(x(hips) - before) < 0.11f, "jump from " + before + " to " + x(hips));
            }
        }
        for (int i = 0; i < 30; ++i) {
            model.updateLogicalState(0.01f);
        }
        assertEquals(0f, x(hips), 1e-6f);
    }

    @Test
    public void testNonInterruptibleTransition() {
        StateMachineNode states = createStates();
        states.addTransition("a", "b", 0.5f).when("b").setInterruptible(false);
        states.addTransitionFromAny("c", 0f).when("c");
        AnimationGraphControl control = play(states);
        control.trigger("b");
        model.updateLogicalState(0.1f);
        control.trigger("c");
        model.updateLogicalState(0.1f);
        assertEquals("b", states.getCurrentState());
        model.updateLogicalState(0.5f);
        assertEquals("c", states.getCurrentState());
        assertEquals(-1f, x(hips), 1e-6f);
    }

    @Test
    public void testTransitionAtEnd() {
        StateMachineNode states = createStates();
        states.addTransition("c", "a", 0.25f);
        play(states);
        states.enter("c", 0f);
        model.updateLogicalState(0.7f);
        model.updateLogicalState(0.01f);
        assertEquals("c", states.getCurrentState());
        model.updateLogicalState(0.05f);
        model.updateLogicalState(0.01f);
        assertEquals("a", states.getCurrentState());
        assertTrue(states.isInTransition());
    }

    @Test
    public void testLayerWithMaskAndFade() {
        addClip("base", 1f, 0f, 0f, hips, spine, arm);
        addClip("wave", 1f, 1f, 1f, hips, spine, arm);
        LayerNode layer = new LayerNode(new ClipNode("base"), new ClipNode("wave"))
                .setMask("spine", 1).setWeightParameter("wave").setFadeTime(0.5f);
        AnimationGraphControl control = play(layer);
        model.updateLogicalState(0.1f);
        assertEquals(0f, x(arm), 1e-6f);

        control.setParameter("wave", 1f);
        model.updateLogicalState(0.25f);
        assertEquals(0f, x(hips), 1e-6f);
        assertEquals(0.25f, x(spine), 1e-6f);
        assertEquals(0.5f, x(arm), 1e-6f);
        model.updateLogicalState(0.25f);
        assertEquals(0.5f, x(spine), 1e-6f);
        assertEquals(1f, x(arm), 1e-6f);
    }

    @Test
    public void testAdditiveLayer() {
        addClip("base", 1f, 0f, 2f, hips);
        AnimClip lean = new AnimClip("lean");
        lean.setTracks(new AnimTrack[]{new TransformTrack(hips, new float[]{0f, 1f},
            new Vector3f[]{new Vector3f(5f, 0f, 0f), new Vector3f(6f, 0f, 0f)},
            new Quaternion[]{turn(30f), turn(70f)}, null)});
        composer.addAnimClip(lean);

        LayerNode layer = new LayerNode(new ClipNode("base"), new ClipNode("lean").setLooping(false))
                .setAdditive("lean");
        play(layer);
        model.updateLogicalState(0f);
        assertEquals(0f, x(hips), 1e-5f);
        assertClose(Vector3f.UNIT_X, hips.getLocalRotation().mult(Vector3f.UNIT_X));
        model.updateLogicalState(0.5f);
        assertEquals(1.5f, x(hips), 1e-5f);
        assertClose(turn(20f).mult(Vector3f.UNIT_X), hips.getLocalRotation().mult(Vector3f.UNIT_X));

        layer.setWeight(0.5f);
        model.updateLogicalState(0f);
        assertEquals(1.25f, x(hips), 1e-5f);
        assertClose(turn(10f).mult(Vector3f.UNIT_X), hips.getLocalRotation().mult(Vector3f.UNIT_X));
    }

    /**
     * Walks in a circle: each loop of the clip moves 1 forward along the
     * character's Z axis while turning by 90 degrees.
     */
    @Test
    public void testRootMotion() {
        int frames = 33;
        float[] times = new float[frames];
        Vector3f[] positions = new Vector3f[frames];
        Quaternion[] rotations = new Quaternion[frames];
        for (int i = 0; i < frames; ++i) {
            times[i] = i / (frames - 1f);
            float angle = times[i] * FastMath.HALF_PI;
            // on a circle with radius 2 around (2, 0, 0), which starts along Z
            positions[i] = new Vector3f(2f - 2f * FastMath.cos(angle), 1f + 0.1f * times[i], 2f * FastMath.sin(angle));
            rotations[i] = new Quaternion().fromAngles(0f, angle, 0f);
        }
        AnimClip clip = new AnimClip("circle");
        clip.setTracks(new AnimTrack[]{new TransformTrack(hips, times, positions, rotations, null)});
        composer.addAnimClip(clip);

        AnimationGraphControl control = play(new ClipNode("circle"));
        control.setRootMotion("hips", false);
        model.setLocalTranslation(10f, 0f, 0f);
        model.setLocalRotation(turn(90f));
        model.setLocalScale(3f);
        for (int i = 0; i < 100; ++i) { // 2.5 loops
            model.updateLogicalState(0.025f);
            assertClose(new Vector3f(0f, hips.getLocalTranslation().y, 0f), hips.getLocalTranslation());
            assertClose(Vector3f.UNIT_X, hips.getLocalRotation().mult(Vector3f.UNIT_X));
        }
        assertEquals(1.05f, hips.getLocalTranslation().y, 0.01f);

        float angle = 2.5f * FastMath.HALF_PI;
        Vector3f expected = new Vector3f(2f - 2f * FastMath.cos(angle), 0f, 2f * FastMath.sin(angle));
        expected = turn(90f).mult(expected).multLocal(3f).addLocal(10f, 0f, 0f);
        assertEquals(0f, expected.distance(model.getLocalTranslation()), 0.02f);
        assertClose(turn(90f + 225f).mult(Vector3f.UNIT_Z), model.getLocalRotation().mult(Vector3f.UNIT_Z));
    }

    /**
     * One long frame must move the character as far as many short ones.
     */
    @Test
    public void testRootMotionOverSeveralLoops() {
        addClip("walk", 1f, 0f, 2f, hips);
        AnimationGraphControl control = play(new ClipNode("walk"));
        control.setRootMotion("hips", false);
        control.setApplyingRootMotion(false);
        model.updateLogicalState(0.75f);
        model.updateLogicalState(3f);
        assertClose(new Vector3f(6f, 0f, 0f), control.getRootMotion(null).getTranslation());
        assertClose(Vector3f.ZERO, model.getLocalTranslation());
    }

    @Test
    public void testEvents() {
        AnimClip walk = addClip("walk", 1f, 0f, 1f, hips);
        walk.addEvent(0.5f, "right");
        walk.addEvent(0f, "left");
        assertEquals("left", walk.getEventName(0));
        AnimClip jump = addClip("jump", 0.5f, 0f, 1f, hips);
        jump.addEvent(0.5f, "land");

        StateMachineNode states = new StateMachineNode()
                .addState("walk", "walk", true).addState("jump", "jump", false);
        AnimationGraphControl control = play(states);
        List<String> events = new ArrayList<>();
        control.addListener(new AnimationEventListener() {
            @Override
            public void onAnimationEvent(AnimationGraphControl source, AnimClip clip, String event,
                    float weight) {
                assertSame(control, source);
                events.add(event);
            }

            @Override
            public void onClipFinished(AnimationGraphControl source, AnimClip clip) {
                events.add(clip.getName() + " finished");
                states.enter("walk", 0f);
            }
        });

        for (int i = 0; i < 25; ++i) {
            model.updateLogicalState(0.1f);
        }
        assertEquals(Arrays.asList("left", "right", "left", "right", "left"), events.subList(0, 5));
        events.clear();
        states.enter("jump", 0f);
        for (int i = 0; i < 8; ++i) {
            model.updateLogicalState(0.1f);
        }
        assertEquals(Arrays.asList("land", "jump finished", "left"), events);
    }

    @Test
    public void testMorphWeightsBlend() {
        Geometry face = new Geometry("face", new Box(1f, 1f, 1f));
        face.getMesh().addMorphTarget(new MorphTarget("smile"));
        face.getMesh().addMorphTarget(new MorphTarget("blink"));
        model.attachChild(face);
        for (int i = 0; i < 2; ++i) {
            AnimClip clip = new AnimClip("face" + i);
            clip.setTracks(new AnimTrack[]{new MorphTrack(face, new float[]{0f, 1f},
                new float[]{i, 0f, i, 1f}, 2)});
            composer.addAnimClip(clip);
        }
        AnimationGraphControl control = play(new BlendSpace1D("smile").add(0f, "face0").add(1f, "face1"));
        control.setParameter("smile", 0.25f);
        model.updateLogicalState(0.5f);
        assertEquals(0.25f, face.getMorphState()[0], 1e-6f);
        assertEquals(0.5f, face.getMorphState()[1], 1e-6f);
    }

    private AnimClip addPropertyClip(String name, AnimatedProperty property, float... values) {
        int count = values.length / property.getComponentCount();
        float[] times = new float[count];
        for (int i = 0; i < count; ++i) {
            times[i] = i;
        }
        AnimClip clip = new AnimClip(name);
        clip.setTracks(new AnimTrack[]{new PropertyTrack(property, times, values)});
        composer.addAnimClip(clip);
        return clip;
    }

    private static Material createMaterial(ColorRGBA color) {
        Material material = new Material(JmeSystem.newAssetManager(
                AnimationGraphTest.class.getResource("/com/jme3/asset/Desktop.cfg")),
                "Common/MatDefs/Misc/Unshaded.j3md");
        if (color != null) {
            material.setColor("Color", color);
        }
        return material;
    }

    /**
     * Clips have their own instances for the same property, which must not
     * overwrite each other. A clip without the property puts it at rest.
     */
    @Test
    public void testPropertiesBlend() {
        Material material = createMaterial(new ColorRGBA(0f, 0f, 1f, 0.5f));
        addPropertyClip("dark", new MaterialProperty("Color", 3, material), 0f, 0f, 0f);
        addPropertyClip("bright", new MaterialProperty("Color", 3, material), 1f, 0.5f, 0f);
        addPropertyClip("hidden", new VisibilityProperty(model), 0f);
        AnimationGraphControl control = play(new BlendSpace1D("x")
                .add(0f, "dark").add(1f, "bright").add(2f, "hidden"));
        model.updateLogicalState(0.1f);
        assertEquals(2, control.getPose().getLayout().getPropertyCount());
        assertEquals(new ColorRGBA(0f, 0f, 0f, 0.5f), material.getParamValue("Color"));
        control.setParameter("x", 0.5f);
        model.updateLogicalState(0.1f);
        assertEquals(new ColorRGBA(0.5f, 0.25f, 0f, 0.5f), material.getParamValue("Color"));
        control.setParameter("x", 1.25f);
        model.updateLogicalState(0.1f);
        assertEquals(new ColorRGBA(0.75f, 0.375f, 0.25f, 0.5f), material.getParamValue("Color"));
        assertEquals(Spatial.CullHint.Inherit, model.getLocalCullHint());
        control.setParameter("x", 2f);
        model.updateLogicalState(0.1f);
        assertEquals(new ColorRGBA(0f, 0f, 1f, 0.5f), material.getParamValue("Color"));
        assertEquals(Spatial.CullHint.Always, model.getLocalCullHint());
        assertFalse(control.canUpdateInParallel(), "several models can share a material");
    }

    @Test
    public void testPropertyWithoutValue() {
        Material material = createMaterial(null);
        addPropertyClip("color", new MaterialProperty("Color", 4, material), 1f, 0.5f, 0f, 1f, 0f, 0f, 0f, 1f);
        addClip("move", 1f, 0f, 1f, hips);
        AnimationGraphControl control = play(new BlendSpace1D("x").add(0f, "color").add(1f, "move"));
        control.setParameter("x", 1f);
        model.updateLogicalState(0.5f);
        assertNull(material.getParamValue("Color"));
        control.setParameter("x", 0f);
        model.updateLogicalState(0f);
        assertEquals(new ColorRGBA(0.5f, 0.25f, 0f, 1f), material.getParamValue("Color"));
    }

    /**
     * While no clip animates a property, the game can change it. Afterwards, it
     * goes back to that value, also if the graph is replaced.
     */
    @Test
    public void testGameChangesProperty() {
        Material material = createMaterial(ColorRGBA.Red);
        addPropertyClip("color", new MaterialProperty("Color", 4, material), 0f, 0f, 0f, 1f);
        addClip("move", 1f, 0f, 1f, hips);
        AnimationGraphControl control = play(new BlendSpace1D("x").add(0f, "color").add(1f, "move"));
        control.setParameter("x", 1f);
        model.updateLogicalState(0.1f);
        material.setColor("Color", ColorRGBA.Green);
        model.updateLogicalState(0.1f);
        assertEquals(ColorRGBA.Green, material.getParamValue("Color"));
        control.setParameter("x", 0.5f);
        model.updateLogicalState(0.1f);
        assertEquals(new ColorRGBA(0f, 0.5f, 0f, 1f), material.getParamValue("Color"));
        control.setRoot(new ClipNode("color"));
        model.updateLogicalState(0.1f);
        assertEquals(ColorRGBA.Black, material.getParamValue("Color"));
        control.setRoot(new ClipNode("move"));
        model.updateLogicalState(0.1f);
        assertEquals(ColorRGBA.Green, material.getParamValue("Color"));
    }

    /**
     * Clips may animate the same material in groups or with fewer components.
     */
    @Test
    public void testOverlappingProperties() {
        Material first = createMaterial(ColorRGBA.Red);
        Material second = createMaterial(ColorRGBA.Blue);
        addPropertyClip("both", new MaterialProperty("Color", 4, first, second), 0f, 0f, 0f, 0f);
        addPropertyClip("one", new MaterialProperty("Color", 3, second), 1f, 1f, 1f);
        addClip("move", 1f, 0f, 1f, hips);
        AnimationGraphControl control = play(new BlendSpace1D("x").add(0f, "both").add(1f, "one").add(2f, "move"));
        model.updateLogicalState(0.1f);
        assertEquals(2, control.getPose().getLayout().getPropertyCount());
        assertEquals(new ColorRGBA(0f, 0f, 0f, 0f), first.getParamValue("Color"));
        assertEquals(new ColorRGBA(0f, 0f, 0f, 0f), second.getParamValue("Color"));
        control.setParameter("x", 1f);
        model.updateLogicalState(0.1f);
        assertEquals(ColorRGBA.Red, first.getParamValue("Color"));
        assertEquals(ColorRGBA.White, second.getParamValue("Color"));
        control.setParameter("x", 2f);
        model.updateLogicalState(0.1f);
        assertEquals(ColorRGBA.Red, first.getParamValue("Color"));
        assertEquals(ColorRGBA.Blue, second.getParamValue("Color"));
    }

    @Test
    public void testVisibilityFollowsMostOfTheWeight() {
        Node follower = new Node("follower");
        VisibilityProperty hidden = new VisibilityProperty(model);
        hidden.addFollower(model, follower);
        addPropertyClip("hidden", hidden, 0f);
        addPropertyClip("visible1", new VisibilityProperty(model), 1f);
        addPropertyClip("visible2", new VisibilityProperty(model), 1f);
        for (String[] order : new String[][]{{"visible1", "visible2", "hidden"}, {"hidden", "visible1", "visible2"}}) {
            BlendSpace2D space = new BlendSpace2D("x", "y").add(0f, 0f, order[0]).add(1f, 0f, order[1])
                    .add(0f, 1f, order[2]);
            AnimationGraphControl control = play(space);
            control.setParameter("x", 0.4f);
            control.setParameter("y", 0.4f);
            model.updateLogicalState(0.1f);
            assertEquals(Spatial.CullHint.Inherit, model.getLocalCullHint());
            boolean isLast = order[2].equals("hidden");
            control.setParameter("x", 0f);
            control.setParameter("y", isLast ? 1f : 0f);
            model.updateLogicalState(0.1f);
            assertEquals(Spatial.CullHint.Always, model.getLocalCullHint());
            assertEquals(Spatial.CullHint.Always, follower.getLocalCullHint());
            control.setRoot(new ClipNode("visible1"));
            model.updateLogicalState(0.1f);
            model.removeControl(control);
        }
    }

    /**
     * A light that just switched on must not become brighter and brighter when
     * a transition is interrupted.
     */
    @Test
    public void testInterruptedTransitionKeepsRange() {
        PointLight light = new PointLight();
        for (String name : new String[]{"a", "b", "c"}) {
            AnimClip clip = addPropertyClip(name, new LightProperty(light, LightProperty.Type.Color),
                    0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f);
            ((PropertyTrack) clip.getTracks()[0]).setInterpolation(KeyframeInterpolation.Step);
        }
        StateMachineNode states = new StateMachineNode().addState("a", new ClipNode("a"))
                .addState("b", new ClipNode("b")).addState("c", new ClipNode("c"));
        play(states);
        model.updateLogicalState(0.985f);
        states.enter("b", 0.5f);
        model.updateLogicalState(0.02f);
        states.enter("c", 0.5f);
        for (int i = 0; i < 40; ++i) {
            model.updateLogicalState(1f / 60f);
            float red = light.getColor().r;
            assertTrue(red >= 0f && red <= 1f, "frame " + i + ": " + red);
        }
    }

    /**
     * A model that is saved in the middle of an animation knows the values from
     * before.
     */
    @Test
    public void testSaveAnimatedProperties() {
        Node part = new Node("part");
        model.attachChild(part);
        addPropertyClip("vanish", new VisibilityProperty(part), 0f);
        addClip("move", 1f, 0f, 1f, hips);
        play(new BlendSpace1D("x").add(0f, "vanish").add(1f, "move"));
        model.updateLogicalState(0.1f);
        assertEquals(Spatial.CullHint.Always, part.getLocalCullHint());
        Node loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(), model);
        assertEquals(Spatial.CullHint.Always, loaded.getChild("part").getLocalCullHint());
        loaded.getControl(AnimationGraphControl.class).setParameter("x", 1f);
        loaded.updateLogicalState(0.1f);
        assertEquals(Spatial.CullHint.Inherit, loaded.getChild("part").getLocalCullHint());
    }

    /**
     * An additive layer adds colors. A mask of joints keeps properties of the
     * base.
     */
    @Test
    public void testPropertiesInLayers() {
        Material material = createMaterial(new ColorRGBA(0.25f, 0f, 0f, 1f));
        addClip("base", 1f, 0f, 1f, hips);
        AnimClip flash = addPropertyClip("flash", new MaterialProperty("Color", 3, material),
                0f, 0f, 0f, 0f, 1f, 0f);
        AnimTrack<?> hidden = new PropertyTrack(new VisibilityProperty(model), new float[]{0f, 0.1f},
                new float[]{1f, 0f});
        flash.setTracks(new AnimTrack[]{flash.getTracks()[0], hidden});
        LayerNode layer = new LayerNode(new ClipNode("base"), new ClipNode("flash")).setAdditive("flash");
        AnimationGraphControl control = play(layer);
        model.updateLogicalState(0.5f);
        assertEquals(new ColorRGBA(0.25f, 0.5f, 0f, 1f), material.getParamValue("Color"));
        assertEquals(Spatial.CullHint.Always, model.getLocalCullHint());

        control.setRoot(new LayerNode(new ClipNode("base"), new ClipNode("flash")).setMask("spine", 0));
        model.updateLogicalState(0.5f);
        assertEquals(new ColorRGBA(0.25f, 0f, 0f, 1f), material.getParamValue("Color"));
        assertEquals(Spatial.CullHint.Inherit, model.getLocalCullHint());
        material.setColor("Color", ColorRGBA.Red);
        model.updateLogicalState(0.1f);
        assertEquals(ColorRGBA.Red, material.getParamValue("Color"));
        PoseMask mask = new PoseMask(control.getPose().getLayout());
        mask.setPropertyWeight(0, 0.5f);
        Pose pose = new Pose(control.getPose().getLayout());
        Pose other = new Pose(control.getPose().getLayout());
        other.setPropertyValue(0, new float[]{0f, 1f, 0f});
        other.setPropertyValue(1, new float[]{0f});
        pose.blend(other, 1f, mask);
        float[] value = new float[3];
        pose.getPropertyValue(0, value);
        assertArrayEquals(new float[]{0.5f, 0.5f, 0f}, value);
        pose.getPropertyValue(1, value);
        assertEquals(1f, value[0]);
    }

    @Test
    public void testPropertiesOfClone() {
        Geometry box = new Geometry("box", new Box(1f, 1f, 1f));
        box.setMaterial(createMaterial(ColorRGBA.Blue));
        model.attachChild(box);
        addPropertyClip("color", new MaterialProperty("Color", 4, box.getMaterial()),
                1f, 0f, 0f, 1f, 0f, 1f, 0f, 1f);
        addClip("move", 1f, 0f, 1f, hips);
        play(new BlendSpace1D("x").add(0f, "color").add(1f, "move"));
        model.updateLogicalState(0f);
        assertEquals(ColorRGBA.Red, box.getMaterial().getParamValue("Color"));

        // The clone knows the value from before the animation.
        Node clone = (Node) model.clone();
        Material material = ((Geometry) clone.getChild("box")).getMaterial();
        assertNotSame(box.getMaterial(), material);
        clone.getControl(AnimationGraphControl.class).setParameter("x", 1f);
        clone.updateLogicalState(0.5f);
        assertEquals(ColorRGBA.Blue, material.getParamValue("Color"));
        assertEquals(ColorRGBA.Red, box.getMaterial().getParamValue("Color"));
    }

    /**
     * Copies must play on their own, and a saved model must load with its
     * graph.
     */
    @Test
    public void testCloneAndSave() {
        StateMachineNode states = createStates();
        states.addTransition("a", "b", 0.5f).when("go").whenGreater("speed", 2f);
        states.addState("layer", new LayerNode(new ClipNode("a"),
                new BlendSpace2D("x", "y").add(0f, 0f, "b").add(1f, 0f, "c")).setMask("spine", 1));
        AnimationGraphControl original = play(states);
        original.setParameter("speed", 3f);
        model.updateLogicalState(0.1f);

        Node clone = (Node) model.clone();
        Node loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(), model);
        loaded.getControl(AnimationGraphControl.class).setParameter("speed", 3f);
        for (Node copy : new Node[]{clone, loaded}) {
            AnimationGraphControl control = copy.getControl(AnimationGraphControl.class);
            assertNotSame(states, control.getRoot());
            Joint joint = copy.getControl(SkinningControl.class).getArmature().getJoint("hips");
            assertNotSame(hips, joint);
            control.trigger("go");
            copy.updateLogicalState(0.1f);
            copy.updateLogicalState(0.6f);
            assertEquals(1f, x(joint), 1e-6f);
            ((StateMachineNode) control.getRoot()).enter("layer", 0f);
            copy.updateLogicalState(0.1f);
            assertEquals("layer", ((StateMachineNode) control.getRoot()).getCurrentState());
        }
        model.updateLogicalState(0.1f);
        assertEquals("a", states.getCurrentState());
        assertEquals(0f, x(hips), 1e-6f);
    }

    @Test
    public void testSetTransform() {
        Pose pose = new Pose(new PoseLayout(armature, new ArrayList<>()));
        Transform transform = new Transform(new Vector3f(1f, 2f, 3f), turn(40f), new Vector3f(1f, 2f, 1f));
        pose.setTransform(1, transform);
        assertEquals(transform, pose.getTransform(1, new Transform()));
        assertEquals(Transform.IDENTITY, pose.getRootMotion(new Transform()));
    }

    /**
     * An event at the start of a clip must be reported although the clip fades
     * in, and only once.
     */
    @Test
    public void testEventAtStartOfTransition() {
        StateMachineNode states = createStates();
        composer.getAnimClip("b").addEvent(0f, "start");
        List<String> events = new ArrayList<>();
        play(states).addListener((control, clip, event, weight) -> events.add(event));
        model.updateLogicalState(0.1f);
        states.enter("b", 0.3f);
        for (int i = 0; i < 9; ++i) {
            model.updateLogicalState(0.1f);
        }
        assertEquals(Arrays.asList("start"), events);
    }

    @Test
    public void testCloneKeepsTrigger() {
        StateMachineNode states = createStates();
        states.addTransition("a", "b", 0f).when("go");
        play(states).trigger("go");
        AnimationGraphControl clone = ((Node) model.clone()).getControl(AnimationGraphControl.class);
        clone.getSpatial().updateLogicalState(0.1f);
        assertEquals("b", ((StateMachineNode) clone.getRoot()).getCurrentState());
        assertEquals(0f, clone.getParameter("go").get());
    }

    @Test
    public void testBlendSpaceAsFirstState() {
        addClip("intro", 1f, 0f, 0f, hips);
        addClip("idle", 1f, 0f, 0f, hips);
        StateMachineNode states = new StateMachineNode()
                .addState("intro", new BlendSpace1D("p").add(0f, "intro"))
                .addState("idle", "idle", true);
        states.addTransition("intro", "idle", 0.2f);
        play(states);
        model.updateLogicalState(0.1f);
        assertEquals("intro", states.getCurrentState());
        model.updateLogicalState(0.8f);
        model.updateLogicalState(0.01f);
        assertEquals("idle", states.getCurrentState());
    }

    /**
     * After a state machine was hidden, the pose from before must not be taken
     * for a sudden movement.
     */
    @Test
    public void testInterruptionAfterHiding() {
        StateMachineNode states = createStates();
        LayerNode layer = new LayerNode(new ClipNode("a"), states);
        play(layer);
        model.updateLogicalState(0.01f);
        layer.setWeight(0f);
        states.enter("b", 0f);
        for (int i = 0; i < 100; ++i) {
            model.updateLogicalState(0.01f);
        }
        layer.setWeight(1f);
        model.updateLogicalState(0.01f);
        states.enter("b", 0.3f);
        for (int i = 0; i < 40; ++i) {
            model.updateLogicalState(0.01f);
            assertEquals(1f, x(hips), 1e-4f);
        }
    }

    @Test
    public void testHiddenInputsStayInStep() {
        AnimClip still = new AnimClip("still");
        still.setTracks(new AnimTrack[]{new TransformTrack(hips, new float[]{0f},
            new Vector3f[]{new Vector3f()}, null, null)});
        composer.addAnimClip(still);
        addClip("walk", 1f, 0f, 1f, hips);
        addClip("run", 0.7f, 0f, 1f, hips);
        ClipNode walk = new ClipNode("walk");
        ClipNode run = new ClipNode("run");
        play(new BlendSpace1D("speed").add(0f, "still").add(1f, walk).add(2f, run));
        for (int i = 0; i < 77; ++i) {
            model.updateLogicalState(0.05f);
        }
        assertEquals(walk.getTime(), run.getTime() / 0.7, 1e-4);
    }

    /**
     * What a clip has changed must not become the rest pose, and what no clip
     * of the graph animates belongs to the application.
     */
    @Test
    public void testAnimatedSpatials() {
        Node door = new Node("door");
        Node lamp = new Node("lamp");
        model.attachChild(door);
        model.attachChild(lamp);
        String[] names = {"open", "swing"};
        Node[] targets = {door, lamp};
        for (int i = 0; i < 2; ++i) {
            AnimClip clip = new AnimClip(names[i]);
            clip.setTracks(new AnimTrack[]{new TransformTrack(targets[i], new float[]{0f, 1f},
                new Vector3f[]{new Vector3f(), new Vector3f(1f, 0f, 0f)}, null, null)});
            composer.addAnimClip(clip);
        }
        addClip("idle", 1f, 0f, 0f, hips);
        StateMachineNode states = new StateMachineNode()
                .addState("open", "open", false).addState("idle", "idle", true);
        AnimationGraphControl control = play(states);
        model.updateLogicalState(1f);
        assertEquals(1f, door.getLocalTranslation().x);
        lamp.setLocalTranslation(3f, 0f, 0f);

        Node clone = (Node) model.clone();
        ((StateMachineNode) clone.getControl(AnimationGraphControl.class).getRoot()).enter("idle", 0f);
        clone.updateLogicalState(0.1f);
        assertEquals(0f, clone.getChild("door").getLocalTranslation().x);

        control.invalidate();
        states.enter("idle", 0f);
        model.updateLogicalState(0.1f);
        assertEquals(0f, door.getLocalTranslation().x);
        assertEquals(3f, lamp.getLocalTranslation().x);
    }

    @Test
    public void testNestedStateMachines() {
        StateMachineNode inner = createStates();
        addClip("idle", 1f, 0f, 0f, hips);
        StateMachineNode outer = new StateMachineNode().addState("idle", "idle", true).addState("inner", inner);
        play(outer);
        model.updateLogicalState(0.1f);
        outer.enter("inner", 0.2f);
        inner.enter("b", 0.1f);
        model.updateLogicalState(0.1f);
        assertEquals("b", inner.getCurrentState());
    }

    @Test
    public void testFinishAfterChangingPlayback() {
        addClip("clip", 1f, 0f, 1f, hips);
        ClipNode node = new ClipNode("clip");
        List<String> finished = new ArrayList<>();
        play(node).addListener(new AnimationEventListener() {
            @Override
            public void onAnimationEvent(AnimationGraphControl source, AnimClip clip, String event,
                    float weight) {
            }

            @Override
            public void onClipFinished(AnimationGraphControl source, AnimClip clip) {
                finished.add(clip.getName());
            }
        });
        model.updateLogicalState(3.2f);
        node.setLooping(false);
        model.updateLogicalState(0.5f);
        assertEquals(0, finished.size());
        model.updateLogicalState(0.5f);
        model.updateLogicalState(0.5f);
        assertEquals(1, finished.size());
        node.setSpeed(-1f);
        model.updateLogicalState(0.5f);
        assertEquals(1, finished.size());
        model.updateLogicalState(0.6f);
        assertEquals(2, finished.size());
    }

    @Test
    public void testParameters() {
        StateMachineNode states = createStates();
        states.addTransition("a", "b", 0f).when("strafe");
        states.addTransition("b", "a", 0f).whenNot("strafe");
        AnimationGraphControl control = play(states);
        control.setParameter("strafe", -1f);
        control.setParameter("strafe", Float.NaN);
        for (int i = 0; i < 3; ++i) {
            model.updateLogicalState(0.1f);
            assertEquals("b", states.getCurrentState());
        }
        control.setParameter("strafe", 0f);
        model.updateLogicalState(0.1f);
        assertEquals("a", states.getCurrentState());
        assertThrows(IllegalArgumentException.class, () -> control.setSpeed(-1f));
    }

    @Test
    public void testChangeWeightParameter() {
        addClip("base", 1f, 0f, 0f, hips);
        addClip("wave", 1f, 1f, 1f, hips);
        LayerNode layer = new LayerNode(new ClipNode("base"), new ClipNode("wave")).setWeightParameter("wave");
        AnimationGraphControl control = play(layer);
        model.updateLogicalState(0.1f);
        layer.setWeightParameter("aim");
        control.setParameter("aim", 1f);
        model.updateLogicalState(0.1f);
        assertEquals(1f, x(hips), 1e-6f);

        layer.setMask(target -> true);
        assertThrows(IOException.class,
                () -> BinaryExporter.getInstance().save(layer, new ByteArrayOutputStream()));
    }
}
