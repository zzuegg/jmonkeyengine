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
package com.jme3.ui.widget;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Shadow;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * Chooses a color by its hue, saturation, brightness and opacity, or by its hex
 * code. The value is in sRGB, like all colors of the user interface. Style
 * sheets call it "color-picker".
 */
public class ColorPicker extends ValueElement<ColorRGBA> {

    private final Area field;
    private final Area hueBar;
    private final Area alphaBar;
    private final TextField code = new TextField("");
    private float hue;
    private float saturation;
    private float brightness;
    private float alpha = 1;
    /** How much brighter than white the color is, in linear space. At least 1. */
    private float intensity = 1;
    private final NumberField intensityField = new NumberField(1);
    private boolean bright;
    private boolean own;

    /** Reports where the pointer is while it is held, from 0 to 1. */
    private class Area extends UiElement {
        private final BiConsumer<Area, Painter> drawing;
        private boolean held;

        /** Converts a place on a bar, whose knob stays inside of the round ends. */
        float alongBar(float x) {
            float knob = getHeight();
            return FastMath.clamp((x * getWidth() - knob * 0.5f) / Math.max(1, getWidth() - knob), 0, 1);
        }

        Area(String type, BiConsumer<Area, Painter> drawing, BiConsumer<Float, Float> chosen) {
            super(type);
            this.drawing = drawing;
            for (EventType<PointerEvent> kind : List.of(EventType.POINTER_DOWN,
                    EventType.POINTER_MOVE)) {
                on(kind, e -> {
                    Vector2f p = e.getPoint(this);
                    if (e.getButton() == PointerEvent.PRIMARY && p != null) {
                        e.consume();
                        if (!held) {
                            held = true;
                            finishEdit();
                        }
                        chosen.accept(FastMath.clamp(p.x / getWidth(), 0, 1),
                                FastMath.clamp(p.y / getHeight(), 0, 1));
                    }
                });
            }
            on(EventType.POINTER_UP, e -> held = false);
            on(EventType.POINTER_CANCEL, e -> {
                held = false;
                revert();
            });
            on(EventType.DRAG, PointerEvent::consume);
        }

        @Override
        protected void paintContent(Painter painter) {
            drawing.accept(this, painter);
        }
    }

    /**
     * Creates a color picker.
     *
     * @param color the first color, in sRGB
     */
    public ColorPicker(ColorRGBA color) {
        super("color-picker", color.clone());
        field = new Area("color-field", this::paintField, (x, y) -> {
            saturation = x;
            brightness = 1 - y;
            chosen();
        });
        hueBar = new Area("color-hue", this::paintHue, (x, y) -> {
            hue = Math.min(alongHue(x), 0.9999f);
            chosen();
        });
        alphaBar = new Area("color-alpha", this::paintAlpha, (x, y) -> {
            alpha = alongAlpha(x);
            chosen();
        });
        intensityField.setPrefix("Intensity").setRange(1, 1e6).setStep(0.02);
        intensityField.onChange(v -> {
            intensity = v.floatValue();
            chosen();
        });
        add(field, hueBar, alphaBar, code, intensityField);
        code.onSubmit(this::enter);
        code.on(EventType.BLUR, e -> enter(code.getValue()));
        setValue(color);
    }

    /**
     * Lets the user choose colors that are brighter than white, for lights and
     * things that glow. This is always possible while the color is one.
     *
     * @param bright true to show the intensity
     * @return this widget
     */
    public ColorPicker setBright(boolean bright) {
        this.bright = bright;
        intensityField.setShown(bright || intensity > 1);
        return this;
    }

    private float alongHue(float x) {
        return hueBar.alongBar(x);
    }

    private float alongAlpha(float x) {
        return alphaBar.alongBar(x);
    }

    /** The chosen color with its intensity, in sRGB. */
    private ColorRGBA withIntensity(ColorRGBA c) {
        ColorRGBA result = c;
        if (intensity > 1) {
            ColorRGBA linear = new ColorRGBA().setAsSrgb(c.r, c.g, c.b, 1);
            result = linear.multLocal(intensity).getAsSrgb();
        }
        result.a = alpha;
        return result;
    }

    private void chosen() {
        ColorRGBA c = withIntensity(fromHsb(hue, saturation, brightness));
        own = true;
        edit(c);
        own = false;
        repaint();
    }

    private void enter(String text) {
        String shown = shownCode();
        ColorRGBA c = text.trim().equalsIgnoreCase(shown) ? null : parse(text);
        if (c != null) {
            alpha = c.a;
            edit(withIntensity(c));
        }
        code.setValue(shownCode());
    }

    /** The code of the color without its intensity. */
    private String shownCode() {
        ColorRGBA c = intensity > 1 ? fromHsb(hue, saturation, brightness) : getValue().clone();
        c.a = getValue().a;
        return toHex(c);
    }

    private static ColorRGBA parse(String text) {
        String hex = text.trim().startsWith("#") ? text.trim().substring(1) : text.trim();
        if (hex.length() == 6) {
            hex += "ff";
        }
        if (!hex.matches("[0-9a-fA-F]{8}")) {
            return null;
        }
        long v = Long.parseLong(hex, 16);
        return new ColorRGBA((v >> 24 & 255) / 255f, (v >> 16 & 255) / 255f, (v >> 8 & 255) / 255f,
                (v & 255) / 255f);
    }

    /**
     * Returns the hex code of a color.
     *
     * @param c the color, in sRGB
     * @return the code, such as "#4c8dff", with two more digits if the color is
     *     transparent
     */
    static String toHex(ColorRGBA c) {
        int a = Math.round(FastMath.clamp(c.a, 0, 1) * 255);
        String rgb = String.format(Locale.ROOT, "#%02x%02x%02x", Math.round(FastMath.clamp(c.r, 0, 1) * 255),
                Math.round(FastMath.clamp(c.g, 0, 1) * 255), Math.round(FastMath.clamp(c.b, 0, 1) * 255));
        return a == 255 ? rgb : rgb + String.format(Locale.ROOT, "%02x", a);
    }

    static ColorRGBA fromHsb(float h, float s, float b) {
        float[] rgb = new float[3];
        for (int i = 0; i < 3; i++) {
            float k = (h * 6 + 5 - i * 2) % 6;
            rgb[i] = b - b * s * Math.max(0, Math.min(1, Math.min(k, 4 - k)));
        }
        return new ColorRGBA(rgb[0], rgb[1], rgb[2], 1);
    }

    @Override
    protected ColorRGBA accept(ColorRGBA next) {
        // Colors can be changed from outside, so keep a copy.
        return next.clone();
    }

    @Override
    protected boolean isEditing() {
        return field.held || hueBar.held || alphaBar.held;
    }

    @Override
    protected void onValueChanged() {
        ColorRGBA c = getValue();
        if (!own) {
            intensity = 1;
            if (Math.max(c.r, Math.max(c.g, c.b)) > 1) {
                ColorRGBA linear = new ColorRGBA().setAsSrgb(c.r, c.g, c.b, c.a);
                intensity = Math.max(linear.r, Math.max(linear.g, linear.b));
                linear.multLocal(1 / intensity);
                linear.a = c.a;
                c = linear.getAsSrgb();
            }
            if (!intensityField.isEditing()) {
                intensityField.setValue((double) intensity);
            }
            setBright(bright);
            // Gray has no hue and black no saturation, so these stay as they are.
            float max = Math.max(c.r, Math.max(c.g, c.b));
            float min = Math.min(c.r, Math.min(c.g, c.b));
            float range = max - min;
            if (range > 1e-5f) {
                float sector = max == c.r ? (c.g - c.b) / range + 6 : max == c.g ? (c.b - c.r) / range + 2
                        : (c.r - c.g) / range + 4;
                hue = sector % 6 / 6;
            }
            if (max > 1e-5f) {
                saturation = range / max;
            }
            brightness = FastMath.clamp(max, 0, 1);
            alpha = c.a;
        }
        if (!code.hasState("focus")) {
            code.setValue(shownCode());
        }
        repaint();
    }

    private void repaint() {
        field.requestPaint();
        hueBar.requestPaint();
        alphaBar.requestPaint();
    }

    private static void knob(Painter p, float x, float y, float radius, ColorRGBA color) {
        float[] round = {radius, radius, radius, radius};
        p.boxShadow(x - radius, y - radius, radius * 2, radius * 2, round,
                new Shadow(0, 1, 4, 0, new ColorRGBA(0, 0, 0, 0.6f), false));
        p.circle(x, y, radius, Paint.color(ColorRGBA.White));
        p.circle(x, y, radius - 2, Paint.color(color));
    }

    private void paintField(Area area, Painter p) {
        float w = area.getWidth();
        float h = area.getHeight();
        float[] r = area.getCornerRadii();
        p.box(0, 0, w, h, r, Paint.color(fromHsb(hue, 1, 1)), null, null);
        p.box(0, 0, w, h, r, Paint.linear(90, ColorRGBA.White, new ColorRGBA(1, 1, 1, 0)), null, null);
        p.box(0, 0, w, h, r, Paint.linear(180, new ColorRGBA(0, 0, 0, 0), ColorRGBA.Black), null, null);
        knob(p, saturation * w, (1 - brightness) * h, 8, fromHsb(hue, saturation, brightness));
    }

    private void paintHue(Area area, Painter p) {
        float w = area.getWidth();
        float h = area.getHeight();
        float r = h * 0.5f;
        // Round ends in the first and last color, and exact edges between the parts.
        p.box(0, 0, h, h, new float[]{r, 0, 0, r}, Paint.color(fromHsb(0, 1, 1)), null, null);
        p.box(w - h, 0, h, h, new float[]{0, r, r, 0}, Paint.color(fromHsb(0, 1, 1)), null, null);
        for (int i = 0; i < 6; i++) {
            float x0 = Math.round(r + (w - h) * i / 6);
            float x1 = Math.round(r + (w - h) * (i + 1) / 6);
            p.rect(x0, 0, x1 - x0, h, Paint.linear(90, fromHsb(i / 6f, 1, 1), fromHsb((i + 1) % 6 / 6f, 1, 1)));
        }
        knob(p, r + hue * (w - h), h * 0.5f, h * 0.5f + 2, fromHsb(hue, 1, 1));
    }

    private void paintAlpha(Area area, Painter p) {
        float w = area.getWidth();
        float h = area.getHeight();
        checker(p, w, h, area.getCornerRadii());
        ColorRGBA solid = fromHsb(hue, saturation, brightness);
        ColorRGBA clear = solid.clone();
        clear.a = 0;
        p.box(0, 0, w, h, area.getCornerRadii(), Paint.linear(90, clear, solid), null, null);
        ColorRGBA shown = solid.clone().interpolateLocal(new ColorRGBA(0.6f, 0.6f, 0.6f, 1), 1 - alpha);
        knob(p, h * 0.5f + alpha * (w - h), h * 0.5f, h * 0.5f + 2, shown);
    }

    /** Draws the squares that stand for transparency. */
    static void checker(Painter p, float w, float h, float[] radii) {
        p.box(0, 0, w, h, radii, Paint.color(new ColorRGBA(0.75f, 0.75f, 0.75f, 1)), null, null);
        Paint dark = Paint.color(new ColorRGBA(0.45f, 0.45f, 0.45f, 1));
        float size = Math.max(3, h / 3);
        for (int row = 0; row * size < h - 0.01f; row++) {
            for (int col = row % 2; col * size < w; col += 2) {
                float x = col * size;
                float y = row * size;
                boolean corner = (x < radii[0] || x + size > w - radii[1]) && radii[0] > 0;
                if (!corner) {
                    p.rect(x, y, Math.min(size, w - x), Math.min(size, h - y), dark);
                }
            }
        }
    }
}
