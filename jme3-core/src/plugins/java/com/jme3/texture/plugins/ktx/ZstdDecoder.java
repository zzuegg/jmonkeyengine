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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Decompresses Zstandard frames (RFC 8878) whose decompressed size is known.
 * Written in plain Java, so that it runs on every platform. Dictionaries are not
 * supported and checksums are not verified, because KTX2 files need neither.
 */
final class ZstdDecoder {

    /**
     * The number of readable bytes that must follow the compressed data in the
     * source array, because bits are loaded eight bytes at a time.
     */
    static final int PADDING = 8;

    private static final int MAGIC = 0xFD2FB528;
    private static final int MAX_BLOCK_SIZE = 128 * 1024;
    private static final int MAX_HUFFMAN_BITS = 11;

    private static final int[] LITERAL_BASE = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 18,
        20, 22, 24, 28, 32, 40, 48, 64, 128, 256, 512, 1024, 2048, 4096, 8192, 16384, 32768, 65536};
    private static final int[] LITERAL_BITS = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1,
        1, 1, 2, 2, 3, 3, 4, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
    private static final int[] MATCH_BASE = {3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20,
        21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 37, 39, 41, 43, 47, 51, 59, 67, 83, 99,
        131, 259, 515, 1027, 2051, 4099, 8195, 16387, 32771, 65539};
    private static final int[] MATCH_BITS = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 3, 3, 4, 4, 5,
        7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
    private static final FseTable DEFAULT_LITERALS = new FseTable(6, new int[]{4, 3, 2, 2, 2, 2, 2, 2, 2, 2,
        2, 2, 2, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 3, 2, 1, 1, 1, 1, 1, -1, -1, -1, -1}, 36);
    private static final FseTable DEFAULT_MATCHES = new FseTable(6, new int[]{1, 4, 3, 2, 2, 2, 2, 2, 2, 1, 1,
        1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
        1, -1, -1, -1, -1, -1, -1, -1}, 53);
    private static final FseTable DEFAULT_OFFSETS = new FseTable(5, new int[]{1, 1, 1, 1, 1, 1, 2, 2, 2, 1, 1,
        1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, -1, -1, -1, -1, -1}, 29);

    private final byte[] src;
    private final ByteBuffer words;
    private final byte[] dst;
    private int in;
    private int out;

    private final byte[] literals = new byte[MAX_BLOCK_SIZE];
    private int literalCount;
    private final byte[] huffmanSymbols = new byte[1 << MAX_HUFFMAN_BITS];
    private final byte[] huffmanLengths = new byte[1 << MAX_HUFFMAN_BITS];
    private int huffmanBits;
    private FseTable literalTable;
    private FseTable offsetTable;
    private FseTable matchTable;
    private int offset1;
    private int offset2;
    private int offset3;

    private ZstdDecoder(byte[] src, byte[] dst) {
        this.src = src;
        this.words = ByteBuffer.wrap(src).order(ByteOrder.LITTLE_ENDIAN);
        this.dst = dst;
    }

    /**
     * Decompresses all frames in a range of an array.
     *
     * @param src the array that contains the compressed data, followed by at
     * least {@link #PADDING} more bytes of any value
     * @param offset the start of the compressed data
     * @param length the length of the compressed data
     * @param size the size of the decompressed data
     * @return a new array with the decompressed data
     * @throws IOException if the data is damaged or has a different size
     */
    static byte[] decompress(byte[] src, int offset, int length, int size) throws IOException {
        ZstdDecoder decoder = new ZstdDecoder(src, new byte[size]);
        decoder.in = offset;
        int end = offset + length;
        try {
            while (decoder.in < end) {
                decoder.readFrame(end);
            }
        } catch (IndexOutOfBoundsException exception) {
            throw new IOException("Damaged Zstandard data", exception);
        }
        check(decoder.in == end && decoder.out == size, "unexpected size");
        return decoder.dst;
    }

    private static void check(boolean valid, String problem) throws IOException {
        if (!valid) {
            throw new IOException("Damaged Zstandard data: " + problem);
        }
    }

    private int readByte() {
        return src[in++] & 0xFF;
    }

    private void readFrame(int end) throws IOException {
        check(end - in >= 8, "truncated frame");
        int magic = words.getInt(in);
        in += 4;
        if ((magic & 0xFFFFFFF0) == 0x184D2A50) {
            // Skippable frame
            int size = words.getInt(in);
            check(size >= 0 && size <= end - in - 4, "truncated frame");
            in += 4 + size;
            return;
        }
        check(magic == MAGIC, "wrong magic number");

        int descriptor = readByte();
        boolean singleSegment = (descriptor & 0x20) != 0;
        check((descriptor & 0x08) == 0, "reserved bit is set");
        if (!singleSegment) {
            in++; // The window is not needed, since the whole output stays in memory.
        }
        for (int i = (1 << (descriptor & 3)) >> 1; i > 0; i--) {
            check(readByte() == 0, "dictionaries are not supported");
        }
        int sizeFlag = descriptor >>> 6;
        in += sizeFlag == 0 ? (singleSegment ? 1 : 0) : 1 << sizeFlag;

        literalTable = null;
        offsetTable = null;
        matchTable = null;
        huffmanBits = 0;
        offset1 = 1;
        offset2 = 4;
        offset3 = 8;
        int frameStart = out;
        boolean last;
        do {
            check(in + 3 <= end, "truncated block");
            int header = readByte() | readByte() << 8 | readByte() << 16;
            last = (header & 1) != 0;
            int size = header >>> 3;
            switch ((header >>> 1) & 3) {
                case 0:
                    check(size <= end - in && size <= dst.length - out, "wrong block size");
                    System.arraycopy(src, in, dst, out, size);
                    in += size;
                    out += size;
                    break;
                case 1:
                    check(size <= dst.length - out, "wrong block size");
                    Arrays.fill(dst, out, out + size, src[in++]);
                    out += size;
                    break;
                case 2:
                    check(size <= end - in && size <= MAX_BLOCK_SIZE, "wrong block size");
                    readCompressedBlock(in + size, frameStart);
                    break;
                default:
                    throw new IOException("Damaged Zstandard data: reserved block type");
            }
        } while (!last);
        if ((descriptor & 0x04) != 0) {
            in += 4;
        }
        check(in <= end, "truncated frame");
    }

    private void readCompressedBlock(int end, int frameStart) throws IOException {
        readLiterals(end);

        int count = readByte();
        if (count >= 128) {
            count = count == 255 ? readByte() + (readByte() << 8) + 0x7F00 : ((count - 128) << 8) + readByte();
        }
        if (count > 0) {
            int modes = readByte();
            literalTable = readTable(modes >>> 6, literalTable, DEFAULT_LITERALS, 9, 35, end);
            offsetTable = readTable((modes >>> 4) & 3, offsetTable, DEFAULT_OFFSETS, 8, 31, end);
            matchTable = readTable((modes >>> 2) & 3, matchTable, DEFAULT_MATCHES, 9, 52, end);
            check(in < end, "missing sequences");
            readSequences(count, end, frameStart);
        } else {
            check(literalCount <= dst.length - out, "too much data");
            System.arraycopy(literals, 0, dst, out, literalCount);
            out += literalCount;
        }
        in = end;
    }

    private void readLiterals(int end) throws IOException {
        int first = src[in] & 0xFF;
        int type = first & 3;
        int sizeFormat = (first >>> 2) & 3;
        if (type < 2) {
            if ((sizeFormat & 1) == 0) {
                literalCount = first >>> 3;
                in++;
            } else if (sizeFormat == 1) {
                literalCount = (words.getInt(in) & 0xFFFF) >>> 4;
                in += 2;
            } else {
                literalCount = (words.getInt(in) & 0xFFFFFF) >>> 4;
                in += 3;
            }
            check(literalCount <= MAX_BLOCK_SIZE, "too many literals");
            if (type == 0) {
                check(literalCount <= end - in, "truncated literals");
                System.arraycopy(src, in, literals, 0, literalCount);
                in += literalCount;
            } else {
                Arrays.fill(literals, 0, literalCount, src[in++]);
            }
            return;
        }

        long header = words.getLong(in) >>> 4;
        int bits = sizeFormat < 2 ? 10 : sizeFormat == 2 ? 14 : 18;
        literalCount = (int) header & ((1 << bits) - 1);
        int compressedSize = (int) (header >>> bits) & ((1 << bits) - 1);
        in += sizeFormat < 2 ? 3 : sizeFormat + 2;
        int literalEnd = in + compressedSize;
        check(literalCount <= MAX_BLOCK_SIZE && literalEnd <= end, "wrong literal size");
        if (type == 2) {
            readHuffmanTable(literalEnd);
        }
        check(huffmanBits > 0, "missing Huffman table");
        if (sizeFormat == 0) {
            readHuffmanStream(in, literalEnd, 0, literalCount);
        } else {
            check(literalEnd - in >= 10, "truncated literals");
            long sizes = words.getLong(in);
            int start = in + 6;
            int part = (literalCount + 3) / 4;
            check(part * 3 <= literalCount, "wrong literal size");
            for (int i = 0; i < 4; i++) {
                int streamEnd = i < 3 ? start + ((int) (sizes >>> (16 * i)) & 0xFFFF) : literalEnd;
                check(streamEnd <= literalEnd, "wrong literal size");
                readHuffmanStream(start, streamEnd, i * part, i < 3 ? (i + 1) * part : literalCount);
                start = streamEnd;
            }
        }
        in = literalEnd;
    }

    private void readHuffmanTable(int end) throws IOException {
        int[] weights = new int[256];
        int count = 0;
        int header = readByte();
        if (header >= 128) {
            count = header - 127;
            check((count + 1) / 2 <= end - in, "truncated Huffman table");
            for (int i = 0; i < count; i += 2) {
                int pair = readByte();
                weights[i] = pair >>> 4;
                weights[i + 1] = pair & 15;
            }
            if ((count & 1) != 0) {
                weights[count] = 0;
            }
        } else {
            int weightEnd = in + header;
            check(header > 0 && weightEnd <= end, "truncated Huffman table");
            FseTable table = readFseTable(6, 12, weightEnd);
            check(in < weightEnd, "truncated Huffman table");
            BackwardBits bits = new BackwardBits(words, in, weightEnd);
            int state1 = bits.read(table.accuracy);
            int state2 = bits.read(table.accuracy);
            check(bits.position >= 0, "truncated Huffman table");
            while (true) {
                check(count < 254, "too many Huffman weights");
                weights[count++] = table.symbols[state1];
                state1 = table.next(state1, bits);
                if (bits.position < 0) {
                    weights[count++] = table.symbols[state2];
                    break;
                }
                weights[count++] = table.symbols[state2];
                state2 = table.next(state2, bits);
                if (bits.position < 0) {
                    weights[count++] = table.symbols[state1];
                    break;
                }
            }
            in = weightEnd;
        }

        // The weight of the last symbol is not stored: it fills the code space.
        int total = 0;
        for (int i = 0; i < count; i++) {
            check(weights[i] <= MAX_HUFFMAN_BITS, "wrong Huffman weight");
            total += (1 << weights[i]) >> 1;
        }
        check(total > 0, "empty Huffman table");
        int maxBits = 32 - Integer.numberOfLeadingZeros(total);
        int rest = (1 << maxBits) - total;
        check(maxBits <= MAX_HUFFMAN_BITS && Integer.bitCount(rest) == 1, "wrong Huffman weights");
        weights[count++] = Integer.numberOfTrailingZeros(rest) + 1;

        int position = 0;
        for (int weight = 1; weight <= maxBits; weight++) {
            int size = 1 << (weight - 1);
            for (int symbol = 0; symbol < count; symbol++) {
                if (weights[symbol] == weight) {
                    Arrays.fill(huffmanSymbols, position, position + size, (byte) symbol);
                    Arrays.fill(huffmanLengths, position, position + size, (byte) (maxBits + 1 - weight));
                    position += size;
                }
            }
        }
        huffmanBits = maxBits;
    }

    private void readHuffmanStream(int start, int end, int from, int to) throws IOException {
        check(end > start, "empty Huffman stream");
        BackwardBits bits = new BackwardBits(words, start, end);
        int position = bits.position;
        int origin = start * 8;
        int shift = 64 - huffmanBits;
        int next = from;
        // Four codes use at most 44 bits, which one load always provides.
        while (next + 4 <= to && position >= 64) {
            int top = origin + position;
            long word = words.getLong((top - 57) >>> 3) << (7 - ((top - 1) & 7));
            int used = 0;
            for (int i = 0; i < 4; i++) {
                int index = (int) (word >>> shift);
                int length = huffmanLengths[index];
                literals[next++] = huffmanSymbols[index];
                word <<= length;
                used += length;
            }
            position -= used;
        }
        bits.position = position;
        while (next < to) {
            int index = bits.peek(huffmanBits);
            literals[next++] = huffmanSymbols[index];
            bits.position -= huffmanLengths[index];
        }
        check(bits.position == 0, "wrong Huffman stream size");
    }

    private FseTable readTable(int mode, FseTable previous, FseTable predefined, int maxAccuracy,
            int maxSymbol, int end) throws IOException {
        switch (mode) {
            case 0:
                return predefined;
            case 1:
                int symbol = readByte();
                check(symbol <= maxSymbol, "wrong symbol");
                return new FseTable(symbol);
            case 2:
                return readFseTable(maxAccuracy, maxSymbol, end);
            default:
                check(previous != null, "missing table");
                return previous;
        }
    }

    private FseTable readFseTable(int maxAccuracy, int maxSymbol, int end) throws IOException {
        int position = in * 8;
        int accuracy = (src[in] & 15) + 5;
        position += 4;
        check(accuracy <= maxAccuracy, "wrong table size");
        int[] counts = new int[maxSymbol + 1];
        int symbol = 0;
        int remaining = 1 << accuracy;
        while (remaining > 0) {
            check(symbol <= maxSymbol && position <= end * 8, "wrong table");
            int bits = 32 - Integer.numberOfLeadingZeros(remaining + 1);
            int value = (words.getInt(position >>> 3) >>> (position & 7)) & ((1 << bits) - 1);
            int lowMask = (1 << (bits - 1)) - 1;
            int threshold = (1 << bits) - 1 - (remaining + 1);
            if ((value & lowMask) < threshold) {
                value &= lowMask;
                position += bits - 1;
            } else {
                if (value > lowMask) {
                    value -= threshold;
                }
                position += bits;
            }
            int count = value - 1;
            remaining -= Math.abs(count);
            counts[symbol++] = count;
            if (count == 0) {
                int repeat;
                do {
                    repeat = (words.getInt(position >>> 3) >>> (position & 7)) & 3;
                    position += 2;
                    symbol += repeat;
                    check(symbol <= maxSymbol && position <= end * 8, "wrong table");
                } while (repeat == 3);
            }
        }
        check(remaining == 0, "wrong table");
        in = (position + 7) >>> 3;
        check(in <= end, "truncated table");
        return new FseTable(accuracy, counts, symbol);
    }

    private void readSequences(int count, int end, int frameStart) throws IOException {
        BackwardBits bits = new BackwardBits(words, in, end);
        int literalState = bits.read(literalTable.accuracy);
        int offsetState = bits.read(offsetTable.accuracy);
        int matchState = bits.read(matchTable.accuracy);
        int literal = 0;
        int position = out;
        for (int i = 0; i < count; i++) {
            int offsetCode = offsetTable.symbols[offsetState];
            int matchCode = matchTable.symbols[matchState];
            int literalCode = literalTable.symbols[literalState];
            check(offsetCode < 31, "wrong match offset");
            int offset = (1 << offsetCode) + bits.read(offsetCode);
            int matchLength = MATCH_BASE[matchCode] + bits.read(MATCH_BITS[matchCode]);
            int literalLength = LITERAL_BASE[literalCode] + bits.read(LITERAL_BITS[literalCode]);

            if (offset > 3) {
                offset -= 3;
                offset3 = offset2;
                offset2 = offset1;
                offset1 = offset;
            } else {
                int repeat = literalLength == 0 ? offset + 1 : offset;
                if (repeat == 1) {
                    offset = offset1;
                } else {
                    offset = repeat == 2 ? offset2 : repeat == 3 ? offset3 : offset1 - 1;
                    if (repeat != 2) {
                        offset3 = offset2;
                    }
                    offset2 = offset1;
                    offset1 = offset;
                }
            }

            if (i + 1 < count) {
                literalState = literalTable.next(literalState, bits);
                matchState = matchTable.next(matchState, bits);
                offsetState = offsetTable.next(offsetState, bits);
            }

            check(literalLength <= literalCount - literal, "too few literals");
            check((long) literalLength + matchLength <= dst.length - position, "too much data");
            System.arraycopy(literals, literal, dst, position, literalLength);
            literal += literalLength;
            position += literalLength;

            check(offset > 0 && offset <= position - frameStart, "wrong match offset");
            int from = position - offset;
            if (offset >= matchLength) {
                System.arraycopy(dst, from, dst, position, matchLength);
                position += matchLength;
            } else {
                for (int stop = position + matchLength; position < stop; position++) {
                    dst[position] = dst[from++];
                }
            }
        }
        check(bits.position == 0, "wrong sequence size");

        int rest = literalCount - literal;
        check(rest <= dst.length - position, "too much data");
        System.arraycopy(literals, literal, dst, position, rest);
        out = position + rest;
    }

    /**
     * Reads bits from the end of a range to its start.
     */
    private static final class BackwardBits {

        private final ByteBuffer words;
        private final int origin;
        /** The number of bits left. Becomes negative when zeros past the start are read. */
        private int position;

        BackwardBits(ByteBuffer words, int start, int end) throws IOException {
            this.words = words;
            origin = start * 8;
            int last = words.get(end - 1) & 0xFF;
            check(last != 0, "missing end mark");
            // The highest set bit only marks the end.
            position = (end - start) * 8 - 1 - (Integer.numberOfLeadingZeros(last) - 24);
        }

        int peek(int count) {
            int low = position - count;
            if (low >= 0) {
                int bit = origin + low;
                return (int) (words.getLong(bit >>> 3) >>> (bit & 7)) & (int) ((1L << count) - 1);
            }
            if (position <= 0) {
                return 0;
            }
            int value = (int) (words.getLong(origin >>> 3) & ((1L << position) - 1));
            return value << (count - position);
        }

        int read(int count) {
            int value = peek(count);
            position -= count;
            return value;
        }
    }

    /**
     * A decoding table for finite state entropy codes.
     */
    private static final class FseTable {

        private final int accuracy;
        private final byte[] symbols;
        private final byte[] bitCounts;
        private final int[] baselines;

        /**
         * Creates a table that always decodes to the same symbol.
         */
        FseTable(int symbol) {
            accuracy = 0;
            symbols = new byte[]{(byte) symbol};
            bitCounts = new byte[1];
            baselines = new int[1];
        }

        FseTable(int accuracy, int[] counts, int symbolCount) {
            this.accuracy = accuracy;
            int size = 1 << accuracy;
            symbols = new byte[size];
            bitCounts = new byte[size];
            baselines = new int[size];
            int[] next = new int[symbolCount];
            int high = size;
            for (int symbol = 0; symbol < symbolCount; symbol++) {
                next[symbol] = Math.abs(counts[symbol]);
                if (counts[symbol] == -1) {
                    symbols[--high] = (byte) symbol;
                }
            }
            int step = (size >> 1) + (size >> 3) + 3;
            int position = 0;
            for (int symbol = 0; symbol < symbolCount; symbol++) {
                for (int i = 0; i < counts[symbol]; i++) {
                    symbols[position] = (byte) symbol;
                    do {
                        position = (position + step) & (size - 1);
                    } while (position >= high);
                }
            }
            for (int state = 0; state < size; state++) {
                int value = next[symbols[state]]++;
                int bits = accuracy - (31 - Integer.numberOfLeadingZeros(value));
                bitCounts[state] = (byte) bits;
                baselines[state] = (value << bits) - size;
            }
        }

        int next(int state, BackwardBits bits) {
            return baselines[state] + bits.read(bitCounts[state]);
        }
    }
}
