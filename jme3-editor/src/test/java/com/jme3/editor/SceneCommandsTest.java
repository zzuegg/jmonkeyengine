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
package com.jme3.editor;

import com.jme3.asset.AssetManager;
import com.jme3.asset.ModelKey;
import com.jme3.bounding.BoundingBox;
import com.jme3.decal.Decal;
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Triangle;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.AssetLinkNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.control.BillboardControl;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.shader.VarType;
import com.jme3.system.JmeSystem;
import com.jme3.util.BufferUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks what the user can do to a scene, and that undo brings back exactly what was there. */
public class SceneCommandsTest {

    private static AssetManager assetManager;

    private SceneDocument document;
    private SceneCommands commands;
    private Node root;

    @BeforeAll
    static void createAssetManager() {
        assetManager = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
    }

    @BeforeEach
    void setUp() {
        document = new SceneDocument();
        root = new Node("Scene");
        Node group = new Node("Things");
        group.setLocalTranslation(3, 1, 4);
        group.setLocalRotation(new Quaternion().fromAngles(0.3f, 1.1f, 0));
        root.attachChild(group);
        Node inner = new Node("Inner");
        inner.setLocalTranslation(1, 0, 0);
        group.attachChild(inner);
        root.attachChild(new Node("Last"));
        root.addLight(new PointLight(new Vector3f(0, 5, 0), ColorRGBA.White, 10));
        document.open(root, "scene.j3o", List.of(), null);
        document.update();
        commands = new SceneCommands(document, assetManager);
    }

    /** Runs a command, undoes it, runs it again, and undoes it again. */
    private void expectUndo(Runnable command) throws Exception {
        document.updateGeometry();
        Spatial before = root.deepClone();
        command.run();
        document.update();
        document.updateGeometry();
        Spatial after = root.deepClone();
        for (int i = 0; i < 2; i++) {
            document.getHistory().undo();
            document.update();
            document.updateGeometry();
            assertNull(SceneComparison.compare(before, root), "after undo");
            document.getHistory().redo();
            document.update();
            document.updateGeometry();
            assertNull(SceneComparison.compare(after, root), "after redo");
        }
        document.getHistory().undo();
        document.update();
        assertTrue(!document.getHistory().isModified());
    }

    @Test
    void addingCanBeUndone() throws Exception {
        expectUndo(() -> commands.addShape("Box", new Box(1, 1, 1), new Vector3f(1, 0, 2)));
        expectUndo(() -> commands.addLight(new SpotLight(new Vector3f(0, 1, 0), new Vector3f(0, -1, 0))));
        expectUndo(() -> commands.add(new Node("Node"), new Vector3f(1, 2, 3)));
    }

    @Test
    void shapesStandOnTheGroundWithNewNames() {
        commands.addShape("Box", new Box(1, 1, 1), new Vector3f(1, 0, 2));
        Spatial first = document.getSelection().getLast();
        assertEquals(new Vector3f(1, 1, 2), first.getWorldTranslation());
        commands.addShape("Box", new Box(1, 1, 1), new Vector3f(5, 0, 2));
        assertNotEquals(first.getName(), document.getSelection().getLast().getName());
    }

    @Test
    void deletingAndDuplicatingCanBeUndone() throws Exception {
        List<Spatial> all = List.of(root.getChild("Things"), root.getChild("Inner"), root.getChild("Last"),
                document.getHandles().get(0));
        document.getSelection().set(all);
        expectUndo(commands::duplicate);
        document.getSelection().set(all);
        expectUndo(commands::delete);
        document.getSelection().set(all);
        commands.delete();
        assertEquals(0, root.getQuantity());
        assertEquals(0, root.getLocalLightList().size());
        assertTrue(document.getHandles().isEmpty());
    }

    @Test
    void theRootStays() {
        document.getSelection().set(List.of(root));
        commands.delete();
        assertSame(root, document.getRoot());
        assertEquals(2, root.getQuantity());
    }

    @Test
    void groupingKeepsEverythingInPlace() throws Exception {
        document.updateGeometry();
        Vector3f inner = root.getChild("Inner").getWorldTranslation().clone();
        document.getSelection().set(List.of(root.getChild("Inner"), root.getChild("Last")));
        expectUndo(commands::group);
        document.getSelection().set(List.of(root.getChild("Inner"), root.getChild("Last")));
        commands.group();
        document.updateGeometry();
        assertSame(document.getSelection().getLast(), root.getChild("Inner").getParent());
        assertTrue(inner.distance(root.getChild("Inner").getWorldTranslation()) < 1e-5f);
    }

    @Test
    void lightsFollowTheirHandlesAndDoNotDrift() {
        DirectionalLight sun = new DirectionalLight(new Vector3f(1, -3, 2), ColorRGBA.White);
        SpotLight spot = new SpotLight(new Vector3f(1, 2, 3), new Vector3f(0.2f, -1, 0));
        AreaLight area = new AreaLight();
        root.addLight(sun);
        root.addLight(spot);
        root.addLight(area);
        Vector3f direction = sun.getDirection().clone();
        Vector3f spotDirection = spot.getDirection().clone();
        for (int i = 0; i < 100; i++) {
            document.update();
        }
        assertEquals(direction, sun.getDirection());
        assertEquals(spotDirection, spot.getDirection());

        document.getHandle(spot).setLocalTranslation(7, 8, 9);
        document.getHandle(spot).setLocalRotation(new Quaternion().fromAngles(0, 1, 0));
        document.update();
        assertEquals(new Vector3f(7, 8, 9), spot.getPosition());
        assertTrue(spot.getDirection().distance(new Quaternion().fromAngles(0, 1, 0).mult(Vector3f.UNIT_Z)) < 1e-5f);
        // And the other way round, when the number was typed.
        area.setPosition(new Vector3f(4, 4, 4));
        document.update();
        assertEquals(new Vector3f(4, 4, 4), document.getHandle(area).getLocalTranslation());
    }

    @Test
    void undoingReachesALightThatWasDeletedInBetween() {
        LightHandle handle = document.getHandles().get(0);
        PointLight light = (PointLight) handle.getLight();
        document.getHistory().run("move", () -> handle.setLocalTranslation(9, 5, 0),
                () -> handle.setLocalTranslation(0, 5, 0));
        document.update();
        document.getSelection().set(handle);
        commands.delete();
        document.update();
        document.getHistory().undo();
        document.update();
        assertEquals(new Vector3f(9, 5, 0), light.getPosition());
        document.getHistory().undo();
        document.update();
        assertEquals(new Vector3f(0, 5, 0), light.getPosition());
        assertSame(handle, document.getHandle(light));
    }

    @Test
    void lightsKeepTheirOrder() {
        root.addLight(new DirectionalLight(new Vector3f(0, -1, 0)));
        root.addLight(new SpotLight(new Vector3f(0, 1, 0), new Vector3f(0, -1, 0)));
        document.update();
        List<Light> before = new ArrayList<>();
        root.getLocalLightList().forEach(before::add);
        document.getSelection().set(List.of(document.getHandles().get(0), document.getHandles().get(1)));
        commands.delete();
        document.getHistory().undo();
        List<Light> after = new ArrayList<>();
        root.getLocalLightList().forEach(after::add);
        assertEquals(before, after);
    }

    @Test
    void theColorOfALightDoesNotChangeItsBrightness() {
        LightHandle handle = document.getHandles().get(0);
        Light light = handle.getLight();
        light.setColor(new ColorRGBA(3, 3, 3, 1));
        for (float red = 1; red > 0; red -= 0.25f) {
            handle.setHue(new ColorRGBA(red, 0, 0, 1));
            assertEquals(3 * red, light.getColor().r, 1e-6f);
            assertEquals(red, handle.getHue().r, 1e-6f);
        }
        handle.setHue(new ColorRGBA(0, 0, 0, 1));
        assertEquals(3, handle.getBrightness());
        handle.setHue(new ColorRGBA(1, 1, 1, 1));
        assertEquals(new ColorRGBA(3, 3, 3, 1), light.getColor());
        light.setColor(new ColorRGBA(0, 8, 0, 1));
        assertEquals(8, handle.getBrightness());
    }

    @Test
    void instancedNodesCanBeDuplicated() throws Exception {
        InstancedNode many = new InstancedNode("Many");
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setBoolean("UseInstancing", true);
        Box mesh = new Box(1, 1, 1);
        for (int i = 0; i < 3; i++) {
            Geometry part = new Geometry("Part " + i, mesh);
            part.setMaterial(material);
            many.attachChild(part);
        }
        many.instance();
        root.attachChild(many);
        document.update();
        document.getSelection().set(many);
        expectUndo(commands::duplicate);
        document.getSelection().set(many);
        commands.duplicate();
        Node copy = (Node) document.getSelection().getLast();
        assertEquals(many.getQuantity(), copy.getQuantity());
        assertSame(mesh, ((Geometry) copy.getChild("Part 1")).getMesh());
        // A click selects all of them, because the node draws them together.
        assertSame(many, document.selectable(many.getChild(0)));
    }

    @Test
    void whatDrawingTurnsDoesNotStay() {
        Node sign = new Node("Sign");
        sign.addControl(new BillboardControl());
        root.attachChild(sign);
        document.update();
        document.updateGeometry();
        sign.setLocalRotation(new Quaternion().fromAngles(1, 1, 1));
        document.afterDrawing();
        assertEquals(new Quaternion(), sign.getLocalRotation());
    }

    @Test
    void pastingWorksInAnotherSceneAtTheSamePlace() throws Exception {
        Spatial inner = root.getChild("Inner");
        Vector3f place = inner.getWorldTranslation().clone();
        document.getSelection().set(List.of(inner, document.getHandles().get(0)));
        commands.copy();
        expectUndo(() -> commands.paste());
        document.getHistory().redo();
        assertTrue(root.getChild("Inner 2").getWorldTranslation().distance(place) < 1e-4f);

        Node other = new Node("Other");
        other.setLocalScale(2);
        document.open(other, "other.j3o", List.of(), null);
        document.update();
        document.updateGeometry();
        assertTrue(commands.paste());
        document.updateGeometry();
        assertTrue(other.getChild("Inner").getWorldTranslation().distance(place) < 1e-4f);
        assertEquals(1, other.getLocalLightList().size());
        assertSame(root.getChild("Things"), inner.getParent());
    }

    @Test
    void thingsArePutOnWhatIsBelow() throws Exception {
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        Geometry table = new Geometry("Table", new Box(2, 0.5f, 2));
        table.setMaterial(material);
        table.setLocalTranslation(20, 1, 0);
        Geometry cup = new Geometry("Cup", new Box(0.1f, 0.2f, 0.1f));
        cup.setMaterial(material);
        cup.setLocalTranslation(20, 5, 0);
        root.attachChild(table);
        root.attachChild(cup);
        document.update();
        document.getSelection().set(cup);
        expectUndo(commands::putDown);
        document.getHistory().redo();
        assertEquals(1.7f, cup.getLocalTranslation().y, 1e-4f);
        document.updateGeometry();
        document.getSelection().set(table);
        commands.putDown();
        assertEquals(0.5f, table.getLocalTranslation().y, 1e-4f);
    }

    @Test
    void aLinkBecomesAnOwnCopy() throws Exception {
        ModelKey key = new ModelKey("Models/Teapot/Teapot.j3o");
        AssetLinkNode link = new AssetLinkNode("Pot", key);
        link.attachLinkedChild(assetManager, key);
        link.setLocalTranslation(1, 2, 3);
        link.setUserData("kind", "tea");
        link.addControl(new BillboardControl());
        link.addMatParamOverride(new MatParamOverride(VarType.Float, "Glow", 2f));
        root.attachChildAt(link, 1);
        document.update();
        assertTrue(SceneDocument.isSealed(link));
        document.getSelection().set(link);
        expectUndo(commands::unlink);
        document.getHistory().redo();
        Node copy = (Node) root.getChild(1);
        assertEquals("Pot", copy.getName());
        assertEquals("tea", copy.getUserData("kind"));
        assertSame(copy, copy.getControl(BillboardControl.class).getSpatial());
        assertSame(link, link.getControl(BillboardControl.class).getSpatial());
        assertEquals(1, copy.getLocalMatParamOverrides().size());
        assertEquals(new Vector3f(1, 2, 3), copy.getLocalTranslation());
        assertTrue(!SceneDocument.isSealed(copy) && copy.getQuantity() == 1);
    }

    @Test
    void onlyNodesWithNothingInThemAreEmpty() {
        assertEquals(List.of("Inner", "Last"), document.getEmptyNodes().stream().map(Spatial::getName).sorted()
                .collect(Collectors.toList()));
    }

    @Test
    void aCopiedLightProbeCanBeMovedAlone() {
        LightProbe probe = new LightProbe();
        probe.setPosition(new Vector3f(1, 2, 3));
        probe.getArea().setRadius(7);
        Node lamp = new Node("Lamp");
        lamp.addLight(probe);
        root.attachChild(lamp);
        document.update();
        // Both are selected, but there must be only one copy of the light.
        document.getSelection().set(List.of(lamp, document.getHandle(probe)));
        commands.duplicate();
        assertEquals(1, root.getLocalLightList().size());
        assertEquals(1, lamp.getLocalLightList().size());
        LightProbe copy = (LightProbe) root.getChild("Lamp 2").getLocalLightList().get(0);
        copy.setPosition(new Vector3f(9, 9, 9));
        copy.getArea().setRadius(1);
        assertEquals(new Vector3f(1, 2, 3), probe.getPosition());
        assertEquals(7, probe.getArea().getRadius());
    }

    @Test
    void aStackStaysAStackWhenItIsPutDown() {
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        List<Spatial> stack = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Geometry box = new Geometry("Box", new Box(1, 1, 1));
            box.setMaterial(material);
            box.setLocalTranslation(30, 9 - 3 * i, 0);
            stack.add(box);
        }
        Geometry sky = new Geometry("Sky", new Box(50, 5, 50));
        sky.setMaterial(material);
        sky.setQueueBucket(Bucket.Sky);
        root.attachChild(sky);
        stack.forEach(root::attachChild);
        document.update();
        document.updateGeometry();
        document.getSelection().set(stack);
        commands.putDown();
        assertEquals(1, stack.get(1).getLocalTranslation().y, 1e-4f);
        assertEquals(3, stack.get(0).getLocalTranslation().y, 1e-4f);
    }

    @Test
    void aRoundedBoxIsClosedAndLooksOutwards() {
        Mesh mesh = RoundedBox.make(0.1f, 3);
        BoundingBox bound = (BoundingBox) mesh.getBound();
        assertEquals(0.5f, bound.getXExtent(), 1e-5f);
        assertEquals(0.5f, bound.getYExtent(), 1e-5f);
        Vector3f[] normals = BufferUtils.getVector3Array(mesh.getFloatBuffer(VertexBuffer.Type.Normal));
        float volume = 0;
        for (int i = 0; i < mesh.getTriangleCount(); i++) {
            int[] corners = new int[3];
            mesh.getTriangle(i, corners);
            Triangle triangle = new Triangle();
            mesh.getTriangle(i, triangle);
            Vector3f normal = triangle.get2().subtract(triangle.get1()).cross(triangle.get3().subtract(triangle.get1()));
            volume += triangle.get1().dot(normal) / 6;
            for (int corner : corners) {
                assertTrue(normals[corner].dot(normal.normalize()) > 0.8f, "triangle " + i);
            }
        }
        // A cube with cut edges is a little smaller. A hole would show here too.
        assertEquals(0.978f, volume, 0.01f);
    }

    @Test
    void decalsLieOnWhatTheyLookAt() throws Exception {
        Geometry wall = new Geometry("Wall", new Box(2, 2, 0.5f));
        wall.setMaterial(new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md"));
        wall.setLocalRotation(new Quaternion().fromAngleAxis(0.5f, Vector3f.UNIT_Y));
        root.attachChild(wall);
        Vector3f normal = wall.getLocalRotation().mult(Vector3f.UNIT_Z);
        Material material = new Material(assetManager, Decal.MATERIAL);
        // Beside something that is turned, so in its parent.
        document.getSelection().set(((Node) root.getChild("Things")).getChild("Inner"));
        expectUndo(() -> commands.addDecal("Sign", material, normal.mult(0.5f), normal));
        document.getHistory().redo();
        document.update();
        document.updateGeometry();
        Decal sign = (Decal) root.getChild("Sign");
        assertEquals("Things", sign.getParent().getName());
        assertEquals(0, sign.getWorldTranslation().distance(normal.mult(0.5f)), 1e-4f);
        assertEquals(1, sign.getWorldRotation().mult(Vector3f.UNIT_Z).dot(normal), 1e-4f);

        // In front of the wall and turned a little.
        sign.setLocalTranslation(sign.getParent().worldToLocal(normal.mult(3), null));
        sign.rotate(0.1f, 0.05f, 0);
        document.getHistory().markSaved();
        document.getSelection().set(sign);
        expectUndo(commands::putDown);
        document.getHistory().redo();
        document.updateGeometry();
        assertEquals(1, sign.getWorldRotation().mult(Vector3f.UNIT_Z).dot(normal), 1e-4f);
        assertEquals(0.5f, sign.getWorldTranslation().dot(normal), 1e-3f);
    }

    @Test
    void decalsStayOnWhatIsPutDownWithThem() throws Exception {
        Geometry box = new Geometry("Crate", new Box(1, 1, 1));
        box.setMaterial(new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md"));
        box.setLocalTranslation(50, 5, 50);
        root.attachChild(box);
        Decal sign = new Decal("Sign", new Material(assetManager, Decal.MATERIAL), 1, 1, 3);
        sign.setLocalTranslation(50, 6, 50);
        sign.setLocalRotation(new Quaternion().fromAngleAxis(-FastMath.HALF_PI, Vector3f.UNIT_X));
        root.attachChild(sign);
        document.updateGeometry();
        document.getSelection().set(List.of(sign, box));
        // One step brings both back.
        expectUndo(commands::putDown);
        document.getHistory().redo();
        document.updateGeometry();
        assertEquals(1, box.getWorldTranslation().y, 1e-3f);
        assertEquals(2, sign.getWorldTranslation().y, 1e-3f);

        // What the decal reaches into is not a part of the group.
        Node group = new Node("Group");
        root.attachChild(group);
        group.attachChild(box);
        group.attachChild(sign);
        sign.setLocalTranslation(50, 1, 51);
        group.setLocalTranslation(0, 4, 0);
        document.updateGeometry();
        document.getSelection().set(group);
        commands.putDown();
        document.updateGeometry();
        assertEquals(1, box.getWorldTranslation().y, 1e-3f);
    }

    @Test
    void copiedDecalsStayInTheSameOrder() throws Exception {
        Material material = new Material(assetManager, Decal.MATERIAL);
        Decal low = new Decal("Low", material, 1, 1, 1);
        Decal top = new Decal("Top", material, 1, 1, 1);
        Node before = new Node("Decals");
        before.attachChild(low);
        before.attachChild(top);
        root.attachChild(before);
        document.updateGeometry();
        document.getSelection().set(List.of(top, low));
        commands.copy();
        document.getSelection().set(root);
        commands.paste();
        Node after = new Node("Decals");
        List<Spatial> pasted = new ArrayList<>(document.getSelection().getItems());
        after.attachChild(pasted.get(1));
        after.attachChild(pasted.get(0));
        after.getChild(0).setName("Low");
        after.getChild(1).setName("Top");
        assertNull(SceneComparison.compare(before, after));
    }
}
