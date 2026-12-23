/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.terrain.streaming;

import java.io.IOException;

/**
 * Filters the samples of a bounded terrain down for the coarser levels of detail. Those are kept in
 * memory, but not the finest level, which is read again when it is needed.
 */
final class SamplePyramid {

    /** Reads the finest level. Several threads use it at once. */
    interface Reader {
        /**
         * Reads a part of a row.
         *
         * @param z the row (0 to size)
         * @param startX the first sample
         * @param count the number of samples
         * @param store storage for the channels of all samples
         */
        void readRow(int z, int startX, int count, int[] store) throws IOException;
    }

    private final int size;
    private final int numLevels;
    private final int numChannels;
    private final Reader reader;
    /** For each coarser level, all rows, as char[] for 1 channel and otherwise as byte[]. */
    private Object[][] coarser;

    /**
     * @param size the number of cells along an edge, which is one less than that of samples
     * @param numChannels 1 for 16 bits, or more for 8 bits each
     */
    SamplePyramid(int size, int numLevels, int numChannels, Reader reader) {
        this.size = size;
        this.numLevels = numLevels;
        this.numChannels = numChannels;
        this.reader = reader;
    }

    /**
     * Copies a square of samples. Outside of the terrain, those at its edge are repeated.
     *
     * @param store storage for count rows of count samples
     */
    void read(int level, int startX, int startZ, int count, int[] store) throws IOException {
        int levelSize = size >> level;
        int firstX = Math.max(startX, 0);
        int lastX = Math.min(startX + count - 1, levelSize);
        int[] row = new int[(lastX - firstX + 1) * numChannels];
        int previousZ = -1;
        for (int i = 0; i < count; i++) {
            int z = Math.max(0, Math.min(startZ + i, levelSize));
            if (z != previousZ) {
                readRow(level, z, firstX, lastX - firstX + 1, row);
                previousZ = z;
            }
            for (int j = 0; j < count; j++) {
                int x = Math.max(firstX, Math.min(startX + j, lastX)) - firstX;
                System.arraycopy(row, x * numChannels, store, (i * count + j) * numChannels, numChannels);
            }
        }
    }

    private void readRow(int level, int z, int startX, int count, int[] store) throws IOException {
        if (level == 0) {
            reader.readRow(z, startX, count, store);
            return;
        }
        unpack(getCoarser()[level - 1][z], startX * numChannels, count * numChannels, store);
    }

    private static void unpack(Object packed, int start, int count, int[] store) {
        if (packed instanceof char[]) {
            char[] values = (char[]) packed;
            for (int i = 0; i < count; i++) {
                store[i] = values[start + i];
            }
        } else {
            byte[] values = (byte[]) packed;
            for (int i = 0; i < count; i++) {
                store[i] = values[start + i] & 0xFF;
            }
        }
    }

    private synchronized Object[][] getCoarser() throws IOException {
        if (coarser == null) {
            Object[][] result = new Object[numLevels - 1][];
            for (int level = 1; level < numLevels; level++) {
                Object[] fine = level == 1 ? null : result[level - 2];
                result[level - 1] = reduce(fine, size >> (level - 1));
            }
            coarser = result;
        }
        return coarser;
    }

    /**
     * @param fine the rows of the finer level, or null for the finest one
     */
    private Object[] reduce(Object[] fine, int fineSize) throws IOException {
        int coarseSize = fineSize / 2;
        int width = (fineSize + 1) * numChannels;
        Object[] result = new Object[coarseSize + 1];
        // the previous, the current and the next row
        int[] row0 = new int[width];
        int[] row1 = new int[width];
        int[] row2 = new int[width];
        readFine(fine, 0, width, row1);
        for (int z = 0; z <= coarseSize; z++) {
            if (z == 0) {
                System.arraycopy(row1, 0, row0, 0, width);
            }
            if (z == coarseSize) {
                System.arraycopy(row1, 0, row2, 0, width);
            } else {
                readFine(fine, 2 * z + 1, width, row2);
            }
            result[z] = combine(row0, row1, row2, coarseSize, fineSize);
            if (z < coarseSize) {
                int[] unused = row0;
                row0 = row2;
                row2 = row1;
                row1 = unused;
                readFine(fine, 2 * z + 2, width, row1);
            }
        }
        return result;
    }

    private void readFine(Object[] fine, int z, int width, int[] store) throws IOException {
        if (fine == null) {
            reader.readRow(z, 0, width / numChannels, store);
        } else {
            unpack(fine[z], 0, width, store);
        }
    }

    private Object combine(int[] row0, int[] row1, int[] row2, int coarseSize, int fineSize) {
        int count = (coarseSize + 1) * numChannels;
        char[] chars = numChannels == 1 ? new char[count] : null;
        byte[] bytes = numChannels == 1 ? null : new byte[count];
        for (int x = 0; x <= coarseSize; x++) {
            int column0 = Math.max(2 * x - 1, 0) * numChannels;
            int column1 = 2 * x * numChannels;
            int column2 = Math.min(2 * x + 1, fineSize) * numChannels;
            for (int channel = 0; channel < numChannels; channel++) {
                int sum0 = row0[column0 + channel] + 2 * row0[column1 + channel] + row0[column2 + channel];
                int sum1 = row1[column0 + channel] + 2 * row1[column1 + channel] + row1[column2 + channel];
                int sum2 = row2[column0 + channel] + 2 * row2[column1 + channel] + row2[column2 + channel];
                int value = (sum0 + 2 * sum1 + sum2 + 8) / 16;
                if (chars != null) {
                    chars[x] = (char) value;
                } else {
                    bytes[x * numChannels + channel] = (byte) value;
                }
            }
        }
        return chars != null ? chars : bytes;
    }
}
