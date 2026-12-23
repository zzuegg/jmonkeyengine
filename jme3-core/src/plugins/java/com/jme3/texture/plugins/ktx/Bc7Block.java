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

import java.util.Arrays;

/**
 * The content of a BC7 block before it is packed.
 */
final class Bc7Block {

    private static final int[] SUBSETS = {3, 2, 3, 2, 1, 1, 1, 2};
    private static final int[] COLOR_BITS = {4, 6, 5, 7, 5, 7, 7, 5};
    private static final int[] ALPHA_BITS = {0, 0, 0, 0, 6, 8, 7, 5};
    private static final int[] SELECTOR_BITS = {3, 3, 2, 2, 2, 2, 4, 2};
    private static final int[] ANCHOR_OF_TWO = {
        15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15,
        15, 2, 8, 2, 2, 8, 8, 15, 2, 8, 2, 2, 8, 8, 2, 2,
        15, 15, 6, 8, 2, 8, 15, 15, 2, 8, 2, 2, 2, 15, 15, 6,
        6, 2, 6, 8, 15, 15, 2, 2, 15, 15, 15, 15, 15, 2, 2, 15};
    private static final int[] SECOND_ANCHOR_OF_THREE = {
        3, 3, 15, 15, 8, 3, 15, 15, 8, 8, 6, 6, 6, 5, 3, 3,
        3, 3, 8, 15, 3, 3, 6, 10, 5, 8, 8, 6, 8, 5, 15, 15,
        8, 15, 3, 5, 6, 10, 8, 15, 15, 3, 15, 5, 15, 15, 15, 15,
        3, 15, 5, 5, 5, 8, 5, 10, 5, 10, 8, 13, 15, 12, 3, 3};
    private static final int[] THIRD_ANCHOR_OF_THREE = {
        15, 8, 8, 3, 15, 15, 3, 8, 15, 15, 15, 15, 15, 15, 15, 8,
        15, 8, 15, 3, 15, 8, 15, 8, 3, 15, 6, 10, 15, 15, 10, 8,
        15, 3, 15, 10, 10, 8, 9, 10, 6, 15, 8, 15, 3, 6, 6, 8,
        15, 3, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 3, 15, 15, 8};

    int mode;
    int partition;
    /** The channel that is exchanged with alpha, plus one, or zero. */
    int rotation;
    /** The endpoints of each subset. */
    final int[][] low = new int[3][4];
    final int[][] high = new int[3][4];
    /** The lowest bits that all channels of an endpoint share. */
    final int[] lowBit = new int[3];
    final int[] highBit = new int[3];
    final int[] selectors = new int[16];
    /** The selectors of the alpha channel, only used by mode 5. */
    final int[] alphaSelectors = new int[16];

    /**
     * Packs the block. The content of this object is undefined afterwards.
     *
     * @param out receives the block
     */
    void pack(BlockBits out) {
        assert mode != 0 && mode != 4 : "unsupported mode";
        int subsets = SUBSETS[mode];
        int selectorBits = SELECTOR_BITS[mode];
        int maxSelector = (1 << selectorBits) - 1;
        int pattern = BlockPartition.getBc7Pattern(partition, subsets);
        int anchors = 1;
        for (int subset = 0; subset < subsets; subset++) {
            int anchor = 0;
            if (subset == 1) {
                anchor = (subsets == 2 ? ANCHOR_OF_TWO : SECOND_ANCHOR_OF_THREE)[partition];
            } else if (subset == 2) {
                anchor = THIRD_ANCHOR_OF_THREE[partition];
            }
            anchors |= 1 << anchor;
            // The highest bit of the first selector isn't stored and must be zero.
            if (selectors[anchor] > maxSelector >> 1) {
                for (int i = 0; i < 16; i++) {
                    if (BlockPartition.getSubset(pattern, i) == subset) {
                        selectors[i] = maxSelector - selectors[i];
                    }
                }
                int[] swap = low[subset];
                low[subset] = high[subset];
                high[subset] = swap;
                if (mode == 5) {
                    // Alpha has its own selectors.
                    swapAlpha(subset);
                }
                if (mode != 1) {
                    int swapBit = lowBit[subset];
                    lowBit[subset] = highBit[subset];
                    highBit[subset] = swapBit;
                }
            }
        }
        if (mode == 5 && alphaSelectors[0] > 1) {
            for (int i = 0; i < 16; i++) {
                alphaSelectors[i] = 3 - alphaSelectors[i];
            }
            swapAlpha(0);
        }

        out.clear();
        out.put(1 << mode, mode + 1);
        if (mode == 5) {
            out.put(rotation, 2);
        } else if (subsets > 1) {
            out.put(partition, 6);
        }
        for (int channel = 0; channel < (mode < 4 ? 3 : 4); channel++) {
            int bits = channel == 3 ? ALPHA_BITS[mode] : COLOR_BITS[mode];
            for (int subset = 0; subset < subsets; subset++) {
                out.put(low[subset][channel], bits);
                out.put(high[subset][channel], bits);
            }
        }
        if (mode != 2 && mode != 5) {
            for (int subset = 0; subset < subsets; subset++) {
                out.put(lowBit[subset], 1);
                if (mode != 1) {
                    out.put(highBit[subset], 1);
                }
            }
        }
        for (int i = 0; i < 16; i++) {
            out.put(selectors[i], selectorBits - (anchors >> i & 1));
        }
        if (mode == 5) {
            for (int i = 0; i < 16; i++) {
                out.put(alphaSelectors[i], i == 0 ? 1 : 2);
            }
        }
    }

    private void swapAlpha(int subset) {
        int swap = low[subset][3];
        low[subset][3] = high[subset][3];
        high[subset][3] = swap;
    }

    void fillSelectors(int selector, int alphaSelector) {
        Arrays.fill(selectors, selector);
        Arrays.fill(alphaSelectors, alphaSelector);
    }
}
