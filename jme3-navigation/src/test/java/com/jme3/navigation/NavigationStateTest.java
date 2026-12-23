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
package com.jme3.navigation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.terrain.streaming.NoiseTileSource;
import com.jme3.terrain.streaming.StreamingTerrain;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Tests keeping a navigation mesh up to date.
 */
public class NavigationStateTest {

    private static final Vector3f START = new Vector3f(-10f, 0f, -10f);
    private static final Vector3f GOAL = new Vector3f(-10f, 0f, 10f);

    private NavigationState state;

    private NavigationState create() {
        state = new NavigationState(new NavMeshSettings());
        return state;
    }

    @AfterEach
    public void stop() {
        if (state != null) {
            state.stop();
        }
    }

    /** Does what an application does, until nothing is left to do. */
    private void updateUntilDone() throws InterruptedException {
        for (int i = 0; i < 2000; ++i) {
            state.update(0.2f);
            if (state.getPendingTiles() == 0) {
                return;
            }
            Thread.sleep(5L);
        }
        throw new AssertionError(state.getPendingTiles() + " tiles are still waiting");
    }

    /** A wall across the floor with a hole of 3 units in the middle. */
    private static Node room() {
        Node scene = NavMeshTest.floor();
        scene.attachChild(NavMeshTest.box(-20f, 0f, -0.5f, -1.5f, 3f, 0.5f));
        scene.attachChild(NavMeshTest.box(1.5f, 0f, -0.5f, 20f, 3f, 0.5f));
        return scene;
    }

    private static void assertSameMesh(NavMesh expected, NavMesh actual) {
        for (float x = -19f; x < 20f; x += 1.5f) {
            for (float z = -19f; z < 20f; z += 1.5f) {
                Vector3f point = new Vector3f(x, 0f, z);
                Vector3f a = expected.findNearest(point, 3f);
                Vector3f b = actual.findNearest(point, 3f);
                assertEquals(a == null, b == null, point.toString());
                if (a != null) {
                    NavMeshTest.assertClose(a, b, 0.01f);
                }
            }
        }
    }

    @Test
    public void testSameAsBuilder() throws Exception {
        Node scene = room();
        create().addScene(scene);
        assertTrue(state.getPendingTiles() > 0);
        updateUntilDone();
        assertSameMesh(NavMeshTest.build(scene), state.getNavMesh());
    }

    @Test
    public void testDoor() throws Exception {
        create().addScene(room());
        Geometry door = NavMeshTest.box(-1.5f, 0f, -0.2f, 1.5f, 3f, 0.2f);
        NavArea.set(door, NavArea.NOT_WALKABLE);
        state.addObstacle(door);
        state.finishUpdates();
        NavMesh navMesh = state.getNavMesh();
        assertFalse(navMesh.findPath(START, GOAL).isComplete());

        door.move(0f, 5f, 0f);
        updateUntilDone();
        assertTrue(navMesh.findPath(START, GOAL).isComplete());

        door.move(0f, -5f, 0f);
        state.finishUpdates();
        assertFalse(navMesh.findPath(START, GOAL).isComplete());

        // Turns on its hinge
        door.setLocalTranslation(-1.5f, 0f, 1.5f);
        door.rotate(0f, FastMath.HALF_PI, 0f);
        updateUntilDone();
        assertTrue(navMesh.findPath(START, GOAL).isComplete());

        door.setLocalTranslation(0f, 0f, 0f);
        door.setLocalRotation(com.jme3.math.Quaternion.IDENTITY);
        state.finishUpdates();
        assertFalse(navMesh.findPath(START, GOAL).isComplete());

        state.removeObstacle(door);
        updateUntilDone();
        assertTrue(navMesh.findPath(START, GOAL).isComplete());
        assertSame(navMesh, state.getNavMesh());
    }

    @Test
    public void testOnlyChangedTilesAreBuilt() {
        create().addScene(NavMeshTest.floor());
        Geometry crate = NavMeshTest.box(-0.5f, 0f, -0.5f, 0.5f, 1f, 0.5f);
        crate.setLocalTranslation(6f, 0f, 6f);
        state.addObstacle(crate);
        state.finishUpdates();
        int version = state.getNavMesh().getVersion();

        crate.move(0.05f, 0f, 0.05f); // less than what makes a difference
        state.finishUpdates();
        assertEquals(version, state.getNavMesh().getVersion());
        crate.move(0.5f, 0f, 0f); // in the middle of a tile
        state.finishUpdates();
        assertEquals(version + 1, state.getNavMesh().getVersion());
    }

    @Test
    public void testManyMovingObstacles() throws Exception {
        create().addScene(NavMeshTest.floor());
        List<Geometry> crates = new ArrayList<>();
        for (int i = 0; i < 20; ++i) {
            Geometry crate = NavMeshTest.box(-0.5f, 0f, -0.5f, 0.5f, 1f, 0.5f);
            crates.add(crate);
            state.addObstacle(crate);
        }
        for (int frame = 0; frame < 60; ++frame) {
            for (int i = 0; i < crates.size(); ++i) {
                crates.get(i).setLocalTranslation(15f * FastMath.sin(i + frame * 0.05f), 0f,
                        15f * FastMath.cos(i * 1.7f + frame * 0.03f));
            }
            state.update(0.05f);
            Thread.sleep(2L);
        }
        state.finishUpdates();
        Node all = NavMeshTest.floor();
        crates.forEach(all::attachChild);
        assertSameMesh(NavMeshTest.build(all), state.getNavMesh());
    }

    @Test
    public void testScenesComeAndGo() throws Exception {
        create().addScene(NavMeshTest.floor());
        Node house = new Node("House");
        house.attachChild(NavMeshTest.box(30f, -1f, -5f, 40f, 0f, 5f));
        house.attachChild(NavMeshTest.box(20f, -1f, -1f, 30f, 0f, 1f)); // the way to it
        Vector3f inside = new Vector3f(35f, 0f, 0f);
        state.finishUpdates();
        assertNull(state.getNavMesh().findNearest(inside, 2f));
        state.addScene(house);
        updateUntilDone();
        assertTrue(state.getNavMesh().findPath(START, inside).isComplete());

        house.getChild(1).removeFromParent();
        state.addScene(house); // again, because it has changed
        updateUntilDone();
        assertFalse(state.getNavMesh().findPath(START, inside).isComplete());
        state.removeScene(house);
        updateUntilDone();
        assertNull(state.getNavMesh().findNearest(inside, 2f));
        assertSameMesh(NavMeshTest.build(NavMeshTest.floor()), state.getNavMesh());
    }

    @Test
    public void testVolumesAndLinks() {
        create().addScene(NavMeshTest.floor());
        NavLink link = new NavLink("jump", new Vector3f(-10f, 0f, 0f), new Vector3f(10f, 0f, 0f));
        state.getNavMesh().addLink(link);
        assertFalse(state.getNavMesh().isConnected(link)); // there is no ground yet
        state.finishUpdates();
        assertTrue(state.getNavMesh().isConnected(link));

        NavVolume lake = new NavVolume(
                new BoundingBox(new Vector3f(-10f, 0f, 0f), 3f, 1f, 3f), NavArea.NOT_WALKABLE);
        state.addVolume(lake);
        state.finishUpdates();
        assertFalse(state.getNavMesh().isConnected(link));
        state.removeVolume(lake);
        state.finishUpdates();
        assertTrue(state.getNavMesh().isConnected(link));
    }

    @Test
    public void testContinueWithBuiltMesh() {
        Node scene = room();
        NavMesh navMesh = NavMeshTest.build(scene);
        int version = navMesh.getVersion();
        state = new NavigationState(navMesh, scene);
        assertEquals(0, state.getPendingTiles());
        Geometry door = NavMeshTest.box(-1.5f, 0f, -0.2f, 1.5f, 3f, 0.2f);
        NavArea.set(door, NavArea.NOT_WALKABLE);
        state.addObstacle(door);
        state.finishUpdates();
        assertTrue(navMesh.getVersion() - version <= 4); // only the tiles that the door touches
        assertFalse(navMesh.findPath(START, GOAL).isComplete());
        state.removeObstacle(door);
        state.finishUpdates();
        assertTrue(navMesh.findPath(START, GOAL).isComplete());
    }

    @Test
    public void testEndlessTerrain() throws Exception {
        AtomicInteger loads = new AtomicInteger();
        StreamingTerrain terrain = new StreamingTerrain("Endless",
                new NoiseTileSource(64, 4, 1, 100f, 5f) {
            @Override
            public boolean loadTile(int level, int x, int z, float[] heights) {
                loads.incrementAndGet();
                return super.loadTile(level, x, z, heights);
            }
        });
        state = new NavigationState(new NavMeshSettings(1f, 2f));
        state.addScene(terrain);
        assertThrows(IllegalStateException.class, () -> state.update(0f));
        state.setRange(60f);
        Node player = new Node("Player");
        state.addCenter(player);
        for (int step = 0; step < 20; ++step) {
            player.setLocalTranslation(step * 40f, 0f, step * 10f);
            if (step % 5 == 0) {
                state.finishUpdates();
            } else {
                state.update(0.02f);
                Thread.sleep(2L);
            }
        }
        state.finishUpdates();
        Vector3f center = player.getWorldTranslation();
        for (float angle = 0f; angle < FastMath.TWO_PI; angle += 0.3f) {
            Vector3f inside = center.add(55f * FastMath.cos(angle), 2.5f, 55f * FastMath.sin(angle));
            assertNotNull(state.getNavMesh().findNearest(inside, 4f));
            Vector3f outside =
                    center.add(150f * FastMath.cos(angle), 2.5f, 150f * FastMath.sin(angle));
            assertNull(state.getNavMesh().findNearest(outside, 4f));
        }

        // A hole in the ground
        List<Vector2f> samples = new ArrayList<>();
        for (int x = -10; x <= 10; ++x) {
            for (int z = -10; z <= 10; ++z) {
                samples.add(new Vector2f(center.x + x, center.z + z));
            }
        }
        float before = state.getNavMesh().findNearest(center, 10f).y;
        terrain.adjustHeight(samples, Collections.nCopies(samples.size(), -20f));
        state.invalidate(new BoundingBox(center, 10f, 1f, 10f));
        state.finishUpdates();
        assertEquals(before - 20f, state.getNavMesh().findNearest(
                center.add(0f, before - 20f, 0f), 5f).y, 0.5f);
    }

    @Test
    public void testFullMesh() {
        NavMeshSettings settings = new NavMeshSettings();
        settings.setMaxTiles(4);
        state = new NavigationState(settings);
        state.addScene(NavMeshTest.floor()); // 16 tiles
        state.finishUpdates(); // logs a warning
        assertEquals(0, state.getPendingTiles());
        assertFalse(state.getNavMesh().isEmpty());
    }

    @Test
    public void testBrokenSource() {
        create().addScene(NavMeshTest.floor());
        state.addSource(new NavMeshSource() {
            @Override
            public BoundingBox getBounds() {
                return new BoundingBox(new Vector3f(15f, 0f, 15f), 1f, 1f, 1f);
            }

            @Override
            public void collect(BoundingBox region, NavGeometry geometry) throws java.io.IOException {
                throw new java.io.IOException("This is a test");
            }
        });
        state.finishUpdates();
        assertNotNull(state.getNavMesh().findNearest(START, 1f));
        assertNull(state.getNavMesh().findNearest(new Vector3f(15f, 0f, 15f), 1f));
    }

    @Test
    public void testStopAndGoOn() throws Exception {
        create().addScene(NavMeshTest.floor());
        state.update(0f);
        state.stop();
        state.finishUpdates();
        assertNotNull(state.getNavMesh().findNearest(START, 1f));
        updateUntilDone();
    }

    @Test
    public void testRangeWithoutCenter() {
        Node scene = room();
        NavMesh navMesh = NavMeshTest.build(scene);
        state = new NavigationState(navMesh, scene);
        state.setRange(100f);
        assertTrue(state.getPendingTiles() > 0);
        state.update(0.1f);
        assertFalse(navMesh.isEmpty());
        assertThrows(IllegalStateException.class, () -> state.finishUpdates());
        state.addCenter(new Node("Player"));
        state.finishUpdates();
        assertEquals(0, state.getPendingTiles());
        assertTrue(navMesh.findPath(START, GOAL).isComplete());
    }

    @Test
    public void testObstacleWithMovingParts() {
        create().addScene(NavMeshTest.floor());
        Node gate = new Node("Gate");
        gate.attachChild(NavMeshTest.box(-20f, 0f, -0.5f, -1.5f, 3f, 0.5f));
        gate.attachChild(NavMeshTest.box(1.5f, 0f, -0.5f, 20f, 3f, 0.5f));
        Geometry leaf = NavMeshTest.box(-1.5f, 0f, -0.2f, 1.5f, 3f, 0.2f);
        gate.attachChild(leaf);
        NavArea.set(gate, NavArea.NOT_WALKABLE);
        state.addObstacle(gate);
        state.finishUpdates();
        NavMesh navMesh = state.getNavMesh();
        assertFalse(navMesh.findPath(START, GOAL).isComplete());
        leaf.move(3f, 0f, 0f); // inside the bounds of the gate
        state.finishUpdates();
        assertTrue(navMesh.findPath(START, GOAL).isComplete());

        // Other triangles in the same mesh
        ((com.jme3.scene.shape.Box) leaf.getMesh()).updateGeometry(
                new Vector3f(-4.5f, 0f, -0.2f), new Vector3f(1.5f, 3f, 0.2f));
        leaf.updateModelBound();
        state.finishUpdates();
        assertFalse(navMesh.findPath(START, GOAL).isComplete());
        leaf.removeFromParent();
        state.finishUpdates();
        assertTrue(navMesh.findPath(START, GOAL).isComplete());
        NavArea.set(gate, NavArea.IGNORED);
        state.finishUpdates();
        assertNotNull(navMesh.findNearest(new Vector3f(10f, 0f, 0f), 0.2f));
    }

    @Test
    public void testExecutors() {
        create().addScene(NavMeshTest.floor());
        AtomicInteger tasks = new AtomicInteger();
        state.setExecutor(task -> {
            if (tasks.getAndIncrement() == 3) {
                throw new RejectedExecutionException("This is a test");
            }
            task.run();
        });
        assertThrows(RejectedExecutionException.class, () -> state.finishUpdates());
        state.finishUpdates();
        assertEquals(17, tasks.get());
        assertEquals(0, state.getPendingTiles());
        state.setExecutor(null);
        state.invalidate(null);
        state.stop();
        state.finishUpdates();
        assertEquals(17, tasks.get());
    }

    @Test
    public void testShorterRangeMakesSpace() {
        NavMeshSettings settings = new NavMeshSettings();
        settings.setMaxTiles(6);
        state = new NavigationState(settings);
        state.addScene(NavMeshTest.floor());
        Node player = new Node("Player");
        state.addCenter(player);
        state.setRange(40f);
        state.finishUpdates();
        player.setLocalTranslation(-15f, 0f, -15f);
        state.setRange(1f);
        state.finishUpdates();
        assertNotNull(state.getNavMesh().findNearest(player.getLocalTranslation(), 1f));
    }

    @Test
    public void testMeshOfAPart() {
        Node scene = NavMeshTest.floor();
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(scene);
        NavMesh navMesh = builder.build(new BoundingBox(START, 1f, 1f, 1f));
        state = new NavigationState(navMesh, scene);
        state.finishUpdates();
        assertSameMesh(NavMeshTest.build(scene), navMesh);
    }

    @Test
    public void testReadErrorIsTriedAgain() throws Exception {
        create();
        AtomicInteger calls = new AtomicInteger();
        SceneSource floor = new SceneSource(NavMeshTest.floor());
        state.addSource(new NavMeshSource() {
            @Override
            public BoundingBox getBounds() {
                return floor.getBounds();
            }

            @Override
            public void collect(BoundingBox region, NavGeometry geometry) throws java.io.IOException {
                if (calls.incrementAndGet() <= 16) {
                    throw new java.io.IOException("This is a test");
                }
                floor.collect(region, geometry);
            }
        });
        state.finishUpdates();
        assertTrue(state.getNavMesh().isEmpty());
        for (int i = 0; i < 20; ++i) {
            state.update(0.2f);
        }
        state.finishUpdates();
        assertSameMesh(NavMeshTest.build(NavMeshTest.floor()), state.getNavMesh());
    }
}
