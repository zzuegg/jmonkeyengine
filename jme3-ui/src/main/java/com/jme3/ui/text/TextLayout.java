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
import com.jme3.ui.font.ShapedText;
import com.jme3.ui.font.UiFont;
import com.jme3.ui.style.Styles.TextAlign;
import java.util.Arrays;
import java.util.function.IntToDoubleFunction;

/**
 * Text that has been broken into lines, with the place of every glyph. Places
 * start at the top left corner and go down with y. Indexes count the chars of
 * the string.
 */
public final class TextLayout {

    private static final String ELLIPSIS = "\u2026";
    /** Characters that must not start a line in Chinese and Japanese. */
    private static final String NOT_FIRST = "\u3001\u3002\uff0c\uff0e\uff1a\uff1b\uff01\uff1f\u300d\u300f"
            + "\uff09\u3011\u3009\u300b\u3015\u30fc\u3005\u3041\u3043\u3045\u3047\u3049\u3063\u3083"
            + "\u3085\u3087\u30a1\u30a3\u30a5\u30a7\u30a9\u30c3\u30e3\u30e5\u30e7";

    /** Stands for a picture or another box in the text. */
    static final char OBJECT = '\ufffc';
    /** What stays together with a box behind it, and with one before it. */
    private static final String BEFORE_OBJECT = "([{\u00a0\u201c\"";
    private static final String AFTER_OBJECT = ")]}\u00a0\u201d\",.;:!?\u2026\u3001\u3002\uff0c\uff01\uff1f";

    private static final int ZERO_WIDTH_JOINER = 0x200D;

    private final UiFont font;
    private final float size;
    private final float spacing;
    private final float lineHeight;
    private final float ascent;
    private final String text;
    private final boolean ellipsis;

    private Glyph[] glyphs = new Glyph[16];
    private float[] glyphX = new float[16];
    private float[] glyphY = new float[16];
    private int[] glyphLine = new int[16];
    private int[] glyphChar = new int[16];
    private int glyphCount;

    /**
     * The x of the edge where each char starts, and of the caret after the last
     * one, without alignment. That is the right edge if the text runs to the left.
     */
    private final float[] caretX;
    /** The x of the edge where each char ends. */
    private final float[] endX;
    private final int[] caretLine;
    private int[] lineStart = new int[4];
    private float[] lineWidth = new float[4];
    private float[] lineShift = new float[4];
    private boolean[] lineRightToLeft = new boolean[4];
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
        this.endX = new float[text.length() + 1];
        this.caretLine = new int[text.length() + 1];
        layout(maxWidth, wrap && !ellipsis);
    }

    private void layout(float maxWidth, boolean wrap) {
        int start = 0;
        int end;
        do {
            end = text.indexOf('\n', start);
            end = end < 0 ? text.length() : end;
            addParagraph(start, end, maxWidth, wrap);
            start = end + 1;
        } while (end < text.length());
        width = 0;
        for (int l = 0; l < lineCount; l++) {
            width = Math.max(width, lineWidth[l]);
        }
    }

    /** Adds the text between two line feeds. */
    private void addParagraph(int start, int end, float maxWidth, boolean wrap) {
        ShapedText whole = font.shape(text, start, end, spacing == 0);
        if (!wrap && !ellipsis || maxWidth == Float.POSITIVE_INFINITY) {
            addLine(whole, start, end, end, 0);
            return;
        }
        // The space that each cluster of chars takes, at its first char; -1 for the other chars.
        float[] advances = new float[end - start];
        Arrays.fill(advances, -1);
        float total = -spacing;
        for (int g = 0; g < whole.getGlyphCount(); g++) {
            int at = whole.getCharIndex(g);
            float advance = whole.getAdvance(g) * size;
            if (advances[at] < 0) {
                advances[at] = 0;
            }
            if (advances[at] == 0 && advance != 0) {
                advance += spacing;
            }
            advances[at] += advance;
            total += advance;
        }
        if (total <= maxWidth + 0.01f) {
            addLine(whole, start, end, end, 0);
        } else if (ellipsis) {
            addCutLine(advances, start, end, maxWidth);
        } else {
            int from = start;
            while (from < end) {
                int to = findBreak(text, advances, start, from, end, maxWidth, i -> spacing);
                int visibleEnd = to;
                while (visibleEnd > from && isSpace(text.charAt(visibleEnd - 1))) {
                    visibleEnd--;
                }
                addLine(font.shape(text, from, to, spacing == 0), from, to, visibleEnd, to == end ? maxWidth : 0);
                from = to;
            }
        }
    }

    /**
     * Returns the index after the last char that fits into a line.
     *
     * @param spacing the space after the letter at an index, which can hang over the edge
     * @param advances the space for each char from start on, and -1 for those that belong to the one before
     */
    static int findBreak(CharSequence text, float[] advances, int start, int from, int end, float maxWidth,
            IntToDoubleFunction spacing) {
        float x = 0;
        int best = -1;
        int i = from;
        while (i < end) {
            int c = Character.codePointAt(text, i);
            int next = i + 1;
            while (next < end && advances[next - start] < 0) {
                next++;
            }
            float advance = Math.max(0, advances[i - start]);
            boolean space = isSpace(c);
            boolean ideograph = isIdeograph(c);
            if (ideograph && i > from && NOT_FIRST.indexOf(c) < 0) {
                best = i;
            }
            boolean object = c == OBJECT;
            if (object && i > from && BEFORE_OBJECT.indexOf(text.charAt(i - 1)) < 0) {
                best = i;
            }
            // Spaces may hang over the edge, because nobody sees them.
            if (!space && i > from && x + advance - spacing.applyAsDouble(i) > maxWidth + 0.01f) {
                return best > from ? best : i;
            }
            x += advance;
            if (space || c == '-' || ideograph && next < end && NOT_FIRST.indexOf(text.charAt(next)) < 0
                    || object && next < end && AFTER_OBJECT.indexOf(text.charAt(next)) < 0) {
                best = next;
            }
            i = next;
        }
        return end;
    }

    static boolean isSpace(int c) {
        return c == ' ' || c == '\t' || c == 0x200B;
    }

    private static boolean isIdeograph(int c) {
        return c >= 0x2E80 && (c <= 0x9FFF || c >= 0xF900 && c <= 0xFAFF || c >= 0xFF00 && c <= 0xFF60
                || c >= 0x20000 && c <= 0x3FFFF || c >= 0xAC00 && c <= 0xD7AF);
    }

    /** Adds the start of a line that is too long, and an ellipsis. */
    private void addCutLine(float[] advances, int start, int end, float maxWidth) {
        float x = font.shape(ELLIPSIS, 0, 1).getWidth() * size;
        int kept = start;
        while (kept < end && x + Math.max(0, advances[kept - start]) <= maxWidth + 0.01f) {
            x += Math.max(0, advances[kept - start]);
            kept++;
            while (kept < end && advances[kept - start] < 0) {
                kept++;
            }
        }
        String shown = text.substring(start, kept) + ELLIPSIS;
        addLine(font.shape(shown, 0, shown.length(), spacing == 0), start, kept, kept, 0);
        int line = lineCount - 1;
        lineWidth[line] = Math.min(maxWidth, lineWidth[line]);
        Arrays.fill(caretX, kept, end + 1, caretX[kept]);
        Arrays.fill(endX, kept, end + 1, caretX[kept]);
        Arrays.fill(caretLine, kept, end + 1, line);
    }

    /**
     * Adds a line.
     *
     * @param line the glyphs, which may include more chars than the line has
     * @param from the index of the first char
     * @param to the index after the last char
     * @param visibleEnd the index after the last char that is not a space at
     *     which the line was broken
     * @param minWidth the width up to which the spaces after that count
     */
    private void addLine(ShapedText line, int from, int to, int visibleEnd, float minWidth) {
        startLine(from, line.isRightToLeft());
        int firstGlyph = glyphCount;
        float added = 0; // letter spacing so far
        float pen = 0;
        float hanging = 0;
        float dots = 0;
        int next;
        for (int g = 0; g < line.getGlyphCount(); g = next) {
            int start = from + line.getCharIndex(g);
            float advance = 0;
            for (next = g; next < line.getGlyphCount() && from + line.getCharIndex(next) == start; next++) {
                Glyph glyph = line.getGlyph(next);
                if (glyph.isVisible()) {
                    addGlyph(glyph, line.getX(next) * size + added, line.getY(next) * size, start);
                }
                advance += line.getAdvance(next) * size;
            }
            if (advance != 0) {
                advance += spacing;
                added += spacing;
            }
            if (start < to) {
                placeChars(start, Math.min(to, start + line.getCharCount(g)), pen, advance, line.isRightToLeft(g));
            } else {
                dots = advance; // the ellipsis after the chars of the line
            }
            hanging += start >= visibleEnd && start < to ? advance : 0;
            pen += advance;
        }
        float full = Math.max(0, pen - spacing);
        float visible = Math.max(0, full - hanging);
        lineWidth[lineCount - 1] = Math.max(visible, Math.min(full, minWidth));
        caretX[to] = line.isRightToLeft() ? dots : pen - dots;
        caretLine[to] = lineCount - 1;
        float shift = lineWidth[lineCount - 1] - full;
        if (line.isRightToLeft() && shift != 0) {
            // The spaces hang over the left edge.
            for (int g = firstGlyph; g < glyphCount; g++) {
                glyphX[g] += shift;
            }
            for (int i = from; i < to; i++) {
                caretX[i] += shift;
                endX[i] += shift;
            }
            caretX[to] += shift;
        }
    }

    /** Sets the edges of chars that are drawn together, such as those of a ligature. */
    private void placeChars(int start, int end, float left, float advance, boolean rightToLeft) {
        int parts = 1;
        for (int i = start + 1; i < end; i++) {
            parts += isCaretStop(text, i) ? 1 : 0;
        }
        float step = (rightToLeft ? -advance : advance) / parts;
        float x = rightToLeft ? left + advance : left;
        for (int i = start; i < end; i++) {
            if (i > start && isCaretStop(text, i)) {
                x += step;
            }
            caretX[i] = x;
            endX[i] = x + step;
            caretLine[i] = lineCount - 1;
        }
    }

    /**
     * Tells whether a caret can stand before a char. It can not inside of what
     * readers see as one character, such as a letter and its accent.
     *
     * @param text the text
     * @param index the index of the char
     * @return true if a character starts there, or if the text ends there
     */
    public static boolean isCaretStop(CharSequence text, int index) {
        if (index <= 0 || index >= text.length()) {
            return true;
        }
        char c = text.charAt(index);
        char before = text.charAt(index - 1);
        if (c < 0x300 || before == '\n') {
            return c != '\n' || before != '\r';
        }
        if (before == ZERO_WIDTH_JOINER || c == ZERO_WIDTH_JOINER
                || Character.isLowSurrogate(c) && Character.isHighSurrogate(before)) {
            return false;
        }
        int codePoint = Character.codePointAt(text, index);
        int type = Character.getType(codePoint);
        return type != Character.NON_SPACING_MARK && type != Character.ENCLOSING_MARK
                && type != Character.COMBINING_SPACING_MARK
                && (codePoint < 0x1f3fb || codePoint > 0x1f3ff); // skin tones
    }

    private void addGlyph(Glyph glyph, float x, float y, int charIndex) {
        if (glyphCount == glyphs.length) {
            glyphs = Arrays.copyOf(glyphs, glyphCount * 2);
            glyphX = Arrays.copyOf(glyphX, glyphCount * 2);
            glyphY = Arrays.copyOf(glyphY, glyphCount * 2);
            glyphLine = Arrays.copyOf(glyphLine, glyphCount * 2);
            glyphChar = Arrays.copyOf(glyphChar, glyphCount * 2);
        }
        glyphs[glyphCount] = glyph;
        glyphX[glyphCount] = x;
        glyphY[glyphCount] = y;
        glyphChar[glyphCount] = charIndex;
        glyphLine[glyphCount++] = lineCount - 1;
    }

    private void startLine(int index, boolean rightToLeft) {
        if (lineCount == lineStart.length) {
            lineStart = Arrays.copyOf(lineStart, lineCount * 2);
            lineWidth = Arrays.copyOf(lineWidth, lineCount * 2);
            lineShift = Arrays.copyOf(lineShift, lineCount * 2);
            lineRightToLeft = Arrays.copyOf(lineRightToLeft, lineCount * 2);
        }
        lineRightToLeft[lineCount] = rightToLeft;
        lineStart[lineCount++] = index;
    }

    /**
     * Moves the lines to their side of a box.
     *
     * @param align the side
     * @param boxWidth the width of the box, or infinity for one that just fits
     */
    public void align(TextAlign align, float boxWidth) {
        float box = boxWidth == Float.POSITIVE_INFINITY ? width : boxWidth;
        for (int l = 0; l < lineCount; l++) {
            float free = box - lineWidth[l];
            boolean left = align == TextAlign.LEFT || align == (lineRightToLeft[l] ? TextAlign.END : TextAlign.START);
            lineShift[l] = left ? 0 : Math.round(align == TextAlign.CENTER ? free * 0.5f : free);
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

    /** Returns the index after the last char of a line that is not a space at which the line was broken. */
    int getVisibleEnd(int line) {
        int end = getLineEnd(line);
        boolean broken = line < lineCount - 1 && text.charAt(lineStart[line + 1] - 1) != '\n';
        while (broken && end > lineStart[line] && isSpace(text.charAt(end - 1))) {
            end--;
        }
        return end;
    }

    /**
     * Returns the places for a line below or through some text.
     *
     * @param line the line
     * @param limit the index of the first char that is not drawn
     * @return the left and the right edge of each place, one after the other
     */
    public float[] getDecorationRanges(int line, int limit) {
        return getRanges(line, lineStart[line], Math.min(limit, getVisibleEnd(line)));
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
     * Returns the text that a glyph stands for.
     *
     * @param index the index of the glyph
     * @return the index of its first char
     */
    public int getGlyphChar(int index) {
        return glyphChar[index];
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
        return glyphLine[index] * lineHeight + ascent - glyphY[index];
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
     * Returns the direction of a line.
     *
     * @param line the line
     * @return true if it starts at the right, as in Arabic or Hebrew
     */
    public boolean isRightToLeft(int line) {
        return lineRightToLeft[line];
    }

    /**
     * Returns the places that some chars of a line take, to mark them. That can
     * be more than one if the text runs in both directions.
     *
     * @param line the line
     * @param start the index of the first char
     * @param end the index after the last char
     * @return the left and the right edge of each place, one after the other
     */
    public float[] getRanges(int line, int start, int end) {
        float[] ranges = new float[2];
        int count = 0;
        for (int i = start; i < end; i++) {
            float left = Math.min(caretX[i], endX[i]) + lineShift[line];
            float right = Math.max(caretX[i], endX[i]) + lineShift[line];
            if (count > 0 && left <= ranges[count - 1] + 0.01f && right >= ranges[count - 2] - 0.01f) {
                ranges[count - 2] = Math.min(ranges[count - 2], left);
                ranges[count - 1] = Math.max(ranges[count - 1], right);
            } else {
                ranges = count == ranges.length ? Arrays.copyOf(ranges, count * 2) : ranges;
                ranges[count++] = left;
                ranges[count++] = right;
            }
        }
        return Arrays.copyOf(ranges, count);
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
            if (caretLine[i] != line || !isCaretStop(text, i)) {
                continue;
            }
            if (Math.abs(getCaretX(i) - x) <= Math.abs(getCaretX(best) - x)) {
                best = i;
            }
        }
        return best;
    }
}
