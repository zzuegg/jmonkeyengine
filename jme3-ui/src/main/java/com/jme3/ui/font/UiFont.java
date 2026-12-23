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

import com.jme3.texture.Texture2D;

/**
 * A scalable font whose glyphs are drawn from multi-channel signed distance
 * fields, so that one atlas stays sharp at every size and viewing angle.
 *
 * <p>Fonts are loaded through the asset manager, like every other asset:
 * <pre>UiFont font = (UiFont) assetManager.loadAsset("Interface/Fonts/Inter/Inter-Regular.ttf");</pre>
 *
 * <p>The atlas holds the median-coded shape in red, green and blue, and the
 * plain signed distance in alpha, which outlines, glows and soft shadows use.
 * In both, 0.5 is the edge, larger is inside, and one full step from 0 to 1
 * spans {@link #getDistanceRange()} texels.
 *
 * <p>Fonts are meant to be used from the render thread.
 */
public interface UiFont {

    /**
     * Returns the glyph for a Unicode code point, creating its atlas entry on
     * first use. A character that neither the font nor its fallbacks contain
     * gives the font's "missing" glyph.
     *
     * @param codePoint the Unicode code point
     * @return the glyph (not null)
     */
    Glyph getGlyph(int codePoint);

    /**
     * Returns the adjustment of the pen between two characters.
     *
     * @param leftCodePoint the first character
     * @param rightCodePoint the character that follows it
     * @return the adjustment in em, usually zero or negative
     */
    float getKerning(int leftCodePoint, int rightCodePoint);

    /**
     * Chooses and places the glyphs for one line of text. Unlike the methods for
     * single characters, this joins Arabic letters, forms ligatures, puts accents
     * on their letters, and orders text that runs from right to left. Texts that
     * were shaped recently are remembered.
     *
     * <p>Whether the line as a whole runs from left to right depends on the first
     * letter of its paragraph, which starts after the last line feed before it.
     * Line feeds inside the line take no space, and tabs that of four spaces.
     *
     * @param text the text
     * @param start the index of the first char of the line
     * @param end the index after the last char of the line
     * @return the glyphs, from left to right
     */
    default ShapedText shape(CharSequence text, int start, int end) {
        return shape(text, start, end, true);
    }

    /**
     * Chooses and places the glyphs for one line of text, like
     * {@link #shape(CharSequence, int, int)}, with or without optional ligatures.
     * Text with additional space between its letters should not have any. Those
     * that a script can not do without, as in Arabic, are always formed.
     *
     * @param text the text
     * @param start the index of the first char of the line
     * @param end the index after the last char of the line
     * @param ligatures true to form optional ligatures, such as "fi"
     * @return the glyphs, from left to right
     */
    ShapedText shape(CharSequence text, int start, int end, boolean ligatures);

    /**
     * Returns the height above the baseline that lines should reserve.
     *
     * @return the ascent in em (positive)
     */
    float getAscent();

    /**
     * Returns the depth below the baseline that lines should reserve.
     *
     * @return the descent in em (positive)
     */
    float getDescent();

    /**
     * Returns the distance between two baselines at normal line spacing.
     *
     * @return the line height in em
     */
    float getLineHeight();

    /**
     * Returns the width of the distance field ramp.
     *
     * @return the range in atlas texels
     */
    float getDistanceRange();

    /**
     * Returns the size at which the atlas stores glyphs.
     *
     * @return the number of atlas texels per em
     */
    float getAtlasEmSize();

    /**
     * Returns an atlas page. The texture object of a page never changes, but
     * its contents are updated when new glyphs are added.
     *
     * @param page the page index, as given by {@link Glyph#getPage()}
     * @return the texture (linear color space, bilinear filter, no mipmaps)
     */
    Texture2D getPage(int page);

    /**
     * Puts glyphs that were drawn in the background into the atlas. Call this
     * once per frame from the render thread. It costs nothing when there are none.
     */
    void update();
}
