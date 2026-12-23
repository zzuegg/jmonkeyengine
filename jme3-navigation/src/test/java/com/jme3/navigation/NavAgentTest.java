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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.parallel.ParallelExecutor;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Tests characters that walk and avoid each other.
 */
public class NavAgentTest {

    private static final float FRAME = 1f / 60f;

    /** Remembers what it was told. */
    private static final class Events implements NavAgentListener {
        final List<String> list = new ArrayList<>();

        @Override
        public void arrived(NavAgent agent, boolean atGoal) {
            list.add(atGoal ? "arrived" : "gave up");
        }

        @Override
        public void linkStarted(NavAgent agent, NavLink link) {
            list.add("start " + link.getType());
        }

        @Override
        public void linkFinished(NavAgent agent, NavLink link) {
            list.add("finish " + link.getType());
        }
    }

    private final Node root = new Node("Root");
    private final NavigationState state = new NavigationState(new NavMeshSettings());
    private final List<NavAgent> agents = new ArrayList<>();

    private void open(Node scene) {
        state.addScene(scene);
        state.finishUpdates();
    }

    private NavAgent addAgent(float x, float y, float z) {
        Node character = new Node("Character");
        NavAgent agent = new NavAgent(state);
        character.addControl(agent);
        character.setLocalTranslation(x, y, z);
        root.attachChild(character);
        agents.add(agent);
        return agent;
    }

    private void frame() {
        root.updateLogicalState(FRAME);
        root.updateGeometricState();
        state.update(FRAME);
    }

    private float runUntilAllStand(float maxTime) {
        for (float time = 0f; time < maxTime; time += FRAME) {
            frame();
            if (agents.stream().noneMatch(NavAgent::isMoving)) {
                return time;
            }
        }
        throw new AssertionError(agents.stream().filter(NavAgent::isMoving).count()
                + " agents are still on the way");
    }

    @AfterEach
    public void stop() {
        state.stop();
    }

    @Test
    public void testWalkAroundWall() {
        Node scene = NavMeshTest.floor();
        scene.attachChild(NavMeshTest.box(-20f, 0f, -0.5f, 10f, 3f, 0.5f));
        open(scene);
        NavAgent agent = addAgent(-10f, 0f, -10f);
        Events events = new Events();
        agent.addListener(events);
        Vector3f goal = new Vector3f(-10f, 0f, 10f);
        agent.moveTo(goal);
        assertTrue(agent.isMoving());

        NavPath path = state.getNavMesh().findPath(new Vector3f(-10f, 0f, -10f), goal);
        Vector3f old = agent.getSpatial().getWorldTranslation().clone();
        float length = 0f;
        float maxSpeed = 0f;
        for (int i = 0; i < 1500 && agent.isMoving(); ++i) {
            frame();
            Vector3f position = agent.getSpatial().getWorldTranslation();
            assertTrue(NavMeshTest.distanceToBox(position, -20f, -0.5f, 10f, 0.5f) > 0.3f);
            maxSpeed = Math.max(maxSpeed, position.distance(old) / FRAME);
            length += position.distance(old);
            old.set(position);
        }
        NavMeshTest.assertClose(goal, agent.getSpatial().getWorldTranslation(), 0.15f);
        assertEquals(path.getLength(), length, 0.03f * length);
        assertEquals(agent.getMaxSpeed(), maxSpeed, 0.05f);
        assertEquals(List.of("arrived"), events.list);
        Vector3f forward = agent.getSpatial().getWorldRotation().mult(Vector3f.UNIT_Z);
        assertTrue(forward.dot(goal.subtract(10.4f, 0f, 0.9f).normalizeLocal()) > 0.98f,
                forward.toString());
        for (int i = 0; i < 60; ++i) {
            frame();
        }
        assertEquals(0f, agent.getVelocity().length(), 0f);
    }

    @Test
    public void testHeadOn() {
        open(NavMeshTest.floor());
        NavAgent a = addAgent(-6f, 0f, 0f);
        NavAgent b = addAgent(6f, 0f, 0f);
        a.moveTo(new Vector3f(6f, 0f, 0f));
        b.moveTo(new Vector3f(-6f, 0f, 0f));
        float closest = Float.MAX_VALUE;
        for (int i = 0; i < 400; ++i) {
            frame();
            closest = Math.min(closest, a.getPosition().distance(b.getPosition()));
        }
        assertTrue(closest > a.getRadius() + b.getRadius() - 0.02f, "" + closest);
        assertFalse(a.isMoving() || b.isMoving());
    }

    @Test
    public void testHeavyOnesGoStraight() {
        open(NavMeshTest.floor());
        NavAgent heavy = addAgent(-6f, 0f, 0f);
        NavAgent light = addAgent(6f, 0f, 0.1f);
        heavy.setAvoiding(false);
        heavy.moveTo(new Vector3f(6f, 0f, 0f));
        light.moveTo(new Vector3f(-6f, 0f, 0.1f));
        for (int i = 0; i < 400; ++i) {
            frame();
            assertEquals(0f, heavy.getPosition().z, 0.11f);
            assertTrue(heavy.getPosition().distance(light.getPosition()) > 0.7f);
        }
    }

    @Test
    public void testCrowdsMeetInDoors() {
        for (float width : new float[] {4f, 1.6f}) {
            root.detachAllChildren();
            agents.clear();
            Node scene = NavMeshTest.floor();
            scene.attachChild(NavMeshTest.box(-20f, 0f, -0.5f, -width / 2f, 3f, 0.5f));
            scene.attachChild(NavMeshTest.box(width / 2f, 0f, -0.5f, 20f, 3f, 0.5f));
            open(scene);
            for (int i = 0; i < 40; ++i) {
                float x = (i % 10 - 4.5f) * 1.2f;
                float z = 3f + i / 20 * 1.2f;
                float side = i % 20 < 10 ? 1f : -1f;
                addAgent(x, 0f, z * side).moveTo(new Vector3f(x, 0f, -(z + 2f) * side));
            }
            runUntilAllStand(90f);
            for (NavAgent agent : agents) {
                Vector3f position = agent.getPosition();
                assertTrue(position.z * agent.member.reachedGoal.z > 0f);
                // Others may have pushed it aside after it arrived
                assertTrue(position.distance(agent.member.reachedGoal) < 5f, position.toString());
            }
            state.removeScene(scene);
        }
    }

    @Test
    public void testManyAtTheSameGoal() {
        open(NavMeshTest.floor());
        for (int i = 0; i < 40; ++i) {
            addAgent(i % 8 * 1.5f - 15f, 0f, i / 8 * 1.5f - 15f).moveTo(new Vector3f(5f, 0f, 5f));
        }
        runUntilAllStand(30f);
        for (int i = 0; i < 60; ++i) {
            frame();
        }
        // A round group without gaps would have a radius of about 2.9 units
        float farthest = 0f;
        for (int i = 0; i < 40; ++i) {
            Vector3f position = agents.get(i).getPosition();
            farthest = Math.max(farthest, position.distance(new Vector3f(5f, 0f, 5f)));
            assertEquals(0f, agents.get(i).getVelocity().length(), 0f);
            for (int k = 0; k < i; ++k) {
                assertTrue(agents.get(k).getPosition().distance(position) > 0.7f);
            }
        }
        assertTrue(farthest < 7f, "" + farthest);
    }

    @Test
    public void testLinks() {
        Node scene = NavMeshTest.floor();
        scene.attachChild(NavMeshTest.box(5f, 0f, -20f, 20f, 3f, 20f));
        NavLink ladder = new NavLink("ladder", new Vector3f(4f, 0f, 0f), new Vector3f(5.8f, 3f, 0f));
        NavLink drop = new NavLink("drop", new Vector3f(5.5f, 3f, 8f), new Vector3f(3f, 0f, 8f));
        drop.setTwoWay(false);
        state.getNavMesh().addLink(ladder);
        state.getNavMesh().addLink(drop);
        open(scene);
        NavAgent agent = addAgent(0f, 0f, 2f);
        Events events = new Events();
        agent.addListener(events);
        agent.moveTo(new Vector3f(12f, 3f, 8f));
        runUntilAllStand(20f);
        assertEquals(List.of("start ladder", "finish ladder", "arrived"), events.list);
        NavMeshTest.assertClose(new Vector3f(12f, 3f, 8f), agent.getPosition(), 0.15f);

        events.list.clear();
        agent.moveTo(new Vector3f(0f, 0f, 8f));
        float highest = 0f;
        float lastY = 3f;
        boolean falling = false;
        while (agent.isMoving()) {
            frame();
            float y = agent.getSpatial().getWorldTranslation().y;
            highest = Math.max(highest, y);
            falling |= agent.getLink() == drop && y < lastY;
            assertTrue(!falling || y <= lastY + 0.02f);
            lastY = y;
        }
        assertTrue(highest > 3.2f && highest < 4f, "" + highest);
        assertEquals(List.of("start drop", "finish drop", "arrived"), events.list);
    }

    @Test
    public void testLadderInBothDirections() {
        Node scene = NavMeshTest.floor();
        scene.attachChild(NavMeshTest.box(5f, 0f, -20f, 20f, 3f, 20f));
        NavLink ladder = new NavLink("ladder", new Vector3f(4f, 0f, 0f), new Vector3f(5.8f, 3f, 0f));
        state.getNavMesh().addLink(ladder);
        open(scene);
        for (int i = 0; i < 5; ++i) {
            addAgent(-3f, 0f, i * 1.5f - 3f).moveTo(new Vector3f(12f, 3f, i * 1.5f - 3f));
            addAgent(12f, 3f, i * 1.5f - 3f).moveTo(new Vector3f(-3f, 0f, i * 1.5f - 3f));
        }
        for (float time = 0f; time < 60f; time += FRAME) {
            frame();
            List<NavAgent> climbing = new ArrayList<>(agents);
            climbing.removeIf(agent -> agent.getLink() == null);
            for (NavAgent agent : climbing) {
                assertEquals(climbing.get(0).member.linkForward, agent.member.linkForward);
                assertTrue(agent == climbing.get(0) || agent.getPosition().distance(
                        climbing.get(0).getPosition()) > 0.6f);
            }
        }
        assertTrue(agents.stream().noneMatch(NavAgent::isMoving));
    }

    @Test
    public void testUnreachableUntilTheDoorOpens() {
        Node scene = NavMeshTest.floor();
        scene.attachChild(NavMeshTest.box(-20f, 0f, -0.5f, -1.5f, 3f, 0.5f));
        scene.attachChild(NavMeshTest.box(1.5f, 0f, -0.5f, 20f, 3f, 0.5f));
        Geometry door = NavMeshTest.box(-1.5f, 0f, -0.2f, 1.5f, 3f, 0.2f);
        NavArea.set(door, NavArea.NOT_WALKABLE);
        state.addObstacle(door);
        open(scene);
        NavAgent agent = addAgent(0f, 0f, -10f);
        Events events = new Events();
        agent.addListener(events);
        agent.moveTo(new Vector3f(0f, 0f, 10f));
        frame();
        frame();
        assertFalse(agent.isGoalReachable());
        runUntilAllStand(20f);
        assertEquals(List.of("gave up"), events.list);
        assertTrue(agent.getPosition().z < 0f);

        // Closes in front of it, and opens while it stands there
        agent.moveTo(new Vector3f(0f, 0f, 10f));
        door.move(0f, 5f, 0f);
        state.finishUpdates();
        runUntilAllStand(20f);
        assertEquals(List.of("gave up", "arrived"), events.list);

        agent.moveTo(new Vector3f(0f, 0f, -10f));
        for (int i = 0; i < 60; ++i) {
            frame();
        }
        assertTrue(agent.isGoalReachable());
        door.move(0f, -5f, 0f);
        state.finishUpdates();
        frame();
        frame();
        assertFalse(agent.isGoalReachable());
        door.move(0f, 5f, 0f);
        state.finishUpdates();
        runUntilAllStand(20f);
        assertEquals(List.of("gave up", "arrived", "arrived"), events.list);
    }

    @Test
    public void testFollowingAndTeleporting() {
        open(NavMeshTest.floor());
        NavAgent hunter = addAgent(-15f, 0f, -15f);
        hunter.setMaxSpeed(5f);
        Vector3f prey = new Vector3f(0f, 0f, 0f);
        for (int i = 0; i < 600; ++i) {
            prey.set(12f * FastMath.cos(i * 0.004f), 0f, 12f * FastMath.sin(i * 0.004f));
            hunter.moveTo(prey);
            frame();
        }
        assertTrue(hunter.getPosition().distance(prey) < 1f);

        hunter.getSpatial().setLocalTranslation(-15f, 0f, 15f);
        frame();
        NavMeshTest.assertClose(new Vector3f(-15f, 0f, 15f), hunter.getPosition(), 0.2f);
        runUntilAllStand(20f);
        NavMeshTest.assertClose(prey, hunter.getPosition(), 0.3f);

        // Somewhere without ground, it stays where it was put
        hunter.moveTo(new Vector3f(0f, 0f, 0f));
        hunter.getSpatial().setLocalTranslation(0f, 100f, 0f);
        frame();
        frame();
        assertFalse(hunter.isOnNavMesh());
        assertEquals(100f, hunter.getSpatial().getLocalTranslation().y, 0f);
    }

    @Test
    public void testParentsAndPhysics() {
        open(NavMeshTest.floor());
        Node group = new Node("Group");
        group.setLocalTranslation(3f, 0f, 1f);
        group.setLocalRotation(new Quaternion().fromAngles(0f, 1f, 0f));
        group.setLocalScale(2f);
        root.attachChild(group);
        NavAgent agent = addAgent(0f, 0f, 0f);
        group.attachChild(agent.getSpatial());
        agent.moveTo(new Vector3f(-10f, 0f, 5f));
        runUntilAllStand(20f);
        NavMeshTest.assertClose(new Vector3f(-10f, 0f, 5f),
                agent.getSpatial().getWorldTranslation(), 0.15f);
        assertEquals(2f, agent.getSpatial().getWorldScale().x, 1e-3f);

        // Something else moves it, a bit slower than asked
        agent.setMovingSpatial(false);
        root.attachChild(agent.getSpatial());
        agent.getSpatial().setLocalTranslation(-10f, 0f, 5f);
        agent.moveTo(new Vector3f(10f, 0f, 5f));
        for (int i = 0; i < 1000 && agent.isMoving(); ++i) {
            frame();
            agent.getSpatial().move(agent.getVelocity().multLocal(FRAME * 0.9f));
        }
        assertFalse(agent.isMoving());
        NavMeshTest.assertClose(new Vector3f(10f, 0f, 5f),
                agent.getSpatial().getWorldTranslation(), 0.2f);
    }

    @Test
    public void testLeavingTheScene() {
        open(NavMeshTest.floor());
        NavAgent agent = addAgent(-5f, 0f, 0f);
        agent.moveTo(new Vector3f(5f, 0f, 0f));
        for (int i = 0; i < 30; ++i) {
            frame();
        }
        assertEquals(1, state.getCrowd().size());
        agent.getSpatial().removeFromParent();
        frame();
        frame();
        assertEquals(0, state.getCrowd().size());
        Vector3f position = agent.getPosition();
        frame();
        assertEquals(position, agent.getPosition());
        root.attachChild(agent.getSpatial());
        runUntilAllStand(20f);
        NavMeshTest.assertClose(new Vector3f(5f, 0f, 0f), agent.getPosition(), 0.15f);
        agent.setEnabled(false);
        frame();
        frame();
        assertEquals(0, state.getCrowd().size());
    }

    @Test
    public void testListenerGivesNewGoal() {
        open(NavMeshTest.floor());
        NavAgent agent = addAgent(0f, 0f, 0f);
        int[] count = new int[1];
        agent.addListener(new NavAgentListener() {
            @Override
            public void arrived(NavAgent who, boolean atGoal) {
                if (++count[0] < 4) {
                    who.moveTo(new Vector3f(count[0] % 2 * 3f, 0f, 0f));
                } else {
                    who.getSpatial().removeFromParent();
                    who.getSpatial().removeControl(who);
                }
            }
        });
        agent.moveTo(new Vector3f(0f, 0f, 3f));
        for (int i = 0; i < 1000; ++i) {
            frame();
        }
        assertEquals(4, count[0]);
        assertNull(agent.getSpatial());
    }

    @Test
    public void testSameResultOnManyThreads() {
        List<List<Vector3f>> results = new ArrayList<>();
        for (int threads = 0; threads < 2; ++threads) {
            NavigationState same = new NavigationState(new NavMeshSettings());
            same.setExecutor(Runnable::run);
            same.addScene(NavMeshTest.floor());
            same.finishUpdates();
            Node scene = new Node();
            List<NavAgent> crowd = new ArrayList<>();
            for (int i = 0; i < 100; ++i) {
                Node character = new Node();
                NavAgent agent = new NavAgent(same);
                character.addControl(agent);
                character.setLocalTranslation(i % 10 * 3f - 14f, 0f, i / 10 * 3f - 14f);
                agent.moveTo(new Vector3f(i / 10 * -3f + 14f, 0f, i % 10 * 3f - 14f));
                scene.attachChild(character);
                crowd.add(agent);
            }
            try (ParallelExecutor executor = new ParallelExecutor(3)) {
                for (int i = 0; i < 300; ++i) {
                    scene.updateLogicalState(FRAME);
                    same.getCrowd().update(FRAME, threads == 0 ? null : executor);
                }
            }
            List<Vector3f> positions = new ArrayList<>();
            crowd.forEach(agent -> positions.add(agent.getPosition()));
            results.add(positions);
        }
        assertEquals(results.get(0), results.get(1));
    }

    @Test
    public void testCloneAndSave() {
        NavAgent agent = addAgent(1f, 0f, 2f);
        agent.setMaxSpeed(2f);
        agent.setWeight(3f);
        agent.setMovingSpatial(false);
        NavFilter filter = new NavFilter();
        filter.setCost(5, 7f);
        filter.setAllowed(6, false);
        agent.setFilter(filter);
        agent.moveTo(new Vector3f(5f, 0f, 5f));

        NavAgent copy = agent.getSpatial().clone().getControl(NavAgent.class);
        assertNotSame(agent, copy);
        assertSame(state, copy.getNavigation());
        assertFalse(copy.isMoving());
        assertTrue(agent.isMoving());

        NavAgent loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(),
                agent.getSpatial()).getControl(NavAgent.class);
        assertNotNull(loaded);
        for (NavAgent other : List.of(copy, loaded)) {
            assertEquals(2f, other.getMaxSpeed(), 0f);
            assertEquals(3f, other.getWeight(), 0f);
            assertFalse(other.isMovingSpatial());
            assertEquals(7f, other.getFilter().getCost(5), 0f);
            assertFalse(other.getFilter().isAllowed(6));
        }
        loaded.setNavigation(state);
        assertEquals(state.getAgentRadius(), loaded.getRadius(), 0f);
    }

    private static final Vector3f UPSTAIRS = new Vector3f(12f, 3f, 0f);

    /** A block with a ladder at (4, 0, 0). */
    private NavLink openLadder() {
        Node scene = NavMeshTest.floor();
        scene.attachChild(NavMeshTest.box(5f, 0f, -20f, 20f, 3f, 20f));
        NavLink ladder = new NavLink("ladder", new Vector3f(4f, 0f, 0f),
                new Vector3f(5.8f, 3f, 0f));
        state.getNavMesh().addLink(ladder);
        open(scene);
        return ladder;
    }

    private void runUntilHalfUp(NavAgent agent) {
        for (int i = 0; i < 600 && agent.getPosition().y < 1.2f; ++i) {
            frame();
        }
        assertNotNull(agent.getLink());
    }

    @Test
    public void testGoesOnAfterDisablingOnLadder() {
        openLadder();
        NavAgent agent = addAgent(2f, 0f, 0f);
        agent.moveTo(UPSTAIRS);
        runUntilHalfUp(agent);
        agent.setEnabled(false);
        frame();
        assertNull(agent.getLink());
        assertEquals(0f, agent.getVelocity().length(), 0f);
        agent.setEnabled(true);
        runUntilAllStand(20f);
        NavMeshTest.assertClose(UPSTAIRS, agent.getPosition(), 0.15f);
    }

    @Test
    public void testDisabledAgentLeavesSpatialAlone() {
        open(NavMeshTest.floor());
        NavAgent agent = addAgent(0f, 0f, 0f);
        agent.moveTo(new Vector3f(9f, 0f, 0f));
        for (int i = 0; i < 30; ++i) {
            frame();
        }
        agent.setEnabled(false);
        Vector3f seat = new Vector3f(1f, 1.2f, 0f);
        agent.getSpatial().setLocalTranslation(seat);
        for (int i = 0; i < 5; ++i) {
            state.update(FRAME);
            root.updateLogicalState(FRAME);
        }
        assertEquals(seat, agent.getSpatial().getLocalTranslation());

        // The control is removed before the state has seen the agent
        NavAgent shortLived = addAgent(3f, 0f, 0f);
        root.updateLogicalState(FRAME);
        shortLived.getSpatial().removeControl(shortLived);
        state.update(FRAME);
        assertEquals(0, state.getCrowd().size());
    }

    @Test
    public void testNextLinkIsRemovedDuringLongFrames() {
        Node scene = NavMeshTest.floor();
        scene.attachChild(NavMeshTest.box(5f, 0f, -20f, 8f, 3f, 20f));
        scene.attachChild(NavMeshTest.box(8f, 0f, -20f, 20f, 6f, 20f));
        for (int i = 0; i < 6; ++i) {
            NavMesh navMesh = state.getNavMesh();
            if (i == 0) {
                navMesh.addLink(new NavLink("first", new Vector3f(4f, 0f, 0f),
                        new Vector3f(5.8f, 3f, 0f)));
                open(scene);
            }
            NavLink second = new NavLink("second", new Vector3f(6.1f, 3f, 0f),
                    new Vector3f(8.8f, 6f, 0f));
            navMesh.addLink(second);
            NavAgent agent = addAgent(3f - 0.07f * i, 0f, 0f);
            agent.moveTo(new Vector3f(12f, 6f, 0f));
            runUntilHalfUp(agent);
            navMesh.removeLink(second);
            for (int k = 0; k < 200; ++k) {
                root.updateLogicalState(0.05f);
                state.update(0.05f);
            }
            assertEquals(3f, agent.getPosition().y, 0.2f);
            agent.getSpatial().removeFromParent();
        }
    }

    @Test
    public void testFilterChanges() {
        open(NavMeshTest.floor());
        NavAgent agent = addAgent(0f, 0f, 0f);
        NavFilter filter = new NavFilter();
        for (int area = 0; area <= NavArea.MAX; ++area) {
            filter.setAllowed(area, false);
        }
        agent.setFilter(filter);
        agent.moveTo(new Vector3f(5f, 0f, 0f));
        for (int i = 0; i < 30; ++i) {
            frame();
        }
        assertFalse(agent.isOnNavMesh());
        agent.setFilter(null);
        runUntilAllStand(5f);
        NavMeshTest.assertClose(new Vector3f(5f, 0f, 0f), agent.getPosition(), 0.15f);
    }

    @Test
    public void testSomebodyStandsAtTheLadder() {
        openLadder();
        NavAgent idle = addAgent(4f, 0f, 0f);
        NavAgent stubborn = addAgent(3.6f, 0f, 0f);
        stubborn.setAvoiding(false);
        NavAgent agent = addAgent(-2f, 0f, 0f);
        agent.moveTo(UPSTAIRS);
        runUntilAllStand(30f);
        NavMeshTest.assertClose(UPSTAIRS, agent.getPosition(), 0.15f);
        assertTrue(idle.getPosition().y < 0.5f);
    }

    @Test
    public void testBodiesDoNotTouchOnLadder() {
        NavLink ladder = openLadder();
        for (int i = 0; i < 6; ++i) {
            NavAgent agent = addAgent(-3f, 0f, i * 1.2f - 3f);
            agent.setMaxSpeed(i % 2 == 0 ? 2f : 5f);
            agent.moveTo(new Vector3f(12f, 3f, i * 1.5f - 4f));
        }
        for (int i = 0; i < 3600 && agents.stream().anyMatch(NavAgent::isMoving); ++i) {
            frame();
            for (NavAgent a : agents) {
                for (NavAgent b : agents) {
                    if (a != b && a.getLink() == ladder && b.getLink() == ladder) {
                        Vector3f gap = a.getPosition().subtract(b.getPosition());
                        assertTrue(Math.abs(gap.y) > 0.9f * a.getHeight()
                                || gap.setY(0f).length() > 1.8f * a.getRadius(), gap.toString());
                    }
                }
            }
        }
        assertTrue(agents.stream().noneMatch(NavAgent::isMoving));
    }

    @Test
    public void testSamePlace() {
        open(NavMeshTest.floor());
        NavAgent a = addAgent(0f, 0f, 0f);
        NavAgent b = addAgent(0f, 0f, 0f);
        for (int i = 0; i < 120; ++i) {
            frame();
        }
        assertEquals(a.getRadius() + b.getRadius(), a.getPosition().distance(b.getPosition()),
                0.05f);
        assertTrue(a.getPosition().length() < 1f, a.getPosition().toString());
        assertEquals(0f, a.getVelocity().length(), 0f);
    }

    @Test
    public void testHighFrameRateFarAway() {
        Node scene = new Node("Scene");
        scene.attachChild(NavMeshTest.box(2990f, -1f, -10f, 3010f, 0f, 10f));
        open(scene);
        NavAgent agent = addAgent(2995f, 0f, 0f);
        agent.moveTo(new Vector3f(3005f, 0f, 0f));
        for (int i = 0; i < 1000; ++i) {
            root.updateLogicalState(0.001f);
            state.update(0.001f);
        }
        assertEquals(2998f, agent.getPosition().x, 0.2f);
    }

    @Test
    public void testThinWallBehind() {
        Node scene = NavMeshTest.floor();
        scene.attachChild(NavMeshTest.box(-0.05f, 0f, -20f, 0.05f, 3f, 20f));
        open(scene);
        NavAgent agent = addAgent(-0.6f, 0f, 0f);
        agent.setMaxSpeed(8f);
        addAgent(-0.6f, 0f, 3f);
        agent.moveTo(new Vector3f(-10f, 0f, 0f));
        assertTrue(runUntilAllStand(5f) < 4f);
    }

    @Test
    public void testFollowersKeepTheirDistance() {
        open(NavMeshTest.floor());
        for (int i = 0; i < 40; ++i) { // more than there are paths per frame
            addAgent(i % 8 * 1.5f - 15f, 0f, i / 8 * 1.5f - 15f);
        }
        for (int i = 0; i < 900; ++i) {
            for (NavAgent agent : agents) {
                agent.moveTo(new Vector3f(-3f, 0f, -3f));
            }
            frame();
        }
        for (NavAgent a : agents) {
            for (NavAgent b : agents) {
                assertTrue(a == b || a.getPosition().distance(b.getPosition())
                        > 0.85f * (a.getRadius() + b.getRadius()));
            }
        }
    }

    @Test
    public void testVelocityWhilePaused() {
        open(NavMeshTest.floor());
        NavAgent agent = addAgent(0f, 0f, 0f);
        agent.moveTo(new Vector3f(9f, 0f, 0f));
        for (int i = 0; i < 30; ++i) {
            frame();
        }
        assertTrue(agent.getVelocity().length() > 3f);
        state.onDisable();
        assertEquals(0f, agent.getVelocity().length(), 0f);
        assertTrue(agent.isMoving());

        NavigationState other = new NavigationState(state.getNavMesh());
        agent.setNavigation(other);
        assertEquals(new Vector3f(9f, 0f, 0f), agent.getGoal());
        other.stop();
    }
}
