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

/**
 * A number with a fraction. Smoothed between updates.
 */
public final class NumberField extends SyncField<NumberField> {

    private final double precision;

    NumberField(SyncSchema schema, String name, double precision) {
        super(schema, name, 1, precision);
        this.precision = precision;
    }

    /**
     * Stores a number.
     *
     * @param values where to store it
     * @param value the number
     */
    public void set(SyncValues values, float value) {
        slots(values)[offset] = finite(value);
    }

    /**
     * Reads the number.
     *
     * @param values where to read it from
     * @return the number
     */
    public float get(SyncValues values) {
        return (float) slots(values)[offset];
    }

    @Override
    String describe() {
        return super.describe() + ' ' + precision;
    }

    @Override
    void quantize(double[] v, int[] q) {
        q[offset] = round(v[offset] / precision);
    }

    @Override
    void dequantize(int[] q, double[] v) {
        v[offset] = q[offset] * precision;
    }

    @Override
    void interpolate(double[] a, double[] b, double t, double[] out) {
        out[offset] = a[offset] + (b[offset] - a[offset]) * t;
    }

    @Override
    void difference(double[] from, double[] to, double[] out) {
        out[offset] = from[offset] - to[offset];
    }

    @Override
    void apply(double[] v, double[] difference) {
        v[offset] += difference[offset];
    }
}
