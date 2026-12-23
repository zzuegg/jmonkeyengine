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
 * Converts blocks of Basis Universal's UASTC LDR 4x4 format to other formats. An
 * instance is only used by one thread.
 *
 * <p>UASTC is a subset of ASTC with a different encoding. All of its modes can be
 * converted to ASTC without a loss and to BC7 with hardly any loss.
 *
 * <p>The conversions and tables are based on Basis Universal, which is
 * Copyright (C) 2019-2024 Binomial LLC and licensed under the Apache License 2.0.
 */
final class UastcBlock {

    private static final int SOLID_MODE = 8;
    private static final int MODE_COUNT = 19;

    /** The mode of each combination of the lowest seven bits. */
    private static final int[] MODES = new int[128];
    /** The code of each mode and, starting at bit 8, its length. */
    private static final int[] MODE_CODES = {
        0x401, 0x635, 0x51D, 0x503, 0x513, 0x50B, 0x51B, 0x507, 0x517, 0x50F, 0x302, 0x200, 0x306, 0x51F,
        0x50D, 0x705, 0x615, 0x625, 0x409};
    private static final int[] WEIGHT_BITS = {4, 2, 3, 2, 2, 3, 2, 2, 0, 2, 4, 2, 3, 1, 2, 4, 2, 2, 5};
    private static final int[] ENDPOINT_RANGES = {
        19, 20, 8, 7, 12, 20, 18, 12, 0, 8, 13, 13, 19, 20, 20, 20, 20, 20, 11};
    private static final int[] SUBSETS = {1, 1, 2, 3, 2, 1, 1, 2, 0, 2, 1, 1, 1, 1, 1, 1, 2, 1, 1};
    private static final int[] CHANNELS = {3, 3, 3, 3, 3, 3, 3, 3, 4, 4, 4, 4, 4, 4, 4, 2, 2, 2, 3};
    /** The modes with a second set of weights for one channel. */
    private static final int DUAL_PLANE_MODES = 1 << 6 | 1 << 11 | 1 << 13 | 1 << 17;
    /** The modes without hints that improve ETC1 colors. */
    private static final int MODES_WITHOUT_BIAS = 1 << 10 | 1 << 11 | 1 << 12;
    /** The first bits of ASTC blocks, which describe the weights. */
    private static final int[] ASTC_BLOCK_MODES = {
        0x242, 0x42, 0x53, 0x42, 0x42, 0x53, 0x442, 0x42, 0, 0x42, 0x242, 0x442, 0x53, 0x441, 0x42, 0x242,
        0x42, 0x442, 0x253};
    /** The weights from 0 to 64 for each number of weight bits. */
    private static final int[][] WEIGHTS = {
        null, {0, 64}, {0, 21, 43, 64}, {0, 9, 18, 27, 37, 46, 55, 64},
        {0, 4, 8, 12, 17, 21, 25, 29, 35, 39, 43, 47, 52, 56, 60, 64},
        {0, 2, 4, 6, 8, 10, 12, 14, 16, 18, 20, 22, 24, 26, 28, 30, 34, 36, 38, 40, 42, 44, 46, 48, 50, 52, 54,
            56, 58, 60, 62, 64}};
    /** Converts weights to the 16 weights of BC7 mode 6. */
    private static final int[][] BC7_WEIGHTS = {
        null, null, {0, 5, 10, 15}, {0, 2, 4, 6, 9, 11, 13, 15},
        {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15},
        {0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 6, 7, 8, 9, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13, 14, 14, 15,
            15}};
    /** The ASTC seeds of the patterns that BC7 supports too. */
    private static final int[] TWO_SUBSET_SEEDS = {
        28, 20, 16, 29, 91, 9, 107, 72, 149, 204, 50, 114, 496, 17, 78, 39, 252, 828, 43, 156, 116, 210, 476,
        273, 684, 359, 246, 195, 694, 524};
    private static final int[] THREE_SUBSET_SEEDS = {260, 74, 32, 156, 183, 15, 745, 0, 335, 902, 254};
    /** The ASTC seeds of the patterns of mode 7, which needs three BC7 subsets. */
    private static final int[] MODE_7_SEEDS = {
        36, 48, 61, 137, 161, 183, 226, 281, 302, 307, 479, 495, 593, 594, 605, 799, 812, 988, 993};
    /** The partitions of each kind, first as they are and then flipped. */
    private static final BlockPartition[][] TWO_SUBSETS = createPartitions(TWO_SUBSET_SEEDS, 2, 2);
    private static final BlockPartition[][] THREE_SUBSETS = createPartitions(THREE_SUBSET_SEEDS, 3, 3);
    private static final BlockPartition[][] MODE_7_SUBSETS = createPartitions(MODE_7_SEEDS, 2, 3);
    /** The colors of the endpoints for each range that is used. */
    private static final int[][] COLORS = new int[21][];
    /** The closest endpoint of each color, for the ranges used by the encoder. */
    private static final int[][] CLOSEST = new int[21][];
    /** BC7 endpoints with one color, which use the second weight: low | high << 8. */
    private static final int[] SOLID_BC7 = new int[256];
    /** The endpoints with a lowest bit of zero or one that are closest to each color. */
    private static final PrecisionTable SHARED_6 = new PrecisionTable(6, true);
    private static final PrecisionTable UNIQUE_7 = new PrecisionTable(7, false);
    private static final PrecisionTable UNIQUE_5 = new PrecisionTable(5, false);

    static {
        for (int i = 0; i < 128; i++) {
            MODES[i] = -1;
            for (int mode = 0; mode < MODE_COUNT; mode++) {
                int mask = (1 << (MODE_CODES[mode] >> 8)) - 1;
                if ((i & mask) == (MODE_CODES[mode] & 0xFF)) {
                    MODES[i] = mode;
                }
            }
        }
        for (int range : ENDPOINT_RANGES) {
            COLORS[range] = AstcSequence.createColors(range);
        }
        for (int range : new int[]{13, 19}) {
            CLOSEST[range] = new int[256];
            for (int color = 0; color < 256; color++) {
                for (int i = 1; i < COLORS[range].length; i++) {
                    int best = COLORS[range][CLOSEST[range][color]];
                    if (Math.abs(COLORS[range][i] - color) < Math.abs(best - color)) {
                        CLOSEST[range][color] = i;
                    }
                }
            }
        }
        for (int color = 0; color < 256; color++) {
            int best = Integer.MAX_VALUE;
            for (int low = 0; low < 128; low++) {
                for (int high = 0; high < 128; high++) {
                    int value = (BlockEncoder.expand(low, 7) * 43 + BlockEncoder.expand(high, 7) * 21 + 32) >> 6;
                    int error = Math.abs(value - color) * 1024 + Math.abs(high - low);
                    if (error < best) {
                        best = error;
                        SOLID_BC7[color] = low | high << 8;
                    }
                }
            }
        }
    }

    private int mode;
    /** A color, if all pixels have the same one. */
    private int solidColor;
    /** The index of the partition pattern. */
    private int pattern;
    private boolean flipped;
    private BlockPartition partition;
    /** The channel that uses the second set of weights, or -1. */
    private int secondChannel;
    /** The encoded endpoints, with the low and high value of each channel in turn. */
    private final int[] endpoints = new int[18];
    private final int[] weights = new int[16];
    private final int[] secondWeights = new int[16];
    private int etcFlip;
    private boolean etcDifferential;
    private int etcTable0;
    private int etcTable1;
    private int etcBias;
    private int etcSelector;
    private int etcColor;
    private int eacHint;

    private long low;
    private long high;
    private int position;

    // Scratch memory
    private final BlockEncoder encoder = new BlockEncoder();
    private final Bc7Block bc7 = new Bc7Block();
    private final int[] pixels = new int[16];
    private final int[] palette = new int[32];
    private final int[] swapped = new int[18];

    /**
     * Finds the colors that can be stored with a given number of bits, of which the
     * lowest one is the same for all channels.
     */
    private static final class PrecisionTable {

        final int[][] values = new int[2][256];
        final float[][] errors = new float[2][256];

        PrecisionTable(int bits, boolean normalized) {
            int max = (2 << bits) - 1;
            for (int lowestBit = 0; lowestBit < 2; lowestBit++) {
                for (int color = 0; color < 256; color++) {
                    // Floats make the results the same as those of Basis Universal.
                    float exact = color / 255f;
                    int value = (int) ((exact * max - lowestBit) / 2 + 0.5f) * 2 + lowestBit;
                    value = Math.max(lowestBit, Math.min(max - 1 + lowestBit, value));
                    int expanded = BlockEncoder.expand(value, bits + 1);
                    float error = normalized ? expanded / 255f - exact : expanded - exact * 255;
                    values[lowestBit][color] = value >> 1;
                    errors[lowestBit][color] = error * error;
                }
            }
        }
    }

    private static BlockPartition[][] createPartitions(int[] seeds, int astcCount, int bc7Count) {
        BlockPartition[][] result = new BlockPartition[2][seeds.length];
        for (int i = 0; i < seeds.length; i++) {
            int pattern = BlockPartition.getAstcPattern(seeds[i], astcCount);
            result[0][i] = new BlockPartition(pattern, astcCount, bc7Count);
            result[1][i] = new BlockPartition(BlockPartition.flip(pattern), astcCount, bc7Count);
        }
        return result;
    }

    /**
     * Reads a block.
     *
     * @param low the first eight bytes, with the first byte in the lowest bits
     * @param high the other eight bytes
     * @return false if the block is damaged
     */
    boolean read(long low, long high) {
        this.low = low;
        this.high = high;
        flipped = false;
        mode = MODES[(int) low & 127];
        if (mode < 0) {
            return false;
        }
        position = MODE_CODES[mode] >> 8;
        if (mode == SOLID_MODE) {
            solidColor = read(8) | read(8) << 8 | read(8) << 16 | read(8) << 24;
            etcDifferential = read(1) != 0;
            etcTable0 = read(3);
            etcSelector = read(2);
            etcColor = read(5) | read(5) << 8 | read(5) << 16;
            return true;
        }

        boolean alpha = CHANNELS[mode] != 3;
        boolean bias = (MODES_WITHOUT_BIAS >> mode & 1) == 0;
        // Skip the hints for BC1.
        position += bias ? 2 : 1;
        etcFlip = read(1);
        etcDifferential = read(1) != 0;
        etcTable0 = read(3);
        etcTable1 = read(3);
        etcBias = bias ? read(5) : -1;
        eacHint = alpha ? read(8) : 0;

        int subsets = SUBSETS[mode];
        pattern = subsets == 1 ? 0 : read(subsets == 2 ? 5 : 4);
        if (!findPartition()) {
            return false;
        }
        boolean dualPlane = (DUAL_PLANE_MODES >> mode & 1) != 0;
        secondChannel = !dualPlane ? -1 : mode == 17 ? 3 : read(2);

        readEndpoints(CHANNELS[mode] * 2 * subsets, ENDPOINT_RANGES[mode]);

        // The highest bit of the first weight of each subset isn't stored.
        int anchors = 1;
        for (int subset = 0; subset < subsets && partition != null; subset++) {
            anchors |= 1 << BlockPartition.getFirstPixel(partition.pattern, subset);
        }
        int bits = WEIGHT_BITS[mode];
        for (int i = 0; i < 16; i++) {
            int count = bits - (anchors >> i & 1);
            weights[i] = read(count);
            if (dualPlane) {
                secondWeights[i] = read(count);
            }
        }
        return true;
    }

    private int read(int count) {
        long bits;
        if (position >= 64) {
            bits = high >>> (position - 64);
        } else {
            bits = low >>> position;
            if (position + count > 64) {
                bits |= high << (64 - position);
            }
        }
        position += count;
        return (int) bits & (1 << count) - 1;
    }

    private void readEndpoints(int count, int range) {
        int bits = AstcSequence.getBits(range);
        int group = 0;
        int base = 0;
        if (AstcSequence.hasTrits(range)) {
            group = 5;
            base = 3;
        } else if (AstcSequence.hasQuints(range)) {
            group = 3;
            base = 5;
        }
        if (group != 0) {
            for (int i = 0; i < count; i += group) {
                int size = Math.min(group, count - i);
                int levels = 1;
                for (int j = 0; j < size; j++) {
                    levels *= base;
                }
                int packed = read(32 - Integer.numberOfLeadingZeros(levels - 1));
                for (int j = 0; j < size; j++) {
                    endpoints[i + j] = packed % base << bits;
                    packed /= base;
                }
            }
        }
        for (int i = 0; i < count; i++) {
            int value = read(bits);
            endpoints[i] = group != 0 ? endpoints[i] | value : value;
        }
    }

    private boolean findPartition() {
        partition = null;
        if (SUBSETS[mode] == 1) {
            return true;
        }
        BlockPartition[][] partitions = mode == 3 ? THREE_SUBSETS : mode == 7 ? MODE_7_SUBSETS : TWO_SUBSETS;
        int direction = flipped ? 1 : 0;
        if (pattern >= partitions[direction].length) {
            return false;
        }
        partition = partitions[direction][pattern];
        return true;
    }

    /**
     * Flips the block vertically. The hints for ETC only fit the original block.
     */
    void flip() {
        flipped = !flipped;
        if (mode != SOLID_MODE) {
            findPartition();
            flipRows(weights);
            flipRows(secondWeights);
        }
    }

    private static void flipRows(int[] values) {
        for (int i = 0; i < 8; i++) {
            int swap = values[i];
            values[i] = values[i ^ 12];
            values[i ^ 12] = swap;
        }
    }

    private int getColor(int subset, int channel, int end) {
        int channels = CHANNELS[mode];
        if (channels == 2) {
            // Gray and alpha
            channel = channel == 3 ? 1 : 0;
        } else if (channel >= channels) {
            return 255;
        }
        return COLORS[ENDPOINT_RANGES[mode]][endpoints[(subset * channels + channel) * 2 + end]];
    }

    private static int interpolate(int start, int end, int weight) {
        // Linear images use 16 bits, which start with the value and repeat it.
        return (start * 257 * (64 - weight) + end * 257 * weight + 32) >> 14;
    }

    /**
     * Decodes the pixels.
     *
     * @param out receives RGBA8 values with red in the lowest byte
     */
    void toPixels(int[] out) {
        if (mode == SOLID_MODE) {
            for (int i = 0; i < 16; i++) {
                out[i] = solidColor;
            }
            return;
        }
        int[] table = WEIGHTS[WEIGHT_BITS[mode]];
        int subsets = SUBSETS[mode];
        for (int subset = 0; subset < subsets; subset++) {
            for (int level = 0; level < table.length; level++) {
                palette[level] = 0;
            }
            for (int channel = 0; channel < 4; channel++) {
                int start = getColor(subset, channel, 0);
                int end = getColor(subset, channel, 1);
                for (int level = 0; level < table.length; level++) {
                    palette[level] |= interpolate(start, end, table[level]) << (8 * channel);
                }
            }
            for (int i = 0; i < 16; i++) {
                if (partition == null || BlockPartition.getSubset(partition.pattern, i) == subset) {
                    out[i] = palette[weights[i]];
                    if (secondChannel >= 0) {
                        int mask = 0xFF << (8 * secondChannel);
                        out[i] = out[i] & ~mask | palette[secondWeights[i]] & mask;
                    }
                }
            }
        }
    }

    /**
     * Converts the block to ASTC, without a loss unless it is flipped.
     */
    void toAstc(BlockBits out) {
        out.clear();
        if (mode == SOLID_MODE) {
            out.low = 0xFFFFFFFFFFFFFDFCL;
            for (int channel = 0; channel < 4; channel++) {
                out.high |= BlockEncoder.channel(solidColor, channel) * 257L << (16 * channel);
            }
            return;
        }
        if (partition != null && partition.astcSeed < 0) {
            reencode();
        }

        int subsets = SUBSETS[mode];
        int channels = CHANNELS[mode];
        int endpointFormat = channels * 4 - 4;
        out.put(ASTC_BLOCK_MODES[mode], 11);
        out.put(subsets - 1, 2);
        if (subsets == 1) {
            out.put(endpointFormat, 4);
        } else {
            out.put(partition.astcSeed, 10);
            // Two zero bits say that all subsets use the same format.
            out.put(endpointFormat << 2, 6);
        }

        // Decoders change the colors if the second endpoint is the darker one.
        int size = channels * 2;
        int inverted = 0;
        for (int subset = 0; subset < subsets; subset++) {
            int source = subsets == 1 ? 0 : partition.astcSubsets[subset];
            int swap = 0;
            if (channels != 2) {
                int start = getColor(source, 0, 0) + getColor(source, 1, 0) + getColor(source, 2, 0);
                int end = getColor(source, 0, 1) + getColor(source, 1, 1) + getColor(source, 2, 1);
                if (end < start) {
                    swap = 1;
                    inverted |= 1 << source;
                }
            }
            for (int i = 0; i < size; i++) {
                swapped[subset * size + i] = endpoints[source * size + (i ^ swap)];
            }
        }
        AstcSequence.write(out, swapped, size * subsets, ENDPOINT_RANGES[mode]);

        // The weights are at the end, in reverse order.
        int bits = WEIGHT_BITS[mode];
        int maxWeight = (1 << bits) - 1;
        int next = 128;
        for (int i = 0; i < 16; i++) {
            int subset = partition == null ? 0 : BlockPartition.getSubset(partition.pattern, i);
            int invert = (inverted >> subset & 1) != 0 ? maxWeight : 0;
            next -= bits;
            putReversed(out, weights[i] ^ invert, bits, next);
            if (secondChannel >= 0) {
                next -= bits;
                putReversed(out, secondWeights[i] ^ invert, bits, next);
            }
        }
        if (secondChannel >= 0) {
            putReversed(out, Integer.reverse(secondChannel) >>> 30, 2, next - 2);
        }
    }

    private static void putReversed(BlockBits out, int value, int count, int position) {
        long bits = Integer.reverse(value) >>> (32 - count);
        if (position >= 64) {
            out.high |= bits << (position - 64);
        } else {
            out.low |= bits << position;
            if (position + count > 64) {
                out.high |= bits >>> (64 - position);
            }
        }
    }

    /**
     * Replaces the block by a similar one with a single subset, which works in all
     * formats.
     */
    private void reencode() {
        toPixels(pixels);
        encode(pixels, CHANNELS[mode] != 3);
    }

    /**
     * Encodes pixels, quickly rather than with the best quality. The block has no
     * hints for ETC, so it is only meant for ASTC and BC7.
     *
     * @param pixels RGBA8 values with red in the lowest byte
     * @param alpha true to use the alpha channel
     */
    void encode(int[] pixels, boolean alpha) {
        int channels = alpha ? 4 : 3;
        mode = alpha ? 10 : 0;
        flipped = false;
        partition = null;
        secondChannel = -1;
        int[] closest = CLOSEST[ENDPOINT_RANGES[mode]];
        int[] table = WEIGHTS[4];
        float[] start = new float[4];
        float[] end = new float[4];
        int[] levels = new int[16];
        BlockEncoder.fitLine(pixels, channels, start, end);
        int[] best = new int[8];
        int bestError = Integer.MAX_VALUE;
        for (int pass = 0; pass < 3; pass++) {
            for (int channel = 0; channel < channels; channel++) {
                endpoints[channel * 2] = closest[Math.round(start[channel])];
                endpoints[channel * 2 + 1] = closest[Math.round(end[channel])];
            }
            for (int level = 0; level < 16; level++) {
                palette[level] = 0;
                for (int channel = 0; channel < channels; channel++) {
                    int color = interpolate(getColor(0, channel, 0), getColor(0, channel, 1), table[level]);
                    palette[level] |= color << (8 * channel);
                }
            }
            int error = 0;
            for (int i = 0; i < 16; i++) {
                int closestError = Integer.MAX_VALUE;
                for (int level = 0; level < 16; level++) {
                    int distance = 0;
                    for (int channel = 0; channel < channels; channel++) {
                        int delta = BlockEncoder.channel(pixels[i], channel)
                                - BlockEncoder.channel(palette[level], channel);
                        distance += delta * delta;
                    }
                    if (distance < closestError) {
                        closestError = distance;
                        levels[i] = level;
                    }
                }
                error += closestError;
            }
            if (error >= bestError) {
                break;
            }
            bestError = error;
            System.arraycopy(endpoints, 0, best, 0, 8);
            System.arraycopy(levels, 0, weights, 0, 16);
            if (!BlockEncoder.refineLine(pixels, channels, levels, 15, start, end)) {
                break;
            }
        }
        System.arraycopy(best, 0, endpoints, 0, 8);
    }

    /**
     * Converts the block to BC7.
     */
    void toBc7(BlockBits out) {
        bc7.partition = 0;
        if (mode == SOLID_MODE) {
            solidToBc7();
            bc7.pack(out);
            return;
        }
        if (partition != null && partition.bc7Partition < 0) {
            reencode();
        }

        if (secondChannel >= 0) {
            bc7.mode = 5;
            bc7.rotation = (secondChannel + 1) & 3;
            for (int channel = 0; channel < 4; channel++) {
                // BC7 exchanges the channel that has its own weights with alpha.
                int target = channel == secondChannel ? 3 : channel == 3 ? secondChannel : channel;
                int start = getColor(0, channel, 0);
                int end = getColor(0, channel, 1);
                bc7.low[0][target] = target < 3 ? (start * 127 + 127) / 255 : start;
                bc7.high[0][target] = target < 3 ? (end * 127 + 127) / 255 : end;
            }
            int scale = WEIGHT_BITS[mode] == 1 ? 3 : 1;
            for (int i = 0; i < 16; i++) {
                bc7.selectors[i] = weights[i] * scale;
                bc7.alphaSelectors[i] = secondWeights[i] * scale;
            }
            bc7.pack(out);
            return;
        }

        switch (mode) {
            case 1:
                bc7.mode = 3;
                setBc7Endpoints(0, 0, UNIQUE_7, 3);
                setBc7Endpoints(1, 0, UNIQUE_7, 3);
                break;
            case 2:
            case 4:
            case 9:
            case 16:
                bc7.mode = mode == 2 ? 1 : mode == 4 ? 3 : 7;
                for (int subset = 0; subset < 2; subset++) {
                    PrecisionTable table = mode == 2 ? SHARED_6 : mode == 4 ? UNIQUE_7 : UNIQUE_5;
                    setBc7Endpoints(subset, partition.bc7Subsets[subset], table, mode < 9 ? 3 : 4);
                }
                break;
            case 3:
            case 7:
                bc7.mode = 2;
                for (int subset = 0; subset < 3; subset++) {
                    for (int channel = 0; channel < 3; channel++) {
                        int source = partition.bc7Subsets[subset];
                        bc7.low[subset][channel] = (getColor(source, channel, 0) * 31 + 127) / 255;
                        bc7.high[subset][channel] = (getColor(source, channel, 1) * 31 + 127) / 255;
                    }
                }
                break;
            default:
                bc7.mode = 6;
                setBc7Endpoints(0, 0, UNIQUE_7, CHANNELS[mode] == 3 ? 3 : 4);
                if (CHANNELS[mode] == 3) {
                    bc7.low[0][3] = 127;
                    bc7.high[0][3] = 127;
                }
                break;
        }
        if (partition != null) {
            bc7.partition = partition.bc7Partition;
        }
        for (int i = 0; i < 16; i++) {
            bc7.selectors[i] = bc7.mode == 6 ? BC7_WEIGHTS[WEIGHT_BITS[mode]][weights[i]] : weights[i];
        }
        bc7.pack(out);
    }

    private void setBc7Endpoints(int subset, int source, PrecisionTable table, int channels) {
        if (table == SHARED_6) {
            // Both endpoints have the same lowest bit.
            float error0 = 0;
            float error1 = 0;
            for (int channel = 0; channel < channels; channel++) {
                int start = getColor(source, channel, 0);
                int end = getColor(source, channel, 1);
                error0 += table.errors[0][start] + table.errors[0][end];
                error1 += table.errors[1][start] + table.errors[1][end];
            }
            int lowestBit = error1 < error0 ? 1 : 0;
            bc7.lowBit[subset] = lowestBit;
            for (int channel = 0; channel < channels; channel++) {
                bc7.low[subset][channel] = table.values[lowestBit][getColor(source, channel, 0)];
                bc7.high[subset][channel] = table.values[lowestBit][getColor(source, channel, 1)];
            }
            return;
        }
        for (int end = 0; end < 2; end++) {
            float error0 = 0;
            float error1 = 0;
            for (int channel = 0; channel < channels; channel++) {
                int color = getColor(source, channel, end);
                error0 += table.errors[0][color];
                error1 += table.errors[1][color];
            }
            int lowestBit = error1 < error0 ? 1 : 0;
            (end == 0 ? bc7.lowBit : bc7.highBit)[subset] = lowestBit;
            int[] target = (end == 0 ? bc7.low : bc7.high)[subset];
            for (int channel = 0; channel < channels; channel++) {
                target[channel] = table.values[lowestBit][getColor(source, channel, end)];
            }
        }
    }

    private void solidToBc7() {
        bc7.mode = 5;
        bc7.rotation = 0;
        for (int channel = 0; channel < 4; channel++) {
            int color = BlockEncoder.channel(solidColor, channel);
            bc7.low[0][channel] = channel == 3 ? color : SOLID_BC7[color] & 0xFF;
            bc7.high[0][channel] = channel == 3 ? color : SOLID_BC7[color] >> 8;
        }
        bc7.fillSelectors(1, 0);
    }

    /**
     * Converts the colors to ETC1.
     */
    long toEtc1() {
        if (mode == SOLID_MODE) {
            int[] selectors = pixels;
            for (int i = 0; i < 16; i++) {
                selectors[i] = etcSelector;
            }
            return BlockEncoder.packEtc1(etcColor, etcColor, etcDifferential, 0, etcTable0, etcTable0, selectors);
        }
        boolean flip = flipped;
        if (flip) {
            // The hints only fit the original block.
            flip();
        }
        toPixels(pixels);
        long result = encoder.encodeEtc1(pixels, etcFlip, etcDifferential, etcTable0, etcTable1, etcBias);
        if (flip) {
            flip();
            if (!BlockEncoder.isEtc1Flippable(result)) {
                toPixels(pixels);
                return encoder.encodeEtc1(pixels);
            }
            result = BlockEncoder.flipEtc1(result);
        }
        return result;
    }

    /**
     * Converts a channel to EAC.
     *
     * @param channel the channel. The block has hints for alpha.
     */
    long toEac(int channel) {
        toPixels(pixels);
        if (channel == 3 && mode != SOLID_MODE) {
            return encoder.encodeEac(pixels, 3, eacHint & 15, eacHint >> 4);
        }
        return encoder.encodeEac(pixels, channel);
    }

    /**
     * Converts the colors to BC1.
     */
    long toBc1() {
        toPixels(pixels);
        return encoder.encodeBc1(pixels);
    }

    /**
     * Converts a channel to BC4.
     */
    long toBc4(int channel) {
        toPixels(pixels);
        return encoder.encodeBc4(pixels, channel);
    }
}
