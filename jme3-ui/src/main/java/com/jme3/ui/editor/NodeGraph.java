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

import com.jme3.input.KeyInput;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * Boxes that are connected by wires, for materials, effects, animations or
 * dialogs. The wheel zooms, and dragging with the middle button moves the view.
 * Style sheets call it "node-graph", and what is in it "graph-node",
 * "node-title", "port" and "socket".
 */
public class NodeGraph extends UiElement {

    private static final float GRID = 24;
    private static final float MIN_ZOOM = 0.2f;
    private static final float MAX_ZOOM = 2.5f;

    /**
     * A place on a box where wires start or end.
     */
    public static final class Port {
        private final GraphNode node;
        private final String name;
        private final boolean output;
        private final ColorRGBA color;
        private final UiElement socket;
        private final Object type;

        private Port(GraphNode node, String name, boolean output, Object type, ColorRGBA color) {
            this.node = node;
            this.name = name;
            this.output = output;
            this.type = type;
            this.color = color;
            socket = new UiElement("socket") {
                @Override
                protected void paintContent(Painter painter) {
                    float r = Math.min(getWidth(), getHeight()) * 0.5f;
                    painter.circle(getWidth() * 0.5f, getHeight() * 0.5f, r, Paint.color(color));
                }
            };
        }

        /**
         * Returns the box that this port is on.
         *
         * @return the box
         */
        public GraphNode getNode() {
            return node;
        }

        /**
         * Returns the name.
         *
         * @return the name
         */
        public String getName() {
            return name;
        }

        /**
         * Tells the direction.
         *
         * @return true if wires start here
         */
        public boolean isOutput() {
            return output;
        }

        /**
         * Returns what kind of data goes through here.
         *
         * @return the type that was given when the port was made
         */
        public Object getType() {
            return type;
        }
    }

    /**
     * A connection from an output to an input.
     */
    public static final class Wire {
        private final Port from;
        private final Port to;

        private Wire(Port from, Port to) {
            this.from = from;
            this.to = to;
        }

        /**
         * Returns the output.
         *
         * @return the start
         */
        public Port getFrom() {
            return from;
        }

        /**
         * Returns the input.
         *
         * @return the end
         */
        public Port getTo() {
            return to;
        }
    }

    /**
     * A box of the graph.
     */
    public static final class GraphNode extends UiElement {
        private final UiElement ports = new UiElement("node-ports");
        private final List<Port> portList = new ArrayList<>();
        private final String title;
        private NodeGraph graph;
        private float placeX;
        private float placeY;

        /**
         * Creates a box.
         *
         * @param title the title
         * @param x the left edge, in units of the graph
         * @param y the top edge
         */
        public GraphNode(String title, float x, float y) {
            super("graph-node");
            this.title = title;
            set(Styles.POSITION, Styles.Position.ABSOLUTE);
            moveTo(x, y);
            add(new UiElement("node-title").add(new Label(title)), ports);
            on(EventType.POINTER_DOWN, e -> inGraph(g -> g.pressNode(this, e)));
            on(EventType.DRAG_START, e -> inGraph(g -> g.startNodes(e)));
            on(EventType.DRAG, e -> inGraph(g -> g.moveNodes(e)));
            on(EventType.DRAG_END, e -> inGraph(g -> g.endNodes(true)));
            on(EventType.POINTER_CANCEL, e -> inGraph(g -> g.endNodes(false)));
        }

        /** The listeners stay when the box is taken out and put back, for example by undo. */
        private void inGraph(Consumer<NodeGraph> task) {
            if (graph != null) {
                task.accept(graph);
            }
        }

        /**
         * Returns the title.
         *
         * @return the title
         */
        public String getTitle() {
            return title;
        }

        /**
         * Adds a port on the left.
         *
         * @param name the name
         * @param type what kind of data goes in
         * @param color the color of the port
         * @return the new port
         */
        public Port input(String name, Object type, ColorRGBA color) {
            return port(name, false, type, color);
        }

        /**
         * Adds a port on the right.
         *
         * @param name the name
         * @param type what kind of data comes out
         * @param color the color of the port and its wires
         * @return the new port
         */
        public Port output(String name, Object type, ColorRGBA color) {
            return port(name, true, type, color);
        }

        private Port port(String name, boolean output, Object type, ColorRGBA color) {
            Port port = new Port(this, name, output, type, color);
            portList.add(port);
            UiElement row = new UiElement("port").addClass(output ? "output" : "input");
            row.add(port.socket, new Label(name));
            ports.add(row);
            prepare(port, row);
            return port;
        }

        private void prepare(Port port, UiElement row) {
            UiElement socket = port.socket;
            socket.on(EventType.DRAG_START, e -> inGraph(g -> g.startWire(port, e)));
            socket.on(EventType.DRAG, e -> inGraph(g -> g.dragWire(e)));
            socket.on(EventType.DRAG_END, e -> inGraph(NodeGraph::endWire));
            socket.on(EventType.POINTER_CANCEL, e -> inGraph(NodeGraph::endWire));
            row.on(EventType.DRAG_OVER, e -> inGraph(g -> {
                if (g.wireTo(port, e) != null) {
                    e.consume();
                }
            }));
            row.on(EventType.DROP, e -> inGraph(g -> {
                Port other = g.wireTo(port, e);
                if (other != null) {
                    e.consume();
                    g.connect(other.output ? other : port, other.output ? port : other);
                }
            }));
        }

        /**
         * Returns the ports.
         *
         * @return an unmodifiable list
         */
        public List<Port> getPorts() {
            return Collections.unmodifiableList(portList);
        }

        /**
         * Moves the box.
         *
         * @param x the left edge, in units of the graph
         * @param y the top edge
         */
        public void moveTo(float x, float y) {
            placeX = x;
            placeY = y;
            set(Styles.LEFT, Length.px(x));
            set(Styles.TOP, Length.px(y));
        }

        /**
         * Returns the place of the box.
         *
         * @return the left and top edge, in units of the graph
         */
        public Vector2f getPlace() {
            return new Vector2f(placeX, placeY);
        }

        @Override
        protected void onResized() {
            if (graph != null) {
                graph.wireLayer.requestPaint();
            }
        }
    }

    private final UiElement canvas = new UiElement("graph-canvas");
    private final List<GraphNode> nodes = new ArrayList<>();
    private final List<Wire> wires = new ArrayList<>();
    private final Set<GraphNode> selection = new LinkedHashSet<>();
    private final List<Consumer<? super NodeGraph>> changeListeners = new ArrayList<>();
    private final List<Consumer<? super Set<GraphNode>>> selectListeners = new ArrayList<>();
    private BiPredicate<Port, Port> rule = (from, to) -> from.getType().equals(to.getType());
    private float panX;
    private float panY;
    private float zoom = 1;
    /** Where a drag of boxes began, and where they were. */
    private final Map<GraphNode, Vector2f> placesBefore = new LinkedHashMap<>();
    private Vector2f grabbed;
    private Port wireFrom;
    private Vector2f wireEnd;
    private Vector2f boxStart;
    private Vector2f boxEnd;

    private final UiElement wireLayer = new UiElement("graph-wires") {
        @Override
        protected void paintContent(Painter painter) {
            paintWires(painter);
        }
    };
    private final UiElement box = new UiElement("selection-box");

    /**
     * Creates an empty graph.
     */
    public NodeGraph() {
        super("node-graph");
        set(Styles.OVERFLOW, Styles.Overflow.HIDDEN);
        set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
        // Without a size, the canvas is scaled around its corner.
        canvas.css("position: absolute; left: 0; top: 0; size: 0");
        wireLayer.css("position: absolute; left: 0; top: 0; size: 0; pointer-events: none");
        box.css("position: absolute; pointer-events: none");
        box.setShown(false);
        canvas.add(wireLayer);
        add(canvas, box);
        getInteraction().setFocusable(true);
        on(EventType.SCROLL, this::wheel);
        on(EventType.DRAG_START, this::startDrag);
        on(EventType.DRAG, this::drag);
        on(EventType.DRAG_END, e -> endDrag());
        on(EventType.POINTER_CANCEL, e -> endDrag());
        onClick(e -> {
            if (e.getTarget() == this) {
                select(null, false);
            }
        });
        on(EventType.KEY_DOWN, this::key);
    }

    // --------------------------------------------------------------- content

    /**
     * Adds a box.
     *
     * @param node the box
     * @return this graph
     */
    public NodeGraph add(GraphNode node) {
        if (node.graph != null) {
            node.graph.remove(node);
        }
        node.graph = this;
        nodes.add(node);
        canvas.add(node);
        return this;
    }

    private void pressNode(GraphNode node, PointerEvent e) {
        if (e.getButton() == PointerEvent.PRIMARY && !selection.contains(node)) {
            select(node, e.isHeld(KeyEvent.SHIFT) || e.isHeld(KeyEvent.CTRL));
        }
    }

    private void startNodes(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (e.getButton() == PointerEvent.PRIMARY && p != null) {
            e.consume();
            grabbed = toGraph(p);
            placesBefore.clear();
            for (GraphNode n : selection) {
                placesBefore.put(n, n.getPlace());
            }
        }
    }

    private void moveNodes(PointerEvent e) {
        Vector2f at = e.getPoint(this);
        if (grabbed != null && at != null) {
            e.consume();
            Vector2f p = toGraph(at);
            for (Map.Entry<GraphNode, Vector2f> before : placesBefore.entrySet()) {
                before.getKey().moveTo(before.getValue().x + p.x - grabbed.x, before.getValue().y + p.y - grabbed.y);
            }
            wireLayer.requestPaint();
        }
    }

    private void endNodes(boolean keep) {
        if (grabbed == null) {
            return;
        }
        grabbed = null;
        for (Map.Entry<GraphNode, Vector2f> before : placesBefore.entrySet()) {
            if (!keep) {
                before.getKey().moveTo(before.getValue().x, before.getValue().y);
            }
        }
        wireLayer.requestPaint();
        if (keep) {
            changed();
        }
    }

    /**
     * Takes a box and its wires out.
     *
     * @param node the box
     */
    public void remove(GraphNode node) {
        if (nodes.remove(node)) {
            wires.removeIf(wire -> wire.from.node == node || wire.to.node == node);
            selection.remove(node);
            placesBefore.remove(node);
            node.graph = null;
            node.removeFromParent();
            changed();
        }
    }

    /**
     * Returns the boxes.
     *
     * @return an unmodifiable list
     */
    public List<GraphNode> getNodes() {
        return Collections.unmodifiableList(nodes);
    }

    /**
     * Returns the wires.
     *
     * @return an unmodifiable list
     */
    public List<Wire> getWires() {
        return Collections.unmodifiableList(wires);
    }

    /**
     * Decides which ports fit together. By default their types must be equal.
     *
     * @param rule gets an output and an input
     */
    public void setRule(BiPredicate<Port, Port> rule) {
        this.rule = rule;
    }

    /**
     * Connects two ports. An input has one wire at most, so an older one is
     * replaced.
     *
     * @param from an output
     * @param to an input
     * @return the wire, or null if the ports do not fit
     */
    public Wire connect(Port from, Port to) {
        if (!fits(from, to)) {
            return null;
        }
        wires.removeIf(wire -> wire.to == to);
        Wire wire = new Wire(from, to);
        wires.add(wire);
        changed();
        return wire;
    }

    /**
     * Takes a wire out.
     *
     * @param wire the wire
     */
    public void disconnect(Wire wire) {
        if (wires.remove(wire)) {
            changed();
        }
    }

    private boolean fits(Port from, Port to) {
        return from.output && !to.output && from.node != to.node && rule.test(from, to);
    }

    /**
     * Calls back after boxes or wires have been added, moved or taken out.
     *
     * @param listener gets this graph
     * @return this graph
     */
    public NodeGraph onChange(Consumer<? super NodeGraph> listener) {
        changeListeners.add(listener);
        return this;
    }

    /**
     * Calls back when other boxes are selected.
     *
     * @param listener gets the selected boxes
     * @return this graph
     */
    public NodeGraph onSelect(Consumer<? super Set<GraphNode>> listener) {
        selectListeners.add(listener);
        return this;
    }

    private void changed() {
        wireLayer.requestPaint();
        for (Consumer<? super NodeGraph> listener : new ArrayList<>(changeListeners)) {
            listener.accept(this);
        }
    }

    /**
     * Returns the selected boxes.
     *
     * @return a copy
     */
    public Set<GraphNode> getSelection() {
        return new LinkedHashSet<>(selection);
    }

    private void select(GraphNode node, boolean more) {
        Set<GraphNode> next = new LinkedHashSet<>();
        if (more) {
            next.addAll(selection);
        }
        if (node != null) {
            next.add(node);
            // The box goes in front of the others.
            node.toFront();
        }
        setSelection(next);
    }

    /**
     * Selects boxes.
     *
     * @param next the boxes to select
     */
    public void setSelection(Set<GraphNode> next) {
        if (next.equals(selection)) {
            return;
        }
        selection.clear();
        selection.addAll(next);
        for (GraphNode n : nodes) {
            n.setState("selected", selection.contains(n));
        }
        for (Consumer<? super Set<GraphNode>> listener : new ArrayList<>(selectListeners)) {
            listener.accept(getSelection());
        }
    }

    // ------------------------------------------------------------------ view

    private Vector2f toGraph(Vector2f p) {
        return new Vector2f((p.x - panX) / zoom, (p.y - panY) / zoom);
    }

    /**
     * Shows a part of the graph.
     *
     * @param left the x at the left edge, in units of the graph
     * @param top the y at the top edge
     * @param zoom the size of one unit
     */
    public void setView(float left, float top, float zoom) {
        this.zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom));
        panX = Math.round(-left * this.zoom);
        panY = Math.round(-top * this.zoom);
        canvas.set(Styles.SCALE, this.zoom);
        canvas.set(Styles.TRANSLATE_X, panX);
        canvas.set(Styles.TRANSLATE_Y, panY);
        requestPaint();
    }

    /**
     * Shows all boxes.
     */
    public void showAll() {
        if (nodes.isEmpty() || getWidth() <= 0) {
            return;
        }
        Vector2f min = new Vector2f(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY);
        Vector2f max = new Vector2f(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY);
        for (GraphNode n : nodes) {
            min.set(Math.min(min.x, n.placeX), Math.min(min.y, n.placeY));
            max.set(Math.max(max.x, n.placeX + n.getWidth()), Math.max(max.y, n.placeY + n.getHeight()));
        }
        float border = 40;
        float fit = Math.min(1, Math.min(getWidth() / (max.x - min.x + border * 2),
                getHeight() / (max.y - min.y + border * 2)));
        setView((min.x + max.x - getWidth() / fit) * 0.5f, (min.y + max.y - getHeight() / fit) * 0.5f, fit);
    }

    private void wheel(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (p == null) {
            return;
        }
        e.consume();
        Vector2f fixed = toGraph(p);
        float next = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * (float) Math.pow(1.15, e.getDeltaY())));
        setView(fixed.x - p.x / next, fixed.y - p.y / next, next);
    }

    // --------------------------------------------------------------- pointer

    private void startWire(Port port, PointerEvent e) {
        if (e.getButton() != PointerEvent.PRIMARY) {
            return;
        }
        e.consume();
        wireFrom = port;
        if (!port.output) {
            // Dragging away from an input takes the wire that is there.
            for (Wire wire : new ArrayList<>(wires)) {
                if (wire.to == port) {
                    wireFrom = wire.from;
                    disconnect(wire);
                }
            }
        }
        e.setDragData(wireFrom);
    }

    private void dragWire(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (wireFrom != null && p != null) {
            e.consume();
            wireEnd = toGraph(p);
            wireLayer.requestPaint();
        }
    }

    private void endWire() {
        wireFrom = null;
        wireEnd = null;
        wireLayer.requestPaint();
    }

    /** Returns the dragged end of a wire if it can go to a port. */
    private Port wireTo(Port port, PointerEvent e) {
        Port other = e.getDragData() instanceof Port ? (Port) e.getDragData() : null;
        return other != null && other.node.graph == this && fits(other.output ? other : port,
                other.output ? port : other) ? other : null;
    }

    private void startDrag(PointerEvent e) {
        e.consume();
        if (e.getButton() == PointerEvent.PRIMARY) {
            boxStart = e.getPoint(this);
        }
    }

    private void drag(PointerEvent e) {
        e.consume();
        if (boxStart == null) {
            Vector2f p = toGraph(new Vector2f(0, 0));
            setView(p.x - e.getDeltaX() / zoom, p.y + e.getDeltaY() / zoom, zoom);
            return;
        }
        Vector2f at = e.getPoint(this);
        if (at == null) {
            return;
        }
        boxEnd = at;
        float x = Math.min(boxStart.x, boxEnd.x);
        float y = Math.min(boxStart.y, boxEnd.y);
        float w = Math.abs(boxStart.x - boxEnd.x);
        float h = Math.abs(boxStart.y - boxEnd.y);
        box.set(Styles.LEFT, Length.px(x));
        box.set(Styles.TOP, Length.px(y));
        box.set(Styles.WIDTH, Length.px(w));
        box.set(Styles.HEIGHT, Length.px(h));
        box.setShown(true);
        Vector2f from = toGraph(new Vector2f(x, y));
        Vector2f to = toGraph(new Vector2f(x + w, y + h));
        Set<GraphNode> inside = new LinkedHashSet<>();
        for (GraphNode n : nodes) {
            if (n.placeX < to.x && n.placeY < to.y && n.placeX + n.getWidth() > from.x
                    && n.placeY + n.getHeight() > from.y) {
                inside.add(n);
            }
        }
        setSelection(inside);
    }

    private void endDrag() {
        boxStart = null;
        box.setShown(false);
    }

    private void key(KeyEvent e) {
        if (e.getKeyCode() == KeyInput.KEY_DELETE || e.getKeyCode() == KeyInput.KEY_BACK) {
            e.consume();
            for (GraphNode node : getSelection()) {
                remove(node);
            }
        } else if (e.getKeyCode() == KeyInput.KEY_A && e.isCommand()) {
            e.consume();
            setSelection(new LinkedHashSet<>(nodes));
        } else if (e.getKeyCode() == KeyInput.KEY_HOME) {
            e.consume();
            showAll();
        }
    }

    // --------------------------------------------------------------- drawing

    @Override
    protected void paintContent(Painter p) {
        // Dots that come too close are left out, and the rest fades in.
        float step = GRID * zoom;
        while (step < GRID * 0.7f) {
            step *= 2;
        }
        Paint paint = Paint.color(getStyle(Styles.GRID_COLOR));
        float size = Math.max(1.5f, 2 * Math.min(1, zoom));
        float startX = (panX % step + step) % step;
        float startY = (panY % step + step) % step;
        for (float y = startY; y < getHeight(); y += step) {
            for (float x = startX; x < getWidth(); x += step) {
                p.rect(Math.round(x), Math.round(y), size, size, paint);
            }
        }
    }

    private Vector2f centerOf(Port port) {
        // From the layout, which is newer than the world transforms.
        UiElement e = port.socket;
        float x = e.getWidth() * 0.5f;
        float y = e.getHeight() * 0.5f;
        while (e != canvas && e != null) {
            x += e.getX();
            y += e.getY();
            e = e.getParentElement();
        }
        return new Vector2f(x, y);
    }

    private void paintWires(Painter p) {
        for (Wire wire : wires) {
            Vector2f a = centerOf(wire.from);
            Vector2f b = centerOf(wire.to);
            boolean lit = selection.contains(wire.from.node) || selection.contains(wire.to.node);
            curve(p, a, b, lit ? 3 : 2, wire.from.color, lit || selection.isEmpty() ? 1 : 0.55f);
        }
        if (wireFrom != null && wireEnd != null) {
            Vector2f a = centerOf(wireFrom);
            curve(p, wireFrom.output ? a : wireEnd, wireFrom.output ? wireEnd : a, 2, wireFrom.color, 0.8f);
        }
    }

    private static void curve(Painter p, Vector2f a, Vector2f b, float width, ColorRGBA c, float opacity) {
        float bend = Math.max(30, Math.min(160, Math.abs(b.x - a.x) * 0.5f + Math.abs(b.y - a.y) * 0.1f));
        p.curve(a.x, a.y, a.x + bend, a.y, b.x - bend, b.y, b.x, b.y, width,
                new ColorRGBA(c.r, c.g, c.b, c.a * opacity));
    }
}
