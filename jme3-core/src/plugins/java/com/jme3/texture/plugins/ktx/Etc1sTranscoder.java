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
 * Converts blocks of Basis Universal's ETC1S format to other formats. An instance
 * is only used by one thread.
 *
 * <p>An ETC1S block has an endpoint, which is a color with an intensity table, and
 * a selector for each pixel, which chooses one of four levels of brightness. Files
 * reuse the same endpoints and selectors, so most of the work is done once for each
 * endpoint and set of selectors.
 */
final class Etc1sTranscoder {

    /** The interpolation of BC1: start, end and rounding. */
    private static final int BC1 = 0;
    /** The interpolation of BC7 with four levels. */
    private static final int BC7 = 1;
    private static final int[][] BC7_WEIGHTS = {{64, 0}, {43, 21}, {21, 43}, {0, 64}};
    /** How to assign the four selectors to four levels without changing the order. */
    private static final int[] MAPPINGS = createMappings();

    private static final LineTable BC1_RED_BLUE = new LineTable(5, BC1);
    private static final LineTable BC1_GREEN = new LineTable(6, BC1);
    private static final LineTable BC7_COLOR = new LineTable(7, BC7);
    private static final LineTable BC7_ALPHA = new LineTable(8, BC7);

    private final int[] endpoints;
    private final int[] selectors;
    /** The selectors that each pattern uses, as bits. */
    private final byte[] usedSelectors;
    // The parameters for each endpoint and set of selectors, or 0 if not known yet
    private final long[] bc1Cache;
    private final long[] bc7Cache;
    private final long[] bc7AlphaCache;
    private final long[] bc4Cache;
    private final long[] eacCache;

    private final Bc7Block bc7 = new Bc7Block();
    private final int[] values = new int[4];

    /**
     * The best endpoints with a given precision for one channel, for all colors,
     * intensity tables, sets of selectors and mappings.
     */
    private static final class LineTable {

        private final int bits;
        private final int kind;
        /** For each mapping: start | end << 8 | error << 16. */
        private final int[][] entries = new int[32 * 8 * 16][];

        LineTable(int bits, int kind) {
            this.bits = bits;
            this.kind = kind;
        }

        int[] get(int color, int intensity, int used) {
            int index = (color << 3 | intensity) << 4 | used;
            // Other threads may compute the same entry at the same time, which is harmless.
            int[] result = entries[index];
            if (result == null) {
                result = new int[MAPPINGS.length];
                for (int i = 0; i < result.length; i++) {
                    result[i] = fit(color, intensity, used, MAPPINGS[i]);
                }
                entries[index] = result;
            }
            return result;
        }

        private int fit(int color, int intensity, int used, int mapping) {
            float aa = 0;
            float ab = 0;
            float bb = 0;
            float ax = 0;
            float bx = 0;
            int middle = 0;
            for (int selector = 0; selector < 4; selector++) {
                if ((used >> selector & 1) == 0) {
                    continue;
                }
                int value = getValue(color, intensity, selector);
                float b = BC7_WEIGHTS[getLevel(mapping, selector)][1] / 64f;
                float a = 1 - b;
                aa += a * a;
                ab += a * b;
                bb += b * b;
                ax += a * value;
                bx += b * value;
                middle = value;
            }
            float determinant = aa * bb - ab * ab;
            float start = middle;
            float end = middle;
            int radius = 3;
            if (determinant > 1e-4f) {
                start = (ax * bb - bx * ab) / determinant;
                end = (bx * aa - ax * ab) / determinant;
                radius = 1;
                // Clamping one end changes the best value of the other one.
                if (bb > 0 && (start < 0 || start > 255)) {
                    start = Math.max(0, Math.min(255, start));
                    end = (bx - ab * start) / bb;
                } else if (aa > 0 && (end < 0 || end > 255)) {
                    end = Math.max(0, Math.min(255, end));
                    start = (ax - ab * end) / aa;
                }
            }

            int max = (1 << bits) - 1;
            int closestStart = BlockEncoder.clamp(Math.round(start)) * max / 255;
            int closestEnd = BlockEncoder.clamp(Math.round(end)) * max / 255;
            int best = 0;
            int bestError = Integer.MAX_VALUE;
            for (int i = Math.max(0, closestStart - radius); i <= Math.min(max, closestStart + radius + 1); i++) {
                for (int j = Math.max(0, closestEnd - radius); j <= Math.min(max, closestEnd + radius + 1); j++) {
                    int low = BlockEncoder.expand(i, bits);
                    int high = BlockEncoder.expand(j, bits);
                    int error = 0;
                    for (int selector = 0; selector < 4; selector++) {
                        if ((used >> selector & 1) == 0) {
                            continue;
                        }
                        int level = getLevel(mapping, selector);
                        int[] weights = BC7_WEIGHTS[level];
                        int value = kind == BC1 ? ((3 - level) * low + level * high) / 3
                                : (low * weights[0] + high * weights[1] + 32) >> 6;
                        value -= getValue(color, intensity, selector);
                        error += value * value;
                    }
                    if (error < bestError) {
                        bestError = error;
                        best = i | j << 8;
                    }
                }
            }
            return best | Math.min(bestError, 0x7FFF) << 16;
        }
    }

    Etc1sTranscoder(int[] endpoints, int[] selectors) {
        this.endpoints = endpoints;
        this.selectors = selectors;
        usedSelectors = new byte[selectors.length];
        for (int i = 0; i < selectors.length; i++) {
            for (int shift = 0; shift < 32; shift += 2) {
                usedSelectors[i] |= 1 << ((selectors[i] >>> shift) & 3);
            }
        }
        int size = endpoints.length * 16;
        bc1Cache = new long[size];
        bc7Cache = new long[size];
        bc7AlphaCache = new long[size];
        bc4Cache = new long[size];
        eacCache = new long[size];
    }

    private static int[] createMappings() {
        int[] result = new int[35];
        int count = 0;
        for (int a = 0; a < 4; a++) {
            for (int b = a; b < 4; b++) {
                for (int c = b; c < 4; c++) {
                    for (int d = c; d < 4; d++) {
                        result[count++] = a | b << 2 | c << 4 | d << 6;
                    }
                }
            }
        }
        return result;
    }

    private static int getLevel(int mapping, int selector) {
        return (mapping >> (2 * selector)) & 3;
    }

    /**
     * Returns the value of a channel.
     */
    private static int getValue(int color, int intensity, int selector) {
        return BlockEncoder.clamp(BlockEncoder.expand(color, 5) + BlockEncoder.ETC_MODIFIERS[intensity][selector]);
    }

    private static int getChannel(int endpoint, int channel) {
        return (endpoint >> (5 * channel)) & 31;
    }

    private static int flip(int pattern, boolean flip) {
        return flip ? Integer.reverseBytes(pattern) : pattern;
    }

    /**
     * Applies a mapping to a pattern of selectors.
     */
    private static int map(int pattern, int mapping) {
        int result = 0;
        for (int shift = 0; shift < 32; shift += 2) {
            result |= getLevel(mapping, (pattern >>> shift) & 3) << shift;
        }
        return result;
    }

    /**
     * Decodes the pixels.
     *
     * @param out receives opaque RGBA8 values with red in the lowest byte
     */
    void toPixels(int endpoint, int selector, boolean flip, int[] out) {
        int parameters = endpoints[endpoint];
        for (int i = 0; i < 4; i++) {
            int color = 0xFF000000;
            for (int channel = 0; channel < 3; channel++) {
                color |= getValue(getChannel(parameters, channel), parameters >> 15, i) << (8 * channel);
            }
            values[i] = color;
        }
        int pattern = flip(selectors[selector], flip);
        for (int i = 0; i < 16; i++) {
            out[i] = values[(pattern >>> (2 * i)) & 3];
        }
    }

    /**
     * Converts the block to ETC1 without a loss.
     */
    long toEtc1(int endpoint, int selector, boolean flip) {
        int parameters = endpoints[endpoint];
        long head = 2;
        for (int channel = 0; channel < 3; channel++) {
            head |= (long) getChannel(parameters, channel) << (27 - 8 * channel);
        }
        head |= (parameters >> 15) * 0x24L;
        int pattern = flip(selectors[selector], flip);
        int codes = 0;
        for (int i = 0; i < 16; i++) {
            // From dark to bright, the codes are 3, 2, 0 and 1.
            int value = (pattern >>> (2 * i)) & 3;
            int bit = (i & 3) * 4 + (i >> 2);
            codes |= (value & 1 ^ (value >> 1 ^ 1)) << bit | (value >> 1 ^ 1) << (bit + 16);
        }
        return Long.reverseBytes(head << 32 | codes & 0xFFFFFFFFL);
    }

    /**
     * Converts the colors to BC1.
     */
    long toBc1(int endpoint, int selector, boolean flip) {
        int used = usedSelectors[selector];
        int key = endpoint << 4 | used;
        long line = bc1Cache[key];
        if (line == 0) {
            line = findLine(endpoints[endpoint], used, BC1_RED_BLUE, BC1_GREEN);
            bc1Cache[key] = line;
        }
        int start = 0;
        int end = 0;
        for (int channel = 0; channel < 3; channel++) {
            int bits = channel == 1 ? 6 : 5;
            start = start << bits | (int) (line >> (16 * channel)) & 0xFF;
            end = end << bits | (int) (line >> (16 * channel + 8)) & 0xFF;
        }
        return BlockEncoder.packBc1(start, end, map(flip(selectors[selector], flip), (int) (line >> 48) & 0xFF));
    }

    /**
     * Finds the endpoints of all colors, which share a mapping.
     *
     * @return start and end of each channel in turn, the mapping, and a bit that is
     * always set
     */
    private static long findLine(int parameters, int used, LineTable redBlue, LineTable green) {
        int intensity = parameters >> 15;
        int[] r = redBlue.get(getChannel(parameters, 0), intensity, used);
        int[] g = green.get(getChannel(parameters, 1), intensity, used);
        int[] b = redBlue.get(getChannel(parameters, 2), intensity, used);
        int best = 0;
        int bestError = Integer.MAX_VALUE;
        for (int i = 0; i < MAPPINGS.length; i++) {
            int error = (r[i] >> 16) + (g[i] >> 16) + (b[i] >> 16);
            if (error < bestError) {
                bestError = error;
                best = i;
            }
        }
        return r[best] & 0xFFFF | (g[best] & 0xFFFFL) << 16 | (b[best] & 0xFFFFL) << 32
                | (long) MAPPINGS[best] << 48 | 1L << 56;
    }

    /**
     * Converts the block to BC7.
     *
     * @param alphaEndpoint the endpoint of the block with the alpha values in its
     * green channel, or -1 if the block is opaque
     * @param alphaSelector the selector of the alpha block
     */
    void toBc7(int endpoint, int selector, int alphaEndpoint, int alphaSelector, boolean flip, BlockBits out) {
        int used = usedSelectors[selector];
        int key = endpoint << 4 | used;
        long line = bc7Cache[key];
        if (line == 0) {
            line = findLine(endpoints[endpoint], used, BC7_COLOR, BC7_COLOR);
            bc7Cache[key] = line;
        }
        bc7.mode = 5;
        bc7.partition = 0;
        bc7.rotation = 0;
        for (int channel = 0; channel < 3; channel++) {
            bc7.low[0][channel] = (int) (line >> (16 * channel)) & 0xFF;
            bc7.high[0][channel] = (int) (line >> (16 * channel + 8)) & 0xFF;
        }
        setSelectors(bc7.selectors, flip(selectors[selector], flip), (int) (line >> 48));

        if (alphaEndpoint < 0) {
            bc7.low[0][3] = 255;
            bc7.high[0][3] = 255;
            setSelectors(bc7.alphaSelectors, 0, 0);
        } else {
            used = usedSelectors[alphaSelector];
            key = alphaEndpoint << 4 | used;
            line = bc7AlphaCache[key];
            if (line == 0) {
                // Reuse the search for colors with three times the same channel.
                int parameters = endpoints[alphaEndpoint];
                line = findLine(parameters & 0xF8000 | getChannel(parameters, 1) * 0x421, used, BC7_ALPHA,
                        BC7_ALPHA);
                bc7AlphaCache[key] = line;
            }
            bc7.low[0][3] = (int) line & 0xFF;
            bc7.high[0][3] = (int) (line >> 8) & 0xFF;
            setSelectors(bc7.alphaSelectors, flip(selectors[alphaSelector], flip), (int) (line >> 48));
        }
        bc7.pack(out);
    }

    private static void setSelectors(int[] out, int pattern, int mapping) {
        for (int i = 0; i < 16; i++) {
            out[i] = getLevel(mapping, (pattern >>> (2 * i)) & 3);
        }
    }

    /**
     * Converts the green channel to BC4.
     */
    long toBc4(int endpoint, int selector, boolean flip) {
        int used = usedSelectors[selector];
        int key = endpoint << 4 | used;
        long parameters = bc4Cache[key];
        if (parameters == 0) {
            int count = getValues(endpoint, used);
            parameters = findBc4Range(count) | 1L << 56;
            int max = (int) parameters & 0xFF;
            int min = (int) (parameters >> 8) & 0xFF;
            for (int i = 0; i < 4 && min != max; i++) {
                int value = getValue(endpoints[endpoint], i);
                parameters |= (long) BlockEncoder.getBc4Code(value, min, max) << (16 + 3 * i);
            }
            bc4Cache[key] = parameters;
        }
        int pattern = flip(selectors[selector], flip);
        long result = parameters & 0xFFFF;
        for (int i = 0; i < 16; i++) {
            int value = (pattern >>> (2 * i)) & 3;
            result |= ((parameters >> (16 + 3 * value)) & 7) << (16 + 3 * i);
        }
        return result;
    }

    /**
     * Converts the green channel to an 8-bit EAC block, which is also a good R11
     * block.
     */
    long toEac(int endpoint, int selector, boolean flip) {
        int used = usedSelectors[selector];
        int key = endpoint << 4 | used;
        long parameters = eacCache[key];
        if (parameters == 0) {
            int count = getValues(endpoint, used);
            int found = BlockEncoder.findEacParameters(values, count);
            parameters = found | 1L << 56;
            for (int i = 0; i < 4; i++) {
                int value = getValue(endpoints[endpoint], i);
                parameters |= (long) BlockEncoder.getEacCode(found, value) << (16 + 3 * i);
            }
            eacCache[key] = parameters;
        }
        int pattern = flip(selectors[selector], flip);
        long codes = 0;
        for (int x = 0; x < 4; x++) {
            for (int y = 0; y < 4; y++) {
                int value = (pattern >>> (2 * (y * 4 + x))) & 3;
                codes = codes << 3 | (parameters >> (16 + 3 * value)) & 7;
            }
        }
        return BlockEncoder.packEac((int) parameters & 0xFFFF, codes);
    }

    /**
     * Finds the end points of a BC4 block whose levels are close to the current values.
     *
     * @return the highest value, and the lowest one at bit 8
     */
    private int findBc4Range(int count) {
        int min = values[0];
        int max = values[count - 1];
        if (count < 3) {
            return max | min << 8;
        }
        int best = 0;
        int bestError = Integer.MAX_VALUE;
        // A wider range can move the levels closer to the values in the middle.
        int reach = (max - min) / 6 + 1;
        for (int high = max; high <= Math.min(255, max + reach) && bestError > 0; high++) {
            for (int low = min; low >= Math.max(0, min - reach) && low < high; low--) {
                int error = 0;
                for (int i = 0; i < count; i++) {
                    int code = BlockEncoder.getBc4Code(values[i], low, high);
                    int step = code == 0 ? 0 : code == 1 ? 7 : code - 1;
                    // Seven times the difference
                    int delta = (7 - step) * high + step * low - 7 * values[i];
                    error += delta * delta;
                }
                if (error < bestError) {
                    bestError = error;
                    best = high | low << 8;
                }
            }
        }
        return best;
    }

    /**
     * Computes the different green values that a block uses, from dark to bright.
     *
     * @return the number of values
     */
    private int getValues(int endpoint, int used) {
        int count = 0;
        for (int selector = 0; selector < 4; selector++) {
            if ((used >> selector & 1) != 0) {
                values[count++] = getValue(endpoints[endpoint], selector);
            }
        }
        return count;
    }

    private static int getValue(int parameters, int selector) {
        return getValue(getChannel(parameters, 1), parameters >> 15, selector);
    }
}
