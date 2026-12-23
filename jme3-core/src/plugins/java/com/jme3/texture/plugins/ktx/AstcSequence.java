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
package com.jme3.texture.plugins.ktx;

/**
 * Integer sequence encoding of ASTC, which stores numbers with ranges like 0 to 47
 * without wasting bits.
 *
 * <p>Encoded values have the bits at the bottom and a trit (0 to 2) or quint
 * (0 to 4) above them.
 */
final class AstcSequence {

    /** The number of values of each range. */
    static final int[] LEVELS = {2, 3, 4, 5, 6, 8, 10, 12, 16, 20, 24, 32, 40, 48, 64, 80, 96, 128, 160, 192, 256};
    /** How to spread the bits of a value in a range with trits, for one to six bits. */
    private static final String[] TRIT_BITS = {
        "000000000", "b000b0bb0", "cb000cbcb", "dcb000dcb", "edcb000ed", "fedcb000f"};
    private static final int[] TRIT_FACTORS = {204, 93, 44, 22, 11, 5};
    private static final String[] QUINT_BITS = {"000000000", "b0000bb00", "cb0000cbc", "dcb0000dc", "edcb0000e"};
    private static final int[] QUINT_FACTORS = {113, 54, 26, 13, 6};
    /** Eight bits for each combination of five trits. */
    private static final int[] TRIT_CODES = createTritCodes();
    /** Seven bits for each combination of three quints. */
    private static final int[] QUINT_CODES = createQuintCodes();

    private AstcSequence() {
    }

    static boolean hasTrits(int range) {
        return LEVELS[range] % 3 == 0;
    }

    static boolean hasQuints(int range) {
        return LEVELS[range] % 5 == 0;
    }

    /**
     * Returns the number of bits of each value, not including trits and quints.
     */
    static int getBits(int range) {
        return Integer.numberOfTrailingZeros(LEVELS[range]);
    }

    /**
     * Creates a table that converts encoded endpoints to colors from 0 to 255.
     */
    static int[] createColors(int range) {
        int bits = getBits(range);
        int[] result = new int[LEVELS[range]];
        for (int value = 0; value < result.length; value++) {
            if (!hasTrits(range) && !hasQuints(range)) {
                // Repeat the bits.
                int color = 0;
                for (int shift = 8 - bits; shift > -bits; shift -= bits) {
                    color |= shift >= 0 ? value << shift : value >> -shift;
                }
                result[value] = color;
                continue;
            }
            String pattern = (hasTrits(range) ? TRIT_BITS : QUINT_BITS)[bits - 1];
            int factor = (hasTrits(range) ? TRIT_FACTORS : QUINT_FACTORS)[bits - 1];
            int spread = 0;
            for (int i = 0; i < 9; i++) {
                char c = pattern.charAt(i);
                spread = spread << 1 | (c == '0' ? 0 : (value >> (c - 'a')) & 1);
            }
            int invert = (value & 1) != 0 ? 511 : 0;
            int color = ((value >> bits) * factor + spread) ^ invert;
            result[value] = invert & 0x80 | color >> 2;
        }
        return result;
    }

    private static int[] createTritCodes() {
        int[] result = new int[243];
        // Several codes can mean the same. Prefer the lowest one, because the
        // highest bits are missing at the end of a sequence.
        for (int code = 255; code >= 0; code--) {
            int rest;
            int t3;
            int t4;
            if ((code & 0x1C) == 0x1C) {
                rest = (code >> 5) << 2 | code & 3;
                t3 = 2;
                t4 = 2;
            } else {
                rest = code & 0x1F;
                if ((code & 0x60) == 0x60) {
                    t4 = 2;
                    t3 = code >> 7;
                } else {
                    t4 = code >> 7;
                    t3 = (code >> 5) & 3;
                }
            }
            int t0;
            int t1;
            int t2;
            if ((rest & 3) == 3) {
                t2 = 2;
                t1 = rest >> 4;
                t0 = getTrit(rest >> 2);
            } else if ((rest & 12) == 12) {
                t2 = 2;
                t1 = 2;
                t0 = rest & 3;
            } else {
                t2 = rest >> 4;
                t1 = (rest >> 2) & 3;
                t0 = getTrit(rest);
            }
            result[t0 + 3 * (t1 + 3 * (t2 + 3 * (t3 + 3 * t4)))] = code;
        }
        return result;
    }

    private static int getTrit(int bits) {
        return (bits & 2) != 0 ? 2 : bits & 1;
    }

    private static int[] createQuintCodes() {
        int[] result = new int[125];
        for (int code = 127; code >= 0; code--) {
            int q0;
            int q1;
            int q2;
            if ((code & 0x66) == 6) {
                q2 = (code & 1) != 0 ? 4 : (code >> 3) & 3;
                q1 = 4;
                q0 = 4;
            } else {
                int rest;
                if ((code & 6) == 6) {
                    q2 = 4;
                    rest = code & 0x18 | (~code >> 5 & 3) << 1 | code & 1;
                } else {
                    q2 = code >> 5;
                    rest = code & 0x1F;
                }
                if ((rest & 7) == 5) {
                    q1 = 4;
                    q0 = rest >> 3;
                } else {
                    q1 = rest >> 3;
                    q0 = rest & 7;
                }
            }
            result[q0 + 5 * (q1 + 5 * q2)] = code;
        }
        return result;
    }

    /**
     * Appends a sequence of encoded values.
     */
    static void write(BlockBits out, int[] values, int count, int range) {
        int bits = getBits(range);
        int mask = (1 << bits) - 1;
        if (hasTrits(range)) {
            for (int i = 0; i < count; i += 5) {
                int trits = 0;
                for (int j = 4; j >= 0; j--) {
                    trits = trits * 3 + (i + j < count ? values[i + j] >> bits : 0);
                }
                int code = TRIT_CODES[trits];
                for (int j = 0; j < 5 && i + j < count; j++) {
                    out.put(values[i + j] & mask, bits);
                    // Two bits follow the values 0, 1 and 3, and one bit the others.
                    int codeBits = j == 2 || j == 4 ? 1 : 2;
                    out.put(code & (1 << codeBits) - 1, codeBits);
                    code >>= codeBits;
                }
            }
        } else if (hasQuints(range)) {
            for (int i = 0; i < count; i += 3) {
                int quints = 0;
                for (int j = 2; j >= 0; j--) {
                    quints = quints * 5 + (i + j < count ? values[i + j] >> bits : 0);
                }
                int code = QUINT_CODES[quints];
                for (int j = 0; j < 3 && i + j < count; j++) {
                    out.put(values[i + j] & mask, bits);
                    int codeBits = j == 0 ? 3 : 2;
                    out.put(code & (1 << codeBits) - 1, codeBits);
                    code >>= codeBits;
                }
            }
        } else {
            for (int i = 0; i < count; i++) {
                out.put(values[i], bits);
            }
        }
    }
}
