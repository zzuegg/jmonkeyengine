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
 * Decodes the BasisLZ supercompression of ETC1S textures, as specified in the
 * section "BasisLZ Bitstream Specification" of the KTX 2.0 specification.
 *
 * <p>A file has one palette of endpoints (a color and an intensity table) and one
 * palette of selectors (an intensity index for each pixel). Each 4x4 block refers
 * to one entry of both.
 */
final class Etc1sDecoder {

    /**
     * The number of readable bytes that must follow the data in the source array.
     */
    static final int PADDING = 8;

    private static final int REPEAT_LAST_PREDICTION = 256;
    private static final int[] CODE_LENGTH_ORDER = {17, 18, 19, 20, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13,
        2, 14, 1, 15, 16};

    private final byte[] src;
    private final int[] endpoints;
    private final int[] selectors;
    private final HuffmanTable predictionTable;
    private final HuffmanTable deltaTable;
    private final HuffmanTable selectorTable;
    private final HuffmanTable runTable;
    private final int historySize;

    /**
     * Reads the palettes and tables that all images of a file share.
     *
     * @param src the file, followed by at least {@link #PADDING} more bytes
     * @param endpointCount the size of the endpoint palette
     * @param selectorCount the size of the selector palette
     * @param offset the start of the endpoints, which are followed by the
     * selectors and the tables
     * @param endpointLength the length of the endpoints
     * @param selectorLength the length of the selectors
     * @param tableLength the length of the tables
     * @throws IOException if the data is damaged
     */
    Etc1sDecoder(byte[] src, int endpointCount, int selectorCount, int offset, int endpointLength,
            int selectorLength, int tableLength) throws IOException {
        check(endpointCount > 0 && selectorCount > 0, "empty palette");
        this.src = src;
        endpoints = readEndpoints(new BitReader(src, offset, endpointLength), endpointCount);
        selectors = readSelectors(new BitReader(src, offset + endpointLength, selectorLength), selectorCount);

        BitReader bits = new BitReader(src, offset + endpointLength + selectorLength, tableLength);
        predictionTable = new HuffmanTable(bits);
        deltaTable = new HuffmanTable(bits);
        selectorTable = new HuffmanTable(bits);
        runTable = new HuffmanTable(bits);
        historySize = bits.read(13);
        bits.checkEnd();
        check(historySize > 0, "empty selector history");
    }

    private static void check(boolean valid, String problem) throws IOException {
        if (!valid) {
            throw new IOException("Damaged BasisLZ data: " + problem);
        }
    }

    /**
     * Returns the endpoint palette.
     *
     * @return the 5-bit red, green and blue values at bits 0, 5 and 10, and the
     * index of the intensity table at bit 15
     */
    int[] getEndpoints() {
        return endpoints;
    }

    /**
     * Returns the selector palette.
     *
     * @return two bits for each pixel, starting with the lowest bits, row by row.
     * The values go from the darkest (0) to the brightest color (3).
     */
    int[] getSelectors() {
        return selectors;
    }

    private static int[] readEndpoints(BitReader bits, int count) throws IOException {
        HuffmanTable[] colorTables = {new HuffmanTable(bits), new HuffmanTable(bits), new HuffmanTable(bits)};
        HuffmanTable intensityTable = new HuffmanTable(bits);
        boolean gray = bits.read(1) != 0;
        int[] result = new int[count];
        int[] color = {16, 16, 16};
        int intensity = 0;
        for (int i = 0; i < count; i++) {
            intensity = (intensity + intensityTable.read(bits)) & 7;
            for (int c = 0; c < (gray ? 1 : 3); c++) {
                HuffmanTable table = colorTables[color[c] <= 9 ? 0 : color[c] <= 21 ? 1 : 2];
                color[c] = (color[c] + table.read(bits)) & 31;
            }
            if (gray) {
                color[1] = color[0];
                color[2] = color[0];
            }
            result[i] = color[0] | color[1] << 5 | color[2] << 10 | intensity << 15;
        }
        bits.checkEnd();
        return result;
    }

    private static int[] readSelectors(BitReader bits, int count) throws IOException {
        check(bits.read(2) == 0, "global selector palettes are not supported");
        int[] result = new int[count];
        if (bits.read(1) != 0) {
            for (int i = 0; i < count; i++) {
                result[i] = bits.read(16) | bits.read(16) << 16;
            }
        } else {
            HuffmanTable table = new HuffmanTable(bits);
            result[0] = bits.read(16) | bits.read(16) << 16;
            for (int i = 1; i < count; i++) {
                int delta = 0;
                for (int row = 0; row < 32; row += 8) {
                    delta |= (table.read(bits) & 0xFF) << row;
                }
                result[i] = result[i - 1] ^ delta;
            }
        }
        bits.checkEnd();
        return result;
    }

    /**
     * Decodes the palette indices of one image.
     *
     * @param offset the start of the image in the file
     * @param length the length of the image
     * @param columns the number of blocks in a row
     * @param rows the number of rows of blocks
     * @param endpointIndices receives the endpoint index of each block
     * @param selectorIndices receives the selector index of each block
     * @throws IOException if the data is damaged
     */
    void decode(int offset, int length, int columns, int rows, int[] endpointIndices, int[] selectorIndices)
            throws IOException {
        BitReader bits = new BitReader(src, offset, length);
        int selectorCount = selectors.length;
        int runSymbol = selectorCount + historySize;
        int[] history = new int[historySize];
        int historyNext = historySize / 2;

        // One symbol holds the predictions of 2x2 blocks. The upper half is for the next row.
        int[] nextPredictions = new int[(columns + 1) / 2];
        int lastPrediction = 0;
        int predictionRepeats = 0;
        int selectorRepeats = 0;
        int endpoint = 0;
        int block = 0;
        for (int y = 0; y < rows; y++) {
            int predictions = 0;
            for (int x = 0; x < columns; x++, block++) {
                if ((x & 1) == 0) {
                    if ((y & 1) != 0) {
                        predictions = nextPredictions[x >> 1];
                    } else {
                        if (predictionRepeats > 0) {
                            predictionRepeats--;
                        } else {
                            int symbol = predictionTable.read(bits);
                            if (symbol == REPEAT_LAST_PREDICTION) {
                                predictionRepeats = bits.readVariableLength(4) + 2;
                            } else {
                                lastPrediction = symbol;
                            }
                        }
                        predictions = lastPrediction;
                        nextPredictions[x >> 1] = predictions >> 4;
                    }
                }

                switch (predictions & 3) {
                    case 0:
                        check(x > 0, "no block to the left");
                        break;
                    case 1:
                        check(y > 0, "no block above");
                        endpoint = endpointIndices[block - columns];
                        break;
                    case 2:
                        check(x > 0 && y > 0, "no block above to the left");
                        endpoint = endpointIndices[block - columns - 1];
                        break;
                    default:
                        endpoint += deltaTable.read(bits);
                        if (endpoint >= endpoints.length) {
                            endpoint -= endpoints.length;
                        }
                        check(endpoint < endpoints.length, "wrong endpoint");
                        break;
                }
                predictions >>= 2;

                int symbol;
                if (selectorRepeats > 0) {
                    selectorRepeats--;
                    symbol = selectorCount;
                } else {
                    symbol = selectorTable.read(bits);
                    if (symbol == runSymbol) {
                        int run = runTable.read(bits);
                        selectorRepeats = (run == 63 ? bits.readVariableLength(7) : run) + 2;
                        symbol = selectorCount;
                    }
                }
                int selector;
                if (symbol < selectorCount) {
                    selector = symbol;
                    history[historyNext++] = selector;
                    if (historyNext == historySize) {
                        historyNext = historySize / 2;
                    }
                } else {
                    int index = symbol - selectorCount;
                    check(index < historySize, "wrong selector");
                    selector = history[index];
                    history[index] = history[index / 2];
                    history[index / 2] = selector;
                }

                endpointIndices[block] = endpoint;
                selectorIndices[block] = selector;
            }
        }
        bits.checkEnd();
        check(predictionRepeats == 0, "too many predictions");
    }

    private static final class BitReader {

        private final ByteBuffer words;
        private final long end;
        private long position;

        BitReader(byte[] src, int offset, int length) throws IOException {
            check(length >= 0 && offset >= 0 && offset <= src.length - PADDING - length, "truncated file");
            words = ByteBuffer.wrap(src).order(ByteOrder.LITTLE_ENDIAN);
            position = offset * 8L;
            end = position + length * 8L;
        }

        int peek(int count) throws IOException {
            if (position > end) {
                checkEnd();
            }
            return (int) (words.getLong((int) (position >>> 3)) >>> (position & 7)) & ((1 << count) - 1);
        }

        int read(int count) throws IOException {
            int value = peek(count);
            position += count;
            return value;
        }

        int readVariableLength(int chunkBits) throws IOException {
            int value = 0;
            int shift = 0;
            int chunk;
            do {
                check(shift < 28, "wrong run length");
                chunk = read(chunkBits + 1);
                value |= (chunk & ((1 << chunkBits) - 1)) << shift;
                shift += chunkBits;
            } while ((chunk >> chunkBits) != 0);
            check(value >= 0 && value < 1 << 28, "wrong run length");
            return value;
        }

        void checkEnd() throws IOException {
            check(position <= end, "truncated data");
        }
    }

    private static final class HuffmanTable {

        private static final int MAX_LENGTH = 16;

        private final int maxLength;
        /** The code length at bit 16 and the symbol below it, for each possible input. */
        private final int[] entries;

        HuffmanTable(BitReader bits) throws IOException {
            this(readLengths(bits));
        }

        private HuffmanTable(byte[] lengths) throws IOException {
            int[] counts = new int[MAX_LENGTH + 1];
            int max = 0;
            int used = 0;
            for (byte length : lengths) {
                if (length > 0) {
                    counts[length]++;
                    max = Math.max(max, length);
                    used++;
                }
            }
            maxLength = max;
            entries = new int[1 << max];
            int[] nextCode = new int[MAX_LENGTH + 2];
            for (int length = 1; length <= max; length++) {
                nextCode[length + 1] = (nextCode[length] + counts[length]) << 1;
            }
            // A table with one symbol is the only valid one that leaves codes unused.
            check(max == 0 || used == 1 || nextCode[max + 1] == 2 << max, "wrong Huffman table");
            for (int symbol = 0; symbol < lengths.length; symbol++) {
                int length = lengths[symbol];
                if (length > 0) {
                    int code = Integer.reverse(nextCode[length]++) >>> (32 - length);
                    for (int i = code; i < entries.length; i += 1 << length) {
                        entries[i] = length << 16 | symbol;
                    }
                }
            }
        }

        private static byte[] readLengths(BitReader bits) throws IOException {
            byte[] lengths = new byte[bits.read(14)];
            if (lengths.length == 0) {
                return lengths;
            }
            int codeCount = bits.read(5);
            check(codeCount > 0 && codeCount <= CODE_LENGTH_ORDER.length, "wrong Huffman table");
            byte[] codeLengths = new byte[CODE_LENGTH_ORDER.length];
            for (int i = 0; i < codeCount; i++) {
                codeLengths[CODE_LENGTH_ORDER[i]] = (byte) bits.read(3);
            }
            HuffmanTable codes = new HuffmanTable(codeLengths);
            int next = 0;
            while (next < lengths.length) {
                int code = codes.read(bits);
                if (code <= 16) {
                    lengths[next++] = (byte) code;
                    continue;
                }
                byte value = 0;
                int count;
                switch (code) {
                    case 17:
                        count = 3 + bits.read(3);
                        break;
                    case 18:
                        count = 11 + bits.read(7);
                        break;
                    default:
                        check(next > 0 && lengths[next - 1] != 0, "wrong Huffman table");
                        value = lengths[next - 1];
                        count = code == 19 ? 3 + bits.read(2) : 7 + bits.read(7);
                        break;
                }
                check(count <= lengths.length - next, "wrong Huffman table");
                Arrays.fill(lengths, next, next + count, value);
                next += count;
            }
            return lengths;
        }

        int read(BitReader bits) throws IOException {
            int entry = entries[bits.peek(maxLength)];
            check(entry != 0, "wrong Huffman code");
            bits.position += entry >>> 16;
            return entry & 0xFFFF;
        }
    }
}
