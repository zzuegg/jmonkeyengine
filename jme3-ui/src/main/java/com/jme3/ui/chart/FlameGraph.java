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
package com.jme3.ui.chart;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.text.TextLayout;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Shows where time goes: each bar is as long as something took, and what it did
 * meanwhile is below it. The wheel zooms, a drag moves, a double click on a bar
 * shows only that one, and one beside the bars shows all again. Style sheets
 * call it "flame-graph".
 */
public class FlameGraph extends UiElement {

    private static final float ROW = 22;

    /**
     * Something that took time.
     */
    public static final class Span {
        private final String name;
        private final float start;
        private float duration;
        private final List<Span> children = new ArrayList<>();

        /**
         * Creates a span.
         *
         * @param name the name
         * @param start when it began, in milliseconds
         * @param duration how long it took, in milliseconds
         */
        public Span(String name, float start, float duration) {
            this.name = name;
            this.start = start;
            this.duration = duration;
        }

        /**
         * Adds something that happened during this span.
         *
         * @param child the shorter span
         * @return this span
         */
        public Span add(Span child) {
            children.add(child);
            return this;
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
         * Returns when it began.
         *
         * @return the time in milliseconds
         */
        public float getStart() {
            return start;
        }

        /**
         * Returns how long it took.
         *
         * @return the time in milliseconds
         */
        public float getDuration() {
            return duration;
        }

        void setDuration(float duration) {
            this.duration = duration;
        }

        /**
         * Returns what happened during this span.
         *
         * @return an unmodifiable list
         */
        public List<Span> getChildren() {
            return Collections.unmodifiableList(children);
        }
    }

    private final UiElement tip = new UiElement("chart-tip");
    private final Label tipName = new Label("");
    private final Label tipTime = new Label("");
    private Span root;
    private float from;
    private float to = 1;
    private boolean all = true;
    private Span hovered;

    /**
     * Creates an empty graph.
     */
    public FlameGraph() {
        super("flame-graph");
        set(Styles.OVERFLOW, Styles.Overflow.HIDDEN);
        set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
        tip.css("position: absolute; pointer-events: none");
        tip.add(tipName, tipTime.addClass("dim"));
        tip.setShown(false);
        add(tip);
        on(EventType.POINTER_MOVE, e -> hover(e.getPoint(this)));
        on(EventType.POINTER_LEAVE, e -> hover(null));
        on(EventType.SCROLL, this::wheel);
        on(EventType.DRAG_START, PointerEvent::consume);
        on(EventType.DRAG, e -> {
            e.consume();
            float move = -e.getDeltaX() / getWidth() * (to - from);
            show(from + move, to + move);
        });
        onClick(e -> {
            if (e.getClickCount() == 2) {
                e.consume();
                Span span = find(e.getPoint(this));
                if (span == null) {
                    showAll();
                } else {
                    show(span.start, span.start + Math.max(1e-3f, span.duration));
                }
            }
        });
    }

    /**
     * Shows other times.
     *
     * @param root the longest span, or null for nothing
     * @return this graph
     */
    public FlameGraph setRoot(Span root) {
        this.root = root;
        if (all) {
            showAll();
        }
        hovered = null;
        tip.setShown(false);
        requestPaint();
        return this;
    }

    /** Shows the whole time. */
    public void showAll() {
        if (root != null) {
            show(root.start, root.start + Math.max(1e-3f, root.duration));
        }
        all = true;
    }

    private void show(float from, float to) {
        this.from = from;
        this.to = to;
        all = false;
        requestPaint();
    }

    private void wheel(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (p == null || root == null) {
            return;
        }
        e.consume();
        float at = from + p.x / getWidth() * (to - from);
        float factor = (float) Math.pow(0.85, e.getDeltaY());
        float range = (to - from) * factor;
        if (range >= root.duration) {
            showAll();
        } else if (range > 1e-3f) {
            show(at - (at - from) * factor, at + (to - at) * factor);
        }
    }

    private Span find(Vector2f p) {
        if (p == null || root == null) {
            return null;
        }
        return find(root, (int) Math.floor(p.y / row()), from + p.x / getWidth() * (to - from));
    }

    private static Span find(Span span, int depth, float time) {
        if (time < span.start || time > span.start + span.duration) {
            return null;
        }
        if (depth == 0) {
            return span;
        }
        for (Span child : span.children) {
            Span found = find(child, depth - 1, time);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private void hover(Vector2f p) {
        Span span = find(p);
        if (span != hovered) {
            hovered = span;
            requestPaint();
        }
        tip.setShown(span != null);
        if (span != null) {
            tipName.setText(span.name);
            tipTime.setText(Axis.single(span.duration, 3) + " ms, "
                    + Math.round(100 * span.duration / Math.max(1e-6f, root.duration)) + "%");
            boolean right = p.x < getWidth() / 2;
            tip.css("top: " + (p.y + 16) + "px; left: " + (right ? p.x + 12 + "px" : "auto") + "; right: "
                    + (right ? "auto" : getWidth() - p.x + 12 + "px"));
        }
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        store.set(320, row() * 5);
    }

    @Override
    protected void paintContent(Painter painter) {
        if (root != null && getWidth() > 0) {
            List<ColorRGBA> colors = getStyle(Styles.SERIES_COLORS);
            paint(painter, root, 0, new ColorRGBA(0.45f, 0.48f, 0.55f, 1));
            for (int i = 0; i < root.children.size(); i++) {
                // The parts of a frame always come in the same order, but not always all of them.
                int color = Math.floorMod(root.children.get(i).name.hashCode(), colors.size());
                paint(painter, root.children.get(i), 1, colors.get(color));
            }
        }
    }

    private void paint(Painter painter, Span span, int depth, ColorRGBA color) {
        float scale = getWidth() / (to - from);
        float x = (span.start - from) * scale;
        float right = x + span.duration * scale;
        float y = depth * row();
        if (right < 0 || x > getWidth() || y > getHeight()) {
            return;
        }
        x = Math.max(x, -4);
        right = Math.min(right, getWidth() + 4);
        float width = Math.max(1, right - x - (right - x > 3 ? 1 : 0));
        ColorRGBA dark = new ColorRGBA(0.07f, 0.08f, 0.1f, 1);
        ColorRGBA fill = new ColorRGBA().interpolateLocal(dark, color, span == hovered ? 0.85f : depth < 2 ? 0.6f : 0.42f);
        painter.roundRect(x, y, width, row() - 1, Math.min(3, width / 2), Paint.color(fill));
        float inside = Math.max(0, x) + 6;
        if (right - inside > 30) {
            TextLayout text = new TextLayout(span.name, getRoot().getContext().getFont(getStyle(Styles.FONT)),
                    Math.round(getStyle(Styles.FONT_SIZE).getValue() * 0.86f), 1, 0, right - inside - 4, false, true);
            painter.text(text, Math.round(inside), Math.round(y + (row() - 1 - text.getHeight()) / 2), ColorRGBA.White);
        }
        if (depth > 0) {
            for (Span child : span.children) {
                paint(painter, child, depth + 1, color);
            }
        }
    }

    /** Returns the height of a bar, which grows with the texts. */
    private float row() {
        return ROW * getTextScale();
    }
}
