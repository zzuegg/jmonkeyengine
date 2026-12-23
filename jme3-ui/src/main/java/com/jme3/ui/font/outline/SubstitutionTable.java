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
 * Replaces glyphs by others, such as ligatures or the joined forms of Arabic
 * letters, using the GSUB table.
 */
final class SubstitutionTable extends LayoutTable {

    private static final int SINGLE = 1;
    private static final int MULTIPLE = 2;
    private static final int LIGATURE = 4;

    SubstitutionTable(FontData data, int gsub, GlyphClasses classes) {
        super(data, gsub, classes, 5, 7);
    }

    @Override
    protected int apply(Lookup lookup, int subtable, GlyphRun run, int at) {
        if (lookup.type != SINGLE && lookup.type != MULTIPLE && lookup.type != LIGATURE) {
            return -1;
        }
        int coverage = data.coverageIndex(subtable + data.u16(subtable + 2), run.glyphs[at]);
        if (coverage < 0) {
            return -1;
        }
        if (lookup.type == LIGATURE) {
            return applyLigature(lookup, subtable, coverage, run, at);
        }
        if (lookup.type == MULTIPLE) {
            int sequence = subtable + data.u16(subtable + 6 + coverage * 2);
            int count = data.u16(sequence);
            if (count == 0) {
                run.remove(at);
                return at;
            }
            run.repeat(at, count);
            for (int i = 0; i < count; i++) {
                replace(run, at + i, data.u16(sequence + 2 + i * 2));
            }
            return at + count;
        }
        int glyph = data.u16(subtable) == 1 ? run.glyphs[at] + data.u16(subtable + 4) & 0xffff
                : data.u16(subtable + 6 + coverage * 2);
        replace(run, at, glyph);
        return at + 1;
    }

    private void replace(GlyphRun run, int at, int glyph) {
        run.glyphs[at] = glyph;
        classes.update(run, at);
    }

    private int applyLigature(Lookup lookup, int subtable, int coverage, GlyphRun run, int at) {
        int set = subtable + data.u16(subtable + 6 + coverage * 2);
        int count = data.u16(set);
        for (int i = 0; i < count; i++) {
            int ligature = set + data.u16(set + 2 + i * 2);
            int parts = data.u16(ligature + 2);
            int last = at;
            boolean matches = true;
            for (int part = 1; part < parts && matches; part++) {
                last = next(lookup, run, last);
                matches = last < run.length && run.glyphs[last] == data.u16(ligature + 4 + (part - 1) * 2);
            }
            if (matches) {
                join(lookup, run, at, last);
                replace(run, at, data.u16(ligature));
                return at + 1;
            }
        }
        return -1;
    }

    /** Removes all parts of a ligature but the first. Marks between them stay, and remember their part. */
    private void join(Lookup lookup, GlyphRun run, int first, int last) {
        run.merge(first, last);
        boolean mark = run.classes[first] == GlyphRun.MARK;
        int number = mark ? run.ligatures[first] : run.nextLigature();
        int place = first + 1;
        int part = 1;
        for (int i = first + 1; i <= last; i++) {
            if (classes.isIgnored(run, place, lookup.flags, lookup.markSet)) {
                if (!mark) {
                    run.ligatures[place] = number;
                    run.parts[place] = part;
                }
                place++;
            } else {
                int start = run.starts[place];
                int end = run.ends[place];
                run.remove(place);
                run.starts[first] = Math.min(run.starts[first], start);
                run.ends[first] = Math.max(run.ends[first], end);
                part++;
            }
        }
        run.ligatures[first] = number;
    }
}
