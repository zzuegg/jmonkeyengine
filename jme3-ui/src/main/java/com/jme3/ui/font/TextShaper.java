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

import com.jme3.ui.font.outline.FontFile;
import com.jme3.ui.font.outline.GlyphRun;
import java.text.Bidi;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * Splits lines into runs of one font, script and direction, lets the fonts
 * shape them, and puts the results together.
 */
final class TextShaper {

    private static final int CACHE_SIZE = 4096;
    private static final int TAB_SPACES = 4;
    private static final char FIRST_RIGHT_TO_LEFT = 0x590;
    private static final String MIRRORED = "()<>[]{}\u00ab\u00bb\u2039\u203a\u2264\u2265\u2045\u2046"
            + "\u207d\u207e\u208d\u208e\u2208\u220b\u226a\u226b\u2282\u2283\u2286\u2287\u2308\u2309\u230a\u230b"
            + "\u27e8\u27e9\u27ea\u27eb\u3008\u3009\u300a\u300b\u300c\u300d\u300e\u300f\u3010\u3011\u3014\u3015";
    /** The dots of shin, dagesh, rafe and holam come before the other points. */
    private static final String HEBREW_MARKS = "\u05c1\u05c2\u05bc\u05bf\u05b9\u05ba\u05b1\u05b2\u05b3\u05b5\u05b6"
            + "\u05b7\u05b8\u05c7\u05b0\u05b4\u05bb\u05bd";
    private static final Glyph NOTHING = new Glyph(0, 0);

    private final FontFile[] files;
    private final IntFunction<Glyph> glyphSource;
    private final Map<Key, ShapedText> cache = new LinkedHashMap<Key, ShapedText>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, ShapedText> eldest) {
            return size() > CACHE_SIZE;
        }
    };
    /** Always the same object, so that looking up a text creates nothing. */
    private final Key lookupKey = new Key();
    /** Runs that are used again for each text. */
    private final List<Segment> segments = new ArrayList<>();
    private int numSegments;

    /**
     * Creates a shaper.
     *
     * @param files the main font, then its fallbacks
     * @param glyphSource gives the glyph for the number of a font in the upper
     *     and a glyph index in the lower 16 bits
     */
    TextShaper(FontFile[] files, IntFunction<Glyph> glyphSource) {
        this.files = files;
        this.glyphSource = glyphSource;
    }

    ShapedText shape(CharSequence text, int start, int end, boolean ligatures) {
        if (start < 0 || end < start || end > text.length()) {
            throw new IndexOutOfBoundsException("Can not shape " + start + " to " + end + " of " + text.length());
        }
        boolean rightToLeft = isParagraphRightToLeft(text, start);
        byte[] levels = levelsInParagraph(text, start, end, rightToLeft);
        lookupKey.set(text, start, end, rightToLeft, ligatures, levels);
        ShapedText shaped = cache.get(lookupKey);
        lookupKey.text = null;
        if (shaped == null) {
            String line = text.subSequence(start, end).toString();
            shaped = shape(line, rightToLeft, ligatures, levels);
            Key key = new Key();
            key.set(line, 0, line.length(), rightToLeft, ligatures, levels);
            cache.put(key, shaped);
        }
        return shaped;
    }

    /**
     * Returns the direction levels of a part of a paragraph, or null if the part
     * can be read on its own. Signs between words can depend on what is before
     * and after the part.
     */
    private static byte[] levelsInParagraph(CharSequence text, int start, int end, boolean rightToLeft) {
        boolean both = rightToLeft;
        int from = start;
        while (from > 0 && text.charAt(from - 1) != '\n') {
            both |= text.charAt(--from) >= FIRST_RIGHT_TO_LEFT;
        }
        int to = start;
        while (to < text.length() && text.charAt(to) != '\n') {
            both |= text.charAt(to++) >= FIRST_RIGHT_TO_LEFT;
        }
        if (!both || start == end || from == start && to == end) {
            return null;
        }
        char[] chars = text.subSequence(from, to).toString().toCharArray();
        if (!rightToLeft && !Bidi.requiresBidi(chars, 0, chars.length)) {
            return null;
        }
        Bidi line = new Bidi(chars, 0, null, 0, chars.length, rightToLeft ? Bidi.DIRECTION_RIGHT_TO_LEFT
                : Bidi.DIRECTION_LEFT_TO_RIGHT).createLineBidi(start - from, end - from);
        byte[] levels = new byte[end - start];
        for (int i = 0; i < line.getRunCount(); i++) {
            Arrays.fill(levels, line.getRunStart(i), line.getRunLimit(i), (byte) line.getRunLevel(i));
        }
        return levels;
    }

    private static boolean isParagraphRightToLeft(CharSequence text, int start) {
        int at = start;
        while (at > 0 && text.charAt(at - 1) != '\n') {
            at--;
        }
        while (at < text.length() && text.charAt(at) != '\n') {
            int codePoint = Character.codePointAt(text, at);
            switch (Character.getDirectionality(codePoint)) {
                case Character.DIRECTIONALITY_LEFT_TO_RIGHT:
                    return false;
                case Character.DIRECTIONALITY_RIGHT_TO_LEFT:
                case Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC:
                    return true;
                default:
                    at += Character.charCount(codePoint);
                    break;
            }
        }
        return false;
    }

    private ShapedText shape(String line, boolean rightToLeft, boolean ligatures, byte[] charLevels) {
        numSegments = 0;
        char[] chars = line.toCharArray();
        if (charLevels != null) {
            List<int[]> runs = new ArrayList<>();
            for (int i = 0; i < chars.length; i++) {
                if (i == 0 || charLevels[i] != charLevels[i - 1]) {
                    runs.add(new int[]{i, i});
                }
                runs.get(runs.size() - 1)[1] = i + 1;
            }
            byte[] levels = new byte[runs.size()];
            for (int i = 0; i < levels.length; i++) {
                levels[i] = charLevels[runs.get(i)[0]];
            }
            Object[] order = runs.toArray();
            Bidi.reorderVisually(levels, 0, order, 0, order.length);
            for (Object o : order) {
                int[] run = (int[]) o;
                addSegments(line, run[0], run[1], (charLevels[run[0]] & 1) != 0, ligatures);
            }
        } else if (!rightToLeft && !Bidi.requiresBidi(chars, 0, chars.length)) {
            addSegments(line, 0, chars.length, false, ligatures);
        } else if (chars.length > 0) {
            Bidi bidi = new Bidi(chars, 0, null, 0, chars.length,
                    rightToLeft ? Bidi.DIRECTION_RIGHT_TO_LEFT : Bidi.DIRECTION_LEFT_TO_RIGHT);
            int count = bidi.getRunCount();
            byte[] levels = new byte[count];
            Integer[] order = new Integer[count];
            for (int i = 0; i < count; i++) {
                levels[i] = (byte) bidi.getRunLevel(i);
                order[i] = i;
            }
            Bidi.reorderVisually(levels, 0, order, 0, count);
            for (int run : order) {
                boolean backwards = (levels[run] & 1) != 0;
                addSegments(line, bidi.getRunStart(run), bidi.getRunLimit(run), backwards, ligatures);
            }
        }
        return join(line, rightToLeft);
    }

    /** Splits a part with one direction into segments, and adds them from left to right. */
    private void addSegments(String line, int start, int end, boolean rightToLeft, boolean ligatures) {
        int first = numSegments;
        Segment segment = null;
        int at = start;
        while (at < end) {
            int codePoint = line.codePointAt(at);
            int next = at + Character.charCount(codePoint);
            int following = next < end ? line.codePointAt(next) : 0;
            boolean hasMarks = GlyphRun.isMark(following);
            while (GlyphRun.isMark(following)) {
                next += Character.charCount(following);
                following = next < end ? line.codePointAt(next) : 0;
            }
            String cluster = hasMarks ? line.substring(at, next) : null;
            int file;
            if (hasMarks) {
                cluster = compose(cluster);
                file = findFile(cluster);
            } else {
                codePoint = rightToLeft ? mirror(codePoint) : codePoint;
                file = findFile(codePoint);
            }
            String script = scriptOf(codePoint);
            if (segment == null || segment.file != file
                    || script != null && segment.script != null && !script.equals(segment.script)) {
                segment = startSegment(file, rightToLeft);
            }
            if (segment.script == null) {
                segment.script = script;
            }
            if (hasMarks) {
                addCluster(segment, cluster, at, next);
            } else {
                segment.run.add(findGlyph(file, codePoint), codePoint, at, next);
            }
            at = next;
        }
        for (int i = first; i < numSegments; i++) {
            Segment done = segments.get(i);
            files[done.file].shape(done.run, done.script == null ? "DFLT" : done.script, rightToLeft,
                    ligatures);
        }
        if (rightToLeft) {
            for (int i = first, j = numSegments - 1; i < j; i++, j--) {
                Segment swap = segments.get(i);
                segments.set(i, segments.get(j));
                segments.set(j, swap);
            }
        }
    }

    private Segment startSegment(int file, boolean rightToLeft) {
        if (numSegments == segments.size()) {
            segments.add(new Segment());
        }
        Segment segment = segments.get(numSegments++);
        segment.run.clear();
        segment.file = file;
        segment.script = null;
        segment.rightToLeft = rightToLeft;
        return segment;
    }

    /** Joins a letter and its marks into one character if some font has it, or else splits them. */
    private String compose(String cluster) {
        String composed = Normalizer.normalize(cluster, Normalizer.Form.NFC);
        String[] variants = {composed, cluster, Normalizer.normalize(cluster, Normalizer.Form.NFD)};
        for (int i = 0; i < files.length; i++) {
            for (String variant : variants) {
                if (hasAll(files[i], variant)) {
                    return sortMarks(variant);
                }
            }
        }
        return composed;
    }

    /**
     * Brings Hebrew and Arabic marks into the order that fonts expect, which is
     * from the letter outwards and differs from that of Unicode.
     */
    private static String sortMarks(String cluster) {
        char[] chars = null;
        for (int i = 1; i < cluster.length(); i++) {
            int rank = markRank(cluster.charAt(i));
            int at = i;
            while (rank > 0 && at > 0 && markRank(chars == null ? cluster.charAt(at - 1) : chars[at - 1]) > rank) {
                chars = chars == null ? cluster.toCharArray() : chars;
                chars[at] = chars[at - 1];
                chars[at - 1] = cluster.charAt(i);
                at--;
            }
        }
        return chars == null ? cluster : new String(chars);
    }

    /** Returns the place of a mark among others, or 0 if it has to stay where it is. */
    private static int markRank(char mark) {
        if (mark >= 0x64b && mark <= 0x652) {
            return mark == 0x651 ? 1 : mark - 0x64b + 2; // shadda, then vowels
        }
        return HEBREW_MARKS.indexOf(mark) + 1;
    }

    private static boolean hasAll(FontFile file, String text) {
        return text.codePoints().allMatch(c -> file.getGlyphIndex(c) != 0 || ScalableFont.isIgnorable(c));
    }

    private int findFile(String cluster) {
        for (int i = 0; i < files.length; i++) {
            if (hasAll(files[i], cluster)) {
                return i;
            }
        }
        return findFile(cluster.codePointAt(0));
    }

    private int findFile(int codePoint) {
        for (int i = 0; i < files.length; i++) {
            if (files[i].getGlyphIndex(codePoint) != 0) {
                return i;
            }
        }
        return 0;
    }

    private void addCluster(Segment segment, String cluster, int start, int end) {
        int at = 0;
        while (at < cluster.length()) {
            int codePoint = cluster.codePointAt(at);
            int glyph = findGlyph(segment.file, at == 0 && segment.rightToLeft ? mirror(codePoint) : codePoint);
            // A box in place of a missing accent would hide the letter.
            segment.run.add(glyph == 0 && at > 0 ? GlyphRun.INVISIBLE : glyph, codePoint, start, end);
            at += Character.charCount(codePoint);
        }
    }

    private int findGlyph(int file, int codePoint) {
        if (codePoint == '\t') {
            return files[file].getGlyphIndex(' ');
        }
        if (codePoint == 0x200c || codePoint == 0x200d) {
            return GlyphRun.INVISIBLE; // these only change how their neighbors join
        }
        int glyph = files[file].getGlyphIndex(codePoint);
        return glyph == 0 && ScalableFont.isIgnorable(codePoint) ? GlyphRun.INVISIBLE : glyph;
    }

    private static int mirror(int codePoint) {
        int at = codePoint < 0x10000 ? MIRRORED.indexOf(codePoint) : -1;
        return at < 0 ? codePoint : MIRRORED.charAt(at ^ 1);
    }

    /** Puts the segments next to each other. */
    private ShapedText join(String line, boolean rightToLeft) {
        int count = 0;
        for (int i = 0; i < numSegments; i++) {
            count += segments.get(i).run.getLength();
        }
        final Glyph[] glyphs = new Glyph[count];
        final float[] x = new float[count];
        final float[] y = new float[count];
        final float[] advances = new float[count];
        final int[] starts = new int[count];
        final int[] counts = new int[count];
        final boolean[] directions = new boolean[count];
        float pen = 0;
        int next = 0;
        for (int i = 0; i < numSegments; i++) {
            Segment segment = segments.get(i);
            GlyphRun run = segment.run;
            float unitsPerEm = files[segment.file].getUnitsPerEm();
            for (int j = 0; j < run.getLength(); j++) {
                int at = segment.rightToLeft ? run.getLength() - 1 - j : j;
                int glyph = run.getGlyph(at);
                glyphs[next] = glyph < 0 ? NOTHING : glyphSource.apply(segment.file << 16 | glyph);
                x[next] = pen + run.getOffsetX(at) / unitsPerEm;
                y[next] = run.getOffsetY(at) / unitsPerEm;
                float advance = run.getAdvance(at) / unitsPerEm;
                advances[next] = line.charAt(run.getStart(at)) == '\t' ? advance * TAB_SPACES : advance;
                starts[next] = run.getStart(at);
                counts[next] = run.getEnd(at) - run.getStart(at);
                directions[next] = segment.rightToLeft;
                pen += advances[next++];
            }
        }
        return new ShapedText(glyphs, x, y, advances, starts, counts, directions, pen, rightToLeft);
    }

    /**
     * Returns the OpenType tag of the script of a character.
     *
     * @param codePoint the Unicode code point
     * @return the tag, or null for characters that all scripts share
     */
    static String scriptOf(int codePoint) {
        if (codePoint < 0x80) {
            return Character.isLetter(codePoint) ? "latn" : null;
        }
        switch (Character.UnicodeScript.of(codePoint)) {
            case COMMON:
            case INHERITED:
            case UNKNOWN:
                return null;
            case LATIN:
                return "latn";
            case GREEK:
                return "grek";
            case CYRILLIC:
                return "cyrl";
            case ARMENIAN:
                return "armn";
            case GEORGIAN:
                return "geor";
            case HEBREW:
                return "hebr";
            case ARABIC:
                return "arab";
            case SYRIAC:
                return "syrc";
            case THAANA:
                return "thaa";
            case NKO:
                return "nko ";
            case THAI:
                return "thai";
            case LAO:
                return "lao ";
            case ETHIOPIC:
                return "ethi";
            case HANGUL:
                return "hang";
            case HAN:
                return "hani";
            case HIRAGANA:
            case KATAKANA:
                return "kana";
            default:
                return "DFLT";
        }
    }

    /** Glyphs of one font, script and direction. */
    private static final class Segment {

        private final GlyphRun run = new GlyphRun();
        private int file;
        private String script;
        private boolean rightToLeft;
    }

    /** A line of text and how to shape it. */
    private static final class Key {

        private CharSequence text;
        private int start;
        private int length;
        private boolean rightToLeft;
        private boolean ligatures;
        private byte[] levels;
        private int hash;

        void set(CharSequence text, int start, int end, boolean rightToLeft, boolean ligatures,
                byte[] levels) {
            this.text = text;
            this.levels = levels;
            this.start = start;
            this.length = end - start;
            this.rightToLeft = rightToLeft;
            this.ligatures = ligatures;
            hash = (rightToLeft ? 1 : 0) + (ligatures ? 2 : 0) + Arrays.hashCode(levels) * 4;
            for (int i = start; i < end; i++) {
                hash = hash * 31 + text.charAt(i);
            }
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Key)) {
                return false;
            }
            Key key = (Key) other;
            if (hash != key.hash || length != key.length || rightToLeft != key.rightToLeft
                    || ligatures != key.ligatures || !Arrays.equals(levels, key.levels)) {
                return false;
            }
            for (int i = 0; i < length; i++) {
                if (text.charAt(start + i) != key.text.charAt(key.start + i)) {
                    return false;
                }
            }
            return true;
        }
    }
}
