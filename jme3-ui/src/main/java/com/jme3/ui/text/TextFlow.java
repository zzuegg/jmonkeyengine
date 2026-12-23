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

import com.jme3.ui.font.ShapedText;
import com.jme3.ui.font.UiFont;
import com.jme3.ui.style.Styles.TextAlign;
import java.text.Bidi;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Lines that are made of several texts with different fonts and sizes, and of
 * boxes such as pictures. Places start at the top left corner and go down with
 * y.
 */
public final class TextFlow {

    /** The middle of capital letters above the baseline, in em. */
    private static final float MIDDLE = 0.36f;
    private static final char RIGHT_TO_LEFT_MARK = '\u200f';

    /** A text with one look, or a box. */
    public static final class Run {
        private final String text;
        private final UiFont font;
        private final float size;
        private final float lineSpacing;
        private final float letterSpacing;
        private final float width;
        private final float height;

        /**
         * Creates a text.
         *
         * @param text the text, where line feeds start new lines
         * @param font the font
         * @param size the font size
         * @param lineSpacing the distance between lines, as a multiple of the
         *     font's
         * @param letterSpacing the additional space between letters, in em
         */
        public Run(String text, UiFont font, float size, float lineSpacing, float letterSpacing) {
            this.text = text;
            this.font = font;
            this.size = size;
            this.lineSpacing = lineSpacing;
            this.letterSpacing = letterSpacing;
            width = 0;
            height = 0;
        }

        /**
         * Creates a box, whose center is level with that of the capital letters
         * beside it.
         *
         * @param width the width
         * @param height the height
         * @param size the size of the font around it
         */
        public Run(float width, float height, float size) {
            text = String.valueOf(TextLayout.OBJECT);
            font = null;
            this.size = size;
            lineSpacing = 1;
            letterSpacing = 0;
            this.width = width;
            this.height = height;
        }

        private TextLayout layout(String part) {
            return new TextLayout(part, font, size, lineSpacing, letterSpacing, Float.POSITIVE_INFINITY, false, false);
        }
    }

    /** The part of a run that is in one line and has one direction. */
    public static final class Piece {
        private final int run;
        private final int start;
        private final int end;
        private final TextLayout layout;
        /** How many chars the layout has before those of the piece. */
        private final int added;
        private final float width;
        private float x;
        private float y;
        private float height;

        private Piece(int run, int start, int end, TextLayout layout, int added, float width) {
            this.run = run;
            this.start = start;
            this.end = end;
            this.layout = layout;
            this.added = added;
            this.width = width;
        }

        /**
         * Returns which run this is from.
         *
         * @return the index of the run
         */
        public int getRun() {
            return run;
        }

        /**
         * Returns the text to draw.
         *
         * @return the text in one line, or null for a box
         */
        public TextLayout getLayout() {
            return layout;
        }

        /**
         * Returns how many chars of {@link #getLayout()} to draw if only the
         * start of the whole text is visible.
         *
         * @param visible the number of visible chars of all runs together
         * @return the number of chars, which can be larger than the text
         */
        public int getVisible(int visible) {
            return visible <= start ? 0 : visible >= end ? Integer.MAX_VALUE : visible - start + added;
        }

        /**
         * Returns where the piece starts.
         *
         * @return the index of its first char in {@link TextFlow#getText()}
         */
        public int getStart() {
            return start;
        }

        /**
         * Returns where the piece ends.
         *
         * @return the index after its last char in {@link TextFlow#getText()}
         */
        public int getEnd() {
            return end;
        }

        /**
         * Returns the left edge.
         *
         * @return the distance from the left
         */
        public float getX() {
            return x;
        }

        /**
         * Returns the top edge.
         *
         * @return the distance from the top
         */
        public float getY() {
            return y;
        }

        /**
         * Returns the width.
         *
         * @return the width
         */
        public float getWidth() {
            return width;
        }

        /**
         * Returns the height.
         *
         * @return the height
         */
        public float getHeight() {
            return height;
        }
    }

    private final List<Run> runs;
    private final String text;
    /** Where each run starts in the whole text, and the end. */
    private final int[] starts;
    private final List<Piece> pieces = new ArrayList<>();
    private int lineCount;
    private float width;
    private float height;
    private int[] linePieces = new int[8];
    private float[] lineWidths = new float[8];
    private boolean[] lineRightToLeft = new boolean[8];

    /**
     * Lays out some texts and boxes behind each other.
     *
     * @param runs the texts and boxes
     * @param maxWidth the width at which lines are broken, or infinity
     */
    public TextFlow(List<Run> runs, float maxWidth) {
        this.runs = runs;
        StringBuilder sb = new StringBuilder();
        starts = new int[runs.size() + 1];
        for (int i = 0; i < runs.size(); i++) {
            starts[i] = sb.length();
            sb.append(runs.get(i).text);
        }
        text = sb.toString();
        starts[runs.size()] = text.length();
        int start = 0;
        int end;
        do {
            end = text.indexOf('\n', start);
            end = end < 0 ? text.length() : end;
            if (!runs.isEmpty()) {
                addParagraph(start, end, maxWidth);
            }
            start = end + 1;
        } while (end < text.length());
    }

    /** Returns the last run that starts at or before a char, and has some of the text. */
    private int runAt(int at) {
        int i = Arrays.binarySearch(starts, 0, runs.size(), at);
        i = i < 0 ? -i - 2 : i;
        // Empty texts start at the same place as what follows them.
        while (i + 1 < runs.size() && starts[i + 1] <= at) {
            i++;
        }
        return i;
    }

    private void addParagraph(int start, int end, float maxWidth) {
        Bidi bidi = null;
        if (end > start && Bidi.requiresBidi(text.toCharArray(), start, end)) {
            bidi = new Bidi(text.substring(start, end), Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT);
        }
        if (maxWidth == Float.POSITIVE_INFINITY || start == end) {
            addLine(start, start, end, bidi);
            return;
        }
        float[] advances = measure(start, end);
        int from = start;
        while (from < end) {
            int to = TextLayout.findBreak(text, advances, start, from, end, maxWidth, this::spacingAt);
            int visibleEnd = to;
            // At the end of a paragraph, spaces only count as far as they fit.
            double length = -spacingAt(to - 1);
            for (int i = from; i < to && to == end; i++) {
                length += Math.max(0, advances[i - start]);
            }
            while (visibleEnd > from && TextLayout.isSpace(text.charAt(visibleEnd - 1))
                    && (to < end || length > maxWidth + 0.01f)) {
                visibleEnd--;
                length -= Math.max(0, advances[visibleEnd - start]);
            }
            addLine(start, from, visibleEnd, bidi);
            from = to;
        }
    }

    private double spacingAt(int at) {
        Run run = runs.get(runAt(at));
        return run.letterSpacing * run.size;
    }

    /** Returns the space for each char, or -1 if it belongs to the one before. */
    private float[] measure(int start, int end) {
        float[] advances = new float[end - start];
        Arrays.fill(advances, -1);
        for (int i = runAt(start); i < runs.size() && starts[i] < end; i++) {
            Run run = runs.get(i);
            int from = Math.max(start, starts[i]);
            int to = Math.min(end, starts[i + 1]);
            if (run.font == null) {
                advances[from - start] = run.width;
                continue;
            }
            if (from >= to) {
                continue;
            }
            float spacing = run.letterSpacing * run.size;
            ShapedText shaped = run.font.shape(text, from, to, spacing == 0);
            for (int g = 0; g < shaped.getGlyphCount(); g++) {
                int at = from - start + shaped.getCharIndex(g);
                float advance = shaped.getAdvance(g) * run.size;
                advances[at] = Math.max(0, advances[at]);
                advances[at] += advance == 0 ? 0 : advance + (advances[at] == 0 ? spacing : 0);
            }
        }
        return advances;
    }

    private void addLine(int paragraph, int from, int to, Bidi bidi) {
        int first = pieces.size();
        if (lineCount == lineWidths.length) {
            linePieces = Arrays.copyOf(linePieces, lineCount * 2);
            lineWidths = Arrays.copyOf(lineWidths, lineCount * 2);
            lineRightToLeft = Arrays.copyOf(lineRightToLeft, lineCount * 2);
        }
        List<Piece> line = new ArrayList<>();
        if (bidi == null) {
            addPieces(line, from, to, false);
        } else if (to > from) {
            Bidi part = bidi.createLineBidi(from - paragraph, to - paragraph);
            byte[] levels = new byte[part.getRunCount() + runs.size()];
            for (int i = 0; i < part.getRunCount(); i++) {
                int before = line.size();
                byte level = (byte) part.getRunLevel(i);
                addPieces(line, from + part.getRunStart(i), from + part.getRunLimit(i), level % 2 != 0);
                levels = levels.length < line.size() ? Arrays.copyOf(levels, line.size() * 2) : levels;
                Arrays.fill(levels, before, line.size(), level);
            }
            Piece[] ordered = line.toArray(new Piece[0]);
            Bidi.reorderVisually(levels, 0, ordered, 0, ordered.length);
            line = Arrays.asList(ordered);
        }
        float x = 0;
        float ascent = 0;
        float descent = 0;
        if (line.isEmpty()) {
            Run run = runs.get(runAt(Math.min(from, text.length())));
            TextLayout empty = run.font == null ? null : run.layout("");
            ascent = empty == null ? 0 : empty.getFirstBaseline();
            descent = empty == null ? 0 : empty.getLineHeight() - ascent;
        }
        for (Piece p : line) {
            p.x = x;
            x += p.width;
            Run run = runs.get(p.run);
            p.height = p.layout == null ? run.height : p.layout.getLineHeight();
            float above = p.layout == null ? Math.round(run.height * 0.5f + run.size * MIDDLE)
                    : p.layout.getFirstBaseline();
            p.y = -above;
            ascent = Math.max(ascent, above);
            descent = Math.max(descent, p.height - above);
        }
        for (Piece p : line) {
            p.y += height + ascent;
        }
        if (!line.isEmpty()) {
            Run last = runs.get(line.get(line.size() - 1).run);
            x -= last.letterSpacing * last.size;
        }
        pieces.addAll(line);
        linePieces[lineCount] = first;
        lineWidths[lineCount] = x;
        lineRightToLeft[lineCount++] = bidi != null && !bidi.baseIsLeftToRight();
        width = Math.max(width, x);
        height += (float) Math.ceil(ascent + descent);
    }

    private void addPieces(List<Piece> line, int from, int to, boolean rightToLeft) {
        for (int i = runAt(from); i < runs.size() && starts[i] < to; i++) {
            int start = Math.max(from, starts[i]);
            int end = Math.min(to, starts[i + 1]);
            Run run = runs.get(i);
            if (start >= end) {
                continue;
            }
            if (run.font == null) {
                line.add(new Piece(i, start, end, null, 0, run.width));
                continue;
            }
            String part = text.substring(start, end);
            // Signs between words have no direction of their own.
            boolean mark = rightToLeft && !new Bidi(part, Bidi.DIRECTION_LEFT_TO_RIGHT).isRightToLeft();
            TextLayout layout = run.layout(mark ? RIGHT_TO_LEFT_MARK + part : part);
            line.add(new Piece(i, start, end, layout, mark ? 1 : 0,
                    layout.getWidth() + run.letterSpacing * run.size));
        }
    }

    /**
     * Moves the lines to their side of a box. Call this once.
     *
     * @param align the side
     * @param boxWidth the width of the box
     */
    public void align(TextAlign align, float boxWidth) {
        for (int l = 0; l < lineCount; l++) {
            float free = boxWidth - lineWidths[l];
            boolean left = align == TextAlign.LEFT || align == (lineRightToLeft[l] ? TextAlign.END : TextAlign.START);
            float shift = left ? 0 : Math.round(align == TextAlign.CENTER ? free * 0.5f : free);
            int end = l + 1 < lineCount ? linePieces[l + 1] : pieces.size();
            for (int i = linePieces[l]; i < end; i++) {
                pieces.get(i).x += shift;
            }
        }
    }

    /**
     * Returns what to draw.
     *
     * @return the pieces of all lines
     */
    public List<Piece> getPieces() {
        return pieces;
    }

    /**
     * Returns the whole text, where the char U+FFFC stands for each box.
     *
     * @return the text
     */
    public String getText() {
        return text;
    }

    /**
     * Returns the number of lines.
     *
     * @return the number
     */
    public int getLineCount() {
        return lineCount;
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
        return height;
    }
}
