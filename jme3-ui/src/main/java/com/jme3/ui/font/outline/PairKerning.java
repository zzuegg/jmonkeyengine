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

/**
 * Finds the space between two glyphs from the pair adjustments of the GPOS
 * table, or from the older kern table if GPOS has no kerning.
 */
final class PairKerning {

    private static final int KERN = FontData.tag("kern");
    private static final int DEFAULT_SCRIPT = FontData.tag("DFLT");
    private static final int LATIN = FontData.tag("latn");
    private static final int PAIR_ADJUSTMENT = 2;
    private static final int EXTENSION = 9;

    private final FontData data;
    private final int gpos;
    /** The pair adjustment lookups for each script, as lists of subtable offsets. */
    private final Map<Integer, int[][]> lookupsByScript = new HashMap<>();
    private final int[] kernSubtables;

    PairKerning(FontData data, int gpos, int kern) {
        this.data = data;
        this.gpos = gpos != 0 && hasKernFeature(data, gpos) ? gpos : 0;
        kernSubtables = this.gpos != 0 || kern == 0 ? new int[0] : findKernSubtables(kern);
    }

    private static boolean hasKernFeature(FontData data, int gpos) {
        int features = gpos + data.u16(gpos + 6);
        int count = data.u16(features);
        for (int i = 0; i < count; i++) {
            if (data.tag(features + 2 + i * 6) == KERN) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the kerning between two glyphs.
     *
     * @param left the first glyph
     * @param right the glyph that follows it
     * @param script the OpenType tag of the script they belong to
     * @return the adjustment in font units
     */
    int get(int left, int right, int script) {
        if (gpos == 0) {
            return getFromKernTable(left, right);
        }
        int[][] lookups = lookupsByScript.get(script);
        if (lookups == null) {
            lookups = findLookups(script);
            lookupsByScript.put(script, lookups);
        }
        int total = 0;
        for (int[] subtables : lookups) {
            for (int subtable : subtables) {
                int coverage = coverageIndex(subtable + data.u16(subtable + 2), left);
                if (coverage < 0) {
                    continue;
                }
                int format = data.u16(subtable);
                if (format == 1) {
                    int pair = findPair(subtable, coverage, right);
                    if (pair != 0) {
                        total += advance(pair + 2, data.u16(subtable + 4));
                        break;
                    }
                } else if (format == 2) {
                    total += getByClass(subtable, left, right);
                    break;
                }
            }
        }
        return total;
    }

    private int findPair(int subtable, int coverage, int right) {
        if (coverage >= data.u16(subtable + 8)) {
            return 0;
        }
        int size = 2 + 2 * (Integer.bitCount(data.u16(subtable + 4)) + Integer.bitCount(data.u16(subtable + 6)));
        int set = subtable + data.u16(subtable + 10 + coverage * 2);
        int low = 0;
        int high = data.u16(set) - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int record = set + 2 + mid * size;
            int glyph = data.u16(record);
            if (glyph == right) {
                return record;
            } else if (glyph < right) {
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        return 0;
    }

    private int getByClass(int subtable, int left, int right) {
        int format1 = data.u16(subtable + 4);
        int size = 2 * (Integer.bitCount(format1) + Integer.bitCount(data.u16(subtable + 6)));
        int leftClass = classOf(subtable + data.u16(subtable + 8), left);
        int rightClass = classOf(subtable + data.u16(subtable + 10), right);
        int rightCount = data.u16(subtable + 14);
        if (leftClass >= data.u16(subtable + 12) || rightClass >= rightCount) {
            return 0;
        }
        return advance(subtable + 16 + (leftClass * rightCount + rightClass) * size, format1);
    }

    /** Reads the horizontal advance out of a value record. */
    private int advance(int record, int format) {
        if ((format & 4) == 0) {
            return 0;
        }
        return data.s16(record + 2 * Integer.bitCount(format & 3));
    }

    private int coverageIndex(int table, int glyph) {
        boolean ranges = data.u16(table) == 2;
        int size = ranges ? 6 : 2;
        int low = 0;
        int high = data.u16(table + 2) - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int at = table + 4 + mid * size;
            int first = data.u16(at);
            int last = ranges ? data.u16(at + 2) : first;
            if (glyph < first) {
                high = mid - 1;
            } else if (glyph > last) {
                low = mid + 1;
            } else {
                return ranges ? data.u16(at + 4) + glyph - first : mid;
            }
        }
        return -1;
    }

    private int classOf(int table, int glyph) {
        if (data.u16(table) == 1) {
            int index = glyph - data.u16(table + 2);
            return index >= 0 && index < data.u16(table + 4) ? data.u16(table + 6 + index * 2) : 0;
        }
        int low = 0;
        int high = data.u16(table + 2) - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int at = table + 4 + mid * 6;
            if (glyph < data.u16(at)) {
                high = mid - 1;
            } else if (glyph > data.u16(at + 2)) {
                low = mid + 1;
            } else {
                return data.u16(at + 4);
            }
        }
        return 0;
    }

    /** Collects the kerning lookups that the default language of a script uses. */
    private int[][] findLookups(int script) {
        int scripts = gpos + data.u16(gpos + 4);
        int table = findScript(scripts, script);
        table = table == 0 ? findScript(scripts, DEFAULT_SCRIPT) : table;
        table = table == 0 ? findScript(scripts, LATIN) : table;
        if (table == 0 || data.u16(table) == 0) {
            return new int[0][];
        }
        int language = table + data.u16(table);
        int features = gpos + data.u16(gpos + 6);
        int lookupList = gpos + data.u16(gpos + 8);
        boolean[] used = new boolean[data.u16(lookupList)];
        int featureCount = data.u16(language + 4);
        for (int i = 0; i < featureCount; i++) {
            int record = features + 2 + data.u16(language + 6 + i * 2) * 6;
            if (data.tag(record) == KERN) {
                int feature = features + data.u16(record + 4);
                int count = data.u16(feature + 2);
                for (int j = 0; j < count; j++) {
                    used[data.u16(feature + 4 + j * 2)] = true;
                }
            }
        }
        int[][] lookups = new int[used.length][];
        int found = 0;
        for (int i = 0; i < used.length; i++) {
            if (used[i]) {
                int[] subtables = findSubtables(lookupList + data.u16(lookupList + 2 + i * 2));
                if (subtables.length > 0) {
                    lookups[found++] = subtables;
                }
            }
        }
        return Arrays.copyOf(lookups, found);
    }

    private int findScript(int scripts, int tag) {
        int count = data.u16(scripts);
        for (int i = 0; i < count; i++) {
            int record = scripts + 2 + i * 6;
            if (data.tag(record) == tag) {
                return scripts + data.u16(record + 4);
            }
        }
        return 0;
    }

    private int[] findSubtables(int lookup) {
        int type = data.u16(lookup);
        int[] subtables = new int[data.u16(lookup + 4)];
        int found = 0;
        for (int i = 0; i < subtables.length; i++) {
            int subtable = lookup + data.u16(lookup + 6 + i * 2);
            int subtableType = type;
            if (type == EXTENSION) {
                subtableType = data.u16(subtable + 2);
                subtable += data.offset32(subtable + 4);
            }
            if (subtableType == PAIR_ADJUSTMENT) {
                subtables[found++] = subtable;
            }
        }
        return Arrays.copyOf(subtables, found);
    }

    private int[] findKernSubtables(int kern) {
        if (data.u16(kern) != 0) {
            return new int[0]; // the variant that only Apple systems use
        }
        int[] subtables = new int[data.u16(kern + 2)];
        int found = 0;
        int at = kern + 4;
        for (int i = 0; i < subtables.length; i++) {
            int coverage = data.u16(at + 4);
            // Format 0, horizontal, holding neither minimums nor cross-stream values.
            if ((coverage & 0xff07) == 1) {
                subtables[found++] = at + 6;
            }
            at += data.u16(at + 2);
        }
        return Arrays.copyOf(subtables, found);
    }

    private int getFromKernTable(int left, int right) {
        long wanted = (long) left << 16 | right;
        int total = 0;
        for (int subtable : kernSubtables) {
            int low = 0;
            int high = data.u16(subtable) - 1;
            while (low <= high) {
                int mid = (low + high) >>> 1;
                int at = subtable + 8 + mid * 6;
                long pair = data.u32(at);
                if (pair == wanted) {
                    total += data.s16(at + 4);
                    break;
                } else if (pair < wanted) {
                    low = mid + 1;
                } else {
                    high = mid - 1;
                }
            }
        }
        return total;
    }
}
