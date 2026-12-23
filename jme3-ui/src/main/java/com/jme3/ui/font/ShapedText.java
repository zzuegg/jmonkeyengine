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
package com.jme3.ui.font;

/**
 * The glyphs of one line of text, from left to right as they are seen. All
 * sizes are in em, and char indexes count from the start of the line.
 *
 * <p>Several glyphs can stand for the same chars, such as a letter and its
 * accent, and one glyph can stand for several, such as a ligature. All chars of
 * the line belong to at least one glyph, even those that are not visible.
 *
 * <p>Shaped texts do not change, and are shared between callers.
 */
public final class ShapedText {

    private final Glyph[] glyphs;
    private final float[] x;
    private final float[] y;
    private final float[] advances;
    private final int[] starts;
    private final int[] counts;
    private final boolean[] rightToLeft;
    private final float width;
    private final boolean baseRightToLeft;

    ShapedText(Glyph[] glyphs, float[] x, float[] y, float[] advances, int[] starts, int[] counts,
            boolean[] rightToLeft, float width, boolean baseRightToLeft) {
        this.glyphs = glyphs;
        this.x = x;
        this.y = y;
        this.advances = advances;
        this.starts = starts;
        this.counts = counts;
        this.rightToLeft = rightToLeft;
        this.width = width;
        this.baseRightToLeft = baseRightToLeft;
    }

    /**
     * Returns the number of glyphs.
     *
     * @return the count
     */
    public int getGlyphCount() {
        return glyphs.length;
    }

    /**
     * Returns a glyph.
     *
     * @param index the place of the glyph, counted from the left
     * @return the glyph (not null, but possibly not visible)
     */
    public Glyph getGlyph(int index) {
        return glyphs[index];
    }

    /**
     * Returns where to draw a glyph, including kerning. This takes the place of
     * the pen for the edges of {@link Glyph}.
     *
     * @param index the place of the glyph, counted from the left
     * @return the distance to the right from the start of the line
     */
    public float getX(int index) {
        return x[index];
    }

    /**
     * Returns how high to draw a glyph. This is only different from zero for
     * marks.
     *
     * @param index the place of the glyph, counted from the left
     * @return the height above the baseline
     */
    public float getY(int index) {
        return y[index];
    }

    /**
     * Returns the space that a glyph takes in the line, including kerning. Marks
     * take none.
     *
     * @param index the place of the glyph, counted from the left
     * @return the advance
     */
    public float getAdvance(int index) {
        return advances[index];
    }

    /**
     * Returns the first char that a glyph stands for.
     *
     * @param index the place of the glyph, counted from the left
     * @return the index of the char in the line
     */
    public int getCharIndex(int index) {
        return starts[index];
    }

    /**
     * Returns how many chars a glyph stands for.
     *
     * @param index the place of the glyph, counted from the left
     * @return the number of chars (at least 1)
     */
    public int getCharCount(int index) {
        return counts[index];
    }

    /**
     * Returns the direction of the text that a glyph belongs to.
     *
     * @param index the place of the glyph, counted from the left
     * @return true if the next character is on its left
     */
    public boolean isRightToLeft(int index) {
        return rightToLeft[index];
    }

    /**
     * Returns the direction of the line as a whole, which also decides the side
     * on which it starts.
     *
     * @return true if the line runs from right to left
     */
    public boolean isRightToLeft() {
        return baseRightToLeft;
    }

    /**
     * Returns the width of the line.
     *
     * @return the sum of all advances
     */
    public float getWidth() {
        return width;
    }
}
