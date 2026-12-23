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
import com.jme3.ui.style.Styles;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A small symbol made of lines. It has the size and the color of the text
 * around it, and stays sharp at any size. Style sheets call it "icon".
 *
 * <p>Symbols are drawn on a square of 24 by 24 units. More of them can be added
 * with {@link #define(String, String)}. For pictures use the
 * "background-image" style, and for icon fonts a {@link Label}.
 */
public class Icon extends UiElement {

    private static final float GRID = 24;
    private static final Map<String, float[][]> SHAPES = new ConcurrentHashMap<>();

    static {
        define("check", "5,13 10,18 19,7");
        define("minus", "6,12 18,12");
        define("plus", "6,12 18,12; 12,6 12,18");
        define("close", "7,7 17,17; 17,7 7,17");
        define("chevron-down", "7,10 12,15 17,10");
        define("chevron-up", "7,14 12,9 17,14");
        define("chevron-left", "14,7 9,12 14,17");
        define("chevron-right", "10,7 15,12 10,17");
        define("menu", "5,7 19,7; 5,12 19,12; 5,17 19,17");
        define("more", "6,12 6,12; 12,12 12,12; 18,12 18,12");
        define("search", "10,4 14.2,5.8 16,10 14.2,14.2 10,16 5.8,14.2 4,10 5.8,5.8 10,4; 14.5,14.5 20,20");
        define("folder", "3,6 9,6 11,8.5 21,8.5 21,19 3,19 3,6");
        define("file", "6,3 14,3 18,7 18,21 6,21 6,3; 14,3 14,7 18,7");
        define("cube", "12,3 20,7.5 20,16.5 12,21 4,16.5 4,7.5 12,3; 4,7.5 12,12 20,7.5; 12,12 12,21");
        define("light", "9,18 15,18; 10,21 14,21; 9,15 6.5,12 6,9 7.8,5 12,3 16.2,5 18,9 17.5,12 15,15 9,15");
        define("camera", "3,7 15,7 15,17 3,17 3,7; 15,11 21,8 21,16 15,13");
        define("eye", "2.5,12 6,8 12,5.5 18,8 21.5,12 18,16 12,18.5 6,16 2.5,12; 12,12 12,12");
        define("lock", "6,11 18,11 18,20 6,20 6,11; 8.5,11 8.5,7 12,4 15.5,7 15.5,11");
        define("play", "8,5 19,12 8,19 8,5");
        define("pause", "9,6 9,18; 15,6 15,18");
        define("stop", "7,7 17,7 17,17 7,17 7,7");
        define("undo", "8,5 4,9 8,13; 4,9 15,9 19,11 20,14 19,17 15,19 10,19");
        define("redo", "16,5 20,9 16,13; 20,9 9,9 5,11 4,14 5,17 9,19 14,19");
        define("save", "4,4 16,4 20,8 20,20 4,20 4,4; 8,4 8,9 15,9 15,4; 7,20 7,14 17,14 17,20");
        define("trash", "4,7 20,7; 9,7 9,4 15,4 15,7; 6,7 7,20 17,20 18,7");
        define("move", "12,3 12,21; 3,12 21,12; 9.5,5.5 12,3 14.5,5.5; 9.5,18.5 12,21 14.5,18.5; "
                + "5.5,9.5 3,12 5.5,14.5; 18.5,9.5 21,12 18.5,14.5");
        define("rotate", "19,5 19,10 14,10; 19,10 16.5,6.6 12,5 7,7 5,12 7,17 12,19 16.5,17.4 18.7,14");
        define("scale", "4,20 20,4; 13,4 20,4 20,11; 4,13 4,20 11,20");
        define("warning", "12,4 21,20 3,20 12,4; 12,10 12,14; 12,17 12,17");
        define("info", "12,3 18.4,5.6 21,12 18.4,18.4 12,21 5.6,18.4 3,12 5.6,5.6 12,3; 12,11 12,16; 12,8 12,8");
    }

    private String symbol;

    /**
     * Creates an icon.
     *
     * @param symbol the name of the symbol, for example "check"
     */
    public Icon(String symbol) {
        super("icon");
        this.symbol = symbol;
        if (!SHAPES.containsKey(symbol)) {
            throw new IllegalArgumentException("There is no icon \"" + symbol + "\"");
        }
    }

    /**
     * Adds a symbol for all icons.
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
        if (!SHAPES.containsKey(symbol)) {
            throw new IllegalArgumentException("There is no icon \"" + symbol + "\"");
        }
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
        paint(painter, symbol, getContentLeft() + (getContentWidth() - size) * 0.5f,
                getContentTop() + (getContentHeight() - size) * 0.5f, size, getStyle(Styles.COLOR));
    }

    /**
     * Draws a symbol into any element.
     *
     * @param painter draws into the element
     * @param symbol the name of the symbol
     * @param left the left edge
     * @param top the top edge
     * @param size the width and height
     * @param color the color
     */
    public static void paint(Painter painter, String symbol, float left, float top, float size, ColorRGBA color) {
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
