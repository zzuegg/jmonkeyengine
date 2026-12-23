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
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.font.UiFont;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.text.TextLayout;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Draws series of points as lines, areas, bars or dots. The pointer shows the
 * values below it, and a click on a name in the legend hides that series.
 *
 * <p>Series can have any number of points and can change at any time: the chart
 * notices and draws itself again. Long lines are drawn with the smallest and
 * largest value of each pixel, so no peak is lost.
 *
 * <p>Style sheets call it "chart", and what is in it "chart-legend",
 * "legend-item", "chart-plot" and "chart-tip". The "series-colors" style gives
 * the series their colors, and "grid-color" is for the lines behind them.
 */
public class Chart extends UiElement implements UiRoot.Updating {

    private static final float MAX_BAR = 24;
    private static final float GAP = 8;

    private static final class Reference {
        private final float value;
        private final String text;

        private Reference(float value, String text) {
            this.value = value;
            this.text = text;
        }
    }

    private final List<Series> series = new ArrayList<>();
    private final List<Reference> references = new ArrayList<>();
    /** The place of each series among the colors. */
    private final Map<Series, Integer> colorPlaces = new IdentityHashMap<>();
    private final Axis xAxis = new Axis();
    private final Axis yAxis = new Axis();
    private final UiElement legend = new UiElement("chart-legend");
    private final UiElement plot = new UiElement("chart-plot");
    private final UiElement tip = new UiElement("chart-tip");
    private final Label tipTitle = new Label("");
    private List<String> categories = List.of();
    private boolean stacked;
    private boolean zoomable;
    private float hoverX = Float.NaN;
    private int seenVersion = -1;
    private float zoomMin = Float.NaN;
    private float zoomMax = Float.NaN;
    private float dataMin;
    private float dataMax;
    private float panFrom;

    private final UiElement marks = new UiElement("chart-marks") {
        @Override
        protected void paintContent(Painter painter) {
            paintMarks(painter);
        }
    };
    private final UiElement cursor = new UiElement("chart-cursor") {
        @Override
        protected void paintContent(Painter painter) {
            paintCursor(painter);
        }
    };

    /** A piece of the color of a series, for the legend and the values. */
    private final class Swatch extends UiElement {
        private final Series of;

        Swatch(Series of) {
            super("swatch");
            this.of = of;
        }

        @Override
        protected void paintContent(Painter painter) {
            Paint paint = Paint.color(colorOf(of));
            float h = of.getKind() == Series.Kind.LINE ? 2 : getHeight();
            painter.roundRect(0, (getHeight() - h) * 0.5f, getWidth(), h, Math.min(h * 0.5f, 3), paint);
        }
    }

    /**
     * Creates a chart without series.
     */
    public Chart() {
        super("chart");
        plot.set(Styles.OVERFLOW, Styles.Overflow.HIDDEN);
        plot.set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
        plot.add(marks, cursor);
        for (UiElement e : List.of(marks, cursor)) {
            e.css("position: absolute; inset: 0; pointer-events: none");
        }
        tip.set(Styles.POINTER_EVENTS, Styles.PointerEvents.NONE);
        tip.setShown(false);
        legend.setShown(false);
        add(legend, plot, tip);
        plot.on(EventType.POINTER_MOVE, e -> {
            Vector2f p = e.getPoint(plot);
            hover(p == null || p.x < 0 || p.x > plot.getWidth() ? Float.NaN : p.x);
        });
        plot.on(EventType.POINTER_LEAVE, e -> hover(Float.NaN));
        plot.on(EventType.SCROLL, this::wheel);
        plot.on(EventType.DRAG_START, e -> {
            Vector2f p = e.getPoint(plot);
            if (zoomable && p != null) {
                e.consume();
                panFrom = xAxis.scale(toDataX(p.x));
            }
        });
        plot.on(EventType.DRAG, this::pan);
        plot.onClick(e -> {
            if (zoomable && e.getClickCount() == 2) {
                e.consume();
                zoom(Float.NaN, Float.NaN);
            }
        });
    }

    /**
     * Adds a series.
     *
     * @param added the series, which can change later
     * @return this chart
     */
    public Chart add(Series added) {
        series.add(added);
        // The others keep their colors, which the user knows by now.
        int place = 0;
        while (colorPlaces.containsValue(place)) {
            place++;
        }
        colorPlaces.putIfAbsent(added, place);
        UiElement item = new UiElement("legend-item").add(new Swatch(added), new Label(added.getName()));
        item.onClick(e -> {
            e.consume();
            added.setShown(!added.isShown());
            item.setState("off", !added.isShown());
        });
        legend.add(item);
        // A single series is named by the title around the chart.
        legend.setShown(series.size() > 1);
        requestLayout();
        return this;
    }

    /**
     * Takes a series out.
     *
     * @param removed the series
     */
    public void remove(Series removed) {
        int index = series.indexOf(removed);
        if (index >= 0) {
            series.remove(index);
            colorPlaces.remove(removed);
            legend.detachChildAt(index);
            legend.setShown(series.size() > 1);
            requestLayout();
        }
    }

    /**
     * Returns the series.
     *
     * @return an unmodifiable list
     */
    public List<Series> getSeries() {
        return Collections.unmodifiableList(series);
    }

    /**
     * Writes all values as a table that spreadsheets can read.
     *
     * @return lines of numbers separated by commas, with a first line of names
     */
    public String toCsv() {
        // A series can have several points at the same x.
        TreeMap<Float, List<String[]>> rows = new TreeMap<>();
        for (int column = 0; column < series.size(); column++) {
            Series s = series.get(column);
            for (int i = 0; i < s.size(); i++) {
                List<String[]> same = rows.computeIfAbsent(s.getX(i), x -> new ArrayList<>());
                int line = 0;
                while (line < same.size() && same.get(line)[column] != null) {
                    line++;
                }
                if (line == same.size()) {
                    same.add(new String[series.size()]);
                }
                same.get(line)[column] = "" + s.getY(i);
            }
        }
        StringBuilder sb = new StringBuilder("x");
        series.forEach(s -> sb.append(",\"").append(s.getName().replace("\"", "\"\"")).append('"'));
        rows.forEach((x, same) -> same.forEach(values -> {
            String name = categories.isEmpty() ? "" : xText(x, true);
            sb.append('\n').append(name.isEmpty() ? "" + x : '"' + name.replace("\"", "\"\"") + '"');
            for (String value : values) {
                sb.append(',').append(value == null ? "" : value);
            }
        }));
        return sb.append('\n').toString();
    }

    /**
     * Returns the horizontal axis.
     *
     * @return the axis (not null)
     */
    public Axis getXAxis() {
        return xAxis;
    }

    /**
     * Returns the vertical axis.
     *
     * @return the axis (not null)
     */
    public Axis getYAxis() {
        return yAxis;
    }

    /**
     * Writes names below the values 0, 1, 2 and so on, for bars.
     *
     * @param names the names
     * @return this chart
     */
    public Chart setCategories(List<String> names) {
        categories = new ArrayList<>(names);
        requestLayout();
        return this;
    }

    /**
     * Puts bars and areas on top of each other instead of beside or over each
     * other. The series need the same values of x for this.
     *
     * @param stacked true to stack them
     * @return this chart
     */
    public Chart setStacked(boolean stacked) {
        this.stacked = stacked;
        requestLayout();
        return this;
    }

    /**
     * Lets the user zoom with the wheel, move with a drag, and go back with a
     * double click.
     *
     * @param zoomable true to allow it
     * @return this chart
     */
    public Chart setZoomable(boolean zoomable) {
        this.zoomable = zoomable;
        return this;
    }

    /**
     * Draws a dashed line at a value of y, for a limit or a target.
     *
     * @param value the value
     * @param text the text beside the line
     * @return this chart
     */
    public Chart addReference(float value, String text) {
        references.add(new Reference(value, text));
        requestLayout();
        return this;
    }

    /**
     * Returns the color of a series.
     *
     * @param of a series of this chart
     * @return the color in sRGB
     */
    ColorRGBA colorOf(Series of) {
        if (of.getColor() != null) {
            return of.getColor();
        }
        List<ColorRGBA> colors = getStyle(Styles.SERIES_COLORS);
        int index = colorPlaces.getOrDefault(of, colors.size());
        // Colors that repeat could not be told apart, so the rest shares a gray.
        return index < colors.size() ? colors.get(index) : new ColorRGBA(0.55f, 0.57f, 0.62f, 1);
    }

    // ------------------------------------------------------------- pointer

    private void hover(float x) {
        if (Float.compare(x, hoverX) != 0) {
            hoverX = x;
            cursor.requestPaint();
            updateTip();
        }
    }

    /** Shows a range, whose ends are given as they are along the axis. */
    private void zoom(float from, float to) {
        float dataMin = xAxis.scale(this.dataMin);
        float dataMax = xAxis.scale(this.dataMax);
        if (Float.isNaN(from) || !(dataMax > dataMin)) {
            zoomMin = Float.NaN;
            zoomMax = Float.NaN;
        } else {
            // Not so close that numbers can't tell the ends apart, and not so far
            // that the data gets lost.
            float all = dataMax - dataMin;
            float closest = Math.max(all * 1e-4f, Math.max(Math.abs(dataMin), Math.abs(dataMax)) * 1e-5f);
            float range = Math.max(Math.min(closest, all), Math.min(all * 4, to - from));
            float middle = Math.max(dataMin, Math.min(dataMax, (from + to) * 0.5f));
            zoomMin = xAxis.unscale(middle - range * 0.5f);
            zoomMax = xAxis.unscale(middle + range * 0.5f);
        }
        requestLayout();
    }

    private void wheel(PointerEvent e) {
        Vector2f p = e.getPoint(plot);
        if (!zoomable || p == null || e.isHeld(KeyEvent.SHIFT)) {
            return;
        }
        e.consume();
        float factor = (float) Math.pow(0.85, e.getDeltaY());
        float at = xAxis.scale(toDataX(p.x));
        float low = xAxis.scale(xAxis.getMin());
        float high = xAxis.scale(xAxis.getMax());
        zoom(at - (at - low) * factor, at + (high - at) * factor);
    }

    private void pan(PointerEvent e) {
        Vector2f p = e.getPoint(plot);
        if (zoomable && p != null) {
            e.consume();
            float move = panFrom - xAxis.scale(toDataX(p.x));
            zoom(xAxis.scale(xAxis.getMin()) + move, xAxis.scale(xAxis.getMax()) + move);
        }
    }

    private void updateTip() {
        Series lead = null;
        int leadIndex = -1;
        float wanted = Float.isNaN(hoverX) || plot.getWidth() <= 0 ? Float.NaN : toDataX(hoverX);
        for (Series s : series) {
            int i = Float.isNaN(wanted) || !s.isShown() ? -1 : s.nearest(wanted, xAxis);
            if (i >= 0 && xAxis.accepts(s.getX(i)) && (lead == null
                    || xAxis.distance(s.getX(i), wanted) < xAxis.distance(lead.getX(leadIndex), wanted))) {
                lead = s;
                leadIndex = i;
            }
        }
        tip.setShown(lead != null);
        if (lead == null) {
            return;
        }
        float x = lead.getX(leadIndex);
        tip.detachAllChildren();
        tipTitle.addClass("dim");
        tipTitle.setText(xText(x, true));
        tip.add(tipTitle);
        for (Series s : series) {
            int i = s.isShown() ? s.nearest(x, xAxis) : -1;
            if (i >= 0 && Float.isFinite(s.getY(i)) && Math.abs(xAxis.toPart(s.getX(i)) - xAxis.toPart(x)) <= 0.05f) {
                Label name = new Label(s.getName());
                Label value = new Label(yAxis.valueText(s.getY(i)));
                name.addClass("dim").css("flex: 1");
                value.addClass("value");
                tip.add(new UiElement("tip-row").add(new Swatch(s), name, value));
            }
        }
        // Beside the pointer, on the side with more room.
        float left = plot.getX() + toPlotX(x);
        boolean right = left < getWidth() * 0.5f;
        tip.css("position: absolute; top: " + (plot.getY() + 4) + "px; left: " + (right ? left + 12 + "px" : "auto")
                + "; right: " + (right ? "auto" : getWidth() - left + 12 + "px"));
    }

    private String xText(float x, boolean exact) {
        if (!categories.isEmpty()) {
            int i = Math.round(x);
            return i >= 0 && i < categories.size() && Math.abs(x - i) < 0.01f ? categories.get(i) : "";
        }
        return exact ? xAxis.valueText(x) : xAxis.tickText(x);
    }

    // -------------------------------------------------------------- layout

    @Override
    protected void onAttached() {
        getRoot().addUpdating(this);
    }

    private int version() {
        int v = xAxis.getVersion() * 31 + yAxis.getVersion();
        for (Series s : series) {
            v = v * 31 + s.getVersion();
        }
        return v;
    }

    @Override
    public void update(float tpf) {
        int v = version();
        if (v != seenVersion) {
            seenVersion = v;
            if (getWidth() > 0 && getHeight() > 0) {
                // The size does not depend on the data, so the panel around it can stay.
                arrangeInside(getContentLeft(), getContentTop(), getContentWidth(), getContentHeight());
                requestPaint();
            } else {
                requestLayout();
            }
            if (!Float.isNaN(hoverX)) {
                updateTip();
            }
        }
    }

    private boolean isStackable(Series s) {
        return stacked && s.isShown() && (s.getKind() == Series.Kind.BAR || s.getKind() == Series.Kind.AREA);
    }

    private void fitAxes(float width, float height) {
        float minX = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        boolean bars = false;
        boolean zero = false;
        for (Series s : series) {
            if (!s.isShown()) {
                continue;
            }
            bars |= s.getKind() == Series.Kind.BAR;
            // The length of bars and areas is what they say, so they start at zero.
            zero |= s.getKind() == Series.Kind.BAR || s.getKind() == Series.Kind.AREA;
            boolean stack = isStackable(s);
            for (int i = 0; i < s.size(); i++) {
                float y = s.getY(i);
                if (!yAxis.accepts(y) || !xAxis.accepts(s.getX(i))) {
                    continue;
                }
                minX = Math.min(minX, s.getX(i));
                maxX = Math.max(maxX, s.getX(i));
                float top = stack ? y + stackBelow(s, i) : y;
                minY = Math.min(minY, top);
                maxY = Math.max(maxY, top);
            }
        }
        for (Reference r : references) {
            minY = Math.min(minY, r.value);
            maxY = Math.max(maxY, r.value);
        }
        if (zero && !yAxis.isLogarithmic()) {
            minY = Math.min(0, minY);
            maxY = Math.max(0, maxY);
        }
        if (bars && maxX >= minX) {
            float half = closestBars() * 0.5f;
            minX = xAxis.unscale(xAxis.scale(minX) - half);
            maxX = xAxis.unscale(xAxis.scale(maxX) + half);
        }
        int steps = Math.max(2, (int) (width / 80));
        xAxis.fit(minX, maxX, steps, false);
        // What is shown without zooming. An empty chart can't be zoomed.
        dataMin = minX <= maxX ? xAxis.getMin() : Float.NaN;
        dataMax = xAxis.getMax();
        if (!Float.isNaN(zoomMin)) {
            xAxis.show(zoomMin, zoomMax, steps, false);
        }
        yAxis.fit(minY, maxY, Math.max(2, (int) (height / 44)), true);
    }

    /** The sum of the series below a stacked one, at one of its points. */
    private float stackBelow(Series s, int index) {
        float sum = 0;
        // Bars below zero are stacked downwards.
        boolean up = !(s.getY(index) < 0);
        for (Series other : series) {
            if (other == s) {
                break;
            }
            if (isStackable(other) && other.getKind() == s.getKind() && index < other.size()) {
                float y = other.getY(index);
                boolean sameSide = s.getKind() != Series.Kind.BAR || y >= 0 == up;
                sum += Float.isFinite(y) && sameSide ? y : 0;
            }
        }
        return sum;
    }

    private float toPlotX(float x) {
        return xAxis.toPart(x) * plot.getWidth();
    }

    private float toPlotY(float y) {
        return (1 - yAxis.toPart(y)) * plot.getHeight();
    }

    private float toDataX(float px) {
        return xAxis.fromPart(px / plot.getWidth());
    }

    private float textSize() {
        return Math.round(getStyle(Styles.FONT_SIZE).getValue() * 0.86f);
    }

    private TextLayout text(String s) {
        UiFont font = getRoot().getContext().getFont(getStyle(Styles.FONT));
        return new TextLayout(s, font, textSize(), 1, 0, Float.POSITIVE_INFINITY, false, false);
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        store.set(320, 180);
    }

    @Override
    protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
        float y = top;
        if (legend.isShown()) {
            Vector2f size = new Vector2f();
            legend.measure(contentWidth, contentHeight, contentWidth, Float.NaN, size);
            legend.arrange(left, y, contentWidth, size.y);
            y += size.y + GAP;
        }
        float line = text("0").getLineHeight();
        float under = xAxis.isShown() ? line + 4 : 0;
        // Half a line above the plot, for the text of the uppermost grid line.
        float over = yAxis.isShown() ? Math.round(line * 0.5f) : 0;
        float height = Math.max(1, top + contentHeight - y - under - over);
        fitAxes(contentWidth, height);
        float beside = 0;
        if (yAxis.isShown()) {
            for (float v : yAxis.ticks()) {
                beside = Math.max(beside, text(yAxis.tickText(v)).getWidth());
            }
            beside = (float) Math.ceil(beside) + GAP;
        }
        plot.arrange(left + beside, y + over, Math.max(1, contentWidth - beside), height);
        marks.requestPaint();
        cursor.requestPaint();
        requestPaint();
    }

    // ------------------------------------------------------------- drawing

    @Override
    protected void paintContent(Painter painter) {
        ColorRGBA grid = getStyle(Styles.GRID_COLOR);
        ColorRGBA ink = getStyle(Styles.COLOR);
        ColorRGBA dim = new ColorRGBA(ink.r, ink.g, ink.b, ink.a * 0.62f);
        float left = plot.getX();
        float top = plot.getY();
        if (yAxis.isShown()) {
            for (float v : yAxis.ticks()) {
                float y = top + Math.min(plot.getHeight() - 1, Math.round(toPlotY(v)));
                painter.rect(left, y, plot.getWidth(), 1, Paint.color(grid));
                TextLayout t = text(yAxis.tickText(v));
                painter.text(t, (float) Math.floor(left - GAP - t.getWidth()), y - Math.round(t.getHeight() * 0.5f), dim);
            }
        }
        if (xAxis.isShown()) {
            float y = top + plot.getHeight() + 4;
            float free = Float.NEGATIVE_INFINITY;
            float[] at = categories.isEmpty() ? xAxis.ticks() : new float[categories.size()];
            for (int i = 0; i < at.length; i++) {
                float v = categories.isEmpty() ? at[i] : i;
                TextLayout t = text(xText(v, false));
                float x = left + toPlotX(v) - t.getWidth() * 0.5f;
                x = Math.round(Math.max(Math.min(x, getWidth() - t.getWidth()), 0));
                // Texts that would touch are left out.
                if (v >= xAxis.getMin() && v <= xAxis.getMax() && x > free) {
                    painter.text(t, x, y, dim);
                    free = x + t.getWidth() + GAP;
                }
            }
        }
    }

    private void paintMarks(Painter p) {
        for (Series s : series) {
            if (s.isShown() && s.getKind() == Series.Kind.AREA) {
                paintLine(p, s, true);
            }
        }
        paintBars(p);
        ColorRGBA ink = getStyle(Styles.COLOR);
        for (Reference r : references) {
            float y = toPlotY(r.value);
            p.dashedLines(6, 4, 0);
            p.line(0, y, plot.getWidth(), y, 1.5f, new ColorRGBA(ink.r, ink.g, ink.b, ink.a * 0.55f));
            p.solidLines();
        }
        for (Series s : series) {
            if (s.isShown() && s.getKind() == Series.Kind.LINE) {
                paintLine(p, s, false);
            } else if (s.isShown() && s.getKind() == Series.Kind.POINT) {
                Paint paint = Paint.color(colorOf(s));
                for (int i = 0; i < s.size(); i++) {
                    if (Float.isFinite(s.getY(i))) {
                        p.circle(toPlotX(s.getX(i)), toPlotY(s.getY(i)), 4, paint);
                    }
                }
            }
        }
        for (Reference r : references) {
            TextLayout t = text(r.text);
            float y = toPlotY(r.value) - t.getHeight() - 2;
            float x = plot.getWidth() - t.getWidth() - 4;
            p.text(t, Math.round(x), Math.round(y < 0 ? y + t.getHeight() + 5 : y), ink);
        }
    }

    private void paintLine(Painter p, Series s, boolean area) {
        int from = Math.max(0, s.lowerBound(xAxis.getMin()) - 1);
        int to = Math.min(s.size(), s.lowerBound(xAxis.getMax()) + 1);
        boolean stack = area && isStackable(s);
        // Values are collected in columns that are fixed to the data, so a
        // moving chart shows the same shape in every frame.
        float column = (xAxis.scale(xAxis.getMax()) - xAxis.scale(xAxis.getMin())) / Math.max(1, plot.getWidth());
        boolean dense = to - from > plot.getWidth() * 2;
        float[] points = new float[(to - from + 1) * 2];
        float[] below = stack ? new float[(to - from + 1) * 2] : null;
        int n = 0;
        int i = from;
        while (i < to) {
            float y = s.getY(i);
            if (!yAxis.accepts(y) || !xAxis.accepts(s.getX(i))) {
                strip(p, s, points, below, n, area);
                n = 0;
                i++;
                continue;
            }
            int low = i;
            int high = i;
            int next = i + 1;
            if (dense) {
                double bin = Math.floor(xAxis.scale(s.getX(i)) / column);
                while (next < to && Math.floor(xAxis.scale(s.getX(next)) / column) == bin && Float.isFinite(s.getY(next))) {
                    low = s.getY(next) < s.getY(low) ? next : low;
                    high = s.getY(next) > s.getY(high) ? next : high;
                    next++;
                }
            }
            for (int k = 0; k < (low == high ? 1 : 2); k++) {
                int at = k == 0 ? Math.min(low, high) : Math.max(low, high);
                float base = stack ? stackBelow(s, at) : 0;
                points[n * 2] = toPlotX(s.getX(at));
                points[n * 2 + 1] = toPlotY(base + s.getY(at));
                if (stack) {
                    below[n * 2] = points[n * 2];
                    below[n * 2 + 1] = toPlotY(base);
                }
                n++;
            }
            i = next;
        }
        strip(p, s, points, below, n, area);
    }

    private void strip(Painter p, Series s, float[] points, float[] below, int n, boolean area) {
        ColorRGBA color = colorOf(s);
        if (n == 0) {
            return;
        }
        if (n == 1) {
            p.circle(points[0], points[1], 3, Paint.color(color));
            return;
        }
        if (area) {
            float strength = below != null ? 0.45f : 0.14f;
            Paint paint = Paint.color(new ColorRGBA(color.r, color.g, color.b, color.a * strength));
            if (below != null) {
                p.band(points, below, n, paint);
            } else {
                p.area(points, n, toPlotY(Math.max(0, yAxis.getMin())), paint);
            }
        }
        p.polyline(points, n, false, 2, color);
    }

    /** Returns the smallest distance between two bars along the axis. */
    private float closestBars() {
        float closest = Float.POSITIVE_INFINITY;
        for (Series s : series) {
            if (s.isShown() && s.getKind() == Series.Kind.BAR) {
                for (int i = 1; i < s.size(); i++) {
                    float distance = xAxis.distance(s.getX(i), s.getX(i - 1));
                    if (distance > 0) {
                        closest = Math.min(closest, distance);
                    }
                }
            }
        }
        return closest < Float.POSITIVE_INFINITY ? closest : 1;
    }

    private void paintBars(Painter p) {
        List<Series> bars = new ArrayList<>();
        boolean touching = false;
        for (Series s : series) {
            if (s.isShown() && s.getKind() == Series.Kind.BAR) {
                bars.add(s);
                touching |= s.isHistogram();
            }
        }
        if (bars.isEmpty()) {
            return;
        }
        float closest = closestBars();
        float slot = closest / xAxis.distance(xAxis.getMax(), xAxis.getMin()) * plot.getWidth();
        int side = stacked ? 1 : bars.size();
        float gap = slot > 6 ? 2 : 0;
        float width = Math.max(1, Math.min(MAX_BAR, (slot * 0.8f - gap * (side - 1)) / side));
        if (slot > 6) {
            width = (float) Math.floor(width);
        }
        if (touching && side == 1) {
            width = Math.max(1, slot - (slot > 6 ? 1 : 0));
        }
        float group = width * side + gap * (side - 1);
        for (int b = 0; b < bars.size(); b++) {
            Series s = bars.get(b);
            Paint paint = Paint.color(colorOf(s));
            for (int i = 0; i < s.size(); i++) {
                float value = s.getY(i);
                if (!Float.isFinite(value) || value == 0) {
                    continue;
                }
                float base = stacked ? stackBelow(s, i) : 0;
                float y0 = toPlotY(base);
                float y1 = toPlotY(base + value);
                float x = toPlotX(s.getX(i)) - group * 0.5f + (stacked ? 0 : b * (width + gap));
                x = slot > 6 ? Math.round(x) : x;
                boolean last = !stacked || isTopOfStack(bars, b, i);
                // The gap between the parts of a stack belongs to the lower part.
                float cut = last || Math.abs(y0 - y1) <= 3 ? 0 : 2;
                float r = last ? Math.min(4, width * 0.5f) : 0;
                boolean up = value > 0;
                float top = up ? y1 + cut : y0;
                float height = Math.abs(y0 - y1) - cut;
                p.box(x, top, width, height, up ? new float[]{r, r, 0, 0} : new float[]{0, 0, r, r}, paint, null,
                        null);
            }
        }
    }

    private static boolean isTopOfStack(List<Series> bars, int index, int point) {
        for (int i = index + 1; i < bars.size(); i++) {
            if (point < bars.get(i).size() && bars.get(i).getY(point) > 0) {
                return false;
            }
        }
        return true;
    }

    private void paintCursor(Painter p) {
        if (Float.isNaN(hoverX)) {
            return;
        }
        float wanted = toDataX(hoverX);
        float x = Float.NaN;
        for (Series s : series) {
            int i = s.isShown() ? s.nearest(wanted, xAxis) : -1;
            if (i >= 0 && xAxis.accepts(s.getX(i))
                    && !(xAxis.distance(s.getX(i), wanted) >= xAxis.distance(x, wanted))) {
                x = s.getX(i);
            }
        }
        if (Float.isNaN(x)) {
            return;
        }
        ColorRGBA ink = getStyle(Styles.COLOR);
        p.rect(Math.round(toPlotX(x)), 0, 1, plot.getHeight(), Paint.color(new ColorRGBA(ink.r, ink.g, ink.b, 0.35f)));
        for (Series s : series) {
            int i = s.isShown() && s.getKind() != Series.Kind.BAR ? s.nearest(x, xAxis) : -1;
            if (i >= 0 && s.getX(i) == x && Float.isFinite(s.getY(i))) {
                float y = toPlotY(s.getY(i) + (isStackable(s) ? stackBelow(s, i) : 0));
                p.circle(toPlotX(x), y, 6, getStyle(Styles.BACKGROUND).isVisible() ? getStyle(Styles.BACKGROUND)
                        : Paint.color(new ColorRGBA(0.1f, 0.11f, 0.14f, 1)));
                p.circle(toPlotX(x), y, 4, Paint.color(colorOf(s)));
            }
        }
    }
}
