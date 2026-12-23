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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.widget.NumberField;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests rotations in the property panel, and undoing them.
 */
public class RotationPropertyTest {

    private TestPanel panel;
    private History history;

    /**
     * Creates an empty panel.
     */
    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 800, 600);
        history = new History();
    }

    private static Quaternion degrees(float x, float y, float z) {
        return new Quaternion().fromAngles(x * FastMath.DEG_TO_RAD, y * FastMath.DEG_TO_RAD, z * FastMath.DEG_TO_RAD);
    }

    private static void assertRotation(Quaternion expected, Quaternion actual) {
        // Compares the turned axes, because the dot product hardly changes with small angles.
        for (Vector3f axis : List.of(Vector3f.UNIT_X, Vector3f.UNIT_Y, Vector3f.UNIT_Z)) {
            float off = expected.mult(axis).distance(actual.mult(axis));
            assertTrue(off < 1e-4f, "expected " + expected + " but was " + actual);
        }
    }

    private List<NumberField> show(Node... nodes) {
        PropertyPanel properties = new PropertyPanel().setHistory(history);
        properties.css("width: 500px");
        properties.each(List.of(nodes),
                n -> properties.rotation("Rotation", n::getLocalRotation, n::setLocalRotation));
        panel.getRoot().add(properties);
        panel.update(2);
        List<NumberField> fields = new ArrayList<>();
        collect(properties, fields);
        assertEquals(3, fields.size());
        return fields;
    }

    private static void collect(UiElement in, List<NumberField> fields) {
        for (UiElement e : in.getElements()) {
            if (e instanceof NumberField) {
                fields.add((NumberField) e);
            } else {
                collect(e, fields);
            }
        }
    }

    private void enter(NumberField field, double value) {
        panel.click(field);
        panel.key(KeyInput.KEY_A, KeyEvent.CTRL);
        panel.type(Integer.toString((int) value));
        panel.key(KeyInput.KEY_RETURN);
        panel.update(2);
    }

    private void turn(Node node, Quaternion to) {
        // What a gizmo does.
        Quaternion from = node.getLocalRotation().clone();
        node.setLocalRotation(to);
        history.changed("Rotate", null, from, to, node::setLocalRotation);
        history.finish();
        panel.update(2);
    }

    @Test
    public void testUndoAfterAGizmo() {
        Node node = new Node();
        List<NumberField> fields = show(node);
        enter(fields.get(2), 120);
        assertRotation(degrees(0, 0, 120), node.getLocalRotation());
        turn(node, degrees(170, 40, -100));
        history.undo();
        assertRotation(degrees(0, 0, 120), node.getLocalRotation());
        panel.update(2);
        history.undo();
        assertRotation(new Quaternion(), node.getLocalRotation());
        history.redo();
        history.redo();
        assertRotation(degrees(170, 40, -100), node.getLocalRotation());
        assertFalse(history.getRedoAction().isEnabled());
    }

    @Test
    public void testUndoNearNinetyDegrees() {
        for (int z = 80; z <= 100; z++) {
            Node node = new Node();
            Quaternion start = degrees(20, 30, z);
            node.setLocalRotation(start);
            List<NumberField> fields = show(node);
            enter(fields.get(1), 75);
            enter(fields.get(0), -10);
            history.undo();
            history.undo();
            assertRotation(start, node.getLocalRotation());
        }
    }

    @Test
    public void testEnteredAnglesComeBack() {
        Node node = new Node();
        List<NumberField> fields = show(node);
        enter(fields.get(0), 200);
        enter(fields.get(1), 270);
        enter(fields.get(0), 10);
        history.undo();
        panel.update(2);
        assertEquals(200, fields.get(0).getValue(), 1e-3);
        assertEquals(270, fields.get(1).getValue(), 1e-3);
    }

    @Test
    public void testUndoOfSeveralObjects() {
        Node a = new Node();
        Node b = new Node();
        b.setLocalRotation(degrees(10, 20, 87));
        Quaternion startB = b.getLocalRotation().clone();
        List<NumberField> fields = show(a, b);
        enter(fields.get(2), 120);
        turn(a, degrees(170, 40, -100));
        turn(b, degrees(-60, 130, 15));
        history.undo();
        history.undo();
        history.undo();
        assertRotation(new Quaternion(), a.getLocalRotation());
        assertRotation(startB, b.getLocalRotation());
    }

    @Test
    public void testADragIsOneStepAndCanGoBack() {
        Node node = new Node();
        node.setLocalRotation(degrees(15, 25, 88));
        Quaternion start = node.getLocalRotation().clone();
        NumberField y = show(node).get(1);
        panel.drag(y, 90, 0);
        panel.update(2);
        assertTrue(Math.abs(node.getLocalRotation().dot(start)) < 0.99f);
        history.undo();
        assertRotation(start, node.getLocalRotation());
        assertFalse(history.getUndoAction().isEnabled());
    }

    @Test
    public void testARefusedRotationIsNoStep() {
        Quaternion fixed = degrees(0, 0, 45);
        PropertyPanel properties = new PropertyPanel().setHistory(history);
        properties.rotation("Rotation", () -> fixed, q -> { });
        properties.css("width: 500px");
        panel.getRoot().add(properties);
        panel.update(2);
        List<NumberField> fields = new ArrayList<>();
        collect(properties, fields);
        enter(fields.get(0), 90);
        assertFalse(history.getUndoAction().isEnabled());
        assertEquals(0, fields.get(0).getValue(), 1e-3);
        // Too small to see, but still refused.
        panel.click(fields.get(0));
        panel.key(KeyInput.KEY_A, KeyEvent.CTRL);
        panel.type("0.1");
        panel.key(KeyInput.KEY_RETURN);
        panel.update(2);
        assertFalse(history.getUndoAction().isEnabled());
        assertEquals(0, fields.get(0).getValue(), 1e-3);
        assertEquals(45, fields.get(2).getValue(), 1e-3);
    }

    /** Presses a field and drags, and leaves the button down. */
    private void hold(NumberField field, float... steps) {
        float x = panel.left(field) + field.getWidth() / 2;
        float y = 600 - panel.top(field) - field.getHeight() / 2;
        panel.getInput().pointerMoved(x, y);
        panel.getInput().pointerButton(PointerEvent.PRIMARY, true, x, y);
        for (float step : steps) {
            panel.getInput().pointerMoved(x + step, y);
            panel.update();
        }
    }

    private void letGo() {
        panel.getInput().pointerButton(PointerEvent.PRIMARY, false, 0, 0);
        panel.update(2);
        panel.getRoot().detachAllChildren();
    }

    @Test
    public void testEscapeLeavesNoStep() {
        for (int i = 0; i < 20; i++) {
            Node node = new Node();
            node.setLocalRotation(degrees(i * 4, 80 - i * 3, i * 37 % 80));
            Quaternion start = node.getLocalRotation().clone();
            hold(show(node).get(i % 3), 10, 30);
            assertTrue(history.isModified());
            panel.key(KeyInput.KEY_ESCAPE);
            letGo();
            assertRotation(start, node.getLocalRotation());
            assertFalse(history.isModified());
        }
    }

    @Test
    public void testEscapeAfterTheSetterChangedTheValue() {
        for (int end = 10; end <= 30; end++) {
            Node node = new Node();
            node.setLocalRotation(degrees(0, 0, 80));
            PropertyPanel properties = new PropertyPanel().setHistory(history);
            // The application only allows steps of 5 degrees around Z.
            properties.rotation("Rotation", node::getLocalRotation, q -> {
                float angle = 2 * FastMath.atan2(q.getZ(), q.getW()) * FastMath.RAD_TO_DEG;
                node.setLocalRotation(degrees(0, 0, Math.round(angle / 5) * 5));
            });
            properties.css("width: 500px");
            panel.getRoot().add(properties);
            panel.update(2);
            List<NumberField> fields = new ArrayList<>();
            collect(properties, fields);
            hold(fields.get(2), 8, end);
            panel.key(KeyInput.KEY_ESCAPE);
            letGo();
            assertRotation(degrees(0, 0, 80), node.getLocalRotation());
            assertFalse(history.isModified());
        }
    }

    @Test
    public void testManyObjectsNeedNoWidgetsOfTheirOwn() {
        List<Node> nodes = new ArrayList<>();
        for (int i = 0; i < 10000; i++) {
            nodes.add(new Node("n" + i));
        }
        PropertyPanel properties = new PropertyPanel().setHistory(history);
        properties.spatials(nodes);
        properties.css("width: 500px");
        panel.getRoot().add(properties);
        panel.update(2);
        List<NumberField> fields = new ArrayList<>();
        collect(properties, fields);
        assertEquals(9, fields.size());
        enter(fields.get(0), 4);
        assertEquals(4, nodes.get(0).getLocalTranslation().x);
        assertEquals(4, nodes.get(9999).getLocalTranslation().x);
        history.undo();
        assertEquals(0, nodes.get(5000).getLocalTranslation().x);
    }
}
