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
 * Tells marks, ligatures and other glyphs apart, using the GDEF table.
 */
final class GlyphClasses {

    static final int IGNORE_BASES = 0x02;
    static final int IGNORE_LIGATURES = 0x04;
    static final int IGNORE_MARKS = 0x08;
    static final int USE_MARK_SET = 0x10;

    private final FontData data;
    private final int classes;
    private final int markClasses;
    private final int markSets;

    GlyphClasses(FontData data, int gdef) {
        this.data = data;
        classes = gdef == 0 ? 0 : child(gdef, 4);
        markClasses = gdef == 0 ? 0 : child(gdef, 10);
        markSets = gdef == 0 || data.u16(gdef + 2) < 2 ? 0 : child(gdef, 12);
    }

    private int child(int gdef, int field) {
        int offset = data.u16(gdef + field);
        return offset == 0 ? 0 : gdef + offset;
    }

    /** Sets the class of a glyph after it changed. Without a table it keeps the class of its character. */
    void update(GlyphRun run, int at) {
        if (classes != 0) {
            run.classes[at] = run.glyphs[at] < 0 ? 0 : data.glyphClass(classes, run.glyphs[at]);
        }
    }

    /** Tells whether a lookup passes over a glyph as if it was not there. */
    boolean isIgnored(GlyphRun run, int at, int flags, int markSet) {
        switch (run.classes[at]) {
            case GlyphRun.BASE:
                return (flags & IGNORE_BASES) != 0;
            case GlyphRun.LIGATURE:
                return (flags & IGNORE_LIGATURES) != 0;
            case GlyphRun.MARK:
                if ((flags & IGNORE_MARKS) != 0) {
                    return true;
                }
                if ((flags & USE_MARK_SET) != 0 && markSets != 0) {
                    int coverage = markSets + data.offset32(markSets + 4 + markSet * 4);
                    return data.coverageIndex(coverage, run.glyphs[at]) < 0;
                }
                int wanted = flags >> 8;
                return wanted != 0 && (markClasses == 0
                        || data.glyphClass(markClasses, run.glyphs[at]) != wanted);
            default:
                return false;
        }
    }
}
