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
package com.jme3.app.state;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.math.Vector3f;
import com.jme3.parallel.ParallelExecutor;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import com.jme3.scene.control.ParallelControl;
import com.jme3.scene.threadwarden.IllegalThreadSceneGraphMutation;
import com.jme3.scene.threadwarden.SceneGraphThreadWarden;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Tests updates of {@link ParallelAppState} and {@link MultiThreadingAppState}.
 */
@Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class ParallelAppStateTest {

    private final Application app = new TestApplication();
    private final AppStateManager manager = app.getStateManager();
    private final List<String> log = Collections.synchronizedList(new ArrayList<>());
    private ParallelExecutor executor;

    @BeforeEach
    public void createExecutor() {
        executor = new ParallelExecutor(3);
    }

    @AfterEach
    public void closeExecutor() {
        executor.close();
        SceneGraphThreadWarden.reset();
    }

    /**
     * Independent states overlap in time.
     */
    @Test
    public void testIndependentStatesRunTogether() {
        manager.setParallelExecutor(executor);
        CyclicBarrier barrier = new CyclicBarrier(3);
        for (int i = 0; i < 3; i++) {
            manager.attach(new TestState("s" + i, access -> access.reads("shared"), () -> await(barrier)));
        }
        manager.update(1);
        manager.update(1);
        Assertions.assertEquals(12, log.size());
        // The changes are applied in order.
        Assertions.assertEquals(List.of("apply s0", "apply s1", "apply s2"), log.subList(3, 6));
    }

    /**
     * All combinations of access that require an order.
     */
    @Test
    public void testConflictingStatesRunInOrder() {
        for (ParallelExecutor used : new ParallelExecutor[]{null, executor}) {
            TestApplication application = new TestApplication();
            AppStateManager states = application.getStateManager();
            states.setParallelExecutor(used);
            int[] counter = {0};
            TestState first = new TestState("writer", access -> access.writes("a"), () -> runStep(counter, 0));
            states.attach(first);
            states.attach(new TestState("reader", access -> access.reads("a").writes("b"), () -> runStep(counter, 1)));
            states.attach(new TestState("writer2", access -> access.writes("b"), () -> runStep(counter, 2)));
            states.attach(new TestState("other", access -> access.reads("b").mainThread(), () -> runStep(counter, 3)));
            // By class, including superclasses, everything above
            states.attach(new TestState("class", access -> access.reads(AppState.class), () -> runStep(counter, 4)));
            states.attach(new TestState("instance", access -> access.reads(first).writes(String.class),
                    () -> runStep(counter, 5)));
            for (int i = 0; i < 20; i++) {
                counter[0] = 0;
                states.update(1);
                Assertions.assertEquals(6, counter[0]);
            }
        }
    }

    /**
     * Checks that all previous states are done. The counter isn't synchronized,
     * on purpose.
     */
    private static void runStep(int[] counter, int expected) {
        Assertions.assertEquals(expected, counter[0]);
        Thread.yield();
        counter[0] = expected + 1;
    }

    /**
     * Ordinary states separate groups of parallel states and use the main thread.
     */
    @Test
    public void testOrdinaryStates() {
        Thread main = Thread.currentThread();
        for (ParallelExecutor used : new ParallelExecutor[]{null, executor}) {
            manager.setParallelExecutor(used);
            log.clear();
            List<AppState> states = new ArrayList<>();
            states.add(new TestState("a", access -> { }, () -> { }));
            states.add(new AbstractAppState() {
                @Override
                public void update(float tpf) {
                    Assertions.assertSame(main, Thread.currentThread());
                    log.add("ordinary");
                }
            });
            states.add(new TestState("b", access -> access.mainThread(),
                    () -> Assertions.assertSame(main, Thread.currentThread())));
            TestState disabled = new TestState("c", access -> { }, () -> { });
            disabled.setEnabled(false);
            states.add(disabled);
            manager.attachAll(states);
            manager.update(1);
            Assertions.assertEquals(List.of("update a", "apply a", "ordinary", "update b", "apply b"), log);

            // Changes of the attached states are noticed.
            log.clear();
            manager.detach(states.get(1));
            disabled.setEnabled(true);
            manager.update(1);
            Assertions.assertEquals(6, log.size());
            Assertions.assertEquals(List.of("apply a", "apply b", "apply c"), log.subList(3, 6));
            for (AppState state : states) {
                manager.detach(state);
            }
            manager.update(1);
        }
    }

    @Test
    public void testExceptionReachesTheCaller() {
        manager.setParallelExecutor(executor);
        boolean[] fail = {true};
        manager.attach(new TestState("a", access -> { }, () -> {
            if (fail[0]) {
                throw new UnsupportedOperationException();
            }
        }));
        manager.attach(new TestState("b", access -> { }, () -> { }));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> manager.update(1));
        Assertions.assertFalse(log.contains("apply b"));
        fail[0] = false;
        log.clear();
        manager.update(1);
        Assertions.assertEquals(4, log.size());
    }

    /**
     * Only states that declare it may modify the scene.
     */
    @Test
    public void testSceneAccessIsChecked() {
        manager.setParallelExecutor(executor);
        Node root = new Node("root");
        Node child = new Node("child");
        root.attachChild(child);
        SceneGraphThreadWarden.setup(root);

        TestState writer = new TestState("writer", access -> access.writes(AppStateAccess.SCENE),
                () -> child.attachChild(new Node("new")));
        manager.attach(writer);
        manager.attach(new TestState("idle", access -> { }, () -> { }));
        for (int i = 0; i < 50; i++) {
            manager.update(1);
        }
        Assertions.assertEquals(50, child.getQuantity());
        manager.detach(writer);

        manager.attach(new TestState("undeclared", access -> access.reads(AppStateAccess.SCENE),
                () -> child.move(1, 1, 1)));
        Assertions.assertThrows(IllegalThreadSceneGraphMutation.class, () -> manager.update(1));
    }

    /**
     * Permission to modify the scene extends to nested work on other threads.
     */
    @Test
    public void testNestedWorkOfSceneWriter() {
        manager.setParallelExecutor(executor);
        Node root = new Node("root");
        for (int i = 0; i < 64; i++) {
            root.attachChild(new Node("n" + i));
        }
        root.updateGeometricState();
        SceneGraphThreadWarden.setup(root);
        CyclicBarrier barrier = new CyclicBarrier(4);
        manager.attach(new TestState("writer", access -> access.writes(AppStateAccess.SCENE),
                () -> executor.parallelFor(4, 1, (from, to) -> {
                    await(barrier); // so that all threads take part
                    root.getChild(from).setLocalTranslation(1, 0, 0);
                })));
        manager.attach(new TestState("idle", access -> { }, () -> { }));
        manager.update(1);
        Assertions.assertEquals(1f, root.getChild(3).getWorldTranslation().x);
    }

    /**
     * Two types conflict if they can have a common instance.
     */
    @Test
    public void testAccessByType() {
        Assertions.assertTrue(conflict(Number.class, Integer.class));
        Assertions.assertTrue(conflict(Integer.class, Number.class));
        Assertions.assertTrue(conflict(Number.class, 5));
        Assertions.assertTrue(conflict(Runnable.class, Number.class));
        Assertions.assertTrue(conflict(Runnable.class, Comparable.class));
        Assertions.assertFalse(conflict(Runnable.class, String.class));
        Assertions.assertFalse(conflict(Number.class, String.class));
        Assertions.assertFalse(conflict(Number.class, "5"));
        Assertions.assertTrue(conflict("a", "a"));
        Assertions.assertFalse(conflict("a", "b"));
    }

    private static boolean conflict(Object written, Object read) {
        AppStateAccess first = new AppStateAccess(new AbstractAppState() { }).writes(written);
        AppStateAccess second = new AppStateAccess(new AbstractAppState() { }).reads(read);
        Assertions.assertEquals(first.conflictsWith(second), second.conflictsWith(first));
        return first.conflictsWith(second);
    }

    /**
     * Runs a complete application. Several states read world transforms that
     * other states and controls have changed.
     */
    @Test
    public void testApplication() throws InterruptedException {
        int frames = 200;
        CountDownLatch done = new CountDownLatch(1);
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        int[] count = {0};
        SimpleApplication application = new SimpleApplication(new MultiThreadingAppState(executor)) {
            @Override
            public void simpleInitApp() {
                Node[] nodes = new Node[100];
                for (int i = 0; i < nodes.length; i++) {
                    nodes[i] = new Node("n" + i);
                    Node child = new Node("child");
                    child.setLocalTranslation(1, 0, 0);
                    nodes[i].attachChild(child);
                    nodes[i].addControl(new MoveControl());
                    rootNode.attachChild(nodes[i]);
                }
                stateManager.attach(new TestState("mover", access -> access.writes(AppStateAccess.SCENE),
                        () -> rootNode.move(0, 1, 0)));
                for (int s = 0; s < 6; s++) {
                    stateManager.attach(new TestState("reader" + s, access -> access.reads(AppStateAccess.SCENE),
                            () -> {
                                Vector3f expected = new Vector3f(1, count[0] + 1, count[0]);
                                for (Node node : nodes) {
                                    Assertions.assertEquals(expected, node.getChild(0).getWorldTranslation());
                                }
                            }));
                }
            }

            @Override
            public void simpleUpdate(float tpf) {
                Assertions.assertSame(executor, rootNode.getUpdateExecutor());
                if (++count[0] == frames) {
                    stop();
                }
            }

            @Override
            public void handleError(String message, Throwable t) {
                errors.add(t);
                stop();
            }

            @Override
            public void destroy() {
                super.destroy();
                errors.addAll(rootNode.getUpdateExecutor() == null
                        ? List.of() : List.of(new AssertionError("executor still set")));
                done.countDown();
            }
        };
        application.setShowSettings(false);
        AppSettings settings = new AppSettings(true);
        settings.setFrameRate(10_000);
        application.setSettings(settings);
        application.start(JmeContext.Type.Headless);
        Assertions.assertTrue(done.await(50, TimeUnit.SECONDS));
        Assertions.assertEquals(List.of(), errors);
        Assertions.assertEquals(frames, count[0]);
    }

    /**
     * The state can be turned off and on, and closes only its own executor.
     */
    @Test
    public void testMultiThreadingAppStateLifecycle() {
        MultiThreadingAppState state = new MultiThreadingAppState();
        manager.attach(state);
        manager.update(1);
        ParallelExecutor own = state.getExecutor();
        Assertions.assertSame(own, manager.getParallelExecutor());
        state.setEnabled(false);
        Assertions.assertNull(manager.getParallelExecutor());
        state.setEnabled(true);
        Assertions.assertSame(own, manager.getParallelExecutor());
        manager.detach(state);
        manager.update(1);
        Assertions.assertNull(manager.getParallelExecutor());
        Assertions.assertEquals(1, own.getParallelism());

        manager.attach(new MultiThreadingAppState(executor));
        manager.update(1);
        manager.cleanup();
        Assertions.assertEquals(4, executor.getParallelism());
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(20, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static class TestApplication extends SimpleApplication {

        TestApplication() {
            super(new AppState[0]);
        }

        @Override
        public void simpleInitApp() {
        }
    }

    private class TestState extends AbstractAppState implements ParallelAppState {

        private final String name;
        private final Consumer<AppStateAccess> declaration;
        private final Runnable action;

        TestState(String name, Consumer<AppStateAccess> declaration, Runnable action) {
            this.name = name;
            this.declaration = declaration;
            this.action = action;
        }

        @Override
        public void declareAccess(AppStateAccess access) {
            declaration.accept(access);
        }

        @Override
        public void update(float tpf) {
            action.run();
            log.add("update " + name);
        }

        @Override
        public void applyUpdate(float tpf) {
            log.add("apply " + name);
        }
    }

    private static class MoveControl extends AbstractControl implements ParallelControl {

        @Override
        public boolean canUpdateInParallel() {
            return true;
        }

        @Override
        protected void controlUpdate(float tpf) {
            Spatial moved = spatial;
            moved.move(0, 0, 1);
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
        }
    }
}
