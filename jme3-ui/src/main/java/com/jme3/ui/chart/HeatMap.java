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
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.text.TextLayout;
import com.jme3.ui.widget.Label;
import java.util.List;

/**
 * Shows a table of numbers as colors, for example how often players die at each
 * place. Darker means less. Style sheets call it "heat-map"; "selection-color"
 * is the color of the largest number.
 */
public class HeatMap extends UiElement {

    private static final float GAP = 8;

    private final List<String> columns;
    private final List<String> rows;
    private final UiElement tip = new UiElement("chart-tip");
    private final Label tipText = new Label("");
    private final Label tipValue = new Label("");
    private float[][] values = {};
    private float min = Float.NaN;
    private float max = Float.NaN;
    private String unit = "";
    private float left;
    private float bottom;
    private int column = -1;
    private int row = -1;
    private Vector2f pointer;

    /**
     * Creates a map without values.
     *
     * @param columns the names of the columns, which can be empty texts
     * @param rows the names of the rows, from top to bottom
     */
    public HeatMap(List<String> columns, List<String> rows) {
        super("heat-map");
        this.columns = List.copyOf(columns);
        this.rows = List.copyOf(rows);
        set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
        tip.css("position: absolute; pointer-events: none");
        tip.add(tipText.addClass("dim"), tipValue);
        tip.setShown(false);
        add(tip);
        on(EventType.POINTER_MOVE, e -> hover(e.getPoint(this)));
        on(EventType.POINTER_LEAVE, e -> hover(null));
    }

    /**
     * Sets the numbers.
     *
     * @param values the rows from top to bottom, each with a number for every
     *     column; NaN leaves a place empty
     * @return this map
     */
    public HeatMap setValues(float[][] values) {
        if (values.length != rows.size()) {
            throw new IllegalArgumentException("There are " + rows.size() + " rows, not " + values.length);
        }
        for (float[] r : values) {
            if (r.length != columns.size()) {
                throw new IllegalArgumentException("There are " + columns.size() + " columns, not " + r.length);
            }
        }
        this.values = values;
        updateTip();
        requestPaint();
        return this;
    }

    /**
     * Sets which numbers get the first and the last color.
     *
     * @param min the smallest number, or NaN to follow the values
     * @param max the largest number, or NaN to follow the values
     * @return this map
     */
    public HeatMap setRange(float min, float max) {
        this.min = min;
        this.max = max;
        requestPaint();
        return this;
    }

    /**
     * Adds a unit to the numbers.
     *
     * @param unit the unit, with a space in front if there should be one
     * @return this map
     */
    public HeatMap setUnit(String unit) {
        this.unit = unit;
        updateTip();
        requestPaint();
        return this;
    }

    private float extreme(boolean largest) {
        float fixed = largest ? max : min;
        if (!Float.isNaN(fixed)) {
            return fixed;
        }
        float result = Float.NaN;
        for (float[] r : values) {
            for (float v : r) {
                if (Float.isFinite(v) && !(largest ? v <= result : v >= result)) {
                    result = v;
                }
            }
        }
        return Float.isNaN(result) ? 0 : result;
    }

    private TextLayout text(String s) {
        return new TextLayout(s, getRoot().getContext().getFont(getStyle(Styles.FONT)),
                Math.round(getStyle(Styles.FONT_SIZE).getValue() * 0.86f), 1, 0, Float.POSITIVE_INFINITY, false, false);
    }

    private void hover(Vector2f p) {
        int c = -1;
        int r = -1;
        if (p != null && p.x >= left && p.y >= 0 && p.y < bottom && values.length > 0 && !columns.isEmpty()) {
            c = Math.min(columns.size() - 1, (int) ((p.x - left) / (getWidth() - left) * columns.size()));
            r = Math.min(rows.size() - 1, (int) (p.y / bottom * rows.size()));
        }
        if (c == column && r == row) {
            return;
        }
        column = c;
        row = r;
        pointer = p;
        updateTip();
        requestPaint();
    }

    private void updateTip() {
        int c = column;
        int r = row;
        Vector2f p = pointer;
        boolean shown = c >= 0 && Float.isFinite(values[r][c]);
        tip.setShown(shown);
        if (shown) {
            tipText.setText((rows.get(r) + "  " + columns.get(c)).trim());
            tipValue.setText(Axis.single(values[r][c], 4) + unit);
            boolean right = p.x < getWidth() / 2;
            tip.css("top: " + Math.max(0, p.y - 20) + "px; left: " + (right ? p.x + 16 + "px" : "auto") + "; right: "
                    + (right ? "auto" : getWidth() - p.x + 16 + "px"));
        }
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        store.set(320, 180);
    }

    @Override
    protected void paintContent(Painter painter) {
        if (columns.isEmpty() || values.length == 0) {
            return;
        }
        ColorRGBA ink = getStyle(Styles.COLOR);
        ColorRGBA dim = new ColorRGBA(ink.r, ink.g, ink.b, ink.a * 0.62f);
        left = 0;
        for (String name : rows) {
            left = Math.max(left, name.isEmpty() ? 0 : (float) Math.ceil(text(name).getWidth()) + GAP);
        }
        float line = text("0").getLineHeight();
        boolean named = columns.stream().anyMatch(name -> !name.isEmpty());
        bottom = getHeight() - (named ? line + 4 : 0);
        float width = (getWidth() - left) / columns.size();
        float height = bottom / rows.size();
        float low = extreme(false);
        float high = extreme(true);
        ColorRGBA most = getStyle(Styles.SELECTION_COLOR);
        ColorRGBA least = getStyle(Styles.GRID_COLOR);
        float gap = Math.min(width, height) > 8 ? 2 : 0;
        float radius = Math.min(width, height) > 14 ? 3 : 0;
        float free = Float.NEGATIVE_INFINITY;
        for (int r = 0; r < rows.size(); r++) {
            float top = Math.round(r * height);
            float next = Math.round((r + 1) * height);
            for (int c = 0; c < columns.size(); c++) {
                float v = values[r][c];
                if (!Float.isFinite(v)) {
                    continue;
                }
                float x = left + Math.round(c * width);
                float x1 = left + Math.round((c + 1) * width);
                float part = high > low ? Math.max(0, Math.min(1, (v - low) / (high - low))) : 1;
                ColorRGBA color = new ColorRGBA().interpolateLocal(least, most, part);
                painter.roundRect(x, top, x1 - x - gap, next - top - gap, radius, Paint.color(color));
                if (r == row && c == column) {
                    painter.box(x, top, x1 - x - gap, next - top - gap, new float[]{radius, radius, radius, radius},
                            Paint.NONE, new float[]{2, 2, 2, 2}, ink);
                }
            }
            if (!rows.get(r).isEmpty() && (r == 0 || top - free >= line)) {
                TextLayout t = text(rows.get(r));
                painter.text(t, (float) Math.floor(left - GAP - t.getWidth()),
                        Math.round((top + next - gap - t.getHeight()) / 2), dim);
                free = top;
            }
        }
        if (named) {
            float widest = 0;
            for (String name : columns) {
                widest = Math.max(widest, text(name).getWidth());
            }
            // Every second one, or every third and so on, so that they are easy to count.
            int every = Math.max(1, (int) Math.ceil((widest + GAP) / width));
            for (int c = 0; c < columns.size(); c += every) {
                TextLayout t = text(columns.get(c));
                painter.text(t, Math.round(left + (c + 0.5f) * width - t.getWidth() / 2), bottom + 4, dim);
            }
        }
    }
}
