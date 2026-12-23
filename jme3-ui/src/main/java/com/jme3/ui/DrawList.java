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
package com.jme3.ui;

import com.jme3.math.ColorRGBA;
import com.jme3.texture.Texture;
import java.util.Arrays;

/**
 * The recorded picture of one element: a list of quads in the coordinates of
 * the element, each with the values that the shader needs.
 */
final class DrawList {

    static final int KIND_BOX = 0;
    static final int KIND_GLYPH = 1;
    static final int KIND_SHADOW = 2;
    static final int KIND_INNER_SHADOW = 3;
    static final int KIND_IMAGE = 4;
    static final int KIND_LINE = 5;
    static final int KIND_PLAIN = 6;
    static final int KIND_RING = 7;
    static final int KIND_TRIANGLE = 8;
    static final int KIND_PLAIN_IMAGE = 9;

    /** Four corners: x and y each. */
    static final int CORNERS = 0;
    /** Half width and half height. */
    static final int HALF = 8;
    static final int KIND = 10;
    static final int SOFT = 11;
    static final int RADII = 12;
    static final int UV = 16;
    static final int EXTRA = 20;
    static final int GRADIENT = 24;
    static final int STRIDE = 28;
    /** The number of colors for each quad. */
    static final int COLORS = 3;

    private float[] data = new float[STRIDE * 4];
    private int[] colors = new int[COLORS * 4];
    private Texture[] textures = new Texture[4];
    private int size;

    void clear() {
        Arrays.fill(textures, 0, size, null);
        size = 0;
    }

    int size() {
        return size;
    }

    float[] data() {
        return data;
    }

    int[] colors() {
        return colors;
    }

    Texture texture(int quad) {
        return textures[quad];
    }

    /**
     * Adds a quad with all values zero.
     *
     * @param kind the kind of shape
     * @param texture the picture or atlas that it needs, or null
     * @return the index of its first value
     */
    int add(int kind, Texture texture) {
        int offset = size * STRIDE;
        if (offset + STRIDE > data.length) {
            data = Arrays.copyOf(data, data.length * 2);
            colors = Arrays.copyOf(colors, colors.length * 2);
            textures = Arrays.copyOf(textures, textures.length * 2);
        }
        Arrays.fill(data, offset, offset + STRIDE, 0);
        Arrays.fill(colors, size * COLORS, (size + 1) * COLORS, 0);
        data[offset + KIND] = kind;
        textures[size++] = texture;
        return offset;
    }

    void corners(int o, float left, float top, float right, float bottom) {
        data[o] = left;
        data[o + 1] = top;
        data[o + 2] = right;
        data[o + 3] = top;
        data[o + 4] = right;
        data[o + 5] = bottom;
        data[o + 6] = left;
        data[o + 7] = bottom;
        data[o + HALF] = (right - left) * 0.5f;
        data[o + HALF + 1] = (bottom - top) * 0.5f;
    }

    void set4(int o, float a, float b, float c, float d) {
        data[o] = a;
        data[o + 1] = b;
        data[o + 2] = c;
        data[o + 3] = d;
    }

    /**
     * Sets a color of the quad that was added last.
     *
     * @param which 0 for the fill, 1 for the end of a gradient, 2 for borders
     * @param color the color
     */
    void color(int which, ColorRGBA color) {
        // Red comes first in memory, as the shader reads the bytes in order.
        colors[(size - 1) * COLORS + which] = to8(color.a) << 24 | to8(color.b) << 16 | to8(color.g) << 8
                | to8(color.r);
    }

    private static int to8(float v) {
        return Math.max(0, Math.min(255, Math.round(v * 255)));
    }
}
