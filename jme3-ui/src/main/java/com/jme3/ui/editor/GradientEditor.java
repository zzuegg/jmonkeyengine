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
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.ColorPicker;
import com.jme3.ui.widget.NumberField;
import com.jme3.ui.widget.ValueElement;
import java.util.ArrayList;
import java.util.List;

/**
 * Changes a {@link Gradient}. A click below the colors adds a stop, dragging
 * moves it, and dragging it away or the delete key deletes it. Style sheets
 * call it "gradient-editor", and the part with the colors "gradient-bar".
 */
public class GradientEditor extends ValueElement<Gradient> {

    private static final float HANDLES = 18;
    /** The stops do not leave the bar at its ends. */
    private static final float SIDE = 7;
    private static final float AWAY = 40;

    private final Bar bar = new Bar();
    private final ColorPicker picker = new ColorPicker(ColorRGBA.White);
    private final NumberField position = new NumberField(0);
    private int selected;
    private int selectedBefore;
    private boolean held;
    private boolean picking;
    /** The gradient without the stop that is dragged, while one is. */
    private List<Gradient.Stop> others;
    private Gradient.Stop dragged;

    /** Draws the colors and the stops. */
    private final class Bar extends UiElement {
        Bar() {
            super("gradient-bar");
        }

        @Override
        protected void paintContent(Painter painter) {
            float w = getWidth() - SIDE * 2;
            float h = getHeight() - HANDLES;
            if (w <= 0 || h <= 0) {
                return;
            }
            GradientEditor.paint(painter, getValue(), SIDE, w, h);
            List<Gradient.Stop> stops = getValue().getStops();
            for (int i = 0; i < stops.size(); i++) {
                paintStop(painter, stops.get(i), i == selected, w, h);
            }
        }

        private void paintStop(Painter painter, Gradient.Stop stop, boolean lit, float w, float h) {
            float x = Math.round(SIDE + stop.getPosition() * w);
            ColorRGBA edge = lit ? ColorRGBA.White : GradientEditor.this.getStyle(Styles.COLOR);
            ColorRGBA inside = shown(stop.getColor());
            inside.a = 1;
            painter.triangle(x - 5, h + 7, x, h + 1, x + 5, h + 7, 0, Paint.color(edge));
            painter.box(x - 6, h + 6, 12, 11, new float[]{2, 2, 2, 2}, Paint.color(inside),
                    lit ? new float[]{2, 2, 2, 2} : new float[]{1, 1, 1, 1}, edge);
        }
    }

    /**
     * Creates an editor.
     *
     * @param gradient the first value
     */
    public GradientEditor(Gradient gradient) {
        super("gradient-editor", gradient);
        bar.on(EventType.POINTER_DOWN, this::press);
        bar.on(EventType.POINTER_MOVE, this::move);
        bar.on(EventType.POINTER_UP, e -> release());
        bar.on(EventType.POINTER_CANCEL, e -> {
            release();
            selected = selectedBefore;
            revert();
        });
        bar.on(EventType.DRAG, PointerEvent::consume);
        bar.getInteraction().setFocusable(true);
        bar.on(EventType.KEY_DOWN, this::key);
        position.setPrefix("Position").setRange(0, 1).setStep(0.005);
        position.onChange(value -> replace(value.floatValue(), null));
        picker.onChange(color -> {
            picking = true;
            replace(-1, color);
            picking = false;
        });
        add(bar, position, picker);
        showStop();
    }

    /**
     * Lets the user choose colors that are brighter than white.
     *
     * @param bright true to show the intensity
     * @return this widget
     */
    public GradientEditor setBright(boolean bright) {
        picker.setBright(bright);
        return this;
    }

    private static ColorRGBA shown(ColorRGBA linear) {
        ColorRGBA c = linear.getAsSrgb();
        c.r = Math.min(1, c.r);
        c.g = Math.min(1, c.g);
        c.b = Math.min(1, c.b);
        return c;
    }

    private static void checker(Painter painter, float left, float width, float height) {
        painter.rect(left, 0, width, height, Paint.color(new ColorRGBA(0.75f, 0.75f, 0.75f, 1)));
        Paint dark = Paint.color(new ColorRGBA(0.45f, 0.45f, 0.45f, 1));
        float size = Math.max(3, height / 3);
        for (int row = 0; row * size < height - 0.01f; row++) {
            for (int col = row % 2; col * size < width; col += 2) {
                float x = col * size;
                float y = row * size;
                painter.rect(left + x, y, Math.min(size, width - x), Math.min(size, height - y), dark);
            }
        }
    }

    /** Draws a gradient as the engine mixes its colors, in linear space. */
    static void paint(Painter painter, Gradient gradient, float x, float width, float height) {
        for (Gradient.Stop stop : gradient.getStops()) {
            if (stop.getColor().a < 1) {
                checker(painter, x, width, height);
                break;
            }
        }
        // Between two stops, some steps come close to the curve of sRGB.
        List<Float> places = new ArrayList<>();
        places.add(0f);
        gradient.getStops().forEach(stop -> places.add(stop.getPosition()));
        places.add(1f);
        for (int i = 1; i < places.size(); i++) {
            float from = places.get(i - 1);
            float to = places.get(i);
            int steps = (int) Math.ceil((to - from) * width / 10);
            for (int k = 0; k < steps; k++) {
                float a = from + (to - from) * k / steps;
                float b = from + (to - from) * (k + 1) / steps;
                float left = Math.round(a * width);
                float right = Math.round(b * width);
                // At a sharp edge, both sides keep their own color.
                float inset = (b - a) * 1e-3f;
                painter.rect(x + left, 0, right - left, height, Paint.linear(90,
                        shown(gradient.evaluate(a + inset)), shown(gradient.evaluate(b - inset))));
            }
        }
    }

    private void showStop() {
        selected = Math.max(0, Math.min(getValue().getStops().size() - 1, selected));
        Gradient.Stop stop = getValue().getStops().get(selected);
        ColorRGBA color = stop.getColor().getAsSrgb();
        // The picker knows more than the color, such as the hue of gray.
        if (!picking && !color.equals(picker.getValue())) {
            picker.setValue(color);
        }
        position.setValue((double) stop.getPosition());
        bar.requestPaint();
    }

    @Override
    protected void onValueChanged() {
        if (picker != null) {
            showStop();
        }
    }

    /** Changes the selected stop. */
    private void replace(float place, ColorRGBA color) {
        List<Gradient.Stop> stops = new ArrayList<>(getValue().getStops());
        Gradient.Stop old = stops.remove(selected);
        put(stops, new Gradient.Stop(place < 0 ? old.getPosition() : place, color == null ? old.getColor()
                : new ColorRGBA().setAsSrgb(color.r, color.g, color.b, color.a)));
    }

    /** Sets a gradient of stops and one more, which is selected. */
    private void put(List<Gradient.Stop> stops, Gradient.Stop stop) {
        List<Gradient.Stop> all = new ArrayList<>(stops);
        int index = 0;
        while (index < stops.size() && stops.get(index).getPosition() < stop.getPosition()) {
            index++;
        }
        // A stop at the same place as others stays where it was among them.
        while (index < selected && index < stops.size()
                && stops.get(index).getPosition() == stop.getPosition()) {
            index++;
        }
        all.add(index, stop);
        selected = index;
        edit(new Gradient(all));
        bar.requestPaint();
    }

    private void deleteSelected() {
        List<Gradient.Stop> stops = new ArrayList<>(getValue().getStops());
        if (stops.size() > 1) {
            stops.remove(selected);
            finishEdit();
            edit(new Gradient(stops));
            finishEdit();
        }
    }

    private float placeOf(Vector2f p) {
        return FastMath.clamp((p.x - SIDE) / Math.max(1, bar.getWidth() - SIDE * 2), 0, 1);
    }

    private void press(PointerEvent e) {
        Vector2f p = e.getPoint(bar);
        if (e.getButton() != PointerEvent.PRIMARY || p == null) {
            return;
        }
        e.consume();
        finishEdit();
        selectedBefore = selected;
        List<Gradient.Stop> stops = getValue().getStops();
        int best = -1;
        float closest = 9;
        for (int i = 0; i < stops.size(); i++) {
            float d = Math.abs(SIDE + stops.get(i).getPosition() * (bar.getWidth() - SIDE * 2) - p.x);
            if (d < closest || d == closest && i == selected) {
                closest = d;
                best = i;
            }
        }
        held = true;
        if (best >= 0) {
            selected = best;
            showStop();
        } else {
            Gradient.Stop stop = new Gradient.Stop(placeOf(p), getValue().evaluate(placeOf(p)));
            selected = stops.size();
            put(stops, stop);
        }
    }

    private void move(PointerEvent e) {
        Vector2f p = e.getPoint(bar);
        if (!held || p == null) {
            return;
        }
        e.consume();
        if (others == null) {
            others = new ArrayList<>(getValue().getStops());
            dragged = others.remove(selected);
        }
        boolean away = p.y < -AWAY || p.y > bar.getHeight() + AWAY;
        if (away && !others.isEmpty()) {
            edit(new Gradient(others));
        } else {
            put(others, new Gradient.Stop(placeOf(p), dragged.getColor()));
        }
    }

    private void release() {
        held = false;
        others = null;
        dragged = null;
    }

    private void key(KeyEvent e) {
        int stops = getValue().getStops().size();
        switch (e.getKeyCode()) {
            case KeyInput.KEY_DELETE:
            case KeyInput.KEY_BACK:
                deleteSelected();
                break;
            case KeyInput.KEY_LEFT:
                selected = Math.max(0, selected - 1);
                showStop();
                break;
            case KeyInput.KEY_RIGHT:
                selected = Math.min(stops - 1, selected + 1);
                showStop();
                break;
            default:
                return;
        }
        e.consume();
    }
}
