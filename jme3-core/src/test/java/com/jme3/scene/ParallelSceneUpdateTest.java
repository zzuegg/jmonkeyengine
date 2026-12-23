/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.scene;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.TransformTrack;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.bounding.BoundingSphere;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.parallel.ParallelExecutor;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.control.AbstractControl;
import com.jme3.scene.control.ParallelControl;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.scene.threadwarden.IllegalThreadSceneGraphMutation;
import com.jme3.scene.threadwarden.SceneGraphThreadWarden;
import com.jme3.shader.VarType;
import com.jme3.system.JmeSystem;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Tests scene updates with {@link Node#setUpdateExecutor}, mostly by comparing
 * them to sequential updates of an identical scene.
 */
@Timeout(value = 120, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class ParallelSceneUpdateTest {

    private final AssetManager assetManager
            = JmeSystem.newAssetManager(DesktopAssetManager.class.getResource("/com/jme3/asset/Desktop.cfg"));
    private ParallelExecutor executor;

    @BeforeEach
    public void createExecutor() {
        executor = new ParallelExecutor(7);
    }

    @AfterEach
    public void closeExecutor() {
        executor.close();
        SceneGraphThreadWarden.reset();
    }

    /**
     * Scenes built and modified in the same way end up in the same state.
     */
    @Test
    public void testSameResultAsSequential() {
        for (int seed = 0; seed < 12; seed++) {
            TestScene sequential = new TestScene(seed);
            TestScene parallel = new TestScene(seed);
            parallel.root.setUpdateExecutor(executor);
            assert SceneGraphThreadWarden.setup(parallel.root);
            for (int frame = 0; frame < 25; frame++) {
                sequential.update(frame);
                parallel.update(frame);
                assertSameState(sequential.root, parallel.root);
            }
        }
    }

    private static void assertSameState(Spatial expected, Spatial actual) {
        String name = expected.getName();
        Assertions.assertEquals(name, actual.getName());
        Assertions.assertEquals(0, expected.refreshFlags, name);
        Assertions.assertEquals(0, actual.refreshFlags, name);
        Assertions.assertEquals(expected.worldTransform, actual.worldTransform, name);
        Assertions.assertEquals(String.valueOf(expected.worldBound), String.valueOf(actual.worldBound), name);
        Assertions.assertEquals(names(expected.worldLights), names(actual.worldLights), name);
        Assertions.assertEquals(expected.worldOverrides, actual.worldOverrides, name);
        if (expected instanceof Geometry) {
            Assertions.assertEquals(((Geometry) expected).getWorldMatrix(), ((Geometry) actual).getWorldMatrix());
        }
        if (expected instanceof Node) {
            List<Spatial> expectedChildren = ((Node) expected).getChildren();
            List<Spatial> actualChildren = ((Node) actual).getChildren();
            Assertions.assertEquals(expectedChildren.size(), actualChildren.size(), name);
            for (int i = 0; i < expectedChildren.size(); i++) {
                assertSameState(expectedChildren.get(i), actualChildren.get(i));
            }
        }
    }

    private static List<String> names(Iterable<Light> lights) {
        List<String> names = new ArrayList<>();
        for (Light light : lights) {
            names.add(light.getName());
        }
        return names;
    }

    /**
     * Animated clones, which share their animation data, end up in the same pose
     * as with sequential updates.
     */
    @Test
    public void testAnimatedClones() {
        for (int run = 0; run < 20; run++) {
            Node sequential = createCharacters();
            Node parallel = createCharacters();
            parallel.setUpdateExecutor(executor);
            for (int frame = 0; frame < 10; frame++) {
                sequential.updateLogicalState(0.07f);
                parallel.updateLogicalState(0.07f);
                sequential.updateGeometricState();
                parallel.updateGeometricState();
                assertSameState(sequential, parallel);
            }
            Node hand = (Node) ((Node) parallel.getChild(5)).getChild(0);
            Assertions.assertNotEquals(Quaternion.IDENTITY, hand.getWorldRotation());
        }
    }

    private static Node createCharacters() {
        int frames = 20;
        float[] times = new float[frames];
        Vector3f[] translations = new Vector3f[frames];
        Quaternion[] rotations = new Quaternion[frames];
        for (int i = 0; i < frames; i++) {
            times[i] = i * 0.1f;
            translations[i] = new Vector3f(0, 1, i);
            rotations[i] = new Quaternion().fromAngles(i * 0.05f, 0, 0);
        }
        Joint[] joints = new Joint[30];
        AnimTrack<?>[] tracks = new AnimTrack<?>[joints.length];
        for (int i = 0; i < joints.length; i++) {
            joints[i] = new Joint("joint" + i);
            if (i > 0) {
                joints[i - 1].addChild(joints[i]);
            }
            tracks[i] = new TransformTrack(joints[i], times, translations, rotations, null);
        }
        AnimClip clip = new AnimClip("clip");
        clip.setTracks(tracks);
        AnimComposer composer = new AnimComposer();
        composer.addAnimClip(clip);
        Node character = new Node("character");
        character.addControl(composer);
        SkinningControl skinning = new SkinningControl(new Armature(joints));
        character.addControl(skinning);
        skinning.getAttachmentsNode("joint29");

        Node root = new Node("root");
        for (int i = 0; i < 50; i++) {
            Node clone = (Node) character.clone();
            AnimComposer cloned = clone.getControl(AnimComposer.class);
            cloned.setCurrentAction("clip");
            cloned.setTime(i * 0.03);
            Assertions.assertTrue(cloned.canUpdateInParallel());
            root.attachChild(clone);
        }
        return root;
    }

    /**
     * Without parallel controls, the order of updates doesn't change.
     */
    @Test
    public void testOrderOfOrdinaryControls() {
        List<String> expected = runOrdinaryControls(null);
        List<String> actual = runOrdinaryControls(executor);
        Assertions.assertTrue(expected.size() > 1000);
        Assertions.assertEquals(expected, actual);
    }

    private static List<String> runOrdinaryControls(ParallelExecutor executor) {
        Random random = new Random(5);
        List<String> log = new ArrayList<>();
        Thread main = Thread.currentThread();
        Node root = new Node("root");
        root.setUpdateExecutor(executor);
        List<Node> nodes = new ArrayList<>();
        nodes.add(root);
        for (int i = 0; i < 1000; i++) {
            Node node = random.nextInt(4) == 0 ? new CustomNode("n" + i) : new Node("n" + i);
            for (int c = random.nextInt(4); c > 0; c--) {
                String id = i + "." + c;
                node.addControl(new TestControl(self -> {
                    Assertions.assertSame(main, Thread.currentThread());
                    log.add(id);
                    if (id.endsWith("7.1") && self.getNumControls() < 10) {
                        // Changes during the update have the same effect, too.
                        nodes.get(1 + id.length() * 50).addControl(new TestControl(s -> log.add("added " + id)));
                    }
                }));
            }
            nodes.get(random.nextInt(nodes.size())).attachChild(node);
            nodes.add(node);
        }
        root.updateLogicalState(1);
        root.updateLogicalState(1);
        return log;
    }

    /**
     * Controls that need the main thread stay there, and never overlap with
     * parallel ones. The order within a spatial and its ancestors is kept.
     */
    @Test
    public void testMixedControls() {
        Random random = new Random(9);
        Thread main = Thread.currentThread();
        Set<Thread> threads = ConcurrentHashMap.newKeySet();
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        int[] mainCounter = {0};
        int[] updates = new int[3000];

        Node root = new Node("root");
        root.setUpdateExecutor(executor);
        List<Node> nodes = new ArrayList<>();
        nodes.add(root);
        for (int i = 0; i < updates.length; i++) {
            int index = i;
            Node node = new Node("n" + i);
            Node parent = nodes.get(random.nextInt(Math.min(nodes.size(), 300)));
            int parentIndex = nodes.indexOf(parent) - 1;
            int count = 1 + random.nextInt(4);
            for (int c = 0; c < count; c++) {
                int position = c;
                boolean parallel = random.nextInt(3) > 0;
                TestControl.Action action = self -> {
                    try {
                        // updates[] is not synchronized on purpose
                        int frame = mainFrame(updates, parentIndex);
                        Assertions.assertEquals(position, updates[index] % 10);
                        if (frame >= 0) {
                            Assertions.assertTrue(frame > updates[index] / 10, "parent first");
                        }
                        updates[index] += position == count - 1 ? 10 - position : 1;
                        self.rotate(0.1f, 0.2f, 0.3f);
                        self.getWorldTranslation();
                        if (!parallel) {
                            Assertions.assertSame(main, Thread.currentThread());
                            mainCounter[0]++;
                        } else {
                            threads.add(Thread.currentThread());
                        }
                    } catch (Throwable t) {
                        errors.add(t);
                    }
                };
                node.addControl(parallel ? new ParallelTestControl(action) : new TestControl(action));
            }
            parent.attachChild(node);
            nodes.add(node);
        }
        for (int frame = 1; frame <= 50; frame++) {
            root.updateLogicalState(1);
            root.updateGeometricState();
            Assertions.assertEquals(Collections.emptyList(), errors);
            for (int update : updates) {
                Assertions.assertEquals(frame * 10, update);
            }
        }
        Assertions.assertTrue(threads.size() > 1, "nothing ran in parallel");
    }

    private static int mainFrame(int[] updates, int index) {
        return index < 0 ? -1 : updates[index] / 10;
    }

    /**
     * Unknown update methods are called on the main thread, but the branches
     * below are still updated, and annotated classes can use any thread.
     */
    @Test
    public void testCustomClasses() {
        Thread main = Thread.currentThread();
        Node root = new Node("root");
        root.setUpdateExecutor(executor);
        List<CustomNode> customNodes = new ArrayList<>();
        List<Geometry> geometries = new ArrayList<>();
        Box box = new Box(1, 1, 1);
        for (int i = 0; i < 200; i++) {
            CustomNode node = i % 2 == 0 ? new CustomNode("c" + i) : new SafeNode("s" + i);
            for (int j = 0; j < 30; j++) {
                Geometry geometry = new Geometry("g", box);
                geometry.setLocalTranslation(j, 0, 0);
                node.attachChild(geometry);
                geometries.add(geometry);
            }
            customNodes.add(node);
            root.attachChild(node);
        }
        for (int frame = 0; frame < 20; frame++) {
            for (CustomNode node : customNodes) {
                node.move(0, 1, 0);
            }
            root.updateLogicalState(1);
            root.updateGeometricState();
            for (CustomNode node : customNodes) {
                Assertions.assertEquals(frame + 1, node.geometricUpdates);
                Assertions.assertNull(node.parallelUpdate);
                if (!(node instanceof SafeNode)) {
                    Assertions.assertSame(main, node.geometricThread);
                    Assertions.assertSame(main, node.logicalThread);
                }
            }
            for (Geometry geometry : geometries) {
                Assertions.assertEquals(frame + 1f, geometry.worldTransform.getTranslation().y);
            }
        }
    }

    /**
     * Grouped geometries share state with their group node, and spatials with
     * unknown update methods can be anywhere below one.
     */
    @Test
    public void testGroupNodes() {
        Thread main = Thread.currentThread();
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setBoolean("UseInstancing", true);
        Box box = new Box(1, 1, 1);
        Node root = new Node("root");
        root.setUpdateExecutor(executor);
        List<CustomNode> customNodes = new ArrayList<>();
        List<Geometry> geometries = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            InstancedNode group = new InstancedNode("group" + i);
            for (int j = 0; j < 20; j++) {
                Node node = new Node("node");
                Geometry geometry = new Geometry("geometry", box);
                geometry.setMaterial(material);
                node.attachChild(geometry);
                node.addControl(new ParallelTestControl(self -> self.move(1, 0, 0)));
                group.attachChild(node);
                geometries.add(geometry);
            }
            CustomNode custom = new CustomNode("custom");
            group.attachChild(custom);
            customNodes.add(custom);
            group.instance();
            root.attachChild(group);
        }
        assert SceneGraphThreadWarden.setup(root);
        for (int frame = 1; frame <= 20; frame++) {
            root.move(0, 1, 0);
            root.updateLogicalState(1);
            root.updateGeometricState();
            for (CustomNode custom : customNodes) {
                Assertions.assertSame(main, custom.geometricThread);
            }
            for (Geometry geometry : geometries) {
                Assertions.assertEquals(new Vector3f(frame, frame, 0), geometry.getWorldTranslation());
            }
        }
    }

    /**
     * Custom update methods are called even if the spatial hasn't changed, as
     * without an executor.
     */
    @Test
    public void testCustomUpdateOfUnchangedSpatial() {
        Node root = new Node("root");
        root.setUpdateExecutor(executor);
        CustomNode custom = new CustomNode("custom");
        Node other = new Node("other");
        root.attachChild(custom);
        root.attachChild(other);
        for (int frame = 1; frame <= 5; frame++) {
            other.move(1, 0, 0);
            root.updateGeometricState();
            Assertions.assertEquals(frame, custom.geometricUpdates);
        }
    }

    /**
     * A clip that animates something outside of the model is not parallel.
     */
    @Test
    public void testClipWithForeignTarget() {
        Node model = new Node("model");
        Node inside = new Node("inside");
        Node outside = new Node("outside");
        model.attachChild(inside);
        AnimComposer composer = new AnimComposer();
        model.addControl(composer);
        for (Node target : new Node[]{model, inside, outside}) {
            AnimClip clip = new AnimClip(target.getName());
            clip.setTracks(new AnimTrack<?>[]{new TransformTrack(target, new float[]{0, 1},
                new Vector3f[]{new Vector3f(), new Vector3f(1, 1, 1)}, null, null)});
            composer.addAnimClip(clip);
            composer.setCurrentAction(target.getName());
            Assertions.assertEquals(target != outside, composer.canUpdateInParallel());
        }
    }

    /**
     * Assertions report controls that break the rules.
     */
    @Test
    public void testViolationsAreReported() {
        for (boolean violate : new boolean[]{false, true}) {
            Node root = new Node("root");
            Node other = new Node("other");
            root.attachChild(other);
            for (int i = 0; i < 20; i++) {
                Node node = new Node("n" + i);
                Node child = new Node("child");
                node.attachChild(child);
                node.addControl(new ParallelTestControl(self -> {
                    child.move(1, 1, 1);
                    child.attachChild(new Node("new"));
                    child.detachAllChildren();
                    if (violate) {
                        other.move(1, 0, 0);
                    }
                }));
                root.attachChild(node);
            }
            root.setUpdateExecutor(executor);
            SceneGraphThreadWarden.setup(root);
            if (violate) {
                Assertions.assertThrows(IllegalThreadSceneGraphMutation.class, () -> root.updateLogicalState(1));
            } else {
                root.updateLogicalState(1);
                root.updateGeometricState();
            }
        }
    }

    /**
     * An exception in a control reaches the caller, and the next update works.
     */
    @Test
    public void testExceptionInControl() {
        boolean[] fail = {true};
        List<String> ran = Collections.synchronizedList(new ArrayList<>());
        Node root = new Node("root");
        root.setUpdateExecutor(executor);
        for (int i = 0; i < 50; i++) {
            Node node = new Node("n" + i);
            node.addControl(new ParallelTestControl(self -> {
                if (fail[0] && self.getName().equals("n20")) {
                    throw new UnsupportedOperationException();
                }
                ran.add(self.getName());
            }));
            root.attachChild(node);
        }
        Assertions.assertThrows(UnsupportedOperationException.class, () -> root.updateLogicalState(1));
        fail[0] = false;
        ran.clear();
        root.updateLogicalState(1);
        Assertions.assertEquals(50, ran.size());
    }

    @Test
    public void testExecutorIsNotCloned() {
        Node root = new Node("root");
        root.setUpdateExecutor(executor);
        Assertions.assertSame(executor, root.getUpdateExecutor());
        Assertions.assertNull(root.clone(false).getUpdateExecutor());
        Assertions.assertNull(((Node) root.deepClone()).getUpdateExecutor());
        Assertions.assertSame(executor, root.getUpdateExecutor());
        root.setUpdateExecutor(null);
        Assertions.assertNull(root.getUpdateExecutor());
    }

    /**
     * A random scene, and random changes to it.
     */
    private class TestScene {

        final Node root = new Node("root");
        final List<Spatial> spatials = new ArrayList<>();
        final List<Light> lights = new ArrayList<>();
        final Random random;

        TestScene(int seed) {
            random = new Random(seed);
            Mesh[] meshes = {new Box(1, 2, 3), new Box(4, 1, 1), new Box(1, 1, 1)};
            meshes[2].setBound(new BoundingSphere());
            meshes[2].updateBound();
            Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");

            for (int i = 0; i < 40; i++) {
                Light light;
                switch (i % 8) {
                    case 0:
                        light = new AmbientLight();
                        break;
                    case 1:
                        light = new DirectionalLight(Vector3f.UNIT_X);
                        break;
                    case 2:
                        light = new SpotLight(randomVector(100), Vector3f.UNIT_X);
                        break;
                    default:
                        light = new PointLight(randomVector(100), i % 5 == 0);
                        break;
                }
                light.setName("light" + i);
                lights.add(light);
            }

            List<Node> nodes = new ArrayList<>();
            nodes.add(root);
            for (int i = 0; i < 3000; i++) {
                Spatial spatial;
                int type = random.nextInt(100);
                if (type < 70) {
                    spatial = newGeometry(i, meshes, material);
                } else if (type < 95) {
                    spatial = new Node("node" + i);
                } else if (type < 97) {
                    spatial = new CustomNode("custom" + i);
                } else {
                    Node group = type < 99 ? new BatchNode("batch" + i) : new InstancedNode("instanced" + i);
                    for (int j = 0; j < 10; j++) {
                        Geometry geometry = newGeometry(j, meshes, material);
                        group.attachChild(geometry);
                        spatials.add(geometry);
                    }
                    if (group instanceof BatchNode) {
                        ((BatchNode) group).batch();
                    }
                    spatial = group;
                }
                Node parent = nodes.get(random.nextInt(nodes.size()));
                parent.attachChild(spatial);
                spatials.add(spatial);
                if (spatial.getClass() == Node.class || spatial instanceof CustomNode) {
                    nodes.add((Node) spatial);
                }
                if (random.nextInt(4) == 0) {
                    float speed = random.nextFloat();
                    spatial.addControl(new ParallelTestControl(self -> {
                        self.rotate(0, speed, 0);
                        Vector3f position = self.getWorldTranslation();
                        self.move(position.y * 0.01f, 0.1f, position.x * 0.01f);
                    }));
                }
            }
            root.addLight(lights.get(3));
            root.addLight(lights.get(4));
        }

        private Geometry newGeometry(int i, Mesh[] meshes, Material material) {
            Geometry geometry = new Geometry("geometry" + i, meshes[random.nextInt(2 + i % 2)]);
            geometry.setMaterial(material);
            geometry.setLocalTranslation(randomVector(20));
            return geometry;
        }

        private Vector3f randomVector(float range) {
            return new Vector3f(random.nextFloat(), random.nextFloat(), random.nextFloat())
                    .multLocal(2 * range).subtractLocal(range, range, range);
        }

        void update(int frame) {
            int changes = frame % 4 == 3 ? 0 : 1 << random.nextInt(10);
            for (int i = 0; i < changes; i++) {
                Spatial spatial = spatials.get(random.nextInt(spatials.size()));
                switch (random.nextInt(6)) {
                    case 0:
                        spatial.setLocalTranslation(randomVector(20));
                        break;
                    case 1:
                        spatial.setLocalRotation(new Quaternion().fromAngles(random.nextFloat(), 1, 2));
                        break;
                    case 2:
                        spatial.setLocalScale(0.5f + random.nextFloat());
                        break;
                    case 3:
                        Light light = lights.get(random.nextInt(lights.size()));
                        if (names(spatial.getLocalLightList()).contains(light.getName())) {
                            spatial.removeLight(light);
                        } else {
                            spatial.addLight(light);
                        }
                        break;
                    case 4:
                        spatial.addMatParamOverride(new MatParamOverride(VarType.Int, "p" + random.nextInt(3), i));
                        break;
                    default:
                        Node parent = spatial.getParent();
                        if (parent != null && parent.getClass() == Node.class) {
                            // Move to the end
                            spatial.removeFromParent();
                            parent.attachChild(spatial);
                        }
                        break;
                }
            }
            root.updateLogicalState(0.1f);
            root.updateGeometricState();
        }
    }

    /**
     * Overrides update methods, like a class from an application might do.
     */
    private static class CustomNode extends Node {

        private int geometricUpdates = 0;
        private Thread geometricThread;
        private Thread logicalThread;

        CustomNode(String name) {
            super(name);
        }

        @Override
        public void updateLogicalState(float tpf) {
            super.updateLogicalState(tpf);
            logicalThread = Thread.currentThread();
        }

        @Override
        public void updateGeometricState() {
            super.updateGeometricState();
            geometricUpdates++;
            geometricThread = Thread.currentThread();
        }
    }

    @ParallelUpdateSafe
    private static class SafeNode extends CustomNode {

        SafeNode(String name) {
            super(name);
        }
    }

    private static class TestControl extends AbstractControl {

        interface Action {
            void run(Spatial spatial);
        }

        private final Action action;

        TestControl(Action action) {
            this.action = action;
        }

        @Override
        protected void controlUpdate(float tpf) {
            action.run(spatial);
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
        }
    }

    private static class ParallelTestControl extends TestControl implements ParallelControl {

        ParallelTestControl(Action action) {
            super(action);
        }

        @Override
        public boolean canUpdateInParallel() {
            return true;
        }
    }
}
