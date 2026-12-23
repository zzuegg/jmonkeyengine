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
 * Finds glyphs for characters, using the best Unicode subtable (format 4 or 12)
 * of a font's cmap table.
 */
final class CharacterMap {

    private static final int SYMBOL_BASE = 0xf000;

    private final FontData data;
    private final int table;
    private final int format;
    private final boolean symbol;

    CharacterMap(FontData data, int cmap) {
        this.data = data;
        int bestScore = 0;
        int best = 0;
        int count = data.u16(cmap + 2);
        for (int i = 0; i < count; i++) {
            int entry = cmap + 4 + i * 8;
            int score = score(data.u16(entry), data.u16(entry + 2));
            if (score > bestScore) {
                int subtable = cmap + data.offset32(entry + 4);
                int subtableFormat = data.u16(subtable);
                if (subtableFormat == 4 || subtableFormat == 12) {
                    bestScore = score;
                    best = subtable;
                }
            }
        }
        table = best;
        format = best == 0 ? 0 : data.u16(best);
        symbol = bestScore == 1;
    }

    private static int score(int platform, int encoding) {
        if (platform == 3) {
            return encoding == 10 ? 5 : encoding == 1 ? 3 : encoding == 0 ? 1 : 0;
        }
        if (platform == 0 && encoding != 5) {
            return encoding == 4 || encoding == 6 ? 4 : 2;
        }
        return 0;
    }

    int getGlyphIndex(int codePoint) {
        int glyph = find(codePoint);
        if (glyph == 0 && symbol && codePoint < 0x100) {
            glyph = find(SYMBOL_BASE + codePoint);
        }
        return glyph;
    }

    private int find(int codePoint) {
        if (format == 4) {
            return codePoint > 0xffff ? 0 : findSegment(codePoint);
        }
        return format == 12 ? findGroup(codePoint) : 0;
    }

    private int findSegment(int codePoint) {
        int size = data.u16(table + 6);
        int ends = table + 14;
        int low = 0;
        int high = size / 2 - 1;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (data.u16(ends + mid * 2) < codePoint) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        int starts = ends + size + 2;
        int start = data.u16(starts + low * 2);
        if (codePoint < start || codePoint > data.u16(ends + low * 2)) {
            return 0;
        }
        int delta = data.u16(starts + size + low * 2);
        int rangeAt = starts + size * 2 + low * 2;
        int range = data.u16(rangeAt);
        if (range == 0 || range == 0xffff) {
            return codePoint + delta & 0xffff;
        }
        int glyphAt = rangeAt + range + (codePoint - start) * 2;
        if (glyphAt + 2 > data.length()) {
            return 0;
        }
        int glyph = data.u16(glyphAt);
        return glyph == 0 ? 0 : glyph + delta & 0xffff;
    }

    private int findGroup(int codePoint) {
        int low = 0;
        int high = (int) data.u32(table + 12) - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int group = table + 16 + mid * 12;
            if (codePoint < data.u32(group)) {
                high = mid - 1;
            } else if (codePoint > data.u32(group + 4)) {
                low = mid + 1;
            } else {
                return (int) (data.u32(group + 8) + codePoint - data.u32(group));
            }
        }
        return 0;
    }
}
