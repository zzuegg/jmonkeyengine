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

import com.jme3.math.Vector3f;

/**
 * A position, velocity or other vector. Smoothed between updates.
 */
public final class VectorField extends SyncField<VectorField> {

    private final double precision;

    VectorField(SyncSchema schema, String name, double precision) {
        super(schema, name, 3, precision);
        this.precision = precision;
    }

    /**
     * Stores a vector.
     *
     * @param values where to store it
     * @param vector the vector to copy
     */
    public void set(SyncValues values, Vector3f vector) {
        double[] v = slots(values);
        finite((double) vector.x + vector.y + vector.z);
        v[offset] = vector.x;
        v[offset + 1] = vector.y;
        v[offset + 2] = vector.z;
    }

    /**
     * Reads the vector.
     *
     * @param values where to read it from
     * @param store the vector to change, or null for a new one
     * @return the vector
     */
    public Vector3f get(SyncValues values, Vector3f store) {
        double[] v = slots(values);
        if (store == null) {
            store = new Vector3f();
        }
        return store.set((float) v[offset], (float) v[offset + 1], (float) v[offset + 2]);
    }

    @Override
    String describe() {
        return super.describe() + ' ' + precision;
    }

    @Override
    void quantize(double[] v, int[] q) {
        for (int i = offset; i < offset + 3; i++) {
            q[i] = round(v[i] / precision);
        }
    }

    @Override
    void dequantize(int[] q, double[] v) {
        for (int i = offset; i < offset + 3; i++) {
            v[i] = q[i] * precision;
        }
    }

    @Override
    void interpolate(double[] a, double[] b, double t, double[] out) {
        for (int i = offset; i < offset + 3; i++) {
            out[i] = a[i] + (b[i] - a[i]) * t;
        }
    }

    @Override
    void difference(double[] from, double[] to, double[] out) {
        for (int i = offset; i < offset + 3; i++) {
            out[i] = from[i] - to[i];
        }
    }

    @Override
    void apply(double[] v, double[] difference) {
        for (int i = offset; i < offset + 3; i++) {
            v[i] += difference[i];
        }
    }

    @Override
    double distance(double[] d) {
        return Math.sqrt(d[offset] * d[offset] + d[offset + 1] * d[offset + 1]
                + d[offset + 2] * d[offset + 2]);
    }
}
