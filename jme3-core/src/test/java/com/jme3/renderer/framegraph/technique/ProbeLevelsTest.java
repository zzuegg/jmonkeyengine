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
package com.jme3.renderer.framegraph.technique;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.anim.crowd.BakedClipsTest;
import com.jme3.anim.crowd.CrowdNode;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.system.TestUtil;
import com.jme3.util.BufferUtils;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ProbeLevelsTest {

    private final ProbeLevels levels = new ProbeLevels(16, 8, 16, 3, 1f, 32);
    private final ProbeBatch batch = new ProbeBatch(32, levels.getColumns());
    private final Node root = new Node("Root");
    private final ViewPort viewPort = new ViewPort("Test", new Camera(16, 16));
    private final ProbeScene scene = new ProbeScene();

    ProbeLevelsTest() {
        viewPort.attachScene(root);
    }

    private Geometry add(float x, float y, float z, float size) {
        Geometry geometry = new Geometry("Box", new Box(size, size, size));
        geometry.setMaterial(new Material(TestUtil.createAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md"));
        geometry.setLocalTranslation(x, y, z);
        root.attachChild(geometry);
        return geometry;
    }

    private int update(Vector3f camera) {
        root.updateGeometricState();
        scene.update(viewPort);
        levels.update(camera, Vector3f.UNIT_Z, camera);
        levels.findRelevant(scene.items);
        levels.markOutdated(scene.changes);
        batch.clear(100f);
        levels.select(batch, 0);
        levels.markCaptured(batch);
        return batch.size();
    }

    private void captureAll(Vector3f camera) {
        int frames = 0;
        while (update(camera) > 0) {
            assertTrue(frames++ < 1000, "never ends");
        }
    }

    @Test
    void movingKeepsTheProbesThatStayInTheGrid() {
        captureAll(new Vector3f(1.2f, 0f, 0f));
        assertEquals(0, levels.movedCount);
        // One step of the first level.
        levels.update(new Vector3f(1.4f, 0f, 0f), Vector3f.UNIT_Z, new Vector3f(1.4f, 0f, 0f));
        assertEquals(8 * 16, levels.movedCount);
        levels.update(new Vector3f(1.4f, 0f, 0f), Vector3f.UNIT_Z, new Vector3f(1.4f, 0f, 0f));
        assertEquals(0, levels.movedCount);
    }

    @Test
    void eachProbeIsSelectedOnce() {
        Set<Integer> seen = new HashSet<>();
        Vector3f camera = new Vector3f(-1234.5f, 17f, 99999f);
        while (update(camera) > 0) {
            for (int i = 0; i < batch.size(); i++) {
                assertTrue(seen.add(batch.tiles[i]));
                Vector3f position = batch.getPosition(i);
                assertTrue(position.distance(camera) < 4 * 16f, position + " is outside of the grid");
            }
        }
        assertEquals(16 * 8 * 16 * 3, seen.size());
    }

    @Test
    void probesAroundObjectsComeFirst() {
        add(5f, 0f, 0f, 0.5f);
        update(Vector3f.ZERO);
        for (int i = 0; i < batch.size(); i++) {
            Vector3f position = batch.getPosition(i);
            float spacing = (float) levels.getSpacing(batch.tiles[i] / levels.tilesPerLevel);
            assertTrue(Math.abs(position.x - 5f) < 0.5f + 2.5f * spacing, position + " with spacing " + spacing);
        }
    }

    @Test
    void movingAnObjectUpdatesTheProbesAroundIt() {
        Geometry box = add(3f, 0f, 0f, 0.4f);
        add(-3f, 0f, 0f, 0.2f);
        captureAll(Vector3f.ZERO);
        assertEquals(0, levels.countWaiting());
        box.setLocalTranslation(3.5f, 0f, 0f);
        assertTrue(update(Vector3f.ZERO) > 0);
        assertEquals(1, scene.changes.stream().filter(change -> change.center.x == 3f).count());
        for (int i = 0; i < batch.size(); i++) {
            assertTrue(batch.getPosition(i).distance(new Vector3f(3.25f, 0f, 0f)) < 4f);
        }
        captureAll(Vector3f.ZERO);
        assertEquals(0, levels.countWaiting());
        box.removeFromParent();
        assertTrue(update(Vector3f.ZERO) > 0);
    }

    @Test
    void sceneStateChangesOnlyWithTheObjects() {
        Geometry box = add(0f, 0f, 0f, 1f);
        root.updateGeometricState();
        scene.update(viewPort);
        long state = scene.state;
        scene.update(viewPort);
        assertEquals(state, scene.state);
        assertTrue(scene.changes.isEmpty());
        box.move(1f, 0f, 0f);
        root.updateGeometricState();
        scene.update(viewPort);
        assertFalse(state == scene.state);
        assertEquals(List.of(0f, 1f), List.of(scene.changes.get(0).center.x, scene.changes.get(1).center.x));
    }

    /** Tests that a single change reaches from one place to another. */
    private void assertCovers(float from, float to) {
        assertEquals(1, scene.changes.size());
        ProbeScene.Change change = scene.changes.get(0);
        assertTrue(change.center.x - change.radius <= from && change.center.x + change.radius >= to,
                change.center + " " + change.radius);
    }

    @Test
    void spinningObjectsAreReportedNowAndThen() {
        Geometry box = add(0f, 0f, 0f, 1f);
        root.updateGeometricState();
        scene.update(viewPort);
        int changes = 0;
        for (int i = 0; i < 100; i++) {
            // A quarter turn, so that the bounds stay the same.
            box.rotate(0f, FastMath.HALF_PI, 0f);
            root.updateGeometricState();
            scene.update(viewPort);
            changes += scene.changes.size();
        }
        assertTrue(changes >= 4 && changes <= 10, changes + " changes");
    }

    @Test
    void growingObjectsAreReported() {
        Geometry box = add(0f, 0f, 0f, 1f);
        root.updateGeometricState();
        scene.update(viewPort);
        box.setLocalScale(2f);
        root.updateGeometricState();
        scene.update(viewPort);
        assertCovers(-2f, 2f);
    }

    @Test
    void animatedMeshesAreReportedNowAndThen() {
        Geometry box = add(0f, 0f, 0f, 1f);
        VertexBuffer joints = new VertexBuffer(VertexBuffer.Type.HWBoneIndex);
        joints.setupData(VertexBuffer.Usage.Static, 4, VertexBuffer.Format.UnsignedByte,
                BufferUtils.createByteBuffer(4 * 24));
        box.getMesh().setBuffer(joints);
        root.updateGeometricState();
        scene.update(viewPort);
        long state = scene.state;
        int changes = 0;
        for (int i = 0; i < 90; i++) {
            scene.update(viewPort);
            changes += scene.changes.size();
        }
        assertTrue(changes >= 2 && changes <= 4, changes + " changes");
        assertFalse(state == scene.state);
    }

    @Test
    void movedInstancesAreReported() {
        InstancedNode node = new InstancedNode("Instances");
        Geometry box = add(0f, 0f, 0f, 1f);
        box.getMaterial().setBoolean("UseInstancing", true);
        Geometry other = box.clone(false);
        node.attachChild(box);
        node.attachChild(other);
        node.instance();
        root.attachChild(node);
        root.updateGeometricState();
        scene.update(viewPort);
        assertEquals(1, scene.items.size());
        other.setLocalTranslation(50f, 0f, 0f);
        root.updateGeometricState();
        scene.update(viewPort);
        // Only the one that has moved, and not all in between.
        assertEquals(List.of(0f, 50f), List.of(scene.changes.get(0).center.x, scene.changes.get(1).center.x));
        assertEquals(2, scene.changes.size());
        assertTrue(scene.changes.get(1).radius < 2f);
        scene.update(viewPort);
        scene.update(viewPort);
        assertTrue(scene.changes.isEmpty());

        // The first one moves between them, so that the bounds of all stay the same.
        Geometry third = box.clone(false);
        node.attachChild(third);
        node.instance();
        root.updateGeometricState();
        scene.update(viewPort);
        scene.update(viewPort);
        long state = scene.state;
        third.setLocalTranslation(20f, 0f, 0f);
        root.updateGeometricState();
        scene.update(viewPort);
        assertTrue(scene.changes.stream().anyMatch(change -> change.center.x == 20f));
        assertFalse(state == scene.state);

        third.removeFromParent();
        root.updateGeometricState();
        scene.update(viewPort);
        assertTrue(scene.changes.stream().anyMatch(change -> change.center.x == 20f));
    }

    /** There are more instances than are compared in a frame, in several geometries. */
    @Test
    void allInstancesGetTheirTurn() {
        InstancedNode node = new InstancedNode("Instances");
        Material material = add(0f, 0f, 0f, 1f).getMaterial();
        root.detachAllChildren();
        material.setBoolean("UseInstancing", true);
        Geometry[] last = new Geometry[5];
        for (int i = 0; i < last.length; i++) {
            Geometry box = new Geometry("Box", new Box(1f, 1f, 1f));
            box.setMaterial(material);
            for (int j = 0; j < 3000; j++) {
                last[i] = box.clone(false);
                node.attachChild(last[i]);
            }
        }
        node.instance();
        root.attachChild(node);
        root.updateGeometricState();
        scene.update(viewPort);
        assertEquals(last.length, scene.items.size());
        for (int i = 0; i < last.length; i++) {
            last[i].setLocalTranslation(100f + i, 0f, 0f);
        }
        root.updateGeometricState();
        Set<Float> places = new HashSet<>();
        for (int i = 0; i < 4; i++) {
            long state = scene.state;
            scene.update(viewPort);
            for (ProbeScene.Change change : scene.changes) {
                places.add(change.center.x);
            }
            assertEquals(scene.changes.isEmpty(), state == scene.state);
        }
        assertEquals(Set.of(0f, 100f, 101f, 102f, 103f, 104f), places);
    }

    /** So much moves that all probes are outdated in each frame. */
    @Test
    void refreshingInEachFrameReachesAllProbes() {
        add(0f, 0f, 0f, 1f);
        add(20f, 0f, 0f, 1f);
        captureAll(Vector3f.ZERO);
        Set<Integer> waiting = new HashSet<>();
        for (int tile = 0; tile < 16 * 8 * 16 * 3; tile++) {
            // The others light nothing.
            if (levels.isRelevant(tile)) {
                waiting.add(tile);
            }
        }
        assertTrue(waiting.size() > 32 * 5, waiting.size() + " probes");
        int frames = 0;
        while (!waiting.isEmpty()) {
            assertTrue(frames++ < 200, waiting.size() + " left");
            levels.update(Vector3f.ZERO, Vector3f.UNIT_Z, Vector3f.ZERO);
            levels.refresh();
            batch.clear(100f);
            levels.select(batch, 0);
            levels.markCaptured(batch);
            for (int i = 0; i < batch.size(); i++) {
                waiting.remove(batch.tiles[i]);
            }
        }
    }

    /** Something always moves, and the source only gets to a part of each batch. */
    @Test
    void newProbesDoNotWaitForever() {
        for (int limit : new int[]{1, 7, 32}) {
            levels.reset();
            root.detachAllChildren();
            Geometry box = add(3f, 0f, 0f, 1f);
            int frames = 0;
            int stillNew = Integer.MAX_VALUE;
            while (stillNew > 0) {
                assertTrue(frames++ < 16 * 8 * 16 * 3 * 5 / limit, limit + " per frame: " + stillNew + " left");
                box.setLocalTranslation(3f * FastMath.sin(frames * 0.1f), 0f, 0f);
                root.updateGeometricState();
                scene.update(viewPort);
                levels.update(Vector3f.ZERO, Vector3f.UNIT_Z, Vector3f.ZERO);
                levels.updateRelevant(scene);
                levels.markOutdated(scene.changes);
                batch.clear(100f);
                levels.select(batch, 0);
                batch.limit(Math.min(limit, batch.size()));
                levels.markCaptured(batch);
                stillNew = 0;
                for (int tile = 0; tile < 16 * 8 * 16 * 3; tile++) {
                    stillNew += levels.isCaptured(tile) ? 0 : 1;
                }
            }
        }
    }

    @Test
    void lampsAreCapturedAgainWhenTheyReachFarther() {
        ProbeLamps lamps = new ProbeLamps(levels.levels * levels.tilesPerLevel);
        PointLight lamp = new PointLight(new Vector3f(1f, 2f, 3f), ColorRGBA.White, 10f);
        assertEquals(1, capture(lamps, lamp));
        assertEquals(0, capture(lamps, lamp));
        assertEquals(10f, lamps.getTileRange(lamps.getTile(lamp)));
        lamp.setRadius(5f);
        assertEquals(0, capture(lamps, lamp));
        lamp.setRadius(20f);
        lamps.update(List.of(lamp), List.of());
        // What the tile knows, until it is captured.
        assertEquals(10f, lamps.getTileRange(lamps.getTile(lamp)));
        assertEquals(1, capture(lamps, lamp));
        assertEquals(20f, lamps.getTileRange(lamps.getTile(lamp)));
        // No end
        lamp.setRadius(0f);
        assertEquals(1, capture(lamps, lamp));
        assertEquals(0, capture(lamps, lamp));
    }

    /** Returns how many tiles were captured. */
    private int capture(ProbeLamps lamps, PointLight lamp) {
        lamps.update(List.of(lamp), List.of());
        batch.clear(300f);
        lamps.select(batch, 8);
        for (int i = 0; i < batch.size(); i++) {
            lamps.markCaptured(batch.tiles[i], batch.getPosition(i));
        }
        return batch.size();
    }

    @Test
    void lightsDependOnTheObjectsBelowThem() {
        Node large = new Node("Large");
        Node small = new Node("Small");
        root.attachChild(large);
        root.attachChild(small);
        large.attachChild(add(0f, 0f, 0f, 1f));
        large.attachChild(add(3f, 0f, 0f, 1f));
        small.attachChild(add(6f, 0f, 0f, 1f));
        PointLight lamp = new PointLight(Vector3f.ZERO);
        PointLight off = new PointLight(Vector3f.UNIT_Y);
        off.setEnabled(false);
        DirectionalLight sun = new DirectionalLight();
        AmbientLight ambient = new AmbientLight();
        DirectionalLight other = new DirectionalLight();
        root.addLight(sun);
        root.addLight(off);
        large.addLight(ambient);
        small.addLight(lamp);
        small.addLight(other);
        root.updateGeometricState();
        scene.update(viewPort);
        assertEquals(List.of(sun, ambient, lamp), scene.lights);

        // Now it has less than half of them, but only a little.
        small.attachChild(add(9f, 0f, 0f, 1f));
        small.attachChild(add(12f, 0f, 0f, 1f));
        root.updateGeometricState();
        scene.update(viewPort);
        assertTrue(scene.lights.contains(ambient));
        small.attachChild(add(15f, 0f, 0f, 1f));
        small.attachChild(add(18f, 0f, 0f, 1f));
        root.updateGeometricState();
        scene.update(viewPort);
        assertFalse(scene.lights.contains(ambient));
    }

    @Test
    void smallObjectsOnlyReceiveLight() {
        Geometry large = add(0f, 0f, 0f, 1f);
        Geometry small = add(3f, 0f, 0f, 0.1f);
        Geometry lantern = add(6f, 0f, 0f, 0.1f);
        for (Geometry geometry : List.of(large, small, lantern)) {
            geometry.setMaterial(new Material(TestUtil.createAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md"));
        }
        lantern.getMaterial().setColor("Emissive", ColorRGBA.Yellow);
        scene.smallestObject = 0.5f;
        assertEquals(Set.of(large, lantern), findReflecting());
        assertEquals(3, scene.objects.size());
        assertEquals(2, scene.changes.size());

        small.setLocalTranslation(3f, 1f, 0f);
        assertEquals(Set.of(large, lantern), findReflecting());
        assertEquals(List.of(), scene.changes);

        // Each time that it starts or stops to reflect light, its surroundings are looked at again.
        small.setLocalScale(10f);
        assertEquals(Set.of(large, small, lantern), findReflecting());
        assertFalse(scene.changes.isEmpty());
        small.setLocalScale(1f);
        assertEquals(Set.of(large, lantern), findReflecting());
        assertFalse(scene.changes.isEmpty());
        findReflecting();
        assertEquals(List.of(), scene.changes);
        long state = scene.state;
        lantern.getMaterial().setColor("Emissive", ColorRGBA.Black);
        assertEquals(Set.of(large), findReflecting());
        assertFalse(scene.changes.isEmpty());
        // Or else the shadows of the sun keep showing it.
        assertNotEquals(state, scene.state);
        // Such as a fish that shines a bit. A school of them must not keep all probes busy.
        lantern.getMaterial().setColor("Emissive", ColorRGBA.Yellow);
        lantern.getMaterial().setFloat("EmissiveIntensity", 0.1f);
        assertEquals(Set.of(large), findReflecting());
        scene.smallestObject = 0f;
        assertEquals(Set.of(large, small, lantern), findReflecting());
        assertFalse(scene.changes.isEmpty());
        small.removeFromParent();
        assertEquals(Set.of(large, lantern), findReflecting());
        assertEquals(1, scene.changes.size());
    }

    private Set<Geometry> findReflecting() {
        root.updateGeometricState();
        scene.update(viewPort);
        return scene.items.stream().map(item -> item.geometry).collect(Collectors.toSet());
    }

    @Test
    void theLargestInstanceTellsHowSmallAnObjectIs() {
        Geometry[] parts = {new Geometry("A", new Box(0.1f, 0.1f, 0.1f)), new Geometry("B", new Box(0.1f, 0.1f, 0.1f))};
        Material material = new Material(TestUtil.createAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        material.setBoolean("UseInstancing", true);
        InstancedNode node = new InstancedNode("Field");
        for (int i = 0; i < 2; i++) {
            parts[i].setMesh(parts[0].getMesh());
            parts[i].setMaterial(material);
            parts[i].setLocalTranslation(i * 20f, 0f, 0f);
            node.attachChild(parts[i]);
        }
        node.instance();
        root.attachChild(node);
        scene.smallestObject = 0.5f;
        assertEquals(Set.of(), findReflecting());
        assertEquals(1, scene.objects.size());
        parts[1].setLocalScale(10f);
        findReflecting();
        assertEquals(1, findReflecting().size());
        parts[1].setLocalScale(1f);
        for (int i = 0; i < 4; i++) {
            findReflecting();
        }
        assertEquals(Set.of(), findReflecting());
    }

    @Test
    void theFilterLeavesObjectsOut() {
        Geometry a = add(0f, 0f, 0f, 1f);
        Geometry b = add(3f, 0f, 0f, 1f);
        scene.filter = geometry -> geometry != b;
        assertEquals(Set.of(a), findReflecting());
        assertEquals(2, scene.objects.size());
        scene.filter = null;
        assertEquals(Set.of(a, b), findReflecting());
        assertFalse(scene.changes.isEmpty());
    }

    @Test
    void crowdsReflectLight() {
        CrowdNode crowd = new CrowdNode("Crowd");
        root.attachChild(crowd);
        assertTrue(crowd.addCharacter(BakedClipsTest.createModel()));
        root.updateLogicalState(0.1f);
        root.updateGeometricState();
        root.updateLogicalState(0.1f);
        for (int i = 0; i < 3; i++) {
            assertEquals(1, findReflecting().size());
            ProbeScene.Item item = scene.items.get(0);
            assertTrue(item.partRadius > 0f);
            assertEquals(item.radius, item.partRadius);
        }
    }

    @Test
    void objectsThatLookSmallAreDrawnWithLessDetail() {
        RasterProbeSource source = new RasterProbeSource();
        Mesh mesh = new Sphere(40, 40, 1f);
        Geometry geometry = add(0f, 0f, 0f, 1f);
        geometry.setMesh(mesh);
        findReflecting();
        ProbeScene.Item item = scene.items.get(0);
        Vector3f near = new Vector3f(2.1f, 0f, 0f);
        Vector3f far = new Vector3f(20f, 0f, 0f);
        assertEquals(-1, source.findLevel(item, far, 1f));

        // Every 40th triangle; their edges are about 0.1 long.
        IndexBuffer all = mesh.getIndexBuffer();
        short[] some = new short[all.size() / 40 / 3 * 3];
        for (int i = 0; i < some.length; i++) {
            some[i] = (short) all.get(i / 3 * 120 + i % 3);
        }
        VertexBuffer coarse = new VertexBuffer(VertexBuffer.Type.Index);
        coarse.setupData(VertexBuffer.Usage.Static, 3, VertexBuffer.Format.UnsignedShort,
                BufferUtils.createShortBuffer(some));
        mesh.setLodLevels(new VertexBuffer[]{mesh.getBuffer(VertexBuffer.Type.Index), coarse});
        assertEquals(1, source.findLevel(item, far, 1f));
        assertEquals(0, source.findLevel(item, near, 1f), "too few triangles for the pixels");
        assertEquals(0, source.findLevel(item, new Vector3f(1.5f, 0f, 0f), 1f), "close to its bounds");
        assertEquals(0, source.findLevel(item, far, 0.01f), "triangles larger than the distance between probes");
        assertEquals(0, source.findLevel(item, far, 0f), "a lamp");
        geometry.setLocalScale(20f);
        findReflecting();
        assertEquals(0, source.findLevel(item, new Vector3f(400f, 0f, 0f), 1f), "large because of its scale");
    }
}
