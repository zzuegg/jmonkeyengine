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
 * Remembers how late the last messages were, to find a delay that is long
 * enough for almost all of them.
 */
final class Delays {

    private static final double PART = 0.95;

    private final double[] values;
    private final double[] sorted;
    private int added;
    private boolean changed;
    private double result;

    Delays(int size) {
        values = new double[size];
        sorted = new double[size];
    }

    void add(double value) {
        values[added % values.length] = value;
        added++;
        if (added == 2 * values.length) {
            // keep it from overflowing after months
            added = values.length;
        }
        changed = true;
    }

    /** Changes all values but the newest ones, because one of the two clocks has stood still. */
    void shift(double difference, int except) {
        int count = Math.min(added, values.length);
        for (int i = except + 1; i <= count; i++) {
            values[(added - i) % values.length] += difference;
        }
        changed = true;
    }

    boolean isEmpty() {
        return added == 0;
    }

    void clear() {
        added = 0;
    }

    /**
     * Returns a value that is not exceeded by 95% of the remembered ones.
     */
    double get() {
        if (changed) {
            changed = false;
            int count = Math.min(added, values.length);
            System.arraycopy(values, 0, sorted, 0, count);
            Arrays.sort(sorted, 0, count);
            result = sorted[(int) Math.ceil((count - 1) * PART)];
        }
        return result;
    }
}
