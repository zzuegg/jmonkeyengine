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

/**
 * Moves glyphs, for kerning and to put marks on their letters, using the GPOS
 * table.
 */
final class PositioningTable extends LayoutTable {

    private static final int SINGLE = 1;
    private static final int PAIR = 2;
    private static final int CURSIVE = 3;
    private static final int MARK_TO_BASE = 4;
    private static final int MARK_TO_LIGATURE = 5;
    private static final int MARK_TO_MARK = 6;

    PositioningTable(FontData data, int gpos, GlyphClasses classes) {
        super(data, gpos, classes, 7, 9);
    }

    @Override
    protected int apply(Lookup lookup, int subtable, GlyphRun run, int at) {
        if (lookup.type == CURSIVE || lookup.type > MARK_TO_MARK) {
            return -1;
        }
        int coverage = data.coverageIndex(subtable + data.u16(subtable + 2), run.glyphs[at]);
        if (coverage < 0) {
            return -1;
        }
        switch (lookup.type) {
            case SINGLE:
                int format = data.u16(subtable + 4);
                int record = subtable + (data.u16(subtable) == 1 ? 6 : 8 + coverage * size(format));
                adjust(run, at, record, format);
                return at + 1;
            case PAIR:
                return applyPair(lookup, subtable, coverage, run, at);
            case MARK_TO_BASE:
                return attachToLetter(subtable, coverage, run, at, false);
            case MARK_TO_LIGATURE:
                return attachToLetter(subtable, coverage, run, at, true);
            case MARK_TO_MARK:
                return attachToMark(lookup, subtable, coverage, run, at);
            default:
                return -1;
        }
    }

    private static int size(int valueFormat) {
        return 2 * Integer.bitCount(valueFormat);
    }

    private void adjust(GlyphRun run, int at, int record, int format) {
        int field = record;
        if ((format & 1) != 0) {
            run.offsetsX[at] += data.s16(field);
            field += 2;
        }
        if ((format & 2) != 0) {
            run.offsetsY[at] += data.s16(field);
            field += 2;
        }
        if ((format & 4) != 0) {
            run.advances[at] += data.s16(field);
        }
    }

    private int applyPair(Lookup lookup, int subtable, int coverage, GlyphRun run, int at) {
        int second = next(lookup, run, at);
        if (second >= run.length || run.glyphs[second] < 0) {
            return -1;
        }
        int format1 = data.u16(subtable + 4);
        int format2 = data.u16(subtable + 6);
        int size = size(format1) + size(format2);
        int record = 0;
        if (data.u16(subtable) == 1) {
            int set = subtable + data.u16(subtable + 10 + coverage * 2);
            int low = 0;
            int high = data.u16(set) - 1;
            while (low <= high && record == 0) {
                int mid = (low + high) >>> 1;
                int pair = set + 2 + mid * (size + 2);
                int glyph = data.u16(pair);
                if (glyph == run.glyphs[second]) {
                    record = pair + 2;
                } else if (glyph < run.glyphs[second]) {
                    low = mid + 1;
                } else {
                    high = mid - 1;
                }
            }
        } else {
            int class1 = data.glyphClass(subtable + data.u16(subtable + 8), run.glyphs[at]);
            int class2 = data.glyphClass(subtable + data.u16(subtable + 10), run.glyphs[second]);
            int count2 = data.u16(subtable + 14);
            if (class1 < data.u16(subtable + 12) && class2 < count2) {
                record = subtable + 16 + (class1 * count2 + class2) * size;
            }
        }
        if (record == 0) {
            return -1;
        }
        adjust(run, at, record, format1);
        adjust(run, second, record + size(format1), format2);
        return format2 == 0 ? second : second + 1;
    }

    private int attachToLetter(int subtable, int coverage, GlyphRun run, int at, boolean ligature) {
        int base = at - 1;
        while (base >= 0 && (run.classes[base] == GlyphRun.MARK || run.glyphs[base] < 0)) {
            base--;
        }
        if (base < 0) {
            return -1;
        }
        int baseCoverage = data.coverageIndex(subtable + data.u16(subtable + 4), run.glyphs[base]);
        if (baseCoverage < 0) {
            return -1;
        }
        int bases = subtable + data.u16(subtable + 10);
        int row = baseCoverage;
        if (ligature) {
            bases += data.u16(bases + 2 + baseCoverage * 2);
            int parts = data.u16(bases);
            if (parts == 0) {
                return -1;
            }
            boolean known = run.ligatures[at] != 0 && run.ligatures[at] == run.ligatures[base] && run.parts[at] > 0;
            row = known ? Math.min(run.parts[at], parts) - 1 : parts - 1;
        }
        return attach(subtable, coverage, run, at, base, bases, row);
    }

    private int attachToMark(Lookup lookup, int subtable, int coverage, GlyphRun run, int at) {
        // Marks of the letter before do not count, even if the lookup ignores letters.
        int flags = lookup.flags & ~(GlyphClasses.IGNORE_BASES | GlyphClasses.IGNORE_LIGATURES
                | GlyphClasses.IGNORE_MARKS);
        int other = at - 1;
        while (other >= 0 && classes.isIgnored(run, other, flags, lookup.markSet)) {
            other--;
        }
        if (other < 0 || run.classes[other] != GlyphRun.MARK || run.ligatures[at] != run.ligatures[other]
                || run.parts[at] != run.parts[other]) {
            return -1;
        }
        int row = data.coverageIndex(subtable + data.u16(subtable + 4), run.glyphs[other]);
        return row < 0 ? -1
                : attach(subtable, coverage, run, at, other, subtable + data.u16(subtable + 10), row);
    }

    /** Puts the anchor of a mark onto the anchor for its kind of mark on another glyph. */
    private int attach(int subtable, int coverage, GlyphRun run, int at, int other, int rows, int row) {
        int marks = subtable + data.u16(subtable + 8);
        int kind = data.u16(marks + 2 + coverage * 4);
        int markAnchor = marks + data.u16(marks + 4 + coverage * 4);
        int offset = data.u16(rows + 2 + (row * data.u16(subtable + 6) + kind) * 2);
        if (offset == 0) {
            return -1;
        }
        int anchor = rows + offset;
        run.offsetsX[at] = data.s16(anchor + 2) - data.s16(markAnchor + 2);
        run.offsetsY[at] = data.s16(anchor + 4) - data.s16(markAnchor + 4);
        run.anchors[at] = other;
        return at + 1;
    }
}
