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
 * An angle in radians, such as the heading of a character. Smoothed between
 * updates along the shorter way around the circle. Read angles are between
 * -PI and PI.
 */
public final class AngleField extends SyncField<AngleField> {

    private static final double CIRCLE = 2 * Math.PI;

    private final int bits;
    private final double step;

    AngleField(SyncSchema schema, String name, int bits) {
        super(schema, name, 1, CIRCLE / (1 << bits));
        this.bits = bits;
        this.step = CIRCLE / (1 << bits);
    }

    /**
     * Stores an angle.
     *
     * @param values where to store it
     * @param radians the angle, of any size
     */
    public void set(SyncValues values, float radians) {
        slots(values)[offset] = wrap(finite(radians));
    }

    /**
     * Reads the angle.
     *
     * @param values where to read it from
     * @return the angle in radians, between -PI and PI
     */
    public float get(SyncValues values) {
        return (float) slots(values)[offset];
    }

    private static double wrap(double angle) {
        return Math.IEEEremainder(angle, CIRCLE);
    }

    /** Wraps a number of steps, so that the shorter way is sent. */
    private int wrap(int steps) {
        return steps << (32 - bits) >> (32 - bits);
    }

    @Override
    String describe() {
        return super.describe() + ' ' + bits;
    }

    @Override
    void quantize(double[] v, int[] q) {
        q[offset] = wrap(round(v[offset] / step));
    }

    @Override
    void dequantize(int[] q, double[] v) {
        v[offset] = q[offset] * step;
    }

    @Override
    void write(BitWriter out, int[] base, int[] q) {
        out.signed(wrap(q[offset] - base[offset]));
    }

    @Override
    void read(BitReader in, int[] base, int[] q) {
        q[offset] = wrap(base[offset] + in.signed());
    }

    @Override
    void interpolate(double[] a, double[] b, double t, double[] out) {
        out[offset] = wrap(a[offset] + wrap(b[offset] - a[offset]) * t);
    }

    @Override
    boolean matches(double[] a, double[] b) {
        return Math.abs(wrap(a[offset] - b[offset])) <= tolerance;
    }

    @Override
    void difference(double[] from, double[] to, double[] out) {
        out[offset] = wrap(from[offset] - to[offset]);
    }

    @Override
    void apply(double[] v, double[] difference) {
        v[offset] = wrap(v[offset] + difference[offset]);
    }
}
