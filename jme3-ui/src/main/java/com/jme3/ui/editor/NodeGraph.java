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
import com.jme3.math.Vector4f;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.TextField;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Boxes that are connected by wires, for materials, effects, animations or
 * dialogs. The wheel zooms, and dragging with the middle button moves the view.
 * Boxes and wires can be selected, deleted, copied and pasted, and frames with a
 * title hold boxes that belong together. Style sheets call it "node-graph", and
 * what is in it "graph-node", "node-title", "port", "socket", "graph-frame" and
 * "graph-overview".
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

    /**
     * An area with a title behind the boxes. What lies in it moves with it.
     */
    public static final class Frame extends UiElement {
        private final Label label;
        private NodeGraph graph;
        private float placeX;
        private float placeY;
        private float sizeX;
        private float sizeY;

        /**
         * Creates a frame.
         *
         * @param title the title, which the user can change with a double click
         * @param x the left edge, in units of the graph
         * @param y the top edge
         * @param width the width
         * @param height the height
         */
        public Frame(String title, float x, float y, float width, float height) {
            super("graph-frame");
            label = new Label(title);
            set(Styles.POSITION, Styles.Position.ABSOLUTE);
            // The graph behind it stays reachable.
            set(Styles.POINTER_EVENTS, Styles.PointerEvents.NONE);
            setPlace(x, y, width, height);
            UiElement head = new UiElement("frame-title").add(label);
            head.on(EventType.POINTER_DOWN, e -> inGraph(g -> g.pressFrame(this, e)));
            head.on(EventType.DRAG_START, e -> inGraph(g -> g.startNodes(e)));
            head.on(EventType.DRAG, e -> inGraph(g -> g.moveNodes(e)));
            head.on(EventType.DRAG_END, e -> inGraph(g -> g.endNodes(true)));
            head.on(EventType.POINTER_CANCEL, e -> inGraph(g -> g.endNodes(false)));
            head.onClick(e -> {
                e.consume();
                if (e.getClickCount() == 2) {
                    rename(head);
                }
            });
            UiElement corner = new UiElement("frame-corner");
            corner.css("position: absolute; right: 0; bottom: 0; size: 14px; cursor: nwse-resize; pointer-events: all");
            corner.on(EventType.DRAG_START, e -> inGraph(g -> {
                e.consume();
                g.begin();
            }));
            corner.on(EventType.DRAG, e -> inGraph(g -> {
                Vector2f at = e.getPoint(g);
                if (at != null && e.getButton() == PointerEvent.PRIMARY) {
                    e.consume();
                    Vector2f to = g.toGraph(at);
                    setPlace(placeX, placeY, Math.max(80, to.x - placeX), Math.max(50, to.y - placeY));
                }
            }));
            corner.on(EventType.DRAG_END, e -> inGraph(g -> g.end("resize frame")));
            corner.on(EventType.POINTER_CANCEL, e -> inGraph(g -> g.end("resize frame")));
            add(head, corner);
        }

        private void inGraph(Consumer<NodeGraph> task) {
            if (graph != null) {
                task.accept(graph);
            }
        }

        private void rename(UiElement head) {
            TextField field = new TextField(label.getText());
            label.removeFromParent();
            head.add(field);
            boolean[] done = new boolean[1];
            Consumer<String> finish = text -> {
                if (!done[0]) {
                    done[0] = true;
                    field.removeFromParent();
                    head.add(label);
                    inGraph(g -> g.change("rename frame", () -> label.setText(text)));
                }
            };
            field.onSubmit(finish);
            field.on(EventType.BLUR, e -> finish.accept(field.getValue()));
            field.on(EventType.KEY_DOWN, e -> {
                if (e.getKeyCode() == KeyInput.KEY_ESCAPE) {
                    e.consume();
                    finish.accept(label.getText());
                }
            });
            field.requestFocus();
            field.select(0, field.getValue().length());
        }

        /**
         * Returns the title.
         *
         * @return the title
         */
        public String getTitle() {
            return label.getText();
        }

        /**
         * Moves and resizes the frame, but not what is in it.
         *
         * @param x the left edge, in units of the graph
         * @param y the top edge
         * @param width the width
         * @param height the height
         */
        public void setPlace(float x, float y, float width, float height) {
            placeX = x;
            placeY = y;
            sizeX = width;
            sizeY = height;
            set(Styles.LEFT, Length.px(x));
            set(Styles.TOP, Length.px(y));
            set(Styles.WIDTH, Length.px(width));
            set(Styles.HEIGHT, Length.px(height));
        }

        /**
         * Returns the place of the frame.
         *
         * @return the left and top edge, the width and the height
         */
        public Vector4f getPlace() {
            return new Vector4f(placeX, placeY, sizeX, sizeY);
        }

        private boolean contains(GraphNode node) {
            float x = node.placeX + node.getWidth() / 2;
            float y = node.placeY + node.getHeight() / 2;
            return x > placeX && y > placeY && x < placeX + sizeX && y < placeY + sizeY;
        }
    }

    /** Everything that undo brings back. */
    private static final class State {
        private final List<GraphNode> nodes;
        private final List<Wire> wires;
        private final List<Frame> frames;
        private final List<Object> places = new ArrayList<>();

        State(NodeGraph graph) {
            nodes = new ArrayList<>(graph.nodes);
            wires = new ArrayList<>(graph.wires);
            frames = new ArrayList<>(graph.frames);
            nodes.forEach(node -> places.add(node.getPlace()));
            frames.forEach(frame -> places.add(frame.getPlace()));
            frames.forEach(frame -> places.add(frame.getTitle()));
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof State)) {
                return false;
            }
            State o = (State) other;
            return nodes.equals(o.nodes) && wires.equals(o.wires) && frames.equals(o.frames) && places.equals(o.places);
        }

        @Override
        public int hashCode() {
            return Objects.hash(nodes, wires, frames, places);
        }
    }

    /** Boxes, and wires between them as the indices of boxes and ports. */
    private static final class Copy {
        private final List<GraphNode> nodes = new ArrayList<>();
        private final List<int[]> wires = new ArrayList<>();
    }

    /** Shows all boxes and the visible part in small. */
    private final class Overview extends UiElement {
        private float left;
        private float top;
        private float scale = 1;

        Overview() {
            super("graph-overview");
            css("position: absolute; pointer-events: all");
            for (EventType<PointerEvent> type : List.of(EventType.POINTER_DOWN, EventType.DRAG)) {
                on(type, e -> {
                    Vector2f p = e.getPoint(this);
                    if (p != null && e.getButton() == PointerEvent.PRIMARY) {
                        e.consume();
                        float x = p.x / scale + left;
                        float y = p.y / scale + top;
                        setView(x - NodeGraph.this.getWidth() / zoom / 2, y - NodeGraph.this.getHeight() / zoom / 2,
                                zoom);
                    }
                });
            }
            on(EventType.DRAG_START, PointerEvent::consume);
            on(EventType.CLICK, PointerEvent::consume);
        }

        @Override
        protected void paintContent(Painter painter) {
            Vector4f all = bounds();
            if (all == null) {
                return;
            }
            scale = Math.min(getWidth() / (all.z + 120), getHeight() / (all.w + 120));
            left = all.x + (all.z - getWidth() / scale) / 2;
            top = all.y + (all.w - getHeight() / scale) / 2;
            ColorRGBA color = getStyle(Styles.COLOR);
            Paint frame = Paint.color(Scale.fade(color, 0.12f));
            for (Frame f : frames) {
                painter.rect((f.placeX - left) * scale, (f.placeY - top) * scale, f.sizeX * scale, f.sizeY * scale,
                        frame);
            }
            for (GraphNode n : nodes) {
                painter.roundRect((n.placeX - left) * scale, (n.placeY - top) * scale, n.getWidth() * scale,
                        n.getHeight() * scale, 1.5f, Paint.color(Scale.fade(color, selection.contains(n) ? 1 : 0.5f)));
            }
            Vector2f from = toGraph(new Vector2f(0, 0));
            float x = Math.max(0, (from.x - left) * scale);
            float y = Math.max(0, (from.y - top) * scale);
            float x1 = Math.min(getWidth(), (from.x + NodeGraph.this.getWidth() / zoom - left) * scale);
            float y1 = Math.min(getHeight(), (from.y + NodeGraph.this.getHeight() / zoom - top) * scale);
            if (x1 > x && y1 > y) {
                painter.box(x, y, x1 - x, y1 - y, new float[4], Paint.NONE, new float[]{1, 1, 1, 1},
                        Scale.fade(color, 0.8f));
            }
        }
    }

    private final UiElement canvas = new UiElement("graph-canvas");
    private final List<GraphNode> nodes = new ArrayList<>();
    private final List<Wire> wires = new ArrayList<>();
    private final List<Frame> frames = new ArrayList<>();
    private final Set<GraphNode> selection = new LinkedHashSet<>();
    private final Set<Wire> selectedWires = new LinkedHashSet<>();
    private final List<Consumer<? super NodeGraph>> changeListeners = new ArrayList<>();
    private final List<Consumer<? super Set<GraphNode>>> selectListeners = new ArrayList<>();
    private BiPredicate<Port, Port> rule = (from, to) -> from.getType().equals(to.getType());
    private float panX;
    private float panY;
    private float zoom = 1;
    /** Where a drag of boxes began, and where they were. */
    private final Map<GraphNode, Vector2f> placesBefore = new LinkedHashMap<>();
    /** The frame that is dragged with its boxes. */
    private Frame movedFrame;
    private Vector4f frameBefore;
    private History history;
    private State before;
    private int busy;
    private UnaryOperator<GraphNode> copier = NodeGraph::copyOf;
    private Copy clipboard;
    private Overview overview;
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
                boolean more = e.isHeld(KeyEvent.SHIFT) || e.isHeld(KeyEvent.CTRL);
                Wire wire = wireAt(e.getPoint(this));
                if (!more) {
                    selectedWires.clear();
                }
                if (wire != null && !selectedWires.remove(wire)) {
                    selectedWires.add(wire);
                }
                if (!more) {
                    selectAndTell(new LinkedHashSet<>());
                }
                wireLayer.requestPaint();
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

    /**
     * Adds a frame behind all boxes.
     *
     * @param frame the frame
     * @return this graph
     */
    public NodeGraph add(Frame frame) {
        if (frame.graph != null) {
            frame.graph.remove(frame);
        }
        frame.graph = this;
        frames.add(frame);
        canvas.attachChildAt(frame, 0);
        return this;
    }

    /**
     * Takes a frame out. The boxes in it stay.
     *
     * @param frame the frame
     */
    public void remove(Frame frame) {
        if (frames.remove(frame)) {
            frame.graph = null;
            frame.removeFromParent();
            changed();
        }
    }

    /**
     * Returns the frames.
     *
     * @return an unmodifiable list
     */
    public List<Frame> getFrames() {
        return Collections.unmodifiableList(frames);
    }

    /**
     * Remembers what the user does so that it can be undone.
     *
     * @param history remembers the changes, or null
     * @return this graph
     */
    public NodeGraph setHistory(History history) {
        this.history = history;
        return this;
    }

    /**
     * Chooses how boxes are copied. At first, a copy has the same title and
     * ports. Applications whose boxes hold more copy that too.
     *
     * @param copier gets a box and returns a new one, or null if it can't be
     *     copied; the ports must have the same order
     * @return this graph
     */
    public NodeGraph setCopier(UnaryOperator<GraphNode> copier) {
        this.copier = copier;
        return this;
    }

    /**
     * Shows the whole graph in small in a corner. The user can move the view
     * there.
     *
     * @param shown true to show it
     * @return this graph
     */
    public NodeGraph setOverview(boolean shown) {
        if (shown && overview == null) {
            overview = new Overview();
            add(overview);
        } else if (!shown && overview != null) {
            overview.removeFromParent();
            overview = null;
        }
        return this;
    }

    private static GraphNode copyOf(GraphNode node) {
        GraphNode copy = new GraphNode(node.title, node.placeX, node.placeY);
        for (Port port : node.portList) {
            copy.port(port.name, port.output, port.type, port.color);
        }
        return copy;
    }

    // --------------------------------------------------------------- changes

    /** Starts something that the user can undo at once. */
    private void begin() {
        if (busy++ == 0) {
            before = new State(this);
        }
    }

    private void end(String name) {
        if (busy == 0 || --busy > 0) {
            return;
        }
        State after = new State(this);
        if (!after.equals(before)) {
            if (history != null) {
                history.changed(name, null, before, after, this::restore);
                history.finish();
            }
            tellChanged();
        }
        before = null;
    }

    private void change(String name, Runnable change) {
        begin();
        try {
            change.run();
        } finally {
            end(name);
        }
    }

    private void restore(State state) {
        busy++;
        for (GraphNode node : new ArrayList<>(nodes)) {
            if (!state.nodes.contains(node)) {
                remove(node);
            }
        }
        for (Frame frame : new ArrayList<>(frames)) {
            if (!state.frames.contains(frame)) {
                remove(frame);
            }
        }
        int i = 0;
        for (GraphNode node : state.nodes) {
            if (node.graph != this) {
                add(node);
                node.setState("selected", false);
            }
            Vector2f place = (Vector2f) state.places.get(i++);
            node.moveTo(place.x, place.y);
        }
        nodes.clear();
        nodes.addAll(state.nodes);
        for (Frame frame : state.frames) {
            if (frame.graph != this) {
                add(frame);
            }
            Vector4f place = (Vector4f) state.places.get(i++);
            frame.setPlace(place.x, place.y, place.z, place.w);
        }
        frames.clear();
        frames.addAll(state.frames);
        for (Frame frame : frames) {
            frame.label.setText((String) state.places.get(i++));
        }
        wires.clear();
        wires.addAll(state.wires);
        selectedWires.retainAll(wires);
        busy--;
        tellChanged();
    }

    /**
     * Copies the selected boxes and the wires between them, for
     * {@link #paste()}.
     */
    public void copy() {
        List<GraphNode> chosen = new ArrayList<>(nodes);
        chosen.retainAll(selection);
        Copy copy = copy(chosen);
        if (!copy.nodes.isEmpty()) {
            clipboard = copy;
        }
    }

    private Copy copy(Collection<GraphNode> originals) {
        Copy copy = new Copy();
        List<GraphNode> sources = new ArrayList<>();
        for (GraphNode node : originals) {
            GraphNode twin = copier.apply(node);
            if (twin != null) {
                twin.moveTo(node.placeX, node.placeY);
                sources.add(node);
                copy.nodes.add(twin);
            }
        }
        if (clipboard != null && originals == clipboard.nodes) {
            // Copies are in no graph, so their wires are only listed.
            copy.wires.addAll(clipboard.wires);
        }
        for (Wire wire : wires) {
            int from = sources.indexOf(wire.from.node);
            int to = sources.indexOf(wire.to.node);
            if (from >= 0 && to >= 0) {
                copy.wires.add(new int[]{from, wire.from.node.portList.indexOf(wire.from), to,
                    wire.to.node.portList.indexOf(wire.to)});
            }
        }
        return copy;
    }

    /**
     * Adds what was copied, a little beside the original or the last copy, and
     * selects it.
     */
    public void paste() {
        if (clipboard == null) {
            return;
        }
        // Each time new boxes, and the next ones go farther.
        clipboard.nodes.forEach(node -> node.moveTo(node.placeX + GRID, node.placeY + GRID));
        Copy copy = copy(clipboard.nodes);
        change("paste", () -> {
            copy.nodes.forEach(this::add);
            for (int[] w : copy.wires) {
                connect(copy.nodes.get(w[0]).portList.get(w[1]), copy.nodes.get(w[2]).portList.get(w[3]));
            }
        });
        selectAndTell(new LinkedHashSet<>(copy.nodes));
    }

    /**
     * Takes the selected boxes and wires out.
     */
    public void deleteSelected() {
        change("delete", () -> {
            new ArrayList<>(selectedWires).forEach(this::disconnect);
            getSelection().forEach(this::remove);
        });
        selectedWires.clear();
        tellSelected();
    }

    /**
     * Puts a frame around the selected boxes.
     *
     * @param title the title
     */
    public void frameSelected(String title) {
        Vector4f around = bounds(selection, List.of());
        if (around != null) {
            change("add frame", () -> add(new Frame(title, around.x - 16, around.y - 42, around.z + 32,
                    around.w + 58)));
        }
    }

    private void pressFrame(Frame frame, PointerEvent e) {
        if (e.getButton() == PointerEvent.PRIMARY) {
            movedFrame = frame;
            Set<GraphNode> inside = new LinkedHashSet<>();
            nodes.stream().filter(frame::contains).forEach(inside::add);
            selectAndTell(inside);
        }
    }

    private void pressNode(GraphNode node, PointerEvent e) {
        movedFrame = null;
        if (e.getButton() == PointerEvent.PRIMARY && !selection.contains(node)) {
            select(node, e.isHeld(KeyEvent.SHIFT) || e.isHeld(KeyEvent.CTRL));
        }
    }

    private void startNodes(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (e.getButton() == PointerEvent.PRIMARY && p != null) {
            e.consume();
            begin();
            grabbed = toGraph(p);
            placesBefore.clear();
            frameBefore = movedFrame == null ? null : movedFrame.getPlace();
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
            if (frameBefore != null) {
                movedFrame.setPlace(frameBefore.x + p.x - grabbed.x, frameBefore.y + p.y - grabbed.y, frameBefore.z,
                        frameBefore.w);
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
        if (!keep && frameBefore != null) {
            movedFrame.setPlace(frameBefore.x, frameBefore.y, frameBefore.z, frameBefore.w);
        }
        movedFrame = null;
        frameBefore = null;
        wireLayer.requestPaint();
        end("move");
    }

    /**
     * Takes a box and its wires out.
     *
     * @param node the box
     */
    public void remove(GraphNode node) {
        if (nodes.remove(node)) {
            wires.removeIf(wire -> wire.from.node == node || wire.to.node == node);
            selectedWires.retainAll(wires);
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
            selectedWires.remove(wire);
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
        if (busy == 0) {
            tellChanged();
        }
    }

    private void tellChanged() {
        wireLayer.requestPaint();
        if (overview != null) {
            overview.requestPaint();
        }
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
        if (!more) {
            selectedWires.clear();
        }
        selectAndTell(next);
    }

    private void selectAndTell(Set<GraphNode> next) {
        if (!next.equals(selection)) {
            setSelection(next);
            tellSelected();
        }
    }

    private void tellSelected() {
        for (Consumer<? super Set<GraphNode>> listener : new ArrayList<>(selectListeners)) {
            listener.accept(getSelection());
        }
    }

    /**
     * Selects boxes. Listeners are not told.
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
        wireLayer.requestPaint();
        if (overview != null) {
            overview.requestPaint();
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
        if (overview != null) {
            overview.requestPaint();
        }
    }

    /**
     * Shows all boxes.
     */
    public void showAll() {
        Vector4f all = bounds();
        if (all == null || getWidth() <= 0) {
            return;
        }
        float border = 40;
        float fit = Math.min(1, Math.min(getWidth() / (all.z + border * 2), getHeight() / (all.w + border * 2)));
        setView(all.x + (all.z - getWidth() / fit) * 0.5f, all.y + (all.w - getHeight() / fit) * 0.5f, fit);
    }

    private Vector4f bounds() {
        return bounds(nodes, frames);
    }

    /** Returns the left and top edge, the width and the height, or null if there is nothing. */
    private static Vector4f bounds(Collection<GraphNode> nodes, Collection<Frame> frames) {
        if (nodes.isEmpty() && frames.isEmpty()) {
            return null;
        }
        Vector2f min = new Vector2f(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY);
        Vector2f max = new Vector2f(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY);
        for (GraphNode n : nodes) {
            min.set(Math.min(min.x, n.placeX), Math.min(min.y, n.placeY));
            max.set(Math.max(max.x, n.placeX + n.getWidth()), Math.max(max.y, n.placeY + n.getHeight()));
        }
        for (Frame f : frames) {
            min.set(Math.min(min.x, f.placeX), Math.min(min.y, f.placeY));
            max.set(Math.max(max.x, f.placeX + f.sizeX), Math.max(max.y, f.placeY + f.sizeY));
        }
        return new Vector4f(min.x, min.y, max.x - min.x, max.y - min.y);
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
        begin();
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
        if (wireFrom != null) {
            end("connect");
        }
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
        selectAndTell(inside);
    }

    private void endDrag() {
        boxStart = null;
        box.setShown(false);
    }

    private void key(KeyEvent e) {
        if (e.isCommand()) {
            switch (e.getKeyCode()) {
                case KeyInput.KEY_A:
                    selectAndTell(new LinkedHashSet<>(nodes));
                    break;
                case KeyInput.KEY_C:
                    copy();
                    break;
                case KeyInput.KEY_X:
                    copy();
                    deleteSelected();
                    break;
                case KeyInput.KEY_V:
                    paste();
                    break;
                case KeyInput.KEY_D:
                    Copy old = clipboard;
                    copy();
                    paste();
                    clipboard = old;
                    break;
                case KeyInput.KEY_G:
                    frameSelected("Group");
                    break;
                default:
                    return;
            }
        } else if (e.getKeyCode() == KeyInput.KEY_DELETE || e.getKeyCode() == KeyInput.KEY_BACK) {
            deleteSelected();
        } else if (e.getKeyCode() == KeyInput.KEY_HOME) {
            showAll();
        } else {
            return;
        }
        e.consume();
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
            boolean chosen = selectedWires.contains(wire);
            if (chosen) {
                curve(p, a, b, 7, getStyle(Styles.SELECTION_COLOR), 1);
            }
            boolean lit = chosen || selection.contains(wire.from.node) || selection.contains(wire.to.node);
            curve(p, a, b, lit ? 3 : 2, wire.from.color, lit || selection.isEmpty() ? 1 : 0.55f);
        }
        if (wireFrom != null && wireEnd != null) {
            Vector2f a = centerOf(wireFrom);
            curve(p, wireFrom.output ? a : wireEnd, wireFrom.output ? wireEnd : a, 2, wireFrom.color, 0.8f);
        }
    }

    private static float bend(Vector2f a, Vector2f b) {
        return Math.max(30, Math.min(160, Math.abs(b.x - a.x) * 0.5f + Math.abs(b.y - a.y) * 0.1f));
    }

    private Wire wireAt(Vector2f point) {
        if (point == null) {
            return null;
        }
        Vector2f p = toGraph(point);
        Wire best = null;
        float closest = 7 / zoom;
        for (Wire wire : wires) {
            Vector2f a = centerOf(wire.from);
            Vector2f b = centerOf(wire.to);
            float bend = bend(a, b);
            Vector2f last = a;
            for (int i = 1; i <= 24; i++) {
                float t = i / 24f;
                float u = 1 - t;
                float x = u * u * u * a.x + 3 * u * u * t * (a.x + bend) + 3 * u * t * t * (b.x - bend) + t * t * t * b.x;
                float y = u * u * (u + 3 * t) * a.y + t * t * (t + 3 * u) * b.y;
                Vector2f next = new Vector2f(x, y);
                float d = distance(p, last, next);
                if (d < closest) {
                    closest = d;
                    best = wire;
                }
                last = next;
            }
        }
        return best;
    }

    private static float distance(Vector2f p, Vector2f a, Vector2f b) {
        Vector2f along = b.subtract(a);
        float length = along.lengthSquared();
        float t = length == 0 ? 0 : Math.max(0, Math.min(1, p.subtract(a).dot(along) / length));
        return p.distance(a.add(along.mult(t)));
    }

    private static void curve(Painter p, Vector2f a, Vector2f b, float width, ColorRGBA c, float opacity) {
        float bend = bend(a, b);
        p.curve(a.x, a.y, a.x + bend, a.y, b.x - bend, b.y, b.x, b.y, width,
                new ColorRGBA(c.r, c.g, c.b, c.a * opacity));
    }
}
