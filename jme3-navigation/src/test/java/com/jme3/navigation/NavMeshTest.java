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

import com.jme3.asset.DesktopAssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.BatchNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.system.JmeSystem;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.streaming.HeightMapTileSource;
import com.jme3.terrain.streaming.NoiseTileSource;
import com.jme3.terrain.streaming.StreamingTerrain;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Tests building navigation meshes and finding paths on them.
 */
public class NavMeshTest {

    private static final int MUD = 5;
    private static final int WATER = 6;

    static Geometry box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        Geometry box = new Geometry("Box",
                new Box(new Vector3f(minX, minY, minZ), new Vector3f(maxX, maxY, maxZ)));
        return box;
    }

    /** A floor of 40 x 40 units at height 0, centered on the origin. */
    static Node floor() {
        Node scene = new Node("Scene");
        scene.attachChild(box(-20f, -1f, -20f, 20f, 0f, 20f));
        return scene;
    }

    static NavMesh build(Node scene) {
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(scene);
        return builder.build();
    }

    static float distanceToBox(Vector3f p, float minX, float minZ, float maxX, float maxZ) {
        float x = Math.max(0f, Math.max(minX - p.x, p.x - maxX));
        float z = Math.max(0f, Math.max(minZ - p.z, p.z - maxZ));
        return FastMath.sqrt(x * x + z * z);
    }

    static void assertClose(Vector3f expected, Vector3f actual, float tolerance) {
        assertNotNull(actual);
        assertTrue(expected.distance(actual) <= tolerance, expected + " but was " + actual);
    }

    @Test
    public void testPathAroundWall() {
        Node scene = floor();
        scene.attachChild(box(-20f, 0f, -0.5f, 10f, 3f, 0.5f));
        NavMesh navMesh = build(scene);

        Vector3f start = new Vector3f(-10f, 0f, -10f);
        Vector3f goal = new Vector3f(-10f, 0f, 10f);
        NavPath path = navMesh.findPath(start, goal);
        assertTrue(path.isComplete());
        List<Vector3f> corners = path.getPositions();
        assertClose(start, corners.get(0), 0.11f);
        assertClose(goal, corners.get(corners.size() - 1), 0.11f);

        // As short as possible, and never closer to the wall than the character is wide
        float side = FastMath.sqrt(20.4f * 20.4f + 9.5f * 9.5f);
        float best = 2f * side + 1f;
        assertEquals(best, path.getLength(), 0.8f);
        for (int i = 1; i < corners.size(); ++i) {
            for (float t = 0f; t <= 1f; t += 0.02f) {
                Vector3f p = new Vector3f().interpolateLocal(corners.get(i - 1), corners.get(i), t);
                assertTrue(distanceToBox(p, -20f, -0.5f, 10f, 0.5f) > 0.33f, p.toString());
            }
        }
    }

    @Test
    public void testUnreachableGoal() {
        Node scene = floor();
        scene.attachChild(box(-20f, 0f, -0.5f, 20f, 3f, 0.5f));
        NavMesh navMesh = build(scene);
        NavPath path = navMesh.findPath(new Vector3f(-10f, 0f, -10f), new Vector3f(5f, 0f, 10f));
        assertFalse(path.isComplete());
        List<Vector3f> corners = path.getPositions();
        assertClose(new Vector3f(5f, 0f, -0.9f), corners.get(corners.size() - 1), 2f);

        assertNull(navMesh.findPath(new Vector3f(-10f, 0f, -10f), new Vector3f(50f, 0f, 0f)));
        assertNull(navMesh.findPath(new Vector3f(-10f, 9f, -10f), new Vector3f(5f, 0f, -5f)));
    }

    @Test
    public void testStairsFloorsAndCeilings() {
        Node scene = floor();
        // Ten steps up to a second floor, which is above the first one
        for (int i = 0; i < 10; ++i) {
            scene.attachChild(box(-2f, 0f, i * 0.6f, 2f, 0.3f * (i + 1), (i + 1) * 0.6f));
        }
        scene.attachChild(box(-10f, 2.7f, 6f, 10f, 3f, 16f));
        NavMesh navMesh = build(scene);

        Vector3f below = new Vector3f(8f, 0f, 12f);
        Vector3f above = new Vector3f(8f, 3f, 12f);
        NavPath path = navMesh.findPath(below, above);
        assertTrue(path.isComplete());
        assertTrue(path.getLength() > 25f, path.toString());
        assertClose(below, navMesh.findNearest(below, 1f), 0.11f);
        assertClose(above, navMesh.findNearest(above, 1f), 0.11f);

        // Steps that are too high
        Node high = floor();
        for (int i = 0; i < 6; ++i) {
            high.attachChild(box(-2f, 0f, i * 0.6f, 2f, 0.5f * (i + 1), (i + 1) * 0.6f));
        }
        high.attachChild(box(-10f, 2.7f, 3.6f, 10f, 3f, 16f));
        assertFalse(build(high).findPath(below, above).isComplete());

        // A ceiling that is too low
        Node low = floor();
        low.attachChild(box(-5f, 1.5f, -5f, 5f, 1.8f, 5f));
        assertNull(build(low).findNearest(new Vector3f(0f, 0f, 0f), 1f));
        Node highEnough = floor();
        highEnough.attachChild(box(-5f, 2f, -5f, 5f, 2.3f, 5f));
        assertNotNull(build(highEnough).findNearest(new Vector3f(0f, 0f, 0f), 1f));
    }

    @Test
    public void testSlopes() {
        for (int degrees : new int[] {30, 43, 47, 60}) {
            Node scene = new Node();
            Geometry ramp = box(-10f, -1f, -10f, 10f, 0f, 10f);
            ramp.rotate(new Quaternion().fromAngleAxis(degrees * FastMath.DEG_TO_RAD,
                    Vector3f.UNIT_X));
            scene.attachChild(ramp);
            assertEquals(degrees < 45, build(scene).findNearest(Vector3f.ZERO, 1f) != null,
                    degrees + " degrees");
        }
    }

    @Test
    public void testMirroredScaledAndStrips() {
        Node scene = new Node();
        Geometry mirrored = box(0f, -1f, 0f, 1f, 0f, 1f);
        mirrored.setLocalScale(-10f, 1f, 10f);
        scene.attachChild(mirrored);

        Mesh strip = new Mesh();
        strip.setMode(Mesh.Mode.TriangleStrip);
        strip.setBuffer(VertexBuffer.Type.Position, 3, new float[] {
            0f, 0f, 0f, 0f, 0f, 10f, 10f, 0f, 0f, 10f, 0f, 10f});
        strip.updateBound();
        scene.attachChild(new Geometry("Strip", strip));

        NavMesh navMesh = build(scene);
        assertNotNull(navMesh.findNearest(new Vector3f(-5f, 0f, 5f), 0.2f));
        assertNotNull(navMesh.findNearest(new Vector3f(5f, 0f, 5f), 0.2f));
        assertTrue(navMesh.findPath(new Vector3f(-5f, 0f, 5f), new Vector3f(5f, 0f, 5f))
                .isComplete());
    }

    @Test
    public void testIgnoredAndNotWalkable() {
        Node scene = floor();
        Geometry curtain = box(-20f, 0f, -0.5f, 20f, 3f, 0.5f);
        scene.attachChild(curtain);
        Vector3f start = new Vector3f(0f, 0f, -5f);
        Vector3f goal = new Vector3f(0f, 0f, 5f);
        assertFalse(build(scene).findPath(start, goal).isComplete());
        NavArea.set(curtain, NavArea.IGNORED);
        assertEquals(10f, build(scene).findPath(start, goal).getLength(), 0.1f);

        // Nobody can walk on a table, but everybody must walk around it
        Node tables = new Node();
        tables.attachChild(box(-3f, 0f, -3f, 3f, 0.3f, 3f));
        scene = floor();
        scene.attachChild(tables);
        assertClose(new Vector3f(0f, 0.3f, 0f),
                build(scene).findNearest(new Vector3f(0f, 0.3f, 0f), 1f), 0.11f);
        NavArea.set(tables, NavArea.NOT_WALKABLE);
        assertNull(build(scene).findNearest(new Vector3f(0f, 0.3f, 0f), 1f));

        // The sky and other things that aren't there
        scene = floor();
        Geometry sky = box(-1f, 0f, -20f, 1f, 5f, 20f);
        sky.setQueueBucket(RenderQueue.Bucket.Sky);
        scene.attachChild(sky);
        assertNotNull(build(scene).findNearest(new Vector3f(0f, 0f, 0f), 0.2f));
    }

    @Test
    public void testAreasAndFilters() {
        Node scene = floor();
        Geometry mud = box(-10f, -0.1f, -3f, 10f, 0.01f, 3f);
        NavArea.set(mud, MUD);
        scene.attachChild(mud);
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(scene);
        builder.addVolume(new NavVolume(new BoundingBox(new Vector3f(10f, -1f, -3f),
                new Vector3f(15f, 1f, 3f)), WATER));
        NavMesh navMesh = builder.build();

        Vector3f start = new Vector3f(0f, 0f, -8f);
        Vector3f goal = new Vector3f(0f, 0f, 8f);
        assertEquals(16f, navMesh.findPath(start, goal).getLength(), 0.1f);

        NavFilter filter = new NavFilter();
        filter.setCost(MUD, 1.2f); // straight through is still better
        assertEquals(16f, navMesh.findPath(start, goal, filter).getLength(), 0.5f);
        filter.setCost(MUD, 10f); // around it on the west side, or on the east through the water
        assertTrue(navMesh.findPath(start, goal, filter).getLength() > 24f);
        filter.setAllowed(WATER, false);
        NavPath west = navMesh.findPath(start, new Vector3f(12f, 0f, 8f), filter);
        assertTrue(west.isComplete());
        for (Vector3f corner : west.getPositions()) {
            assertTrue(distanceToBox(corner, 10f, -3f, 15f, 3f) > -0.01f);
        }

        filter.setAllowed(MUD, false);
        assertNull(navMesh.findNearest(new Vector3f(0f, 0f, 0f), 1f, filter));
        assertNotNull(navMesh.findNearest(new Vector3f(0f, 0f, 0f), 1f));
        NavFilter copy = filter.clone();
        copy.setAllowed(MUD, true);
        assertFalse(filter.isAllowed(MUD));
        assertThrows(IllegalArgumentException.class, () -> filter.setCost(MUD, 0.5f));
    }

    /** Two platforms with a gap between them. */
    private static Node platforms(float gap) {
        Node scene = new Node();
        scene.attachChild(box(-10f, -1f, -5f, 0f, 0f, 5f));
        scene.attachChild(box(gap, -1f, -5f, gap + 10f, 0f, 5f));
        return scene;
    }

    @Test
    public void testLinks() {
        // Within a tile, to the next tile, and far beyond it
        for (float gap : new float[] {2f, 5f, 11f, 40f, 100f}) {
            NavLink link = new NavLink("jump", new Vector3f(-0.6f, 0f, 0f),
                    new Vector3f(gap + 0.6f, 0f, 0f));
            NavLink lost = new NavLink("jump", new Vector3f(-0.6f, 0f, 0f),
                    new Vector3f(gap + 0.6f, 50f, 0f));
            NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
            builder.addScene(platforms(gap));
            builder.addLink(link);
            builder.addLink(lost);
            NavMesh navMesh = builder.build();
            assertTrue(navMesh.isConnected(link), "gap " + gap);
            assertFalse(navMesh.isConnected(lost));

            Vector3f start = new Vector3f(-8f, 0f, 3f);
            Vector3f goal = new Vector3f(gap + 8f, 0f, 3f);
            checkLink(navMesh, start, goal, link);
            checkLink(navMesh, goal, start, link);

            navMesh.setLinkEnabled(link, false);
            assertFalse(navMesh.findPath(start, goal).isComplete());
            assertFalse(navMesh.findPath(goal, start).isComplete());
            navMesh.setLinkEnabled(link, true);
            checkLink(navMesh, start, goal, link);

            NavFilter filter = new NavFilter();
            filter.setAllowed(NavArea.GROUND, true);
            checkLink(navMesh, start, goal, link);

            NavMesh loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(), navMesh);
            assertEquals(2, loaded.getLinks().size());
            checkLink(loaded, start, goal, loaded.getLinks().get(0));
            checkLink(loaded, goal, start, loaded.getLinks().get(0));
        }
    }

    private static void checkLink(NavMesh navMesh, Vector3f start, Vector3f goal, NavLink link) {
        NavPath path = navMesh.findPath(start, goal);
        assertTrue(path.isComplete(), path.toString());
        assertEquals(1, path.getWaypoints().stream().filter(w -> w.getLink() == link).count(),
                path.toString());
        int i = 0;
        while (path.getWaypoints().get(i).getLink() == null) {
            ++i;
        }
        float jump = path.getPositions().get(i).distance(path.getPositions().get(i + 1));
        assertEquals(link.getStart().distance(link.getEnd()), jump, 0.3f);
    }

    @Test
    public void testOneWayLinkWithArea() {
        for (float gap : new float[] {2f, 40f}) {
            NavLink link = new NavLink("drop", new Vector3f(-0.6f, 0f, 0f),
                    new Vector3f(gap + 0.6f, 0f, 0f));
            link.setTwoWay(false);
            link.setArea(WATER);
            NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
            builder.addScene(platforms(gap));
            builder.addLink(link);
            NavMesh navMesh = builder.build();
            Vector3f start = new Vector3f(-8f, 0f, 3f);
            Vector3f goal = new Vector3f(gap + 8f, 0f, 3f);
            checkLink(navMesh, start, goal, link);
            assertFalse(navMesh.findPath(goal, start).isComplete());
            NavFilter filter = new NavFilter();
            filter.setAllowed(WATER, false);
            assertFalse(navMesh.findPath(start, goal, filter).isComplete());
        }
    }

    @Test
    public void testReplacingTilesKeepsLinks() throws Exception {
        NavLink far = new NavLink("zip line", new Vector3f(-0.6f, 0f, 0f),
                new Vector3f(40.6f, 0f, 0f));
        NavLink near = new NavLink("jump", new Vector3f(-9f, 0f, 0f), new Vector3f(-1f, 0f, 0f));
        Node scene = platforms(40f);
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(scene);
        builder.addLink(far);
        builder.addLink(near);
        NavMesh navMesh = builder.build();
        TileBuilder tiles = new TileBuilder(navMesh.getSettings());
        Vector3f start = new Vector3f(-8f, 0f, 3f);
        Vector3f goal = new Vector3f(48f, 0f, 3f);
        List<SceneSource> sources = List.of(new SceneSource(scene));
        for (int round = 0; round < 3; ++round) {
            for (int x = -1; x <= 4; ++x) {
                for (int z = -1; z <= 0; ++z) {
                    navMesh.setTile(x, z, null);
                    navMesh.findPath(start, goal); // must not follow links into nothing
                    navMesh.findPath(goal, start);
                    navMesh.setTile(x, z, tiles.build(x, z, sources, List.of()));
                }
            }
            checkLink(navMesh, start, goal, far);
            checkLink(navMesh, goal, start, far);
        }
    }

    @Test
    public void testRaycast() {
        Node scene = floor();
        scene.attachChild(box(5f, 0f, -20f, 6f, 3f, 20f));
        NavMesh navMesh = build(scene);
        Vector3f start = new Vector3f(-5f, 0f, 1f);
        assertNull(navMesh.raycast(start, new Vector3f(3f, 0f, -8f), null));
        assertClose(new Vector3f(4.6f, 0f, 1f),
                navMesh.raycast(start, new Vector3f(15f, 0f, 1f), null), 0.25f);
        assertClose(new Vector3f(50f, 0f, 1f),
                navMesh.raycast(new Vector3f(50f, 0f, 1f), start, null), 0f);
    }

    @Test
    public void testRandomPoints() {
        Node scene = floor();
        scene.attachChild(box(5f, 0f, -20f, 6f, 3f, 20f));
        NavMesh navMesh = build(scene);
        int right = 0;
        for (int i = 0; i < 1000; ++i) {
            Vector3f point = navMesh.findRandomPoint(null);
            assertClose(point, navMesh.findNearest(point, 0.5f), 0.1f);
            right += point.x > 5f ? 1 : 0;
            Vector3f center = new Vector3f(-5f, 0f, 0f);
            Vector3f near = navMesh.findRandomPoint(center, 12f, null);
            assertTrue(near.distance(center) <= 12.1f && near.x < 5f, near.toString());
        }
        assertEquals(1000f * 13.2f / 37.4f, right, 70f);
        assertNull(navMesh.findRandomPoint(new Vector3f(100f, 0f, 0f), 5f, null));

        NavMesh empty = build(new Node());
        assertTrue(empty.isEmpty());
        assertNull(empty.findRandomPoint(null));
        assertNull(empty.findPath(Vector3f.ZERO, Vector3f.UNIT_X));
    }

    @Test
    public void testSaveAndLoad() {
        Node scene = floor();
        scene.attachChild(box(-20f, 0f, -0.5f, 10f, 3f, 0.5f));
        NavMesh navMesh = build(scene);
        NavMesh loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(), navMesh);
        for (int i = 0; i < 50; ++i) {
            Vector3f start = navMesh.findRandomPoint(null);
            Vector3f goal = navMesh.findRandomPoint(null);
            NavPath expected = navMesh.findPath(start, goal);
            NavPath actual = loaded.findPath(start, goal);
            assertEquals(expected.getPositions(), actual.getPositions());
        }
        assertEquals(navMesh.getSettings().getAgentHeight(), loaded.getSettings().getAgentHeight());
    }

    private static float hills(float x, float z) {
        return 4f * FastMath.sin(x * 0.15f) * FastMath.cos(z * 0.12f);
    }

    @Test
    public void testTerrains() {
        int size = 129;
        float[] heights = new float[size * size];
        for (int z = 0; z < size; ++z) {
            for (int x = 0; x < size; ++x) {
                heights[z * size + x] = hills(x - 64, z - 64);
            }
        }

        // The mesh of a TerrainQuad depends on the camera, but the result must not
        TerrainQuad quad = new TerrainQuad("Quad", 33, size, heights.clone());
        quad.setLocalTranslation(3f, 2f, 0f);
        checkTerrain(quad, new Vector3f(3f, 2f, 0f));

        StreamingTerrain streaming =
                new StreamingTerrain("Streaming", new HeightMapTileSource(heights.clone(), 32));
        streaming.setLocalTranslation(3f, 2f, 0f);
        checkTerrain(streaming, new Vector3f(3f, 2f, 0f));
    }

    private static void checkTerrain(com.jme3.scene.Spatial terrain, Vector3f offset) {
        Node scene = new Node();
        scene.attachChild(terrain);
        NavMesh navMesh = build(scene);
        for (float x = -62f; x <= 62f; x += 7.3f) {
            for (float z = -62f; z <= 62f; z += 7.7f) {
                Vector3f expected = new Vector3f(x, hills(x, z), z).add(offset);
                Vector3f actual = navMesh.findNearest(expected, 1f);
                assertClose(expected, actual, 0.3f);
            }
        }
        assertTrue(navMesh.findPath(new Vector3f(-60f, hills(-60f, -60f), -60f).add(offset),
                new Vector3f(60f, hills(60f, 60f), 60f).add(offset)).isComplete());
    }

    @Test
    public void testEndlessTerrain() {
        StreamingTerrain terrain =
                new StreamingTerrain("Endless", new NoiseTileSource(32, 4, 1, 100f, 5f));
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(terrain);
        assertThrows(IllegalStateException.class, builder::build);
        NavMesh navMesh = builder.build(new BoundingBox(new Vector3f(500f, 0f, -300f), 20f, 1f, 20f));
        assertFalse(navMesh.isEmpty());
        assertNotNull(navMesh.findRandomPoint(null));
    }

    @Test
    public void testBatchesAndInstances() {
        DesktopAssetManager assetManager = (DesktopAssetManager) JmeSystem.newAssetManager(
                JmeSystem.getPlatformAssetConfigURL());
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setBoolean("UseInstancing", true);
        Node plain = new Node();
        BatchNode batched = new BatchNode("Batched");
        InstancedNode instanced = new InstancedNode("Instanced");
        Mesh mesh = new Box(new Vector3f(0f, -1f, 0f), new Vector3f(10f, 0f, 10f));
        for (int i = 0; i < 4; ++i) {
            for (Node node : new Node[] {plain, batched, instanced}) {
                Geometry geometry = new Geometry("Box", mesh);
                geometry.setMaterial(material);
                geometry.setLocalTranslation(i * 10f, i * 0.2f, 0f);
                node.attachChild(geometry);
            }
        }
        batched.batch();
        instanced.instance();
        for (Node node : new Node[] {plain, batched, instanced}) {
            node.updateLogicalState(0f);
            node.updateGeometricState();
            SceneSource source = new SceneSource(node);
            NavGeometry geometry = new NavGeometry(45f);
            try {
                source.collect(new TileBuilder(new NavMeshSettings()).getRegion(0, 0), geometry);
            } catch (java.io.IOException exception) {
                throw new AssertionError(exception);
            }
            assertEquals(-1f, geometry.getMinY(), 1e-5f);
            assertEquals(0.2f, geometry.getMaxY(), 1e-5f);
            NavPath path = build(node).findPath(new Vector3f(1f, 0f, 5f), new Vector3f(39f, 0.6f, 5f));
            assertEquals(38f, path.getLength(), 0.2f, node.getName());
        }
    }

    @Test
    public void testPathsWhileTilesChange() throws Exception {
        Node scene = floor();
        scene.attachChild(box(-20f, 0f, -0.5f, 10f, 3f, 0.5f));
        NavMesh navMesh = build(scene);
        List<SceneSource> sources = List.of(new SceneSource(scene));
        TileBuilder tiles = new TileBuilder(navMesh.getSettings());
        AtomicBoolean finished = new AtomicBoolean();
        Thread changes = new Thread(() -> {
            try {
                for (int i = 0; i < 60; ++i) {
                    int x = i % 4 - 2;
                    int z = i / 4 % 4 - 2;
                    navMesh.setTile(x, z, null);
                    navMesh.setTile(x, z, tiles.build(x, z, sources, List.of()));
                }
            } catch (java.io.IOException exception) {
                throw new AssertionError(exception);
            } finally {
                finished.set(true);
            }
        });
        changes.start();
        IntStream.range(0, 4).parallel().forEach(thread -> {
            while (!finished.get()) {
                navMesh.findPath(new Vector3f(-10f, 0f, -10f), new Vector3f(-10f, 0f, 10f));
                navMesh.findRandomPoint(null);
            }
        });
        changes.join();
        assertTrue(navMesh.findPath(new Vector3f(-10f, 0f, -10f), new Vector3f(-10f, 0f, 10f))
                .isComplete());
    }

    @Test
    public void testSmallAndLargeCharacters() {
        Node scene = floor();
        scene.attachChild(box(-20f, 0f, -0.5f, -0.4f, 3f, 0.5f));
        scene.attachChild(box(0.4f, 0f, -0.5f, 20f, 3f, 0.5f)); // a gap of 0.8
        Vector3f start = new Vector3f(3f, 0f, -5f);
        Vector3f goal = new Vector3f(3f, 0f, 5f);
        for (float radius : new float[] {0.2f, 0.6f}) {
            NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings(radius, 1.5f));
            builder.addScene(scene);
            assertEquals(radius < 0.4f, builder.build().findPath(start, goal).isComplete());
        }
    }

    @Test
    public void testOutline() {
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(floor());
        builder.addVolume(new NavVolume(new Vector2f[] {new Vector2f(-5f, -5f), new Vector2f(5f, -5f),
            new Vector2f(0f, 5f)}, -1f, 1f, NavArea.NOT_WALKABLE));
        NavMesh navMesh = builder.build();
        assertNull(navMesh.findNearest(new Vector3f(0f, 0f, 0f), 1f));
        assertNotNull(navMesh.findNearest(new Vector3f(-4f, 0f, 3f), 0.3f));
    }

    @Test
    public void testIncompletePathEndsOnTheGround() {
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        Node scene = platforms(40f);
        scene.attachChild(box(0f, -1f, 30f, 60f, 0f, 40f)); // can't be reached
        builder.addScene(scene);
        NavLink zipLine = new NavLink("zip line", new Vector3f(-0.6f, 0f, 0f),
                new Vector3f(40.6f, 0f, 0f));
        builder.addLink(zipLine);
        NavMesh navMesh = builder.build();
        for (float x = 1f; x < 60f; x += 1f) {
            NavPath path = navMesh.findPath(new Vector3f(-8f, 0f, 3f), new Vector3f(x, 0f, 35f));
            assertFalse(path.isComplete());
            List<Vector3f> corners = path.getPositions();
            Vector3f end = corners.get(corners.size() - 1);
            assertClose(end, navMesh.findNearest(end, 0.5f), 0.1f);
        }
    }

    private static int countDetourLinks(NavMesh navMesh) {
        return IntStream.range(0, navMesh.getDetourMesh().getMaxTiles())
                .map(i -> navMesh.getDetourMesh().getTile(i).links.size()).sum();
    }

    @Test
    public void testLinksAnywhere() {
        Node scene = new Node();
        scene.attachChild(box(-200f, -1f, -5f, 200f, 0f, 5f));
        scene.attachChild(box(-200f, -1f, 20f, 200f, 0f, 30f));
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(scene);
        NavMesh navMesh = builder.build();
        float tileSize = navMesh.getSettings().getTileSize();
        for (int i = -15; i <= 15; ++i) {
            // On the borders of tiles, and at the center of a character instead of its feet
            NavLink link = new NavLink("jump", new Vector3f(i * tileSize, 0.9f, 0f),
                    new Vector3f(i * tileSize, 0.9f, 25f));
            navMesh.addLink(link);
            assertTrue(navMesh.isConnected(link), "tile " + i);
            Vector3f start = new Vector3f(i * tileSize + 3f, 0f, 0f);
            Vector3f goal = new Vector3f(i * tileSize + 3f, 0f, 25f);
            assertTrue(navMesh.findPath(start, goal).isComplete());
            navMesh.removeLink(link);
            assertFalse(navMesh.isConnected(link));
            assertFalse(navMesh.findPath(start, goal).isComplete());
        }
        assertTrue(navMesh.getLinks().isEmpty());
        NavLink door = new NavLink("door", new Vector3f(), new Vector3f(0f, 0f, 25f));
        navMesh.addLink(door);
        int count = countDetourLinks(navMesh);
        for (int i = 0; i < 100; ++i) {
            navMesh.removeLink(door);
            navMesh.addLink(door);
        }
        assertEquals(count, countDetourLinks(navMesh));
    }

    @Test
    public void testClosedLinkStaysClosed() throws Exception {
        Node scene = platforms(2f);
        NavLink link = new NavLink("jump", new Vector3f(-0.6f, 0f, 0f), new Vector3f(2.6f, 0f, 0f));
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(scene);
        builder.addLink(link);
        NavMesh navMesh = builder.build();
        NavMesh other = builder.build();
        TileBuilder tiles = new TileBuilder(navMesh.getSettings());
        org.recast4j.detour.MeshData tile =
                tiles.build(-1, 0, List.of(new SceneSource(scene)), List.of());
        navMesh.setLinkEnabled(link, false);
        navMesh.setTile(-1, 0, tile);
        Vector3f start = new Vector3f(-8f, 0f, 3f);
        Vector3f goal = new Vector3f(10f, 0f, 3f);
        assertFalse(navMesh.isLinkEnabled(link));
        assertFalse(navMesh.findPath(start, goal).isComplete());
        assertTrue(other.isLinkEnabled(link));
        assertTrue(other.findPath(start, goal).isComplete());

        NavMesh loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(), navMesh);
        assertFalse(loaded.isLinkEnabled(loaded.getLinks().get(0)));
        assertFalse(loaded.findPath(start, goal).isComplete());
    }

    @Test
    public void testRandomPointsBySize() {
        Node scene = new Node();
        scene.attachChild(box(-50f, -1f, -50f, 50f, 0f, 50f));
        Geometry mud = box(30f, -0.1f, 30f, 36f, 0.01f, 36f);
        NavArea.set(mud, MUD);
        scene.attachChild(mud);
        NavMesh navMesh = build(scene);
        NavFilter filter = new NavFilter();
        filter.setAllowed(NavArea.GROUND, false);
        int inMud = 0;
        for (int i = 0; i < 5000; ++i) {
            Vector3f point = navMesh.findRandomPoint(filter);
            assertNotNull(point);
            assertTrue(distanceToBox(point, 30f, 30f, 36f, 36f) < 0.3f, point.toString());
            point = navMesh.findRandomPoint(null);
            inMud += distanceToBox(point, 30f, 30f, 36f, 36f) == 0f ? 1 : 0;
        }
        assertEquals(5000f * 36f / (99.2f * 99.2f), inMud, 18f);
    }

    @Test
    public void testFarFromTheOriginAndFarAway() {
        Node level = floor();
        level.setLocalTranslation(30000f, 0f, 30000f);
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(new Node("Nothing"));
        builder.addScene(level);
        NavMesh navMesh = builder.build();
        assertClose(new Vector3f(29980.4f, 0f, 29980.4f),
                navMesh.findNearest(Vector3f.ZERO, Float.POSITIVE_INFINITY), 0.5f);
        assertNull(navMesh.findNearest(Vector3f.ZERO, 20000f));
    }

    @Test
    public void testOldAnimationSystem() {
        Node scene = floor();
        Node character = new Node("Character");
        character.attachChild(box(-1f, 0f, -1f, 1f, 2f, 1f));
        character.addControl(new com.jme3.animation.SkeletonControl(
                new com.jme3.animation.Skeleton(new com.jme3.animation.Bone[0])));
        scene.attachChild(character);
        assertNotNull(build(scene).findNearest(Vector3f.ZERO, 0.2f));
    }

    @Test
    public void testTerrainTilesAreLoadedOnce() throws Exception {
        AtomicInteger loads = new AtomicInteger();
        java.util.Set<String> different = java.util.concurrent.ConcurrentHashMap.newKeySet();
        NoiseTileSource source = new NoiseTileSource(64, 4, 1, 100f, 5f) {
            @Override
            public boolean loadTile(int level, int x, int z, float[] heights) {
                loads.incrementAndGet();
                different.add(x + " " + z);
                return super.loadTile(level, x, z, heights);
            }
        };
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings(1f, 2f));
        builder.addScene(new StreamingTerrain("Endless", source));
        builder.build(new BoundingBox(new Vector3f(0f, 0f, 0f), 500f, 1f, 150f));
        assertTrue(loads.get() < different.size() * 1.2f,
                loads + " loads of " + different.size() + " tiles");
    }

    @Test
    public void testPathFromTheEntranceOfALink() {
        NavLink link = new NavLink("jump", new Vector3f(-0.6f, 0f, 0f), new Vector3f(2.6f, 0f, 0f));
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(platforms(2f));
        builder.addLink(link);
        NavMesh navMesh = builder.build();
        for (float z : new float[] {0f, 2f}) { // 0: everything in one line
            NavPath there = navMesh.findPath(link.getStart(), new Vector3f(10f, 0f, z));
            assertSame(link, there.getWaypoints().get(0).getLink());
            assertClose(link.getEnd(), there.getPositions().get(1), 0.1f);
            assertNull(there.getWaypoints().get(1).getLink());
            NavPath back = navMesh.findPath(link.getEnd(), new Vector3f(-8f, 0f, z));
            assertSame(link, back.getWaypoints().get(0).getLink());
            assertClose(link.getStart(), back.getPositions().get(1), 0.1f);
        }
    }

    @Test
    public void testCheapLinkAcrossMud() {
        Node scene = floor();
        Geometry mud = box(-20f, -0.1f, -3f, 20f, 0.01f, 3f);
        NavArea.set(mud, MUD);
        scene.attachChild(mud);
        NavLink bridge = new NavLink("bridge", new Vector3f(0f, 0f, -4f), new Vector3f(0f, 0f, 4f));
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(scene);
        builder.addLink(bridge);
        NavFilter filter = new NavFilter();
        filter.setCost(MUD, 10f);
        NavPath path = builder.build().findPath(new Vector3f(1f, 0f, -8f),
                new Vector3f(1f, 0f, 8f), filter);
        assertTrue(path.getWaypoints().stream().anyMatch(corner -> corner.getLink() == bridge),
                path.toString());
    }

    @Test
    public void testLinkReturnsToItsPlatform() throws Exception {
        Node scene = new Node();
        scene.attachChild(box(0f, 0f, 0f, 10f, 1.5f, 10f));
        scene.attachChild(box(-10f, -1f, 0f, 0f, 0f, 10f));
        NavLink ladder = new NavLink("ladder", new Vector3f(-1f, 0f, 5f),
                new Vector3f(0.5f, 1.5f, 5f));
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(scene);
        builder.addLink(ladder);
        NavMesh navMesh = builder.build();
        Vector3f start = new Vector3f(-8f, 0f, 5f);
        Vector3f goal = new Vector3f(8f, 1.5f, 5f);
        assertTrue(navMesh.findPath(start, goal).isComplete());
        TileBuilder tiles = new TileBuilder(navMesh.getSettings());
        for (int i = 0; i < 3; ++i) {
            navMesh.setTile(0, 0, null);
            navMesh.setTile(0, 0, tiles.build(0, 0, List.of(new SceneSource(scene)), List.of()));
            assertTrue(navMesh.findPath(start, goal).isComplete());
        }
    }

    @Test
    public void testTerrainEditedBetweenBuilds() {
        StreamingTerrain terrain = new StreamingTerrain("Endless",
                new NoiseTileSource(64, 4, 1, 100f, 0f));
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings(1f, 2f));
        builder.addScene(terrain);
        BoundingBox part = new BoundingBox(new Vector3f(0f, 0f, 0f), 20f, 1f, 20f);
        float before = builder.build(part).findNearest(Vector3f.ZERO, 1000f).y;
        List<Vector2f> samples = new ArrayList<>();
        for (int x = -60; x <= 60; ++x) {
            for (int z = -60; z <= 60; ++z) {
                samples.add(new Vector2f(x, z));
            }
        }
        terrain.adjustHeight(samples, Collections.nCopies(samples.size(), 7f));
        assertTrue(builder.build(part).findNearest(new Vector3f(0f, before + 7f, 0f), 1000f).y
                > before + 3f);
    }

    @Test
    public void testInfiniteBounds() {
        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(floor());
        float infinite = Float.POSITIVE_INFINITY;
        assertThrows(IllegalStateException.class, () -> builder.build(
                new BoundingBox(new Vector3f(), infinite, infinite, infinite)));
        assertThrows(IllegalStateException.class, () -> builder.build(
                new BoundingBox(new Vector3f(), 1e12f, 1f, 1e12f)));
    }
}
