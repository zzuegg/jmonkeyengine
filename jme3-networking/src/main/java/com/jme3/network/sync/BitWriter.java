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
package com.jme3.network.sync;

import java.util.Arrays;

/**
 * Writes values of any number of bits into a growing byte array.
 */
final class BitWriter {

    private byte[] data = new byte[256];
    private int position;

    void clear() {
        rewind(0);
    }

    /**
     * Returns the number of bits written so far.
     */
    int position() {
        return position;
    }

    /**
     * Drops everything that was written after the given position.
     */
    void rewind(int bits) {
        int used = Math.min(data.length, (position + 7) >> 3);
        position = bits;
        int keep = (bits + 7) >> 3;
        if (keep < used) {
            Arrays.fill(data, keep, used, (byte) 0);
        }
        if ((bits & 7) != 0) {
            data[bits >> 3] &= (byte) ((1 << (bits & 7)) - 1);
        }
    }

    void bit(boolean value) {
        bits(value ? 1 : 0, 1);
    }

    /**
     * Writes the lowest bits of a value.
     *
     * @param count 0 to 32
     */
    void bits(int value, int count) {
        if (position + count > data.length * 8) {
            data = Arrays.copyOf(data, data.length * 2);
        }
        int left = count;
        while (left > 0) {
            int used = position & 7;
            int n = Math.min(8 - used, left);
            data[position >> 3] |= (byte) ((value & ((1 << n) - 1)) << used);
            value >>>= n;
            position += n;
            left -= n;
        }
    }

    /**
     * Writes an unsigned value, small ones with fewer bits.
     */
    void var(int value) {
        int size = 0;
        while (size < 3 && value >>> BitReader.SIZES[size] != 0) {
            size++;
        }
        bits(size, 2);
        bits(value, BitReader.SIZES[size]);
    }

    /**
     * Writes a signed value, those near zero with fewer bits.
     */
    void signed(int value) {
        var((value << 1) ^ (value >> 31));
    }

    byte[] toBytes() {
        return Arrays.copyOf(data, (position + 7) >> 3);
    }
}
