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
package com.jme3.network.transport;

import java.nio.ByteBuffer;

/**
 * Remembers which packets have arrived. This keeps packets from being accepted
 * twice, and provides the acknowledgements.
 */
final class ReceiveWindow {

    private static final int SIZE = 1024;
    private static final int MAX_RANGES = 16;

    private final long[] bits = new long[SIZE / 64];
    private long largest = -1;

    long getLargest() {
        return largest;
    }

    /**
     * Restores the complete packet number from its lower half.
     */
    long expand(int low) {
        long expected = largest + 1;
        long result = (expected & 0xffffffff00000000L) | (low & 0xffffffffL);
        if (result - expected > 0x80000000L && result >= 0x100000000L) {
            result -= 0x100000000L;
        } else if (expected - result > 0x80000000L) {
            result += 0x100000000L;
        }
        return result;
    }

    /**
     * Tests whether a packet could be new.
     */
    boolean isNew(long number) {
        return number > largest || (number > largest - SIZE && !get(number));
    }

    /**
     * Marks a packet as received.
     */
    void add(long number) {
        if (number > largest) {
            long from = Math.max(largest + 1, number - SIZE + 1);
            for (long i = from; i <= number; i++) {
                bits[index(i)] &= ~(1L << (i & 63));
            }
            largest = number;
        }
        bits[index(number)] |= 1L << (number & 63);
    }

    private static int index(long number) {
        return (int) (number >> 6) & (SIZE / 64 - 1);
    }

    private boolean get(long number) {
        return number >= 0 && (bits[index(number)] & 1L << (number & 63)) != 0;
    }

    /**
     * Writes the received packet numbers as ranges, beginning with the newest.
     *
     * @param delay how long ago the newest packet arrived
     */
    void write(ByteBuffer target, long delay) {
        VarInt.write(target, largest);
        VarInt.write(target, delay);
        int countPosition = target.position();
        target.put((byte) 0);
        long oldest = Math.max(0, largest - SIZE + 1);
        long number = largest;
        int count = 0;
        while (true) {
            long end = number;
            while (number >= oldest && get(number)) {
                number--;
            }
            VarInt.write(target, end - number - 1);
            count++;
            long gapEnd = number;
            while (number >= oldest && !get(number)) {
                number--;
            }
            if (number < oldest || count == MAX_RANGES || target.remaining() < 20) {
                break;
            }
            VarInt.write(target, gapEnd - number - 1);
        }
        target.put(countPosition, (byte) count);
    }
}
