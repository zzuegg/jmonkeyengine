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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.texture.image.ColorSpace;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.widget.CheckBox;
import com.jme3.ui.widget.Dropdown;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.NumberField;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.List;
import java.util.logging.Filter;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests the parts of editor applications without a window.
 */
public class EditorTest {

    /** An object with properties. */
    public static class Lamp {
        private float power = 5;
        private boolean on = true;

        /** Returns the power. */
        public float getPower() {
            return power;
        }

        /** Sets the power. */
        public void setPower(float power) {
            this.power = power;
        }

        /** Tells whether it is on. */
        public boolean isOn() {
            return on;
        }

        /** Turns it on or off. */
        public void setOn(boolean on) {
            this.on = on;
        }
    }

    private TestPanel panel;

    /**
     * Creates an empty panel.
     */
    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 800, 600);
    }

    @Test
    public void testHistoryJoinsAndForgets() {
        History history = new History(3);
        List<Integer> value = new ArrayList<>(List.of(0));
        for (int i = 1; i <= 5; i++) {
            history.changed("Move", "slider", i - 1, i, v -> value.set(0, v));
            value.set(0, i);
        }
        history.finish();
        history.undo();
        assertEquals(0, value.get(0), "One drag is one step");
        history.redo();
        assertEquals(5, value.get(0));
        history.markSaved();
        assertFalse(history.isModified());
        history.undo();
        assertTrue(history.isModified());
        history.run("Add", () -> value.add(1), () -> value.remove(1));
        assertFalse(history.getRedoAction().isEnabled());
        assertEquals("Undo Add", history.getUndoAction().getText());
        history.undo();
        assertEquals(1, value.size());
        assertTrue(history.isModified(), "The saved state can not come back");
    }

    @Test
    public void testDockLayoutSurvivesSaving() {
        DockPane dock = new DockPane();
        dock.dock("Scene", new Label("s"), DockPane.Side.CENTER, 0);
        dock.dock("Files \"new\"", new Label("f"), DockPane.Side.BOTTOM, 0.3f);
        dock.dock("Tree", new Label("t"), DockPane.Side.LEFT, 0.25f);
        dock.css("width: 700px; height: 500px");
        panel.getRoot().add(dock);
        panel.update();
        assertEquals(3, dock.groups().size());
        String saved = dock.save();
        DockPane other = new DockPane();
        List<String> asked = new ArrayList<>();
        other.restore(saved, title -> {
            asked.add(title);
            return new Label(title);
        });
        assertEquals(saved, other.save());
        assertEquals(3, asked.size());
        assertThrows(IllegalArgumentException.class, () -> other.restore("rows 0.5 (tabs", t -> new Label(t)));
        assertEquals(saved, other.save(), "A damaged text changes nothing");
        // A panel that is not known any more leaves no gap.
        other.restore(saved, title -> title.equals("Tree") ? null : new Label(title));
        assertEquals(2, other.groups().size());
    }

    @Test
    public void testPropertyPanelKeepsGroupsFolded() {
        PropertyPanel properties = new PropertyPanel();
        properties.css("width: 400px");
        panel.getRoot().add(properties);
        for (int i = 0; i < 2; i++) {
            properties.clear();
            Consumer<Object> describe = item -> {
                properties.section("First").flag("On", () -> true, v -> { });
                properties.section("Second").flag("On", () -> true, v -> { });
            };
            if (i == 0) {
                describe.accept(this);
            } else {
                properties.each(List.of(1, 2), describe);
            }
            assertTrue(properties.getElements().get(0).getElements().get(1).isShown());
            assertEquals(i == 0, properties.getElements().get(1).getElements().get(1).isShown());
            panel.update();
            if (i == 0) {
                panel.click(properties.getElements().get(1).getElements().get(0));
            }
        }
    }

    @Test
    public void testPropertyPanelFollowsAndUndoes() {
        Lamp lamp = new Lamp();
        History history = new History();
        PropertyPanel properties = new PropertyPanel();
        properties.setHistory(history);
        properties.bean(lamp);
        properties.css("width: 400px");
        panel.getRoot().add(properties);
        panel.update();
        NumberField power = (NumberField) panel.find("number-field", 0);
        panel.click(power);
        panel.key(KeyInput.KEY_A, KeyEvent.CTRL);
        panel.type("8");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(8, lamp.power);
        CheckBox on = (CheckBox) panel.find("checkbox", 0);
        panel.click(on);
        assertFalse(lamp.on);
        history.undo();
        assertTrue(lamp.on);
        history.undo();
        assertEquals(5, lamp.power);
        panel.update();
        assertEquals(5, power.getValue());
        lamp.power = 9;
        panel.update();
        assertEquals(9, power.getValue());
    }

    @Test
    public void testASetterThatThrows() {
        double[] values = {1, 2};
        Mode[] mode = {Mode.MEDIUM};
        History history = new History();
        PropertyPanel properties = new PropertyPanel().setHistory(history);
        properties.each(List.of(0, 1), i -> {
            properties.number("Size", () -> values[i], v -> {
                if (i == 0 && v > 5) {
                    throw new IllegalArgumentException("too large");
                }
                values[i] = v;
            });
            properties.choice("Mode", () -> mode[0], m -> {
                throw new IllegalArgumentException("never");
            });
        });
        properties.css("width: 400px");
        panel.getRoot().add(properties);
        panel.update();
        NumberField size = (NumberField) panel.find("number-field", 0);
        panel.click(size);
        panel.key(KeyInput.KEY_A, KeyEvent.CTRL);
        panel.type("8");
        panel.key(KeyInput.KEY_RETURN);
        panel.update(2);
        assertEquals(1, values[0], "The first object refuses it");
        assertEquals(8, values[1], "The other one still gets it");
        history.undo();
        assertEquals(2, values[1]);
        assertFalse(history.getUndoAction().isEnabled());

        UiElement choice = panel.find("dropdown", 0);
        panel.click(choice);
        panel.key(KeyInput.KEY_DOWN);
        panel.key(KeyInput.KEY_RETURN);
        panel.update(2);
        assertEquals(Mode.MEDIUM, ((Dropdown<?>) choice).getValue(), "It shows the old one again");
        assertFalse(history.getUndoAction().isEnabled());
    }

    @Test
    public void testEveryFailedUndoIsLogged() {
        double[] value = {1};
        boolean[] broken = {false};
        History history = new History();
        PropertyPanel properties = new PropertyPanel().setHistory(history);
        properties.number("Size", () -> value[0], v -> {
            if (broken[0]) {
                throw new IllegalStateException("broken");
            }
            value[0] = v;
        });
        properties.css("width: 400px");
        panel.getRoot().add(properties);
        panel.update();
        NumberField size = (NumberField) panel.find("number-field", 0);
        for (String text : List.of("2", "3")) {
            panel.click(size);
            panel.key(KeyInput.KEY_A, KeyEvent.CTRL);
            panel.type(text);
            panel.key(KeyInput.KEY_RETURN);
        }
        broken[0] = true;
        List<String> logged = new ArrayList<>();
        Logger logger = Logger.getLogger(PropertyPanel.class.getName());
        Filter filter = logger.getFilter();
        logger.setFilter(message -> {
            logged.add(message.getMessage());
            return false;
        });
        try {
            history.undo();
            history.undo();
        } finally {
            logger.setFilter(filter);
        }
        assertEquals(2, logged.size());
        assertEquals(3, value[0]);
    }

    private enum Mode { LOW, MEDIUM, VERY_HIGH }

    private enum Odd { Point_Sprite }

    private enum Named {
        FXAA;

        @Override
        public String toString() {
            return "Smooth edges (FXAA)";
        }
    }

    @Test
    public void testNamesOfConstants() {
        assertEquals("Medium", PropertyPanel.textOf(Mode.MEDIUM));
        assertEquals("Very high", PropertyPanel.textOf(Mode.VERY_HIGH));
        assertEquals("Cast and receive", PropertyPanel.textOf(ShadowMode.CastAndReceive));
        assertEquals("Smooth edges (FXAA)", PropertyPanel.textOf(Named.FXAA));
        assertEquals("sRGB", PropertyPanel.textOf(ColorSpace.sRGB));
        assertEquals("Point sprite", PropertyPanel.textOf(Odd.Point_Sprite));
    }

    @Test
    public void testNodeGraphConnects() {
        NodeGraph graph = new NodeGraph();
        NodeGraph.GraphNode a = new NodeGraph.GraphNode("A", 20, 20);
        NodeGraph.Port out = a.output("Out", "color", ColorRGBA.Yellow);
        NodeGraph.GraphNode b = new NodeGraph.GraphNode("B", 300, 20);
        NodeGraph.Port in = b.input("In", "color", ColorRGBA.Yellow);
        NodeGraph.Port number = b.input("Number", "float", ColorRGBA.Gray);
        int[] changes = {0};
        graph.add(a).add(b).onChange(g -> changes[0]++);
        graph.css("width: 700px; height: 400px");
        panel.getRoot().add(graph);
        panel.update();
        assertNull(graph.connect(out, number), "The types differ");
        NodeGraph.Wire first = graph.connect(out, in);
        assertEquals(List.of(first), graph.getWires());
        NodeGraph.GraphNode c = new NodeGraph.GraphNode("C", 20, 200);
        graph.add(c);
        NodeGraph.Wire second = graph.connect(c.output("Out", "color", ColorRGBA.Yellow), in);
        assertEquals(List.of(second), graph.getWires(), "An input has one wire");
        panel.drag(panel.find("graph-node", 0).getElements().get(0), 50, 30);
        assertEquals(70, a.getPlace().x, 1);
        assertEquals(50, a.getPlace().y, 1);
        graph.remove(c);
        assertEquals(List.of(), graph.getWires());
    }
}
