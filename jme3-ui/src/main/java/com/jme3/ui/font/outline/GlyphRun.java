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
package com.jme3.ui.font.outline;

import java.util.Arrays;

/**
 * Glyphs of one font, script and direction while they are being shaped. They
 * are in reading order, and all sizes are in font units.
 *
 * <p>Fill a run with {@link #add}, let {@link FontFile#shape} work on it, and
 * read the results. Runs can be used again after {@link #clear()}.
 */
public final class GlyphRun {

    /** Stands for a character that takes part in shaping, but is never shown. */
    public static final int INVISIBLE = -1;

    static final int BASE = 1;
    static final int LIGATURE = 2;
    static final int MARK = 3;

    private static final int CAPACITY = 64;
    /** Stops damaged fonts that replace glyphs by ever more glyphs. */
    private static final int MAX_GROWTH = 1 << 16;

    int length;
    int[] glyphs = new int[CAPACITY];
    int[] starts = new int[CAPACITY];
    int[] ends = new int[CAPACITY];
    /** The code point, until the first substitution. */
    int[] codePoints = new int[CAPACITY];
    int[] classes = new int[CAPACITY];
    /** The set of optional features that apply to a glyph. */
    int[] features = new int[CAPACITY];
    /** Which ligature a glyph is, or a mark belongs to; 0 if none. */
    int[] ligatures = new int[CAPACITY];
    /** For marks, the part of the ligature that they belong to, from 1. */
    int[] parts = new int[CAPACITY];
    int[] advances = new int[CAPACITY];
    int[] offsetsX = new int[CAPACITY];
    int[] offsetsY = new int[CAPACITY];
    /** The glyph that a mark is attached to, or -1. */
    int[] anchors = new int[CAPACITY];
    private int numLigatures;
    /** The number of glyphs before any substitution. */
    private int numAdded;

    /**
     * Creates an empty run.
     */
    public GlyphRun() {
    }

    /**
     * Removes all glyphs.
     */
    public void clear() {
        length = 0;
        numLigatures = 0;
        numAdded = 0;
    }

    /**
     * Adds a glyph.
     *
     * @param glyph the glyph index, or {@link #INVISIBLE}
     * @param codePoint the character that it stands for
     * @param start the index of the first char that it stands for
     * @param end the index after the last char that it stands for
     */
    public void add(int glyph, int codePoint, int start, int end) {
        reserve(length + 1);
        numAdded++;
        int at = length++;
        glyphs[at] = glyph;
        codePoints[at] = codePoint;
        starts[at] = start;
        ends[at] = end;
        features[at] = 0;
        ligatures[at] = 0;
        parts[at] = 0;
        advances[at] = 0;
        offsetsX[at] = 0;
        offsetsY[at] = 0;
        anchors[at] = -1;
        classes[at] = isMark(codePoint) ? MARK : BASE;
    }

    /**
     * Tells whether a character belongs to the one before it.
     *
     * @param codePoint the Unicode code point
     * @return true for accents, vowel signs and the like
     */
    public static boolean isMark(int codePoint) {
        if (codePoint < 0x300) {
            return false;
        }
        int type = Character.getType(codePoint);
        return type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK;
    }

    private void reserve(int size) {
        if (size > glyphs.length) {
            int capacity = Math.max(size, glyphs.length * 2);
            glyphs = Arrays.copyOf(glyphs, capacity);
            starts = Arrays.copyOf(starts, capacity);
            ends = Arrays.copyOf(ends, capacity);
            codePoints = Arrays.copyOf(codePoints, capacity);
            classes = Arrays.copyOf(classes, capacity);
            features = Arrays.copyOf(features, capacity);
            ligatures = Arrays.copyOf(ligatures, capacity);
            parts = Arrays.copyOf(parts, capacity);
            advances = Arrays.copyOf(advances, capacity);
            offsetsX = Arrays.copyOf(offsetsX, capacity);
            offsetsY = Arrays.copyOf(offsetsY, capacity);
            anchors = Arrays.copyOf(anchors, capacity);
        }
    }

    /** Removes a glyph; its characters then belong to a neighbor. */
    void remove(int at) {
        if (length > 1) {
            int neighbor = at > 0 ? at - 1 : 1;
            starts[neighbor] = Math.min(starts[neighbor], starts[at]);
            ends[neighbor] = Math.max(ends[neighbor], ends[at]);
        }
        move(at + 1, at);
        length--;
    }

    /** Repeats a glyph so that it is there a number of times. */
    void repeat(int at, int count) {
        if (length + count - 1 > MAX_GROWTH + 4L * numAdded) {
            throw new IndexOutOfBoundsException("Too many glyphs");
        }
        reserve(length + count - 1);
        move(at + 1, at + count);
        length += count - 1;
        for (int i = at + 1; i < at + count; i++) {
            starts[i] = starts[at];
            ends[i] = ends[at];
            codePoints[i] = codePoints[at];
            classes[i] = classes[at];
            features[i] = features[at];
            ligatures[i] = ligatures[at];
            parts[i] = parts[at];
            anchors[i] = -1;
        }
    }

    private void move(int from, int to) {
        int count = length - from;
        System.arraycopy(glyphs, from, glyphs, to, count);
        System.arraycopy(starts, from, starts, to, count);
        System.arraycopy(ends, from, ends, to, count);
        System.arraycopy(codePoints, from, codePoints, to, count);
        System.arraycopy(classes, from, classes, to, count);
        System.arraycopy(features, from, features, to, count);
        System.arraycopy(ligatures, from, ligatures, to, count);
        System.arraycopy(parts, from, parts, to, count);
        System.arraycopy(anchors, from, anchors, to, count);
    }

    /**
     * Makes a range of glyphs stand for the same characters, together with the
     * glyphs around it that share characters with it, such as a last mark.
     */
    void merge(int from, int to) {
        int first = from;
        int last = to;
        while (first > 0 && ends[first - 1] > starts[first]) {
            first--;
        }
        while (last + 1 < length && starts[last + 1] < ends[last]) {
            last++;
        }
        int start = starts[first];
        int end = ends[last];
        for (int i = first; i <= last; i++) {
            starts[i] = start;
            ends[i] = end;
        }
    }

    int nextLigature() {
        return ++numLigatures;
    }

    /**
     * Returns the number of glyphs.
     *
     * @return the count
     */
    public int getLength() {
        return length;
    }

    /**
     * Returns a glyph.
     *
     * @param at the place in the run
     * @return the glyph index, or {@link #INVISIBLE}
     */
    public int getGlyph(int at) {
        return glyphs[at];
    }

    /**
     * Returns the first char that a glyph stands for.
     *
     * @param at the place in the run
     * @return the index
     */
    public int getStart(int at) {
        return starts[at];
    }

    /**
     * Returns the end of the chars that a glyph stands for.
     *
     * @param at the place in the run
     * @return the index after the last char
     */
    public int getEnd(int at) {
        return ends[at];
    }

    /**
     * Returns how far the pen moves after a glyph.
     *
     * @param at the place in the run
     * @return the advance in font units
     */
    public int getAdvance(int at) {
        return advances[at];
    }

    /**
     * Returns how far to the right of the pen a glyph is drawn.
     *
     * @param at the place in the run
     * @return the offset in font units
     */
    public int getOffsetX(int at) {
        return offsetsX[at];
    }

    /**
     * Returns how far above the baseline a glyph is drawn.
     *
     * @param at the place in the run
     * @return the offset in font units
     */
    public int getOffsetY(int at) {
        return offsetsY[at];
    }
}
