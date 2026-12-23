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
package com.jme3.ui.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.input.KeyInput;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.system.NullRenderer;
import com.jme3.ui.TestPanel;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.widget.NumberField;
import com.jme3.ui.widget.TextField;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests selecting and changing several objects at once.
 */
public class SelectionTest {

    private TestPanel p;

    /**
     * Creates an empty panel.
     */
    @BeforeEach
    public void setUp() {
        p = new TestPanel(new DesktopAssetManager(true), 800, 600);
    }

    private static Geometry cube(String name, float x, float y, float z) {
        Geometry g = new Geometry(name, new Box(0.5f, 0.5f, 0.5f));
        g.setLocalTranslation(x, y, z);
        return g;
    }

    @Test
    public void clicksChangeSelection() {
        Selection<String> s = new Selection<>();
        List<Object> told = new ArrayList<>();
        s.onChange(told::add);
        s.click(List.of("a"), 0);
        s.click(List.of("b"), KeyEvent.CTRL);
        assertEquals(List.of("a", "b"), s.getItems());
        assertEquals("b", s.getLast());
        s.click(List.of("a"), KeyEvent.CTRL);
        assertEquals(List.of("b"), s.getItems());
        s.click(List.of("a", "b"), KeyEvent.SHIFT);
        assertEquals(List.of("a", "b"), s.getItems());
        s.click(List.of(), 0);
        assertTrue(s.isEmpty());
        s.clear();
        assertEquals(5, told.size());
    }

    @Test
    public void gizmoMovesSeveralAndLeavesChildrenOut() {
        Camera cam = new Camera(800, 600);
        cam.setFrustumPerspective(45, 800f / 600, 0.1f, 100);
        cam.setLocation(new Vector3f(0, 0, 10));
        cam.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        Node root = new Node("root");
        Node a = new Node("a");
        a.setLocalTranslation(-2, 0, 0);
        Geometry child = cube("child", 0, 1, 0);
        a.attachChild(child);
        Geometry b = cube("b", 2, 0, 0);
        root.attachChild(a);
        root.attachChild(b);
        History history = new History();
        TransformGizmo gizmo = new TransformGizmo(cam);
        gizmo.setHistory(history);
        gizmo.setTargets(List.of(child, a, b));
        assertEquals(List.of(a, b), gizmo.getTargets());
        p.getRoot().add(gizmo);
        root.updateGeometricState();
        p.update(2);

        // The handles are in the middle between both.
        float x = 400 + 60;
        p.dragFrom(x, 300, 100, 0);
        root.updateGeometricState();
        float moved = a.getLocalTranslation().x + 2;
        assertTrue(moved > 0.5f, "moved " + moved);
        assertEquals(moved, b.getLocalTranslation().x - 2, 1e-4f);
        assertEquals(new Vector3f(0, 1, 0), child.getLocalTranslation());
        history.undo();
        assertEquals(-2, a.getLocalTranslation().x, 1e-5f);
        assertEquals(2, b.getLocalTranslation().x, 1e-5f);

        gizmo.setMode(TransformGizmo.Mode.SCALE);
        root.updateGeometricState();
        p.update(2);
        p.dragFrom(400, 300, 80, 0);
        float factor = b.getLocalScale().x;
        assertTrue(factor > 1.2f, "factor " + factor);
        assertEquals(2 * factor, b.getLocalTranslation().x, 1e-3f);
        assertEquals(-2 * factor, a.getLocalTranslation().x, 1e-3f);
    }

    @Test
    public void propertiesOfSeveralObjects() {
        Geometry a = cube("a", 1, 5, 0);
        Geometry b = cube("b", 2, 5, 0);
        Node c = new Node("c");
        c.setLocalTranslation(3, 5, 0);
        History history = new History();
        PropertyPanel panel = new PropertyPanel().setHistory(history).spatials(List.of(a, b, c));
        p.getRoot().add(panel);
        p.update(2);
        NumberField x = (NumberField) p.find("number-field", 0);
        NumberField y = (NumberField) p.find("number-field", 1);
        assertTrue(x.isMixed());
        assertFalse(y.isMixed());
        assertEquals(5, y.getValue(), 0);
        TextField name = (TextField) p.find("text-field", 0);
        assertTrue(name.isMixed());

        p.getInput().setFocus(y, false);
        p.key(KeyInput.KEY_UP);
        p.update();
        assertEquals(a.getLocalTranslation().y, c.getLocalTranslation().y, 0);
        assertNotEquals(5, a.getLocalTranslation().y);
        assertEquals(1, a.getLocalTranslation().x, 0);

        p.getInput().setFocus(x, false);
        p.key(KeyInput.KEY_UP);
        p.update();
        assertFalse(x.isMixed());
        assertEquals(b.getLocalTranslation().x, a.getLocalTranslation().x, 0);
        p.getInput().setFocus(null, false);
        history.undo();
        assertEquals(1, a.getLocalTranslation().x, 0);
        assertEquals(2, b.getLocalTranslation().x, 0);
        assertEquals(3, c.getLocalTranslation().x, 0);
    }

    @Test
    public void onlyCommonPropertiesAreShown() {
        PropertyPanel panel = new PropertyPanel();
        float[] v = new float[3];
        panel.each(List.of(0, 1, 2), i -> {
            panel.section("All");
            panel.number("Shared", () -> v[i], x -> v[i] = (float) x);
            if (i != 1) {
                panel.number("Some", () -> 0, x -> { });
            }
            panel.section("Only " + i).number("Own", () -> 0, x -> { });
        });
        p.getRoot().add(panel);
        p.update();
        assertEquals(1, panel.getElements().size());
        assertEquals(1, panel.getElements().get(0).getElements().get(1).getElements().size());
    }

    @Test
    public void boxSelectsInSceneView() {
        Node scene = new Node("scene");
        Geometry a = cube("a", -2, 0, 0);
        Geometry b = cube("b", 2, 0, 0);
        Geometry floor = new Geometry("floor", new Box(20, 0.1f, 20));
        floor.setLocalTranslation(0, -4, 0);
        scene.attachChild(a);
        scene.attachChild(b);
        scene.attachChild(floor);
        SceneView view = new SceneView(new RenderManager(new NullRenderer()), scene, 1);
        view.css("width: 800px; height: 600px");
        Selection<Spatial> selection = new Selection<>();
        view.add(new SceneSelector(view, selection));
        p.getRoot().add(view);
        p.update(2);
        view.getCamera().setLocation(new Vector3f(0, 0, 12));
        view.lookAt(Vector3f.ZERO);
        scene.updateGeometricState();
        p.update(2);

        p.dragFrom(100, 200, 600, 200);
        assertEquals(List.of(a, b), selection.getItems());
        p.clickAt(400 + 122, 300, 0);
        assertEquals(List.of(b), selection.getItems());
        p.clickAt(400 - 122, 300, KeyEvent.CTRL);
        assertEquals(List.of(b, a), selection.getItems());
        p.clickAt(400, 100, 0);
        assertTrue(selection.isEmpty());
    }

    @Test
    public void sceneMoverKeepsPlaceInWorld() {
        Node root = new Node("root");
        Node group = new Node("group");
        group.setLocalTranslation(5, 0, 0);
        group.setLocalRotation(new Quaternion().fromAngles(0, 1, 0));
        group.setLocalScale(2);
        root.attachChild(group);
        Geometry[] g = new Geometry[4];
        for (int i = 0; i < 4; i++) {
            g[i] = cube("g" + i, i, i, 0);
            root.attachChild(g[i]);
        }
        root.updateGeometricState();
        List<Spatial> before = new ArrayList<>(root.getChildren());
        History history = new History();
        SceneMover mover = new SceneMover(history);
        mover.move(List.of(g[1], g[3]), group, -1);
        assertEquals(List.of(g[1], g[3]), group.getChildren());
        assertTrue(new Vector3f(3, 3, 0).isSimilar(g[3].getWorldTranslation(), 1e-4f));
        assertEquals(1, g[3].getWorldScale().x, 1e-4f);
        history.undo();
        assertEquals(before, root.getChildren());

        // Children of the root: group, g0, g1, g2, g3. The first two go between g2 and g3.
        mover.move(List.of(group, g[0]), root, 4);
        assertEquals(List.of(g[1], g[2], group, g[0], g[3]), root.getChildren());
        history.undo();
        assertEquals(before, root.getChildren());
    }
}
