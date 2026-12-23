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

import com.jme3.math.ColorRGBA;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.style.Styles;
import com.jme3.ui.text.TextLayout;
import java.util.Locale;

/**
 * Converts between numbers and places along one axis of a view that the user
 * can move and zoom.
 */
final class Scale {

    /** The number at the start of the view. */
    private double first;
    /** How many units of the view one number is long. Negative if it runs the other way. */
    private double unit;

    Scale(double first, double unit) {
        this.first = first;
        this.unit = unit;
    }

    float toView(float number) {
        return (float) ((number - first) * unit);
    }

    float toNumber(float place) {
        return (float) (first + place / unit);
    }

    double getUnit() {
        return unit;
    }

    void pan(float distance) {
        first -= distance / unit;
    }

    /** Makes everything larger around a place, which stays where it is. */
    void zoom(float place, double factor, double smallest, double largest) {
        double fixed = first + place / unit;
        double size = Math.max(smallest, Math.min(largest, Math.abs(unit) * factor));
        unit = Math.copySign(size, unit);
        first = fixed - place / unit;
    }

    /** Shows a range of numbers in a view of some length. */
    void show(double from, double to, float length) {
        double size = Math.max(1, length) / Math.max(1e-6, Math.abs(to - from));
        unit = Math.copySign(size, unit);
        first = unit > 0 ? Math.min(from, to) : Math.max(from, to);
    }

    /** Finds a round step between lines so that they are not closer than a distance. */
    double step(float distance) {
        double rough = distance / Math.abs(unit);
        double power = Math.pow(10, Math.floor(Math.log10(rough)));
        double part = rough / power;
        return (part <= 1.0001 ? 1 : part <= 2.0001 ? 2 : part <= 5.0001 ? 5 : 10) * power;
    }

    /** Returns the places of all lines in a view, which are not closer than a distance. */
    double[] lines(float length, float distance) {
        double step = step(distance);
        double low = Math.min(first, first + length / unit);
        double start = Math.ceil(low / step);
        double count = Math.floor((low + length / Math.abs(unit)) / step) - start + 1;
        // There are strange numbers far away from 0, where the next line can be the same number.
        double[] lines = new double[(int) Math.max(0, Math.min(count, length / distance + 2))];
        for (int i = 0; i < lines.length; i++) {
            lines[i] = (start + i) * step;
        }
        return lines;
    }

    /** Writes a number as exactly as its distance to the next one needs. */
    static String text(double value, double step) {
        int decimals = 0;
        for (double e = step; e < 0.9999 && decimals < 6; e *= 10) {
            decimals++;
        }
        return Math.abs(value) < step * 1e-3 ? "0" : String.format(Locale.ROOT, "%." + decimals + "f", value);
    }

    /** Lays out one line of text in the style of an element. */
    static TextLayout layout(UiElement e, String text, float size, float width) {
        return new TextLayout(text, e.getRoot().getContext().getFont(e.getStyle(Styles.FONT)),
                size * e.getRoot().getContext().getTextScale(), 1, 0, width, false, width < Float.POSITIVE_INFINITY);
    }

    static void text(UiElement e, Painter painter, String text, float x, float y, ColorRGBA color) {
        painter.text(layout(e, text, 11, Float.POSITIVE_INFINITY), Math.round(x), Math.round(y), color);
    }

    static ColorRGBA fade(ColorRGBA color, float opacity) {
        return new ColorRGBA(color.r, color.g, color.b, color.a * opacity);
    }
}
