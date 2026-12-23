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
 * One glyph of a {@link UiFont}: where its picture sits in the atlas, and how
 * it is placed relative to the pen. All plane values are in em, with y pointing
 * up and the baseline at zero, so multiplying them by the font size gives the
 * size on the panel.
 */
public final class Glyph {

    private final int index;
    private final float advance;
    private final int page;
    private final float left;
    private final float bottom;
    private final float right;
    private final float top;
    private final float u0;
    private final float v0;
    private final float u1;
    private final float v1;

    /**
     * Creates a glyph that has a picture.
     *
     * @param index the index of the glyph in its font
     * @param advance the pen advance, in em
     * @param page the atlas page that holds the picture
     * @param left left edge of the quad, in em
     * @param bottom bottom edge of the quad, in em
     * @param right right edge of the quad, in em
     * @param top top edge of the quad, in em
     * @param u0 texture coordinate of the left edge
     * @param v0 texture coordinate of the bottom edge
     * @param u1 texture coordinate of the right edge
     * @param v1 texture coordinate of the top edge
     */
    public Glyph(int index, float advance, int page, float left, float bottom, float right, float top,
            float u0, float v0, float u1, float v1) {
        this.index = index;
        this.advance = advance;
        this.page = page;
        this.left = left;
        this.bottom = bottom;
        this.right = right;
        this.top = top;
        this.u0 = u0;
        this.v0 = v0;
        this.u1 = u1;
        this.v1 = v1;
    }

    /**
     * Creates a glyph that only moves the pen, such as a space.
     *
     * @param index the index of the glyph in its font
     * @param advance the pen advance, in em
     */
    public Glyph(int index, float advance) {
        this(index, advance, -1, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    /**
     * Tells whether there is anything to draw.
     *
     * @return true if the glyph has a picture in the atlas
     */
    public boolean isVisible() {
        return page >= 0;
    }

    /**
     * Returns the index of the glyph in its font.
     *
     * @return the glyph index
     */
    public int getIndex() {
        return index;
    }

    /**
     * Returns how far the pen moves after this glyph.
     *
     * @return the advance in em
     */
    public float getAdvance() {
        return advance;
    }

    /**
     * Returns the atlas page that holds the picture.
     *
     * @return the page index, or -1 if there is no picture
     */
    public int getPage() {
        return page;
    }

    /**
     * Returns the left edge of the quad.
     *
     * @return the offset from the pen in em
     */
    public float getLeft() {
        return left;
    }

    /**
     * Returns the bottom edge of the quad.
     *
     * @return the offset from the baseline in em
     */
    public float getBottom() {
        return bottom;
    }

    /**
     * Returns the right edge of the quad.
     *
     * @return the offset from the pen in em
     */
    public float getRight() {
        return right;
    }

    /**
     * Returns the top edge of the quad.
     *
     * @return the offset from the baseline in em
     */
    public float getTop() {
        return top;
    }

    /**
     * Returns the texture coordinate of the left edge.
     *
     * @return u, from 0 to 1
     */
    public float getU0() {
        return u0;
    }

    /**
     * Returns the texture coordinate of the bottom edge.
     *
     * @return v, from 0 to 1
     */
    public float getV0() {
        return v0;
    }

    /**
     * Returns the texture coordinate of the right edge.
     *
     * @return u, from 0 to 1
     */
    public float getU1() {
        return u1;
    }

    /**
     * Returns the texture coordinate of the top edge.
     *
     * @return v, from 0 to 1
     */
    public float getV1() {
        return v1;
    }
}
