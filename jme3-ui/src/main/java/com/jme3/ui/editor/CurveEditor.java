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
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Menu;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lets the user change {@link Curve curves}. A double click adds a key, keys
 * and the handles of their slopes can be dragged, and a box selects several of
 * them. The wheel zooms, with the shift key only the time and with the control
 * key only the values, and the other buttons move the view. Style sheets call
 * it "curve-editor"; its lines have the "grid-color".
 */
public class CurveEditor extends UiElement implements UiRoot.Updating {

    private static final float HIT = 8;
    private static final float HANDLE = 48;
    private static final double SMALLEST = 1e-3;
    private static final double LARGEST = 1e6;

    private static final class Line {
        private final Curve curve;
        private final ColorRGBA color;

        private Line(Curve curve, ColorRGBA color) {
            this.curve = curve;
            this.color = color;
        }
    }

    private enum Grab { NOTHING, KEYS, SLOPE, BOX, VIEW }

    private final List<Line> lines = new ArrayList<>();
    private final Set<Curve.Key> selected = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<Runnable> listeners = new ArrayList<>();
    private final Scale times = new Scale(0, 100);
    private final Scale values = new Scale(1, -100);
    private final Menu menu = new Menu();
    private History history;
    private float timeStep = 0.1f;
    private float valueStep = 0.1f;
    private float time = Float.NaN;
    private boolean fit = true;

    private Grab grab = Grab.NOTHING;
    private Curve.Key grabbed;
    private boolean outgoing;
    private Vector2f from;
    private Vector2f to;
    private final Map<Curve.Key, float[]> starts = new IdentityHashMap<>();
    private List<List<Float>> before;
    /** The key that was pressed although others were selected with it. */
    private Curve.Key pressed;
    private long seen;

    /**
     * Creates an editor without curves.
     */
    public CurveEditor() {
        super("curve-editor");
        set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
        set(Styles.OVERFLOW, Styles.Overflow.HIDDEN);
        getInteraction().setFocusable(true);
        on(EventType.POINTER_DOWN, this::press);
        on(EventType.DRAG_START, this::start);
        on(EventType.DRAG, this::drag);
        on(EventType.DRAG_END, e -> end());
        on(EventType.POINTER_CANCEL, e -> cancel());
        on(EventType.CLICK, this::click);
        on(EventType.SCROLL, this::zoom);
        on(EventType.KEY_DOWN, this::key);
        menu.add("Smooth", () -> setShape(Curve.Shape.SMOOTH)).add("Linear", () -> setShape(Curve.Shape.LINEAR))
                .add("Constant", () -> setShape(Curve.Shape.CONSTANT)).add("Free", () -> setShape(Curve.Shape.FREE))
                .addSeparator().add("Delete", this::deleteSelected).add("Show everything", this::showAll);
        menu.attachTo(this);
    }

    /**
     * Adds a curve.
     *
     * @param curve the curve, which the user changes
     * @param color its color
     * @return this editor
     */
    public CurveEditor add(Curve curve, ColorRGBA color) {
        lines.add(new Line(curve, color));
        requestPaint();
        return this;
    }

    /**
     * Takes all curves out.
     */
    public void clear() {
        lines.clear();
        selected.clear();
        grab = Grab.NOTHING;
        requestPaint();
    }

    /**
     * Remembers all changes so that they can be undone.
     *
     * @param history remembers the changes, or null
     * @return this editor
     */
    public CurveEditor setHistory(History history) {
        this.history = history;
        return this;
    }

    /**
     * Calls back when the user changes a curve.
     *
     * @param listener called after each change
     * @return this editor
     */
    public CurveEditor onChange(Runnable listener) {
        listeners.add(listener);
        return this;
    }

    /**
     * Sets the steps that keys snap to while the control key is held.
     *
     * @param time the step of the times
     * @param value the step of the values
     * @return this editor
     */
    public CurveEditor setSnap(float time, float value) {
        timeStep = time;
        valueStep = value;
        return this;
    }

    /**
     * Shows a line at a time, for example where an animation is.
     *
     * @param time the time, or NaN for no line
     */
    public void setTime(float time) {
        if (Float.floatToIntBits(time) != Float.floatToIntBits(this.time)) {
            this.time = time;
            requestPaint();
        }
    }

    /**
     * Shows a part of the plane.
     *
     * @param minTime the time at the left edge
     * @param maxTime the time at the right edge
     * @param minValue the value at the lower edge
     * @param maxValue the value at the upper edge
     */
    public void show(float minTime, float maxTime, float minValue, float maxValue) {
        fit = false;
        times.show(minTime, maxTime, getWidth());
        values.show(minValue, maxValue, getHeight());
        requestPaint();
    }

    /**
     * Zooms so that all curves can be seen, or all selected keys if there are
     * several.
     */
    public void showAll() {
        boolean some = selected.size() > 1;
        float minTime = Float.POSITIVE_INFINITY;
        float maxTime = Float.NEGATIVE_INFINITY;
        float minValue = Float.POSITIVE_INFINITY;
        float maxValue = Float.NEGATIVE_INFINITY;
        for (Line line : lines) {
            for (Curve.Key key : line.curve.getKeys()) {
                if (!some || selected.contains(key)) {
                    minTime = Math.min(minTime, key.time);
                    maxTime = Math.max(maxTime, key.time);
                    minValue = Math.min(minValue, key.value);
                    maxValue = Math.max(maxValue, key.value);
                }
            }
        }
        if (minTime > maxTime) {
            minTime = 0;
            maxTime = 1;
            minValue = 0;
            maxValue = 1;
        }
        float aside = maxTime > minTime ? (maxTime - minTime) * 0.08f : 0.5f;
        float above = Math.max(maxValue > minValue ? (maxValue - minValue) * 0.15f : 0.5f,
                Math.max(Math.abs(minValue), Math.abs(maxValue)) * 1e-4f);
        show(minTime - aside, maxTime + aside, minValue - above, maxValue + above);
    }

    /**
     * Returns the selected keys.
     *
     * @return the keys
     */
    public List<Curve.Key> getSelection() {
        List<Curve.Key> result = new ArrayList<>();
        for (Line line : lines) {
            for (Curve.Key key : line.curve.getKeys()) {
                if (selected.contains(key)) {
                    result.add(key);
                }
            }
        }
        return result;
    }

    @Override
    protected void onResized() {
        super.onResized();
        if (fit && getWidth() > 0 && getHeight() > 0) {
            showAll();
            fit = true;
        }
    }

    private long version() {
        long sum = lines.size();
        for (Line line : lines) {
            sum += line.curve.getVersion();
        }
        return sum;
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        getRoot().addUpdating(this);
    }

    @Override
    public void update(float tpf) {
        // Another editor or the application can change the curves too.
        long now = version();
        if (now != seen) {
            seen = now;
            selected.retainAll(allKeys());
            requestPaint();
        }
    }

    // --------------------------------------------------------------- changing

    private List<List<Float>> save() {
        List<List<Float>> state = new ArrayList<>();
        lines.forEach(line -> state.add(line.curve.save()));
        return state;
    }

    /** Tells the listeners and remembers the step. */
    private void changed() {
        if (history != null) {
            List<Line> changed = new ArrayList<>(lines);
            history.changed("curve", this, before, save(), state -> {
                for (int i = 0; i < changed.size(); i++) {
                    changed.get(i).curve.load(state.get(i));
                }
                tell();
            });
        }
        tell();
    }

    private void tell() {
        // Keys that were read again are other ones.
        selected.retainAll(allKeys());
        requestPaint();
        for (Runnable listener : new ArrayList<>(listeners)) {
            listener.run();
        }
    }

    private Set<Curve.Key> allKeys() {
        Set<Curve.Key> all = Collections.newSetFromMap(new IdentityHashMap<>());
        lines.forEach(line -> all.addAll(line.curve.getKeys()));
        return all;
    }

    private void once(Runnable change) {
        before = save();
        change.run();
        changed();
        if (history != null) {
            history.finish();
        }
    }

    /**
     * Changes how the curves pass the selected keys.
     *
     * @param shape the shape
     */
    public void setShape(Curve.Shape shape) {
        if (!selected.isEmpty()) {
            once(() -> {
                for (Line line : lines) {
                    List<Curve.Key> keys = line.curve.getKeys();
                    for (int i = 0; i < keys.size(); i++) {
                        if (selected.contains(keys.get(i))) {
                            if (shape == Curve.Shape.FREE) {
                                // It starts with what it was, so nothing jumps.
                                keys.get(i).setSlopes(line.curve.getSlope(i, false), line.curve.getSlope(i, true));
                            }
                            keys.get(i).setShape(shape);
                        }
                    }
                }
            });
        }
    }

    /**
     * Deletes the selected keys.
     */
    public void deleteSelected() {
        if (!selected.isEmpty()) {
            once(() -> lines.forEach(line -> new ArrayList<>(line.curve.getKeys()).stream()
                    .filter(selected::contains).forEach(line.curve::remove)));
        }
    }

    // --------------------------------------------------------------- pointing

    private Vector2f place(Curve.Key key) {
        return new Vector2f(times.toView(key.time), values.toView(key.value));
    }

    private Curve.Key keyAt(Vector2f p) {
        Curve.Key best = null;
        float closest = HIT;
        for (Line line : lines) {
            for (Curve.Key key : line.curve.getKeys()) {
                float d = place(key).distance(p);
                if (d < closest) {
                    closest = d;
                    best = key;
                }
            }
        }
        return best;
    }

    /** Where the handle of a slope is, or null if there is none. */
    private Vector2f handle(Curve curve, int index, boolean after) {
        Curve.Key key = curve.getKeys().get(index);
        boolean possible = after ? index < curve.getKeys().size() - 1 : index > 0;
        if (!possible || !selected.contains(key)
                || key.shape != Curve.Shape.FREE && key.shape != Curve.Shape.SMOOTH) {
            return null;
        }
        Vector2f way = new Vector2f((float) times.getUnit(),
                (float) (curve.getSlope(index, after) * values.getUnit())).normalizeLocal();
        return place(key).addLocal(way.multLocal(after ? HANDLE : -HANDLE));
    }

    private void press(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (p == null || e.getButton() == PointerEvent.MIDDLE) {
            return;
        }
        pressed = null;
        Curve.Key key = keyAt(p);
        boolean add = isCommand(e) || e.isHeld(KeyEvent.SHIFT);
        if (key == null || handleAt(p)) {
            return;
        }
        if (add && e.getButton() == PointerEvent.PRIMARY && selected.contains(key) && !e.isHeld(KeyEvent.SHIFT)) {
            selected.remove(key);
        } else if (selected.contains(key)) {
            pressed = add ? null : key;
        } else {
            if (!add) {
                selected.clear();
            }
            selected.add(key);
        }
        requestPaint();
    }

    static boolean isCommand(PointerEvent e) {
        return (e.getModifiers() & (KeyEvent.CTRL | KeyEvent.META)) != 0;
    }

    private boolean handleAt(Vector2f p) {
        for (Line line : lines) {
            for (int i = 0; i < line.curve.getKeys().size(); i++) {
                for (int side = 0; side < 2; side++) {
                    Vector2f h = handle(line.curve, i, side == 1);
                    if (h != null && h.distance(p) < HIT) {
                        grabbed = line.curve.getKeys().get(i);
                        outgoing = side == 1;
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void click(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (e.getButton() != PointerEvent.PRIMARY || p == null) {
            return;
        }
        e.consume();
        if (keyAt(p) != null || handleAt(p)) {
            if (pressed != null) {
                selected.clear();
                selected.add(pressed);
                requestPaint();
            }
            return;
        }
        if (e.getClickCount() == 2) {
            addKey(p);
        } else if (e.getModifiers() == 0) {
            selected.clear();
            requestPaint();
        }
    }

    /** Adds a key to the curve that is closest to a point. */
    private void addKey(Vector2f p) {
        Line best = null;
        float closest = Float.POSITIVE_INFINITY;
        float at = times.toNumber(p.x);
        for (Line line : lines) {
            float d = Math.abs(values.toView(line.curve.evaluate(at)) - p.y);
            if (d < closest) {
                closest = d;
                best = line;
            }
        }
        if (best != null) {
            Curve curve = best.curve;
            once(() -> {
                Curve.Key key = curve.add(at, values.toNumber(p.y));
                selected.clear();
                selected.add(key);
            });
        }
    }

    private void start(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (p == null) {
            return;
        }
        e.consume();
        from = p;
        to = p;
        if (e.getButton() != PointerEvent.PRIMARY) {
            grab = Grab.VIEW;
            return;
        }
        before = save();
        if (handleAt(p)) {
            grab = Grab.SLOPE;
        } else if (keyAt(p) != null) {
            grab = Grab.KEYS;
            starts.clear();
            for (Curve.Key key : selected) {
                starts.put(key, new float[]{key.time, key.value});
            }
        } else {
            grab = Grab.BOX;
        }
    }

    private static float snap(float value, float step) {
        return step <= 0 ? value : Math.round(value / step) * step;
    }

    private void drag(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (grab == Grab.NOTHING || p == null) {
            return;
        }
        e.consume();
        if (grab == Grab.VIEW) {
            fit = false;
            times.pan(e.getDeltaX());
            values.pan(-e.getDeltaY());
        } else if (grab == Grab.KEYS) {
            moveKeys(p, isCommand(e));
            changed();
        } else if (grab == Grab.SLOPE) {
            turn(p, e.isHeld(KeyEvent.ALT));
            changed();
        }
        to = p;
        requestPaint();
    }

    private void moveKeys(Vector2f p, boolean snap) {
        float dt = (float) ((p.x - from.x) / times.getUnit());
        float dv = (float) ((p.y - from.y) / values.getUnit());
        for (Line line : lines) {
            for (Curve.Key key : new ArrayList<>(line.curve.getKeys())) {
                float[] s = starts.get(key);
                if (s != null) {
                    line.curve.move(key, snap ? snap(s[0] + dt, timeStep) : s[0] + dt,
                            snap ? snap(s[1] + dv, valueStep) : s[1] + dv);
                }
            }
        }
    }

    private void turn(Vector2f p, boolean alone) {
        Vector2f key = place(grabbed);
        // A handle can't point back in time.
        float dx = Math.max(1, outgoing ? p.x - key.x : key.x - p.x);
        float dy = outgoing ? p.y - key.y : key.y - p.y;
        float slope = (float) (dy / dx * times.getUnit() / values.getUnit());
        if (grabbed.shape != Curve.Shape.FREE) {
            for (Line line : lines) {
                int index = line.curve.getKeys().indexOf(grabbed);
                if (index >= 0) {
                    grabbed.setSlopes(line.curve.getSlope(index, false), line.curve.getSlope(index, true));
                }
            }
        }
        grabbed.setSlopes(alone && outgoing ? grabbed.slopeIn : slope, alone && !outgoing ? grabbed.slopeOut : slope);
    }

    private void end() {
        if (grab == Grab.BOX) {
            float left = Math.min(from.x, to.x);
            float top = Math.min(from.y, to.y);
            selected.clear();
            for (Curve.Key key : allKeys()) {
                Vector2f k = place(key);
                if (k.x >= left && k.x <= Math.max(from.x, to.x) && k.y >= top && k.y <= Math.max(from.y, to.y)) {
                    selected.add(key);
                }
            }
        }
        grab = Grab.NOTHING;
        if (history != null) {
            history.finish();
        }
        requestPaint();
    }

    private void cancel() {
        if (grab == Grab.KEYS || grab == Grab.SLOPE) {
            for (int i = 0; i < lines.size(); i++) {
                lines.get(i).curve.load(before.get(i));
            }
            changed();
        }
        grab = Grab.NOTHING;
        if (history != null) {
            history.finish();
        }
        requestPaint();
    }

    private void zoom(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (p == null) {
            return;
        }
        e.consume();
        fit = false;
        double factor = Math.pow(1.15, e.getDeltaY());
        if (!isCommand(e)) {
            times.zoom(p.x, factor, SMALLEST, LARGEST);
        }
        if (!e.isHeld(KeyEvent.SHIFT)) {
            values.zoom(p.y, factor, SMALLEST, LARGEST);
        }
        requestPaint();
    }

    private void key(KeyEvent e) {
        switch (e.getKeyCode()) {
            case KeyInput.KEY_DELETE:
            case KeyInput.KEY_BACK:
                deleteSelected();
                break;
            case KeyInput.KEY_F:
                if (e.isCommand()) {
                    return;
                }
                showAll();
                break;
            case KeyInput.KEY_A:
                if (!e.isCommand()) {
                    return;
                }
                selected.addAll(allKeys());
                requestPaint();
                break;
            default:
                return;
        }
        e.consume();
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void paintContent(Painter painter) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        paintGrid(painter, w, h);
        for (Line line : lines) {
            paintCurve(painter, line, w);
        }
        if (!Float.isNaN(time)) {
            float x = Math.round(times.toView(time));
            painter.rect(x, 0, 1, h, Paint.color(getStyle(Styles.COLOR)));
        }
        for (Line line : lines) {
            paintKeys(painter, line);
        }
        if (grab == Grab.BOX) {
            ColorRGBA color = getStyle(Styles.SELECTION_COLOR);
            painter.box(Math.min(from.x, to.x), Math.min(from.y, to.y), Math.abs(to.x - from.x),
                    Math.abs(to.y - from.y), new float[4], Paint.color(Scale.fade(color, 0.5f)),
                    new float[]{1, 1, 1, 1}, Scale.fade(color, 2));
        }
    }

    private void paintGrid(Painter painter, float w, float h) {
        ColorRGBA grid = getStyle(Styles.GRID_COLOR);
        ColorRGBA text = Scale.fade(getStyle(Styles.COLOR), 0.55f);
        double step = times.step(70);
        for (double t : times.lines(w, 70)) {
            float x = Math.round(times.toView((float) t));
            painter.rect(x, 0, 1, h, Paint.color(Scale.fade(grid, Math.abs(t) < step * 0.01 ? 2.5f : 1)));
            Scale.text(this, painter, Scale.text(t, step), x + 4, h - 16 * getTextScale(), text);
        }
        step = values.step(36);
        for (double v : values.lines(h, 36)) {
            float y = Math.round(values.toView((float) v));
            painter.rect(0, y, w, 1, Paint.color(Scale.fade(grid, Math.abs(v) < step * 0.01 ? 2.5f : 1)));
            if (y > 14 && y < h - 18) {
                Scale.text(this, painter, Scale.text(v, step), 5, y - 15 * getTextScale(), text);
            }
        }
    }

    private void paintCurve(Painter painter, Line line, float w) {
        List<Curve.Key> keys = line.curve.getKeys();
        if (keys.isEmpty()) {
            return;
        }
        List<Float> points = new ArrayList<>();
        int next = 0;
        while (next < keys.size() && times.toView(keys.get(next).time) < 0) {
            next++;
        }
        for (float x = 0; x <= w + 3; x += 3) {
            // The corners at the keys have to be exact.
            while (next < keys.size() && times.toView(keys.get(next).time) <= x) {
                Curve.Key key = keys.get(next);
                float at = times.toView(key.time);
                if (next > 0 && keys.get(next - 1).shape == Curve.Shape.CONSTANT) {
                    Collections.addAll(points, at, values.toView(keys.get(next - 1).value));
                }
                Collections.addAll(points, at, values.toView(key.value));
                next++;
            }
            Collections.addAll(points, x, values.toView(line.curve.evaluate(times.toNumber(x))));
        }
        float[] p = new float[points.size()];
        for (int i = 0; i < p.length; i++) {
            p[i] = points.get(i);
        }
        painter.polyline(p, p.length / 2, false, 2, line.color);
    }

    private void paintKeys(Painter painter, Line line) {
        List<Curve.Key> keys = line.curve.getKeys();
        ColorRGBA light = getStyle(Styles.COLOR);
        for (int i = 0; i < keys.size(); i++) {
            Vector2f p = place(keys.get(i));
            for (int side = 0; side < 2; side++) {
                Vector2f h = handle(line.curve, i, side == 1);
                if (h != null) {
                    painter.line(p.x, p.y, h.x, h.y, 1, Scale.fade(light, 0.6f));
                    painter.circle(h.x, h.y, 3.5f, Paint.color(light));
                }
            }
            diamond(painter, p.x, p.y, 7, selected.contains(keys.get(i)) ? ColorRGBA.White : line.color);
        }
    }

    static void diamond(Painter painter, float x, float y, float r, ColorRGBA color) {
        ColorRGBA dark = new ColorRGBA(0.05f, 0.055f, 0.07f, 1);
        painter.quad(new float[]{x, y - r - 1.5f, x + r + 1.5f, y, x, y + r + 1.5f, x - r - 1.5f, y},
                Paint.color(dark));
        painter.quad(new float[]{x, y - r, x + r, y, x, y + r, x - r, y}, Paint.color(color));
    }
}
