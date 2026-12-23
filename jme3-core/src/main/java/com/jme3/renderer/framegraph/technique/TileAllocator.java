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
package com.jme3.renderer.framegraph.technique;

import java.util.BitSet;

/**
 * Gives away square parts of a square texture. All sizes are powers of two, so that free
 * parts always join again to the larger one that they came from.
 */
final class TileAllocator {

    /** The number of the smallest squares along a side of the texture. */
    static final int UNITS = 64;
    static final int LEVELS = 7;

    /**
     * Which squares are free, for each size. Level 0 has squares of a single unit. Their
     * numbers are Morton codes, so that the four parts of a square follow each other.
     */
    private final BitSet[] free = new BitSet[LEVELS];

    TileAllocator() {
        for (int i = 0; i < LEVELS; i++) {
            free[i] = new BitSet();
        }
        clear();
    }

    /**
     * Makes everything free.
     */
    void clear() {
        for (BitSet squares : free) {
            squares.clear();
        }
        free[LEVELS - 1].set(0);
    }

    /**
     * Takes a square.
     *
     * @param level the base 2 logarithm of its size in units
     * @return its position, x + y * UNITS, or -1 if there is no space
     */
    int allocate(int level) {
        int from = level;
        while (from < LEVELS && free[from].isEmpty()) {
            from++;
        }
        if (from == LEVELS) {
            return -1;
        }
        int square = free[from].nextSetBit(0);
        free[from].clear(square);
        while (from > level) {
            from--;
            square *= 4;
            free[from].set(square + 1, square + 4);
        }
        int code = square << 2 * level;
        return compact(code) + compact(code >> 1) * UNITS;
    }

    /**
     * Gives a square back.
     */
    void release(int position, int level) {
        int square = (spread(position % UNITS) | spread(position / UNITS) << 1) >> 2 * level;
        while (level < LEVELS - 1) {
            int first = square & ~3;
            free[level].set(square);
            if (free[level].nextClearBit(first) < first + 4) {
                return;
            }
            free[level].clear(first, first + 4);
            square = first / 4;
            level++;
        }
        free[level].set(square);
    }

    /**
     * Returns how many units of a square are free.
     */
    int getFreeArea(int position, int level) {
        int square = (spread(position % UNITS) | spread(position / UNITS) << 1) >> 2 * level;
        for (int i = level; i < LEVELS; i++) {
            if (free[i].get(square >> 2 * (i - level))) {
                return 1 << 2 * level;
            }
        }
        int area = 0;
        for (int i = 0; i < level; i++) {
            int first = square << 2 * (level - i);
            int end = square + 1 << 2 * (level - i);
            for (int j = free[i].nextSetBit(first); j >= 0 && j < end; j = free[i].nextSetBit(j + 1)) {
                area += 1 << 2 * i;
            }
        }
        return area;
    }

    /** Moves bit i to bit 2 * i. */
    private static int spread(int value) {
        int result = 0;
        for (int i = 0; i < LEVELS - 1; i++) {
            result |= (value >> i & 1) << 2 * i;
        }
        return result;
    }

    private static int compact(int code) {
        int result = 0;
        for (int i = 0; i < LEVELS - 1; i++) {
            result |= (code >> 2 * i & 1) << i;
        }
        return result;
    }
}
