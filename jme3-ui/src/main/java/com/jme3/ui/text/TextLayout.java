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
package com.jme3.ui.text;

import com.jme3.ui.font.Glyph;
import com.jme3.ui.font.UiFont;
import com.jme3.ui.style.Styles.TextAlign;
import java.util.Arrays;

/**
 * Text that has been broken into lines, with the place of every glyph. Places
 * start at the top left corner and go down with y. Indexes count the chars of
 * the string.
 */
public final class TextLayout {

    private static final int ELLIPSIS = 0x2026;

    private final UiFont font;
    private final float size;
    private final float spacing;
    private final float lineHeight;
    private final float ascent;
    private final String text;
    private final boolean ellipsis;

    private Glyph[] glyphs = new Glyph[16];
    private float[] glyphX = new float[16];
    private int[] glyphLine = new int[16];
    private int glyphCount;

    /** The x of the caret before each char and after the last one, without alignment. */
    private final float[] caretX;
    private final int[] caretLine;
    private int[] lineStart = new int[4];
    private float[] lineWidth = new float[4];
    private float[] lineShift = new float[4];
    private int lineCount;
    private float width;

    /**
     * Lays out text.
     *
     * @param text the text, where line feeds start new lines
     * @param font the font
     * @param size the font size
     * @param lineSpacing the distance between lines, as a multiple of the font's
     * @param letterSpacing the additional space between letters, in em
     * @param maxWidth the width at which lines are broken or cut, or infinity
     * @param wrap true to break lines that are too long
     * @param ellipsis true to end a line that is too long with an ellipsis,
     *     instead of breaking it
     */
    public TextLayout(String text, UiFont font, float size, float lineSpacing, float letterSpacing,
            float maxWidth, boolean wrap, boolean ellipsis) {
        this.text = text;
        this.font = font;
        this.size = size;
        this.spacing = letterSpacing * size;
        // Whole units keep the baselines of all lines equally sharp.
        this.lineHeight = Math.max(1, Math.round(font.getLineHeight() * size * lineSpacing));
        float glyphHeight = (font.getAscent() + font.getDescent()) * size;
        this.ascent = Math.round((lineHeight - glyphHeight) * 0.5f + font.getAscent() * size);
        this.ellipsis = ellipsis;
        this.caretX = new float[text.length() + 1];
        this.caretLine = new int[text.length() + 1];
        layout(maxWidth, wrap && !ellipsis);
    }

    private void layout(float maxWidth, boolean wrap) {
        startLine(0);
        float x = 0;
        int previous = -1;
        int breakIndex = -1;
        int breakGlyph = 0;
        float breakWidth = 0;
        int i = 0;
        while (i < text.length()) {
            int c = text.codePointAt(i);
            int next = i + Character.charCount(c);
            if (c == '\n') {
                caret(i, x);
                endLine(x);
                startLine(next);
                x = 0;
                previous = -1;
                breakIndex = -1;
                i = next;
                continue;
            }
            if (c == '\r') {
                caret(i, x);
                i = next;
                continue;
            }
            boolean space = c == ' ' || c == '\t' || c == 0x200B;
            Glyph glyph = font.getGlyph(c == '\t' ? ' ' : c);
            float advance = c == 0x200B ? 0 : (c == '\t' ? 4 : 1) * glyph.getAdvance() * size + spacing;
            float kerning = previous < 0 ? 0 : font.getKerning(previous, c) * size;
            // Spaces may hang over the edge, because nobody sees them.
            if (wrap && !space && x + kerning + advance - spacing > maxWidth + 0.01f && i > lineStart[lineCount - 1]) {
                int from = breakIndex > lineStart[lineCount - 1] ? breakIndex : i;
                if (from == i) {
                    endLine(x);
                } else {
                    glyphCount = breakGlyph;
                    endLine(breakWidth);
                }
                startLine(from);
                x = 0;
                previous = -1;
                breakIndex = -1;
                i = from;
                continue;
            }
            caret(i, x + kerning);
            if (next > i + 1) {
                caret(i + 1, x + kerning);
            }
            if (glyph.isVisible() && !space) {
                add(glyph, x + kerning);
            }
            if (space && previous != ' ' && previous != '\t') {
                breakWidth = x;
            }
            x += kerning + advance;
            if (space || c == '-' || isIdeograph(c)) {
                breakIndex = next;
                breakGlyph = glyphCount;
                if (!space) {
                    breakWidth = x;
                }
            }
            previous = c;
            i = next;
        }
        caret(text.length(), x);
        endLine(x);
        if (ellipsis && maxWidth < Float.POSITIVE_INFINITY) {
            cut(maxWidth);
        }
        width = 0;
        for (int l = 0; l < lineCount; l++) {
            width = Math.max(width, lineWidth[l]);
        }
    }

    private static boolean isIdeograph(int c) {
        return c >= 0x2E80 && (c <= 0x9FFF || c >= 0xF900 && c <= 0xFAFF || c >= 0xFF00 && c <= 0xFF60
                || c >= 0x20000 && c <= 0x3FFFF || c >= 0xAC00 && c <= 0xD7AF);
    }

    /** Shortens lines that are too wide and puts an ellipsis at their end. */
    private void cut(float maxWidth) {
        Glyph dots = font.getGlyph(ELLIPSIS);
        float dotsWidth = dots.getAdvance() * size;
        int kept = 0;
        for (int line = 0, g = 0; line < lineCount; line++) {
            boolean tooWide = lineWidth[line] > maxWidth + 0.01f;
            float end = 0;
            for (; g < glyphCount && glyphLine[g] == line; g++) {
                float right = glyphX[g] + glyphs[g].getAdvance() * size;
                if (!tooWide || right <= maxWidth - dotsWidth) {
                    glyphs[kept] = glyphs[g];
                    glyphX[kept] = glyphX[g];
                    glyphLine[kept++] = line;
                    end = right;
                }
            }
            if (tooWide) {
                if (kept == g) {
                    // Nothing was dropped, so there is no free place for the dots.
                    kept = Math.max(0, kept - 1);
                }
                glyphs[kept] = dots;
                glyphX[kept] = end;
                glyphLine[kept++] = line;
                lineWidth[line] = Math.min(maxWidth, end + dotsWidth);
            }
        }
        glyphCount = kept;
    }

    private void caret(int index, float x) {
        caretX[index] = x;
        caretLine[index] = lineCount - 1;
    }

    private void add(Glyph glyph, float x) {
        if (glyphCount == glyphs.length) {
            glyphs = Arrays.copyOf(glyphs, glyphCount * 2);
            glyphX = Arrays.copyOf(glyphX, glyphCount * 2);
            glyphLine = Arrays.copyOf(glyphLine, glyphCount * 2);
        }
        glyphs[glyphCount] = glyph;
        glyphX[glyphCount] = x;
        glyphLine[glyphCount++] = lineCount - 1;
    }

    private void startLine(int index) {
        if (lineCount == lineStart.length) {
            lineStart = Arrays.copyOf(lineStart, lineCount * 2);
            lineWidth = Arrays.copyOf(lineWidth, lineCount * 2);
            lineShift = Arrays.copyOf(lineShift, lineCount * 2);
        }
        lineStart[lineCount++] = index;
    }

    private void endLine(float x) {
        lineWidth[lineCount - 1] = Math.max(0, x - spacing);
    }

    /**
     * Moves the lines to their side of a box.
     *
     * @param align the side
     * @param boxWidth the width of the box
     */
    public void align(TextAlign align, float boxWidth) {
        for (int l = 0; l < lineCount; l++) {
            float free = boxWidth - lineWidth[l];
            lineShift[l] = align == TextAlign.LEFT ? 0
                    : Math.round(align == TextAlign.CENTER ? free * 0.5f : free);
        }
    }

    /**
     * Returns the text.
     *
     * @return the text
     */
    public String getText() {
        return text;
    }

    /**
     * Returns the font.
     *
     * @return the font
     */
    public UiFont getFont() {
        return font;
    }

    /**
     * Returns the font size.
     *
     * @return the size
     */
    public float getSize() {
        return size;
    }

    /**
     * Returns the width of the widest line.
     *
     * @return the width
     */
    public float getWidth() {
        return width;
    }

    /**
     * Returns the height of all lines.
     *
     * @return the height
     */
    public float getHeight() {
        return lineCount * lineHeight;
    }

    /**
     * Returns the distance between lines.
     *
     * @return the height of one line
     */
    public float getLineHeight() {
        return lineHeight;
    }

    /**
     * Returns the number of lines.
     *
     * @return the number of lines (at least 1)
     */
    public int getLineCount() {
        return lineCount;
    }

    /**
     * Returns where a line starts in the text.
     *
     * @param line the line
     * @return the index of its first char
     */
    public int getLineStart(int line) {
        return lineStart[line];
    }

    /**
     * Returns where a line ends in the text.
     *
     * @param line the line
     * @return the index after its last char, without the line feed
     */
    public int getLineEnd(int line) {
        if (line == lineCount - 1) {
            return text.length();
        }
        int end = lineStart[line + 1];
        char last = end > lineStart[line] ? text.charAt(end - 1) : 'x';
        return last == '\n' || last == ' ' ? end - 1 : end;
    }

    /**
     * Returns the number of glyphs to draw.
     *
     * @return the number of glyphs
     */
    public int getGlyphCount() {
        return glyphCount;
    }

    /**
     * Returns a glyph.
     *
     * @param index the index of the glyph
     * @return the glyph
     */
    public Glyph getGlyph(int index) {
        return glyphs[index];
    }

    /**
     * Returns the place of the pen for a glyph.
     *
     * @param index the index of the glyph
     * @return the x of the pen
     */
    public float getGlyphX(int index) {
        return glyphX[index] + lineShift[glyphLine[index]];
    }

    /**
     * Returns the baseline of a glyph.
     *
     * @param index the index of the glyph
     * @return the y of its baseline
     */
    public float getGlyphBaseline(int index) {
        return glyphLine[index] * lineHeight + ascent;
    }

    /**
     * Returns the baseline of the first line.
     *
     * @return the y of the baseline
     */
    public float getFirstBaseline() {
        return ascent;
    }

    /**
     * Returns where the caret stands.
     *
     * @param index the index of the char after the caret
     * @return the x of the caret
     */
    public float getCaretX(int index) {
        return caretX[index] + lineShift[caretLine[index]];
    }

    /**
     * Returns the line that the caret is in.
     *
     * @param index the index of the char after the caret
     * @return the line
     */
    public int getCaretLine(int index) {
        return caretLine[index];
    }

    /**
     * Finds the caret position that is closest to a point.
     *
     * @param x the point
     * @param y the point
     * @return the index of the char after the caret
     */
    public int getIndexAt(float x, float y) {
        int line = Math.max(0, Math.min(lineCount - 1, (int) Math.floor(y / lineHeight)));
        int best = lineStart[line];
        int end = getLineEnd(line);
        for (int i = best; i <= end; i++) {
            if (i < text.length() && Character.isLowSurrogate(text.charAt(i)) && i > 0
                    && Character.isHighSurrogate(text.charAt(i - 1)) || caretLine[i] != line) {
                continue;
            }
            if (Math.abs(getCaretX(i) - x) <= Math.abs(getCaretX(best) - x)) {
                best = i;
            }
        }
        return best;
    }
}
