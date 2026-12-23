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

import com.jme3.math.FastMath;

/**
 * Encodes blocks of 4x4 pixels quickly. Used where the source block can't be
 * converted directly. Pixels are RGBA8 values with red in the
 * lowest byte, and
 * results have the first byte of the block in the lowest byte.
 */
final class BlockEncoder {

    /** The small and large modifiers of the ETC1 intensity tables. */
    private static final int[][] ETC_SIZES = {{2, 8}, {5, 17}, {9, 29}, {13, 42}, {18, 60}, {24, 80},
        {33, 106}, {47, 183}};
    /** The ETC1 modifiers of each intensity table, from dark to bright. */
    static final int[][] ETC_MODIFIERS = new int[8][];
    /** Converts pixel indices from dark to bright to their code in the block. */
    private static final int[] ETC_CODES = {3, 2, 0, 1};
    static final int[][] EAC_MODIFIERS = {
        {-3, -6, -9, -15, 2, 5, 8, 14}, {-3, -7, -10, -13, 2, 6, 9, 12}, {-2, -5, -8, -13, 1, 4, 7, 12},
        {-2, -4, -6, -13, 1, 3, 5, 12}, {-3, -6, -8, -12, 2, 5, 7, 11}, {-3, -7, -9, -11, 2, 6, 8, 10},
        {-4, -7, -8, -11, 3, 6, 7, 10}, {-3, -5, -8, -11, 2, 4, 7, 10}, {-2, -6, -8, -10, 1, 5, 7, 9},
        {-2, -5, -8, -10, 1, 4, 7, 9}, {-2, -4, -8, -10, 1, 3, 7, 9}, {-2, -5, -7, -10, 1, 4, 6, 9},
        {-3, -4, -7, -10, 2, 3, 6, 9}, {-1, -2, -3, -10, 0, 1, 2, 9}, {-4, -6, -8, -9, 3, 5, 7, 8},
        {-3, -5, -7, -9, 2, 4, 6, 8}};
    /** An EAC block where all values are 255. */
    static final long OPAQUE_EAC = packEac(255 | 13 << 8 | 1 << 12, 0x924924924924L);
    /** For each 8-bit value, the endpoints of a one-color block, as low | high << 8. */
    private static final int[] SOLID_5 = createSolidTable(5);
    private static final int[] SOLID_6 = createSolidTable(6);

    static {
        for (int i = 0; i < 8; i++) {
            int[] size = ETC_SIZES[i];
            ETC_MODIFIERS[i] = new int[]{-size[1], -size[0], size[0], size[1]};
        }
    }

    // Scratch memory. An encoder is only used by one thread.
    private final float[] start = new float[4];
    private final float[] end = new float[4];
    private final int[] levels = new int[16];
    private final int[] bestLevels = new int[16];
    private final int[] values = new int[16];
    private final int[] etcPixels = new int[16];
    private final int[] etcSelectors = new int[16];

    private static int[] createSolidTable(int bits) {
        int[] result = new int[256];
        int size = 1 << bits;
        for (int value = 0; value < 256; value++) {
            int best = Integer.MAX_VALUE;
            for (int low = 0; low < size; low++) {
                for (int high = 0; high < size; high++) {
                    int color = (2 * expand(low, bits) + expand(high, bits)) / 3;
                    // Prefer close endpoints, because hardware may interpolate less exactly.
                    int error = Math.abs(color - value) * 1024 + Math.abs(high - low);
                    if (error < best) {
                        best = error;
                        result[value] = low | high << 8;
                    }
                }
            }
        }
        return result;
    }

    static int expand(int value, int bits) {
        return bits == 8 ? value : value << (8 - bits) | value >> (2 * bits - 8);
    }

    static int clamp(int value) {
        return value < 0 ? 0 : Math.min(value, 255);
    }

    static int channel(int pixel, int channel) {
        return (pixel >>> (8 * channel)) & 0xFF;
    }

    /**
     * Fits a line through the colors of a block.
     *
     * @param pixels the pixels
     * @param channels the number of channels to use
     * @param start receives one end of the line, for each channel from 0 to 255
     * @param end receives the other end
     */
    static void fitLine(int[] pixels, int channels, float[] start, float[] end) {
        float[] mean = new float[channels];
        for (int pixel : pixels) {
            for (int c = 0; c < channels; c++) {
                mean[c] += channel(pixel, c) / 16f;
            }
        }
        float[][] covariance = new float[channels][channels];
        for (int pixel : pixels) {
            for (int a = 0; a < channels; a++) {
                float delta = channel(pixel, a) - mean[a];
                for (int b = 0; b <= a; b++) {
                    covariance[a][b] += delta * (channel(pixel, b) - mean[b]);
                }
            }
        }
        int strongest = 0;
        for (int a = 0; a < channels; a++) {
            for (int b = 0; b < a; b++) {
                covariance[b][a] = covariance[a][b];
            }
            if (covariance[a][a] > covariance[strongest][strongest]) {
                strongest = a;
            }
        }
        // Find the main direction with a few power iterations.
        float[] axis = covariance[strongest].clone();
        for (int i = 0; i < 4; i++) {
            float[] next = new float[channels];
            float largest = 0;
            for (int a = 0; a < channels; a++) {
                for (int b = 0; b < channels; b++) {
                    next[a] += covariance[a][b] * axis[b];
                }
                largest = Math.max(largest, Math.abs(next[a]));
            }
            if (largest < 1e-6f) {
                break;
            }
            for (int a = 0; a < channels; a++) {
                axis[a] = next[a] / largest;
            }
        }
        float length = 0;
        for (float a : axis) {
            length += a * a;
        }
        float min = 0;
        float max = 0;
        if (length > 0) {
            for (int pixel : pixels) {
                float t = 0;
                for (int c = 0; c < channels; c++) {
                    t += (channel(pixel, c) - mean[c]) * axis[c];
                }
                min = Math.min(min, t / length);
                max = Math.max(max, t / length);
            }
        }
        for (int c = 0; c < channels; c++) {
            start[c] = FastMath.clamp(mean[c] + min * axis[c], 0, 255);
            end[c] = FastMath.clamp(mean[c] + max * axis[c], 0, 255);
        }
    }

    /**
     * Computes the endpoints that fit given pixel positions best.
     *
     * @param pixels the pixels
     * @param channels the number of channels to use
     * @param levels the position of each pixel on the line
     * @param maxLevel the position of the end of the line
     * @param start receives the start of the line
     * @param end receives the end of the line
     * @return false if all pixels have the same position
     */
    static boolean refineLine(int[] pixels, int channels, int[] levels, int maxLevel, float[] start,
            float[] end) {
        float aa = 0;
        float ab = 0;
        float bb = 0;
        for (int level : levels) {
            float b = level / (float) maxLevel;
            float a = 1 - b;
            aa += a * a;
            ab += a * b;
            bb += b * b;
        }
        float determinant = aa * bb - ab * ab;
        if (determinant < 1e-4f) {
            return false;
        }
        for (int c = 0; c < channels; c++) {
            float ax = 0;
            float bx = 0;
            for (int i = 0; i < 16; i++) {
                float b = levels[i] / (float) maxLevel;
                int value = channel(pixels[i], c);
                ax += (1 - b) * value;
                bx += b * value;
            }
            start[c] = FastMath.clamp((ax * bb - bx * ab) / determinant, 0, 255);
            end[c] = FastMath.clamp((bx * aa - ax * ab) / determinant, 0, 255);
        }
        return true;
    }

    /**
     * Encodes the red, green and blue channels as BC1 without transparent pixels.
     */
    long encodeBc1(int[] pixels) {
        int first = pixels[0] & 0xFFFFFF;
        boolean solid = true;
        for (int pixel : pixels) {
            solid &= (pixel & 0xFFFFFF) == first;
        }
        if (solid) {
            int r = SOLID_5[channel(first, 0)];
            int g = SOLID_6[channel(first, 1)];
            int b = SOLID_5[channel(first, 2)];
            return packBc1((r & 0xFF) << 11 | (g & 0xFF) << 5 | b & 0xFF, (r >> 8) << 11 | (g >> 8) << 5 | b >> 8,
                    0x55555555);
        }

        fitLine(pixels, 3, start, end);
        int bestError = Integer.MAX_VALUE;
        int bestStart = 0;
        int bestEnd = 0;
        for (int pass = 0; pass < 3; pass++) {
            int color0 = quantize565(start);
            int color1 = quantize565(end);
            int error = assignBc1(pixels, color0, color1, levels);
            if (error >= bestError) {
                break;
            }
            bestError = error;
            bestStart = color0;
            bestEnd = color1;
            System.arraycopy(levels, 0, bestLevels, 0, 16);
            if (!refineLine(pixels, 3, levels, 3, start, end)) {
                break;
            }
        }
        int packed = 0;
        for (int i = 0; i < 16; i++) {
            packed |= bestLevels[i] << (2 * i);
        }
        return packBc1(bestStart, bestEnd, packed);
    }

    private static int quantize565(float[] color) {
        return Math.round(color[0] * 31 / 255) << 11 | Math.round(color[1] * 63 / 255) << 5
                | Math.round(color[2] * 31 / 255);
    }

    private static int assignBc1(int[] pixels, int color0, int color1, int[] levels) {
        int r0 = expand(color0 >> 11, 5);
        int g0 = expand((color0 >> 5) & 63, 6);
        int b0 = expand(color0 & 31, 5);
        int r1 = expand(color1 >> 11, 5);
        int g1 = expand((color1 >> 5) & 63, 6);
        int b1 = expand(color1 & 31, 5);
        int total = 0;
        for (int i = 0; i < 16; i++) {
            int best = Integer.MAX_VALUE;
            for (int level = 0; level < 4; level++) {
                int r = channel(pixels[i], 0) - ((3 - level) * r0 + level * r1) / 3;
                int g = channel(pixels[i], 1) - ((3 - level) * g0 + level * g1) / 3;
                int b = channel(pixels[i], 2) - ((3 - level) * b0 + level * b1) / 3;
                int error = r * r + g * g + b * b;
                if (error < best) {
                    best = error;
                    levels[i] = level;
                }
            }
            total += best;
        }
        return total;
    }

    /**
     * Packs a BC1 block that has four colors.
     *
     * @param color0 one endpoint, as RGB565
     * @param color1 the other endpoint
     * @param levels two bits for each pixel, from 0 for the first endpoint to 3 for
     * the second one
     * @return the block
     */
    static long packBc1(int color0, int color1, int levels) {
        if (color0 == color1) {
            return color0 | (long) color1 << 16;
        }
        if (color0 < color1) {
            // The order of the endpoints selects the variant with four colors.
            int swap = color0;
            color0 = color1;
            color1 = swap;
            levels = ~levels;
        }
        // 0, 1, 2, 3 -> 0, 2, 3, 1
        int highBits = (levels >>> 1) & 0x55555555;
        int lowBits = levels & 0x55555555;
        int codes = (highBits ^ lowBits) << 1 | highBits;
        return color0 | (long) color1 << 16 | (long) codes << 32;
    }

    /**
     * Encodes one channel as BC4.
     */
    long encodeBc4(int[] pixels, int channel) {
        int min = 255;
        int max = 0;
        for (int i = 0; i < 16; i++) {
            values[i] = channel(pixels[i], channel);
            min = Math.min(min, values[i]);
            max = Math.max(max, values[i]);
        }
        long result = max | min << 8;
        if (min != max) {
            for (int i = 0; i < 16; i++) {
                result |= (long) getBc4Code(values[i], min, max) << (16 + 3 * i);
            }
        }
        return result;
    }

    /**
     * Returns the code of the closest of the eight BC4 values.
     */
    static int getBc4Code(int value, int min, int max) {
        int range = max - min;
        // The hardware rounds down or to the nearest value, so the bias is between both.
        int step = ((max - value) * 14 + range - 4) / (2 * range);
        return step <= 0 ? 0 : step >= 7 ? 1 : step + 1;
    }

    /**
     * Encodes one channel as an 8-bit EAC block, which is also a good R11 block.
     */
    long encodeEac(int[] pixels, int channel) {
        for (int i = 0; i < 16; i++) {
            values[i] = channel(pixels[i], channel);
        }
        int parameters = findEacParameters(values, 16);
        return packEac(parameters, values);
    }

    /**
     * Encodes the alpha channel with an intensity table that is already known.
     */
    long encodeEac(int[] pixels, int channel, int table, int multiplier) {
        int min = 255;
        int max = 0;
        for (int i = 0; i < 16; i++) {
            values[i] = channel(pixels[i], channel);
            min = Math.min(min, values[i]);
            max = Math.max(max, values[i]);
        }
        if (min == max || multiplier == 0) {
            return encodeEac(pixels, channel);
        }
        return packEac(getEacBase(min, max, table) | multiplier << 12 | table << 8, values);
    }

    private static int getEacBase(int min, int max, int table) {
        int[] modifiers = EAC_MODIFIERS[table];
        float factor = -modifiers[3] / (float) (modifiers[7] - modifiers[3]);
        return Math.round(min + (max - min) * factor);
    }

    /**
     * Finds the parameters of an EAC block.
     *
     * @param values the values to encode
     * @param count the number of values to use
     * @return the base value, the table at bit 8 and the multiplier at bit 12
     */
    static int findEacParameters(int[] values, int count) {
        int min = 255;
        int max = 0;
        for (int i = 0; i < count; i++) {
            min = Math.min(min, values[i]);
            max = Math.max(max, values[i]);
        }
        if (min == max) {
            // Table 13 has a modifier of zero.
            return min | 13 << 8 | 1 << 12;
        }
        int best = 0;
        int bestError = Integer.MAX_VALUE;
        for (int table = 0; table < 16; table++) {
            int[] modifiers = EAC_MODIFIERS[table];
            int range = modifiers[7] - modifiers[3];
            int base = getEacBase(min, max, table);
            int closest = (max - min + range / 2) / range;
            for (int multiplier = Math.max(1, closest - 1); multiplier <= Math.min(15, closest + 1);
                    multiplier++) {
                int parameters = base | table << 8 | multiplier << 12;
                int error = 0;
                for (int i = 0; i < count && error < bestError; i++) {
                    int delta = getEacValue(parameters, getEacCode(parameters, values[i])) - values[i];
                    error += delta * delta;
                }
                if (error < bestError) {
                    bestError = error;
                    best = parameters;
                }
            }
        }
        return best;
    }

    private static int getEacValue(int parameters, int code) {
        return clamp((parameters & 0xFF) + EAC_MODIFIERS[(parameters >> 8) & 15][code] * (parameters >> 12));
    }

    /**
     * Returns the code of the closest value of an EAC block.
     */
    static int getEacCode(int parameters, int value) {
        int best = 0;
        int bestError = Integer.MAX_VALUE;
        for (int code = 0; code < 8; code++) {
            int error = Math.abs(getEacValue(parameters, code) - value);
            if (error < bestError) {
                bestError = error;
                best = code;
            }
        }
        return best;
    }

    private static long packEac(int parameters, int[] values) {
        long codes = 0;
        for (int x = 0; x < 4; x++) {
            for (int y = 0; y < 4; y++) {
                codes = codes << 3 | getEacCode(parameters, values[y * 4 + x]);
            }
        }
        return packEac(parameters, codes);
    }

    /**
     * Packs an EAC block.
     *
     * @param parameters the result of findEacParameters
     * @param codes the codes, column by column, with the first one at bit 45
     * @return the block
     */
    static long packEac(int parameters, long codes) {
        return Long.reverseBytes((long) (parameters & 0xFF) << 56 | (long) (parameters >> 12) << 52
                | (long) ((parameters >> 8) & 15) << 48 | codes);
    }

    /**
     * Encodes the red, green and blue channels as ETC1.
     */
    long encodeEtc1(int[] pixels) {
        long best = 0;
        int bestError = Integer.MAX_VALUE;
        for (int flip = 0; flip < 2; flip++) {
            int[] average0 = getAverage(pixels, flip, 0);
            int[] average1 = getAverage(pixels, flip, 1);
            int base0 = 0;
            int base1 = 0;
            boolean differential = true;
            for (int c = 0; c < 3; c++) {
                int value0 = (average0[c] * 31 + 1020) / 2040;
                int value1 = (average1[c] * 31 + 1020) / 2040;
                differential &= value1 - value0 >= -4 && value1 - value0 <= 3;
                base0 |= value0 << (8 * c);
                base1 |= value1 << (8 * c);
            }
            if (!differential) {
                base0 = 0;
                base1 = 0;
                for (int c = 0; c < 3; c++) {
                    base0 |= (average0[c] * 15 + 1020) / 2040 << (8 * c);
                    base1 |= (average1[c] * 15 + 1020) / 2040 << (8 * c);
                }
            }
            int bits = differential ? 5 : 4;
            long result0 = findEtcTable(pixels, flip, 0, base0, bits);
            long result1 = findEtcTable(pixels, flip, 1, base1, bits);
            int error = (int) (result0 >>> 3) + (int) (result1 >>> 3);
            if (error < bestError) {
                bestError = error;
                best = packEtc1(base0, base1, differential, flip, (int) result0 & 7, (int) result1 & 7,
                        etcSelectors);
            }
        }
        return best;
    }

    private static int[] getAverage(int[] pixels, int flip, int half) {
        int[] sums = new int[3];
        for (int i = 0; i < 16; i++) {
            if (getEtcHalf(i, flip) == half) {
                for (int c = 0; c < 3; c++) {
                    sums[c] += channel(pixels[i], c);
                }
            }
        }
        return sums;
    }

    private static int getEtcHalf(int pixel, int flip) {
        return flip != 0 ? pixel >> 3 : (pixel >> 1) & 1;
    }

    /**
     * Finds the best intensity table for half a block and stores its selectors.
     *
     * @return the table and, starting at bit 3, the error
     */
    private long findEtcTable(int[] pixels, int flip, int half, int base, int bits) {
        int r = expandEtc(channel(base, 0), bits);
        int g = expandEtc(channel(base, 1), bits);
        int b = expandEtc(channel(base, 2), bits);
        int count = 0;
        for (int i = 0; i < 16; i++) {
            if (getEtcHalf(i, flip) == half) {
                etcPixels[count++] = i;
            }
        }
        int bestError = Integer.MAX_VALUE;
        int bestTable = 0;
        long bestSelectors = 0;
        for (int table = 0; table < 8; table++) {
            int[] modifiers = ETC_MODIFIERS[table];
            int error = 0;
            long selectors = 0;
            for (int i = 0; i < 8 && error < bestError; i++) {
                int pixel = pixels[etcPixels[i]];
                int best = Integer.MAX_VALUE;
                int selector = 0;
                for (int s = 0; s < 4; s++) {
                    int dr = clamp(r + modifiers[s]) - channel(pixel, 0);
                    int dg = clamp(g + modifiers[s]) - channel(pixel, 1);
                    int db = clamp(b + modifiers[s]) - channel(pixel, 2);
                    int distance = dr * dr + dg * dg + db * db;
                    if (distance < best) {
                        best = distance;
                        selector = s;
                    }
                }
                error += best;
                selectors |= (long) selector << (2 * i);
            }
            if (error < bestError) {
                bestError = error;
                bestTable = table;
                bestSelectors = selectors;
            }
        }
        for (int i = 0; i < 8; i++) {
            etcSelectors[etcPixels[i]] = (int) (bestSelectors >> (2 * i)) & 3;
        }
        return (long) bestError << 3 | bestTable;
    }

    private static int expandEtc(int value, int bits) {
        return bits == 5 ? value << 3 | value >> 2 : value * 17;
    }

    /**
     * Encodes a block as ETC1 with parameters that are already known.
     *
     * @param pixels the pixels
     * @param flip 1 if the halves are above each other
     * @param differential true if the base colors have five bits
     * @param table0 the intensity table of the first half
     * @param table1 the intensity table of the second half
     * @param bias how to round the base colors, or -1 to round to the nearest
     * @return the block
     */
    long encodeEtc1(int[] pixels, int flip, boolean differential, int table0, int table1, int bias) {
        int limit = differential ? 31 : 15;
        int[] bases = new int[2];
        for (int half = 0; half < 2; half++) {
            int[] average = getAverage(pixels, flip, half);
            for (int c = 0; c < 3; c++) {
                int value = (average[c] * limit + 1020) / 2040;
                if (bias >= 0) {
                    value = applyEtcBias(value, c, bias, limit, half);
                }
                bases[half] |= value << (8 * c);
            }
        }
        if (differential) {
            // Limit the second color to the range that can be stored.
            int limited = 0;
            for (int c = 0; c < 3; c++) {
                int value = channel(bases[0], c);
                int delta = channel(bases[1], c) - value;
                limited |= (value + Math.max(-4, Math.min(3, delta))) << (8 * c);
            }
            bases[1] = limited;
        }
        for (int half = 0; half < 2; half++) {
            int[] modifiers = ETC_MODIFIERS[half == 0 ? table0 : table1];
            int bits = differential ? 5 : 4;
            int r = expandEtc(channel(bases[half], 0), bits);
            int g = expandEtc(channel(bases[half], 1), bits);
            int b = expandEtc(channel(bases[half], 2), bits);
            int[] brightness = new int[4];
            for (int s = 0; s < 4; s++) {
                brightness[s] = clamp(r + modifiers[s]) * 54 + clamp(g + modifiers[s]) * 183
                        + clamp(b + modifiers[s]) * 19;
            }
            for (int i = 0; i < 16; i++) {
                if (getEtcHalf(i, flip) == half) {
                    int value = channel(pixels[i], 0) * 108 + channel(pixels[i], 1) * 366
                            + channel(pixels[i], 2) * 38;
                    int selector = 0;
                    while (selector < 3 && value >= brightness[selector] + brightness[selector + 1]) {
                        selector++;
                    }
                    etcSelectors[i] = selector;
                }
            }
        }
        return packEtc1(bases[0], bases[1], differential, flip, table0, table1, etcSelectors);
    }

    private static int applyEtcBias(int value, int channel, int bias, int limit, int half) {
        int delta;
        switch (bias) {
            case 2:
            case 5:
            case 6:
                delta = half == 0 && channel == (bias == 2 ? 0 : bias - 4) ? -1 : 0;
                break;
            case 7:
            case 11:
            case 15:
                delta = half == 0 && channel == (bias - 7) / 4 ? 1 : 0;
                break;
            case 18:
            case 19:
            case 20:
                delta = half == 1 && channel == bias - 18 ? -1 : 0;
                break;
            case 21:
            case 24:
            case 8:
                delta = half == 1 && channel == (bias == 8 ? 2 : (bias - 21) / 3) ? 1 : 0;
                break;
            case 10:
                delta = -2;
                break;
            case 27:
                delta = half == 0 ? -1 : 0;
                break;
            case 28:
                delta = half == 0 ? 1 : -1;
                break;
            case 29:
                delta = half == 0 ? 0 : 1;
                break;
            case 30:
                delta = half == 0 ? 0 : -1;
                break;
            case 31:
                delta = half == 0 ? 1 : 0;
                break;
            default:
                delta = bias / (channel == 0 ? 1 : channel == 1 ? 3 : 9) % 3 - 1;
                break;
        }
        if (value == 0) {
            return delta == -2 ? 3 : delta + 1;
        } else if (value == limit) {
            return value + delta - 1;
        }
        int result = value + delta;
        return result < 0 || result > limit ? value - delta : result;
    }

    /**
     * Packs an ETC1 block.
     *
     * @param base0 the base color of the first half, with four or five bits per
     * channel in separate bytes
     * @param base1 the base color of the second half
     * @param differential true if the base colors have five bits
     * @param flip 1 if the halves are above each other
     * @param table0 the intensity table of the first half
     * @param table1 the intensity table of the second half
     * @param selectors the selectors, from dark to bright, row by row
     * @return the block
     */
    static long packEtc1(int base0, int base1, boolean differential, int flip, int table0, int table1,
            int[] selectors) {
        int colors = 0;
        for (int c = 0; c < 3; c++) {
            int value0 = channel(base0, c);
            int value1 = channel(base1, c);
            colors = colors << 8 | (differential ? value0 << 3 | (value1 - value0) & 7 : value0 << 4 | value1);
        }
        int head = colors << 8 | table0 << 5 | table1 << 2 | (differential ? 2 : 0) | flip;
        int codes = 0;
        for (int i = 0; i < 16; i++) {
            int code = ETC_CODES[selectors[i]];
            int bit = (i & 3) * 4 + (i >> 2);
            codes |= (code & 1) << bit | (code >> 1) << (bit + 16);
        }
        return Long.reverseBytes((long) head << 32 | codes & 0xFFFFFFFFL);
    }

    /**
     * Tells whether an ETC1 block can be flipped vertically without a loss.
     */
    static boolean isEtc1Flippable(long block) {
        int head = (int) (Long.reverseBytes(block) >>> 32);
        // A difference of -4 has no counterpart.
        return (head & 3) != 3 || (head >> 24 & 7) != 4 && (head >> 16 & 7) != 4 && (head >> 8 & 7) != 4;
    }

    /**
     * Flips an ETC1 block vertically.
     */
    static long flipEtc1(long block) {
        long value = Long.reverseBytes(block);
        int head = (int) (value >>> 32);
        int codes = (int) value;
        codes = (codes & 0x11111111) << 3 | (codes & 0x22222222) << 1 | (codes >>> 1) & 0x22222222
                | (codes >>> 3) & 0x11111111;
        if ((head & 1) != 0) {
            // The halves are above each other.
            int colors = 0;
            for (int shift = 24; shift > 0; shift -= 8) {
                int color = (head >>> shift) & 0xFF;
                if ((head & 2) != 0) {
                    int delta = (color & 7) << 29 >> 29;
                    color = ((color >> 3) + delta) << 3 & 0xFF | -delta & 7;
                } else {
                    color = (color & 15) << 4 | color >> 4;
                }
                colors |= color << shift;
            }
            head = colors | (head & 0x1C) << 3 | (head >> 3) & 0x1C | head & 3;
        }
        return Long.reverseBytes((long) head << 32 | codes & 0xFFFFFFFFL);
    }

    /**
     * Flips an EAC block vertically.
     */
    static long flipEac(long block) {
        long value = Long.reverseBytes(block);
        value = value & 0xFFFF000000000000L | (value & 0x007007007007L) << 9 | (value & 0x038038038038L) << 3
                | (value >>> 3) & 0x038038038038L | (value >>> 9) & 0x007007007007L;
        return Long.reverseBytes(value);
    }
}
