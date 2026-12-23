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
import java.util.HashMap;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Applies the layout features that are always on to a run of glyphs, in the
 * order that OpenType wants: composition, joined letters, ligatures, kerning,
 * then marks.
 */
final class Shaping {

    private static final int ISOLATED = 1;
    private static final int FINAL = 2;
    private static final int MEDIAL = 4;
    private static final int INITIAL = 8;

    private static final int TATWEEL = 0x640;
    private static final int ZERO_WIDTH_JOINER = 0x200d;
    private static final int HAMZA = 0x621;
    private static final int HIGH_HAMZA = 0x674;
    /** First and last of the Arabic letters that only join the letter before them (Unicode joining type R). */
    private static final int[][] NOT_JOINING_NEXT = {
            {0x622, 0x625}, {0x627, 0x627}, {0x629, 0x629}, {0x62f, 0x632}, {0x648, 0x648}, {0x671, 0x673},
            {0x675, 0x677}, {0x688, 0x699}, {0x6c0, 0x6c0}, {0x6c3, 0x6cb}, {0x6cd, 0x6cd}, {0x6cf, 0x6cf},
            {0x6d2, 0x6d2}, {0x6d3, 0x6d3}, {0x6d5, 0x6d5}, {0x6ee, 0x6ee}, {0x6ef, 0x6ef}, {0x759, 0x75b},
            {0x76b, 0x76b}, {0x76c, 0x76c}, {0x771, 0x771}, {0x773, 0x773}, {0x774, 0x774}, {0x778, 0x778},
            {0x779, 0x779}, {0x8aa, 0x8ac}, {0x8ae, 0x8ae}, {0x8b1, 0x8b1}, {0x8b2, 0x8b2}, {0x8b9, 0x8b9}
    };

    private final GlyphClasses classes;
    private final boolean hasClasses;
    private final SubstitutionTable substitutions;
    private final PositioningTable positions;
    private final PairKerning kerning;
    private final Map<Integer, Plan> plansWithLigatures = new HashMap<>();
    private final Map<Integer, Plan> plansWithoutLigatures = new HashMap<>();

    Shaping(FontData data, int gdef, int gsub, int gpos, PairKerning kerning) {
        classes = new GlyphClasses(data, gdef);
        hasClasses = gdef != 0 && data.u16(gdef + 4) != 0;
        substitutions = gsub == 0 ? null : new SubstitutionTable(data, gsub, classes);
        positions = gpos == 0 ? null : new PositioningTable(data, gpos, classes);
        this.kerning = kerning;
    }

    void substitute(GlyphRun run, int script, boolean ligatures) {
        for (int i = 0; i < run.length; i++) {
            classes.update(run, i);
        }
        if (substitutions == null) {
            return;
        }
        Plan plan = getPlan(script, ligatures);
        for (int number : plan.first) {
            substitutions.apply(number, run, 0);
        }
        if (plan.isJoining()) {
            findForms(run, plan);
            applyForm(run, plan.isolated, ISOLATED);
            applyForm(run, plan.last, FINAL);
            applyForm(run, plan.medial, MEDIAL);
            applyForm(run, plan.initial, INITIAL);
            for (int[] stage : plan.later) {
                for (int number : stage) {
                    substitutions.apply(number, run, 0);
                }
            }
        }
    }

    private void applyForm(GlyphRun run, int[] lookups, int form) {
        for (int number : lookups) {
            substitutions.apply(number, run, form);
        }
    }

    /**
     * Decides which form each letter takes. Letters with an initial or medial
     * form join the next letter, and those with a final or medial form join the
     * letter before them. Some fonts also have such forms for Arabic letters that
     * never join the next one.
     */
    private void findForms(GlyphRun run, Plan plan) {
        int previous = -1;
        boolean previousJoins = false;
        for (int i = 0; i < run.length; i++) {
            if (run.classes[i] == GlyphRun.MARK) {
                continue;
            }
            int glyph = run.glyphs[i];
            int codePoint = run.codePoints[i];
            boolean always = codePoint == TATWEEL || codePoint == ZERO_WIDTH_JOINER;
            boolean medial = has(plan.medial, glyph);
            boolean joins = codePoint != HAMZA && codePoint != HIGH_HAMZA;
            boolean joinsBefore = always || joins && (medial || has(plan.last, glyph));
            boolean joinsAfter = always || joins && (medial || has(plan.initial, glyph)) && canJoinNext(codePoint);
            if (joinsBefore && previousJoins) {
                run.features[i] = FINAL;
                run.features[previous] = run.features[previous] == FINAL ? MEDIAL : INITIAL;
            } else {
                run.features[i] = ISOLATED;
            }
            previous = i;
            previousJoins = joinsAfter;
        }
    }

    private static boolean canJoinNext(int codePoint) {
        for (int[] range : NOT_JOINING_NEXT) {
            if (codePoint >= range[0] && codePoint <= range[1]) {
                return false;
            }
        }
        return true;
    }

    private boolean has(int[] lookups, int glyph) {
        for (int number : lookups) {
            if (substitutions.mayApply(number, glyph)) {
                return true;
            }
        }
        return false;
    }

    /** Moves the glyphs, whose advances must be set. */
    void position(GlyphRun run, int script, boolean rightToLeft) {
        if (positions != null) {
            for (int number : getPlan(script, true).positioning) {
                positions.apply(number, run, 0);
            }
        }
        if (kerning.isFromKernTable()) {
            kern(run, script, rightToLeft);
        }
        for (int i = 0; i < run.length; i++) {
            if (hasClasses && run.classes[i] == GlyphRun.MARK) {
                run.advances[i] = 0;
            }
        }
        // Offsets so far are relative to the other glyph. Make them relative to the pen.
        for (int i = 0; i < run.length; i++) {
            int other = run.anchors[i];
            if (other >= 0) {
                run.offsetsX[i] += run.offsetsX[other];
                run.offsetsY[i] += run.offsetsY[other];
                if (rightToLeft) {
                    for (int j = other + 1; j <= i; j++) {
                        run.offsetsX[i] += run.advances[j];
                    }
                } else {
                    for (int j = other; j < i; j++) {
                        run.offsetsX[i] -= run.advances[j];
                    }
                }
            }
        }
    }

    /** The kern table lists pairs as they are seen, from left to right. */
    private void kern(GlyphRun run, int script, boolean rightToLeft) {
        int previous = -1;
        for (int i = 0; i < run.length; i++) {
            if (run.classes[i] == GlyphRun.MARK || run.glyphs[i] < 0) {
                continue;
            }
            if (previous >= 0) {
                int left = rightToLeft ? i : previous;
                int right = rightToLeft ? previous : i;
                run.advances[left] += kerning.get(run.glyphs[left], run.glyphs[right], script);
            }
            previous = i;
        }
    }

    private Plan getPlan(int script, boolean ligatures) {
        Map<Integer, Plan> plans = ligatures ? plansWithLigatures : plansWithoutLigatures;
        Plan plan = plans.get(script);
        if (plan == null) {
            plan = new Plan(script, ligatures);
            plans.put(script, plan);
        }
        return plan;
    }

    /** The lookups to apply for a script, with or without optional ligatures. */
    private final class Plan {

        private final int[] first;
        private final int[] isolated;
        private final int[] last;
        private final int[] medial;
        private final int[] initial;
        private final int[][] later;
        private final int[] positioning;

        Plan(int script, boolean ligatures) {
            int[] optional = ligatures ? find(substitutions, script, "liga", "clig") : new int[0];
            initial = find(substitutions, script, "init");
            medial = find(substitutions, script, "medi");
            last = find(substitutions, script, "fina");
            isolated = find(substitutions, script, "isol");
            if (isJoining()) {
                first = find(substitutions, script, "ccmp", "locl");
                later = new int[][] {find(substitutions, script, "rlig"),
                    find(substitutions, script, "calt", "rclt"), optional};
            } else {
                // Fonts for code make their ligatures, such as arrows, with "calt".
                int[] required = ligatures ? find(substitutions, script, "ccmp", "locl", "rlig", "rclt", "calt")
                        : find(substitutions, script, "ccmp", "locl", "rlig", "rclt");
                first = IntStream.concat(IntStream.of(required), IntStream.of(optional))
                        .sorted().distinct().toArray();
                later = new int[0][];
            }
            positioning = find(positions, script, "kern", "mark", "mkmk", "dist", "abvm", "blwm");
        }

        private int[] find(LayoutTable table, int script, String... features) {
            if (table == null) {
                return new int[0];
            }
            return Arrays.stream(features)
                    .flatMapToInt(feature -> IntStream.of(table.findLookups(script, FontData.tag(feature))))
                    .sorted().distinct().toArray();
        }

        boolean isJoining() {
            return initial.length + medial.length + last.length > 0;
        }
    }
}
