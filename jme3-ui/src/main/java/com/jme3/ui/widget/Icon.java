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
import com.jme3.math.Vector2f;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.font.Icons;
import com.jme3.ui.font.UiFont;
import com.jme3.ui.style.Styles;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A small symbol. It has the size and the color of the text around it, and
 * stays sharp at any size. Style sheets call it "icon".
 *
 * <p>The names are those of {@link Icons}, such as "chevron-down". More symbols
 * can be added with {@link #define(String, String)}. For pictures use the
 * "background-image" style.
 */
public class Icon extends UiElement {

    private static final float GRID = 24;
    private static final Map<String, float[][]> SHAPES = new ConcurrentHashMap<>();

    private String symbol;

    /**
     * Creates an icon.
     *
     * @param symbol the name of the symbol, for example "check"
     */
    public Icon(String symbol) {
        super("icon");
        this.symbol = symbol;
        check(symbol);
    }

    private static void check(String symbol) {
        if (!SHAPES.containsKey(symbol) && Icons.find(symbol) == null) {
            throw new IllegalArgumentException("There is no icon \"" + symbol + "\"");
        }
    }

    /**
     * Adds a symbol for all icons, or replaces one.
     *
     * @param name the name
     * @param lines lines that are separated by semicolons, each with points such
     *     as "4,12 20,12" on a square of 24 by 24 units, with y down
     */
    public static void define(String name, String lines) {
        String[] parts = lines.trim().split("\\s*;\\s*");
        float[][] shape = new float[parts.length][];
        for (int i = 0; i < parts.length; i++) {
            String[] numbers = parts[i].split("[\\s,]+");
            shape[i] = new float[numbers.length];
            for (int j = 0; j < numbers.length; j++) {
                shape[i][j] = Float.parseFloat(numbers[j]);
            }
        }
        SHAPES.put(name, shape);
    }

    /**
     * Returns the name of the symbol.
     *
     * @return the name
     */
    public String getSymbol() {
        return symbol;
    }

    /**
     * Shows another symbol.
     *
     * @param symbol the name of the symbol
     */
    public void setSymbol(String symbol) {
        check(symbol);
        if (!symbol.equals(this.symbol)) {
            this.symbol = symbol;
            requestPaint();
        }
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        float size = Math.round(getStyle(Styles.FONT_SIZE).getValue() * 1.15f);
        store.set(size, size);
    }

    @Override
    protected void paintContent(Painter painter) {
        float size = Math.min(getContentWidth(), getContentHeight());
        UiFont font = SHAPES.containsKey(symbol) ? null : getRoot().getContext().getFont(Icons.FONT);
        paint(painter, font, symbol, getContentLeft() + (getContentWidth() - size) * 0.5f,
                getContentTop() + (getContentHeight() - size) * 0.5f, size, getStyle(Styles.COLOR));
    }

    private static void paint(Painter painter, UiFont font, String symbol, float left, float top, float size,
            ColorRGBA color) {
        if (font != null) {
            float baseline = top + font.getAscent() * size;
            painter.glyph(font, font.getGlyph(Icons.find(symbol)), left, baseline, size, color, 0, null);
            return;
        }
        float scale = size / GRID;
        float width = Math.max(1, 2 * scale);
        for (float[] line : SHAPES.get(symbol)) {
            float[] points = new float[line.length];
            for (int i = 0; i < line.length; i += 2) {
                points[i] = left + line[i] * scale;
                points[i + 1] = top + line[i + 1] * scale;
            }
            int count = points.length / 2;
            boolean dot = count == 2 && line[0] == line[2] && line[1] == line[3];
            boolean closed = count > 2 && line[0] == line[line.length - 2] && line[1] == line[line.length - 1];
            painter.polyline(points, closed ? count - 1 : count, closed, dot ? width * 1.4f : width, color);
        }
    }
}
