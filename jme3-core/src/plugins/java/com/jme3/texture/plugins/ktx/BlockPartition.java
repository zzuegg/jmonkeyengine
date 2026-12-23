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
 * The shapes that split a 4x4 block into two or three subsets of pixels. Patterns
 * use two bits per pixel, row by row, starting with the lowest bits.
 */
final class BlockPartition {

    /** The BC7 partitions with two subsets, with one bit per pixel. */
    private static final int[] BC7_TWO_SUBSETS = {
        0xCCCC, 0x8888, 0xEEEE, 0xECC8, 0xC880, 0xFEEC, 0xFEC8, 0xEC80, 0xC800, 0xFFEC, 0xFE80, 0xE800,
        0xFFE8, 0xFF00, 0xFFF0, 0xF000, 0xF710, 0x008E, 0x7100, 0x08CE, 0x008C, 0x7310, 0x3100, 0x8CCE,
        0x088C, 0x3110, 0x6666, 0x366C, 0x17E8, 0x0FF0, 0x718E, 0x399C, 0xAAAA, 0xF0F0, 0x5A5A, 0x33CC,
        0x3C3C, 0x55AA, 0x9696, 0xA55A, 0x73CE, 0x13C8, 0x324C, 0x3BDC, 0x6996, 0xC33C, 0x9966, 0x0660,
        0x0272, 0x04E4, 0x4E40, 0x2720, 0xC936, 0x936C, 0x39C6, 0x639C, 0x9336, 0x9CC6, 0x817E, 0xE718,
        0xCCF0, 0x0FCC, 0x7744, 0xEE22};
    private static final int[] BC7_THREE_SUBSETS = {
        0xAA685050, 0x6A5A5040, 0x5A5A4200, 0x5450A0A8, 0xA5A50000, 0xA0A05050, 0x5555A0A0, 0x5A5A5050,
        0xAA550000, 0xAA555500, 0xAAAA5500, 0x90909090, 0x94949494, 0xA4A4A4A4, 0xA9A59450, 0x2A0A4250,
        0xA5945040, 0x0A425054, 0xA5A5A500, 0x55A0A0A0, 0xA8A85454, 0x6A6A4040, 0xA4A45000, 0x1A1A0500,
        0x0050A4A4, 0xAAA59090, 0x14696914, 0x69691400, 0xA08585A0, 0xAA821414, 0x50A4A450, 0x6A5A0200,
        0xA9A58000, 0x5090A0A8, 0xA8A09050, 0x24242424, 0x00AA5500, 0x24924924, 0x24499224, 0x50A50A50,
        0x500AA550, 0xAAAA4444, 0x66660000, 0xA5A0A5A0, 0x50A050A0, 0x69286928, 0x44AAAA44, 0x66666600,
        0xAA444444, 0x54A854A8, 0x95809580, 0x96969600, 0xA85454A8, 0x80959580, 0xAA141414, 0x96960000,
        0xAAAA1414, 0xA05050A0, 0xA0A5A5A0, 0x96000000, 0x40804080, 0xA9A8A9A8, 0xAAAAAA44, 0x2A4A5254};

    /** The pattern, with subsets numbered as in the source block. */
    final int pattern;
    /** The seed that creates the pattern in ASTC, or -1 if there is none. */
    final int astcSeed;
    /** The source subset of each ASTC subset. */
    final int[] astcSubsets;
    /** The BC7 partition, or -1 if there is none. */
    final int bc7Partition;
    /** The source subset of each BC7 subset. */
    final int[] bc7Subsets;

    /**
     * Looks up a pattern in both formats.
     *
     * @param pattern the pattern
     * @param astcCount the number of subsets of ASTC blocks
     * @param bc7Count the number of subsets of BC7 blocks, of which several can use
     * the same source subset
     */
    BlockPartition(int pattern, int astcCount, int bc7Count) {
        this.pattern = pattern;
        int[] subsets = null;
        int found = -1;
        for (int seed = 0; seed < 1024 && subsets == null; seed++) {
            subsets = match(getAstcPattern(seed, astcCount), astcCount, pattern);
            found = seed;
        }
        astcSeed = subsets == null ? -1 : found;
        astcSubsets = subsets;

        subsets = null;
        for (int partition = 0; partition < 64 && subsets == null; partition++) {
            subsets = match(getBc7Pattern(partition, bc7Count), bc7Count, pattern);
            found = partition;
        }
        bc7Partition = subsets == null ? -1 : found;
        bc7Subsets = subsets;
    }

    /**
     * Finds the subset of the pattern that each subset of a candidate belongs to.
     *
     * @return the subsets, or null if the candidate splits the block differently
     */
    private static int[] match(int candidate, int count, int pattern) {
        int[] result = {-1, -1, -1};
        for (int i = 0; i < 16; i++) {
            int subset = getSubset(candidate, i);
            int expected = getSubset(pattern, i);
            if (result[subset] != expected && result[subset] != -1) {
                return null;
            }
            result[subset] = expected;
        }
        for (int i = 0; i < count; i++) {
            if (result[i] == -1) {
                return null;
            }
        }
        return result;
    }

    static int getSubset(int pattern, int pixel) {
        return (pattern >>> (2 * pixel)) & 3;
    }

    /**
     * Returns the index of the first pixel of a subset.
     */
    static int getFirstPixel(int pattern, int subset) {
        int pixel = 0;
        while (pixel < 15 && getSubset(pattern, pixel) != subset) {
            pixel++;
        }
        return pixel;
    }

    /**
     * Flips a pattern vertically.
     */
    static int flip(int pattern) {
        return Integer.reverseBytes(pattern);
    }

    static int getBc7Pattern(int partition, int count) {
        if (count == 3) {
            return BC7_THREE_SUBSETS[partition];
        } else if (count == 1) {
            return 0;
        }
        int result = 0;
        for (int i = 0; i < 16; i++) {
            result |= ((BC7_TWO_SUBSETS[partition] >> i) & 1) << (2 * i);
        }
        return result;
    }

    /**
     * Computes the pattern that an ASTC decoder uses for a seed.
     */
    static int getAstcPattern(int seed, int count) {
        int hash = seed + (count - 1) * 1024;
        hash ^= hash >>> 15;
        hash -= hash << 17;
        hash += hash << 7;
        hash += hash << 4;
        hash ^= hash >>> 5;
        hash += hash << 16;
        hash ^= hash >>> 7;
        hash ^= hash >>> 3;
        hash ^= hash << 6;
        hash ^= hash >>> 17;

        int shift1 = (seed & 2) != 0 ? 4 : 5;
        int shift2 = count == 3 ? 6 : 5;
        if ((seed & 1) == 0) {
            int swap = shift1;
            shift1 = shift2;
            shift2 = swap;
        }
        int[] factors = new int[6];
        for (int i = 0; i < 6; i++) {
            int factor = (hash >>> (4 * i)) & 15;
            factors[i] = (factor * factor) >> ((i & 1) == 0 ? shift1 : shift2);
        }

        int pattern = 0;
        for (int i = 0; i < 16; i++) {
            // Small blocks use every other position.
            int x = (i & 3) * 2;
            int y = (i >> 2) * 2;
            int a = (factors[0] * x + factors[1] * y + (hash >>> 14)) & 63;
            int b = (factors[2] * x + factors[3] * y + (hash >>> 10)) & 63;
            int c = count < 3 ? 0 : (factors[4] * x + factors[5] * y + (hash >>> 6)) & 63;
            int subset = a >= b && a >= c ? 0 : b >= c ? 1 : 2;
            pattern |= subset << (2 * i);
        }
        return pattern;
    }
}
