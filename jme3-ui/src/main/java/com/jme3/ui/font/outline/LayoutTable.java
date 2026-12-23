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
 * What the tables for substitution (GSUB) and positioning (GPOS) have in
 * common: features that name lookups, and lookups that depend on the context.
 */
abstract class LayoutTable {

    private static final int DEFAULT_SCRIPT = FontData.tag("DFLT");
    private static final int LATIN = FontData.tag("latn");
    private static final int MAX_DEPTH = 6;
    private static final int MAX_CONTEXT = 64;
    private static final int[] NONE = {};

    protected final FontData data;
    protected final GlyphClasses classes;
    private final int table;
    private final int extensionType;
    private final int contextType;
    private final Lookup[] lookups;

    /** The places of the glyphs that a contextual lookup matched, for each level of nesting. */
    private final int[][] matches = new int[MAX_DEPTH + 1][];

    LayoutTable(FontData data, int table, GlyphClasses classes, int contextType, int extensionType) {
        this.data = data;
        this.table = table;
        this.classes = classes;
        this.contextType = contextType;
        this.extensionType = extensionType;
        lookups = new Lookup[data.u16(table + data.u16(table + 8))];
    }

    /** Collects the lookups of a feature, for the default language of a script, in order. */
    static int[] findLookups(FontData data, int table, int script, int feature) {
        int scripts = table + data.u16(table + 4);
        int found = findScript(data, scripts, script);
        found = found == 0 ? findScript(data, scripts, DEFAULT_SCRIPT) : found;
        found = found == 0 ? findScript(data, scripts, LATIN) : found;
        if (found == 0 || data.u16(found) == 0) {
            return NONE;
        }
        int language = found + data.u16(found);
        int features = table + data.u16(table + 6);
        int required = data.u16(language + 2);
        int count = data.u16(language + 4);
        int[] numbers = NONE;
        for (int i = required == 0xffff ? 0 : -1; i < count; i++) {
            int record = features + 2 + (i < 0 ? required : data.u16(language + 6 + i * 2)) * 6;
            if (data.tag(record) == feature) {
                int at = features + data.u16(record + 4);
                int size = numbers.length;
                numbers = Arrays.copyOf(numbers, size + data.u16(at + 2));
                for (int j = size; j < numbers.length; j++) {
                    numbers[j] = data.u16(at + 4 + (j - size) * 2);
                }
            }
        }
        return Arrays.stream(numbers).sorted().distinct().toArray();
    }

    private static int findScript(FontData data, int scripts, int tag) {
        int count = data.u16(scripts);
        for (int i = 0; i < count; i++) {
            int record = scripts + 2 + i * 6;
            if (data.tag(record) == tag) {
                return scripts + data.u16(record + 4);
            }
        }
        return 0;
    }

    int[] findLookups(int script, int feature) {
        return findLookups(data, table, script, feature);
    }

    private Lookup getLookup(int number) {
        if (lookups[number] == null) {
            int list = table + data.u16(table + 8);
            lookups[number] = new Lookup(list + data.u16(list + 2 + number * 2));
        }
        return lookups[number];
    }

    /** Tells whether a lookup can change a glyph, if the context is right. */
    boolean mayApply(int number, int glyph) {
        return getLookup(number).mayApply(glyph);
    }

    /**
     * Applies a lookup to all glyphs of a run.
     *
     * @param number the index of the lookup
     * @param run the glyphs
     * @param feature only change glyphs that have this optional feature, or 0
     */
    void apply(int number, GlyphRun run, int feature) {
        Lookup lookup = getLookup(number);
        int at = 0;
        while (at < run.length) {
            int next = -1;
            if (lookup.mayApply(run.glyphs[at]) && (feature == 0 || (run.features[at] & feature) != 0)
                    && !classes.isIgnored(run, at, lookup.flags, lookup.markSet)) {
                next = applyAt(lookup, run, at, 0);
            }
            at = next < 0 ? at + 1 : next;
        }
    }

    /** Returns the place to go on from, or -1 if the lookup does not apply. */
    private int applyAt(Lookup lookup, GlyphRun run, int at, int depth) {
        for (int subtable : lookup.subtables) {
            int next;
            if (lookup.type == contextType) {
                next = applyContext(lookup, subtable, run, at, depth, false);
            } else if (lookup.type == contextType + 1) {
                next = applyContext(lookup, subtable, run, at, depth, true);
            } else {
                next = apply(lookup, subtable, run, at);
            }
            if (next >= 0) {
                return next;
            }
        }
        return -1;
    }

    /** Applies a lookup of a type that does not depend on the context. */
    protected abstract int apply(Lookup lookup, int subtable, GlyphRun run, int at);

    /** Returns the next glyph that the lookup does not ignore, or the length of the run. */
    protected int next(Lookup lookup, GlyphRun run, int at) {
        int next = at + 1;
        while (next < run.length && classes.isIgnored(run, next, lookup.flags, lookup.markSet)) {
            next++;
        }
        return next;
    }

    /** Returns the previous glyph that the lookup does not ignore, or -1. */
    private int previous(Lookup lookup, GlyphRun run, int at) {
        int previous = at - 1;
        while (previous >= 0 && classes.isIgnored(run, previous, lookup.flags, lookup.markSet)) {
            previous--;
        }
        return previous;
    }

    private int applyContext(Lookup lookup, int subtable, GlyphRun run, int at, int depth, boolean chained) {
        int format = data.u16(subtable);
        if (format == 3) {
            return applyCoverageContext(lookup, subtable, run, at, depth, chained);
        }
        int coverage = data.coverageIndex(subtable + data.u16(subtable + 2), run.glyphs[at]);
        if (coverage < 0) {
            return -1;
        }
        // The rules compare glyphs in format 1 and glyph classes in format 2.
        int before = 0;
        int input = 0;
        int after = 0;
        int sets = subtable + 4;
        int set = coverage;
        if (format == 2) {
            before = chained ? subtable + data.u16(subtable + 4) : 0;
            input = subtable + data.u16(subtable + (chained ? 6 : 4));
            after = chained ? subtable + data.u16(subtable + 8) : 0;
            sets = subtable + (chained ? 10 : 6);
            set = data.glyphClass(input, run.glyphs[at]);
        }
        if (set >= data.u16(sets) || data.u16(sets + 2 + set * 2) == 0) {
            return -1;
        }
        int rules = subtable + data.u16(sets + 2 + set * 2);
        int count = data.u16(rules);
        for (int i = 0; i < count; i++) {
            int rule = rules + data.u16(rules + 2 + i * 2);
            int next = applyRule(lookup, rule, run, at, depth, chained, before, input, after);
            if (next >= 0) {
                return next;
            }
        }
        return -1;
    }

    private int applyRule(Lookup lookup, int rule, GlyphRun run, int at, int depth, boolean chained,
            int beforeClasses, int inputClasses, int afterClasses) {
        int field = rule;
        if (chained) {
            int count = data.u16(field);
            int place = at;
            for (int i = 0; i < count; i++) {
                place = previous(lookup, run, place);
                if (place < 0 || valueOf(run, place, beforeClasses) != data.u16(field + 2 + i * 2)) {
                    return -1;
                }
            }
            field += 2 + count * 2;
        }
        int inputCount = data.u16(field);
        int numRecords = chained ? 0 : data.u16(field + 2);
        field += chained ? 2 : 4;
        if (inputCount < 1 || inputCount > MAX_CONTEXT) {
            return -1;
        }
        int[] match = matchAt(depth);
        match[0] = at;
        for (int i = 1; i < inputCount; i++) {
            match[i] = next(lookup, run, match[i - 1]);
            if (match[i] >= run.length || valueOf(run, match[i], inputClasses) != data.u16(field)) {
                return -1;
            }
            field += 2;
        }
        if (chained) {
            int count = data.u16(field);
            int place = match[inputCount - 1];
            for (int i = 0; i < count; i++) {
                place = next(lookup, run, place);
                if (place >= run.length || valueOf(run, place, afterClasses) != data.u16(field + 2 + i * 2)) {
                    return -1;
                }
            }
            field += 2 + count * 2;
            numRecords = data.u16(field);
            field += 2;
        }
        return applyRecords(run, field, numRecords, inputCount, depth);
    }

    private int valueOf(GlyphRun run, int at, int classTable) {
        int glyph = run.glyphs[at];
        return classTable == 0 || glyph < 0 ? glyph : data.glyphClass(classTable, glyph);
    }

    private int applyCoverageContext(Lookup lookup, int subtable, GlyphRun run, int at, int depth,
            boolean chained) {
        int field = subtable + 2;
        int before = 0;
        int numBefore = 0;
        if (chained) {
            numBefore = data.u16(field);
            before = field + 2;
            field = before + numBefore * 2;
        }
        int inputCount = data.u16(field);
        int numRecords = chained ? 0 : data.u16(field + 2);
        field += chained ? 2 : 4;
        if (inputCount < 1 || inputCount > MAX_CONTEXT) {
            return -1;
        }
        int[] match = matchAt(depth);
        for (int i = 0; i < inputCount; i++) {
            match[i] = i == 0 ? at : next(lookup, run, match[i - 1]);
            if (match[i] >= run.length || !covers(subtable, field, run, match[i])) {
                return -1;
            }
            field += 2;
        }
        int place = at;
        for (int i = 0; i < numBefore; i++) {
            place = previous(lookup, run, place);
            if (place < 0 || !covers(subtable, before + i * 2, run, place)) {
                return -1;
            }
        }
        if (chained) {
            int count = data.u16(field);
            place = match[inputCount - 1];
            for (int i = 0; i < count; i++) {
                place = next(lookup, run, place);
                if (place >= run.length || !covers(subtable, field + 2 + i * 2, run, place)) {
                    return -1;
                }
            }
            field += 2 + count * 2;
            numRecords = data.u16(field);
            field += 2;
        }
        return applyRecords(run, field, numRecords, inputCount, depth);
    }

    private boolean covers(int subtable, int field, GlyphRun run, int at) {
        return data.coverageIndex(subtable + data.u16(field), run.glyphs[at]) >= 0;
    }

    private int[] matchAt(int depth) {
        if (matches[depth] == null) {
            matches[depth] = new int[MAX_CONTEXT];
        }
        return matches[depth];
    }

    /** Applies other lookups to some of the matched glyphs. */
    private int applyRecords(GlyphRun run, int records, int numRecords, int inputCount, int depth) {
        int[] match = matches[depth];
        int end = match[inputCount - 1] + 1;
        for (int i = 0; i < numRecords && depth < MAX_DEPTH; i++) {
            int which = data.u16(records + i * 4);
            if (which >= inputCount || match[which] >= run.length) {
                continue;
            }
            int before = run.length;
            Lookup nested = getLookup(data.u16(records + i * 4 + 2));
            if (nested.mayApply(run.glyphs[match[which]])) {
                applyAt(nested, run, match[which], depth + 1);
            }
            int change = run.length - before;
            if (change != 0) {
                end += change;
                for (int j = which + 1; j < inputCount; j++) {
                    match[j] = Math.max(match[which], match[j] + change);
                }
            }
        }
        return Math.max(match[0] + 1, end);
    }

    /** A list of subtables that do the same thing for different glyphs. */
    final class Lookup {

        final int type;
        final int flags;
        final int markSet;
        final int[] subtables;
        /** A bit for each glyph that some subtable starts with. */
        private final long[] starts = new long[1 << 10];

        Lookup(int at) {
            flags = data.u16(at + 2);
            subtables = new int[data.u16(at + 4)];
            markSet = (flags & GlyphClasses.USE_MARK_SET) == 0 ? 0 : data.u16(at + 6 + subtables.length * 2);
            int realType = data.u16(at);
            for (int i = 0; i < subtables.length; i++) {
                int subtable = at + data.u16(at + 6 + i * 2);
                if (data.u16(at) == extensionType) {
                    realType = data.u16(subtable + 2);
                    subtable += data.offset32(subtable + 4);
                }
                subtables[i] = subtable;
            }
            type = realType;
            for (int subtable : subtables) {
                addStarts(coverageOf(subtable));
            }
        }

        private int coverageOf(int subtable) {
            int field = subtable + 2;
            if (data.u16(subtable) == 3) {
                if (type == contextType) {
                    field = subtable + 6;
                } else if (type == contextType + 1) {
                    field = subtable + 6 + data.u16(subtable + 2) * 2;
                }
            }
            return subtable + data.u16(field);
        }

        private void addStarts(int coverage) {
            boolean ranges = data.u16(coverage) == 2;
            int count = data.u16(coverage + 2);
            for (int i = 0; i < count; i++) {
                int at = coverage + 4 + i * (ranges ? 6 : 2);
                int last = data.u16(ranges ? at + 2 : at);
                for (int glyph = data.u16(at); glyph <= last; glyph++) {
                    starts[glyph >> 6] |= 1L << glyph;
                }
            }
        }

        boolean mayApply(int glyph) {
            return glyph >= 0 && (starts[glyph >> 6] >> glyph & 1) != 0;
        }
    }
}
