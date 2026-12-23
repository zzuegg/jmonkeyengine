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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.input.KeyInput;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.editor.NodeGraph.Frame;
import com.jme3.ui.editor.NodeGraph.GraphNode;
import com.jme3.ui.editor.NodeGraph.Port;
import com.jme3.ui.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests what the user can do with a graph of nodes.
 */
public class NodeGraphTest {

    private final History history = new History();
    private final GraphNode a = new GraphNode("A", 50, 60);
    private final GraphNode b = new GraphNode("B", 350, 60);
    private final Port out = a.output("Out", "number", ColorRGBA.Red);
    private final Port in = b.input("In", "number", ColorRGBA.Red);
    private TestPanel panel;
    private NodeGraph graph;

    /** Makes a graph of two boxes with a wire. */
    @BeforeEach
    public void setUp() {
        panel = new TestPanel(new DesktopAssetManager(true), 800, 600);
        graph = new NodeGraph().add(a).add(b).setHistory(history);
        graph.css("size: 800px 600px");
        graph.connect(out, in);
        panel.getRoot().add(graph);
        panel.update(3);
        panel.getInput().setFocus(graph, false);
    }

    private void ctrl(int key) {
        panel.key(key, KeyEvent.CTRL);
        panel.update(2);
    }

    @Test
    public void deletesWires() {
        UiElement socket = panel.find("socket", 0);
        float x = (panel.left(a) + a.getWidth() + panel.left(b)) / 2;
        float y = panel.top(socket) + socket.getHeight() / 2;
        panel.clickAt(x, y, 0);
        panel.key(KeyInput.KEY_DELETE);
        assertEquals(0, graph.getWires().size());
        assertEquals(2, graph.getNodes().size());
        history.undo();
        assertEquals(1, graph.getWires().size());
        // Beside the wire is nothing.
        panel.clickAt(x, y + 40, 0);
        panel.key(KeyInput.KEY_DELETE);
        assertEquals(1, graph.getWires().size());
    }

    @Test
    public void copiesAndPastes() {
        List<Integer> selected = new ArrayList<>();
        graph.onSelect(nodes -> selected.add(nodes.size()));
        graph.setSelection(Set.of(a, b));
        assertTrue(selected.isEmpty());
        ctrl(KeyInput.KEY_C);
        ctrl(KeyInput.KEY_V);
        ctrl(KeyInput.KEY_V);
        assertEquals(6, graph.getNodes().size());
        assertEquals(3, graph.getWires().size());
        assertEquals(new Vector2f(98, 108), graph.getNodes().get(4).getPlace());
        assertSame(graph.getNodes().get(4), graph.getWires().get(2).getFrom().getNode());
        history.undo();
        assertEquals(4, graph.getNodes().size());
        assertEquals(2, graph.getWires().size());
        history.redo();
        assertEquals(6, graph.getNodes().size());
        graph.setSelection(Set.copyOf(graph.getNodes().subList(4, 6)));
        ctrl(KeyInput.KEY_X);
        assertEquals(4, graph.getNodes().size());
        ctrl(KeyInput.KEY_V);
        ctrl(KeyInput.KEY_D);
        assertEquals(8, graph.getNodes().size());
        assertEquals(4, graph.getWires().size());
    }

    @Test
    public void undoesMovesAndWires() {
        panel.dragFrom(panel.left(a) + 20, panel.top(a) + 10, 30, 40);
        assertEquals(new Vector2f(80, 100), a.getPlace());
        // Take the wire off the input and drop it nowhere. The moved box is in front of the other one.
        UiElement socket = panel.find("socket", 0);
        panel.drag(socket, 0, 200);
        assertEquals(0, graph.getWires().size());
        history.undo();
        assertEquals(1, graph.getWires().size());
        history.undo();
        assertEquals(new Vector2f(50, 60), a.getPlace());
        assertEquals("Undo", history.getUndoAction().getText());
    }

    @Test
    public void framesMoveTheirBoxes() {
        graph.setSelection(Set.of(a));
        ctrl(KeyInput.KEY_G);
        Frame frame = graph.getFrames().get(0);
        panel.update(2);
        UiElement title = panel.find("frame-title", 0);
        panel.dragFrom(panel.left(title) + 10, panel.top(title) + 8, 60, 20);
        assertEquals(new Vector2f(110, 80), a.getPlace());
        assertEquals(new Vector2f(350, 60), b.getPlace());
        assertEquals(94, frame.getPlace().x, 0.01f);
        history.undo();
        assertEquals(new Vector2f(50, 60), a.getPlace());
        assertEquals(34, frame.getPlace().x, 0.01f);
        // The next press only moves the box.
        panel.dragFrom(panel.left(a) + 20, panel.top(a) + 10, 5, 5);
        panel.dragFrom(panel.left(a) + 20, panel.top(a) + 10, 5, 5);
        assertEquals(34, frame.getPlace().x, 0.01f);

        float x = panel.left(title) + 10;
        float y = panel.top(title) + 8;
        panel.clickAt(x, y, 0);
        panel.getInput().pointerButton(0, true, x, 600 - y);
        panel.getInput().pointerButton(0, false, x, 600 - y);
        panel.update(2);
        panel.type("Colors");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("Colors", frame.getTitle());
        history.undo();
        assertEquals("Group", frame.getTitle());
    }
}
