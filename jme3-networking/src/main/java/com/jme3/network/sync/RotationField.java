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

import com.jme3.math.Quaternion;

/**
 * A rotation in space. Smoothed between updates along the shortest way. Only
 * the three smaller components of the quaternion are sent.
 */
public final class RotationField extends SyncField<RotationField> {

    private static final double ROOT = Math.sqrt(2);

    private final int bits;
    private final double steps;

    RotationField(SyncSchema schema, String name, int bits) {
        super(schema, name, 4, 2.0 / (1 << bits));
        this.bits = bits;
        this.steps = (1 << (bits - 1)) - 1;
    }

    /**
     * Stores a rotation.
     *
     * @param values where to store it
     * @param rotation the rotation to copy. It doesn't have to be normalized.
     */
    public void set(SyncValues values, Quaternion rotation) {
        double[] v = slots(values);
        double x = rotation.getX();
        double y = rotation.getY();
        double z = rotation.getZ();
        double w = rotation.getW();
        double length = finite(Math.sqrt(x * x + y * y + z * z + w * w));
        if (length == 0) {
            defaults(v);
            return;
        }
        v[offset] = x / length;
        v[offset + 1] = y / length;
        v[offset + 2] = z / length;
        v[offset + 3] = w / length;
    }

    /**
     * Reads the rotation.
     *
     * @param values where to read it from
     * @param store the quaternion to change, or null for a new one
     * @return the rotation
     */
    public Quaternion get(SyncValues values, Quaternion store) {
        double[] v = slots(values);
        if (store == null) {
            store = new Quaternion();
        }
        return store.set((float) v[offset], (float) v[offset + 1], (float) v[offset + 2],
                (float) v[offset + 3]);
    }

    @Override
    String describe() {
        return super.describe() + ' ' + bits;
    }

    @Override
    void defaults(double[] v) {
        v[offset] = 0;
        v[offset + 1] = 0;
        v[offset + 2] = 0;
        v[offset + 3] = 1;
    }

    // The first of the four numbers tells which component is the largest one
    // and left out, the others are the remaining components in order.

    @Override
    void quantize(double[] v, int[] q) {
        int largest = 3;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(v[offset + i]) > Math.abs(v[offset + largest])) {
                largest = i;
            }
        }
        // a quaternion and its negative are the same rotation
        double scale = v[offset + largest] < 0 ? -ROOT * steps : ROOT * steps;
        q[offset] = largest;
        int slot = offset + 1;
        for (int i = 0; i < 4; i++) {
            if (i != largest) {
                q[slot++] = round(v[offset + i] * scale);
            }
        }
    }

    @Override
    void dequantize(int[] q, double[] v) {
        int largest = q[offset] & 3;
        double rest = 1;
        int slot = offset + 1;
        for (int i = 0; i < 4; i++) {
            if (i != largest) {
                double c = q[slot++] / (ROOT * steps);
                v[offset + i] = c;
                rest -= c * c;
            }
        }
        v[offset + largest] = Math.sqrt(Math.max(0, rest));
        if (rest < 0) {
            // by rounding, or because a cheating client sent nonsense
            double length = Math.sqrt(1 - rest);
            for (int i = offset; i < offset + 4; i++) {
                v[i] /= length;
            }
        }
    }

    @Override
    void write(BitWriter out, int[] base, int[] q) {
        boolean sameLargest = base[offset] == q[offset];
        out.bit(sameLargest);
        if (sameLargest) {
            for (int i = offset + 1; i < offset + 4; i++) {
                out.signed(q[i] - base[i]);
            }
        } else {
            out.bits(q[offset], 2);
            for (int i = offset + 1; i < offset + 4; i++) {
                out.bits(q[i], bits);
            }
        }
    }

    @Override
    void read(BitReader in, int[] base, int[] q) {
        if (in.bit()) {
            q[offset] = base[offset];
            for (int i = offset + 1; i < offset + 4; i++) {
                q[i] = base[i] + in.signed();
            }
        } else {
            q[offset] = in.bits(2);
            for (int i = offset + 1; i < offset + 4; i++) {
                q[i] = in.bits(bits) << (32 - bits) >> (32 - bits);
            }
        }
    }

    private double dot(double[] a, double[] b) {
        return a[offset] * b[offset] + a[offset + 1] * b[offset + 1]
                + a[offset + 2] * b[offset + 2] + a[offset + 3] * b[offset + 3];
    }

    @Override
    void interpolate(double[] a, double[] b, double t, double[] out) {
        double cos = dot(a, b);
        double sign = cos < 0 ? -1 : 1;
        double angle = Math.acos(Math.min(1, Math.abs(cos)));
        double partA = 1 - t;
        double partB = t;
        if (angle > 1e-4) {
            partA = Math.sin(partA * angle) / Math.sin(angle);
            partB = Math.sin(partB * angle) / Math.sin(angle);
        }
        double length = 0;
        for (int i = offset; i < offset + 4; i++) {
            out[i] = a[i] * partA + b[i] * partB * sign;
            length += out[i] * out[i];
        }
        length = Math.sqrt(length);
        for (int i = offset; i < offset + 4; i++) {
            out[i] /= length;
        }
    }

    @Override
    boolean matches(double[] a, double[] b) {
        double sign = dot(a, b) < 0 ? -1 : 1;
        for (int i = offset; i < offset + 4; i++) {
            if (Math.abs(a[i] - b[i] * sign) > tolerance) {
                return false;
            }
        }
        return true;
    }

    /** Stores a * b, or a * inverse(b). */
    private void multiply(double[] a, double[] b, boolean inverse, double[] out) {
        double ax = a[offset];
        double ay = a[offset + 1];
        double az = a[offset + 2];
        double aw = a[offset + 3];
        double s = inverse ? -1 : 1;
        double bx = b[offset] * s;
        double by = b[offset + 1] * s;
        double bz = b[offset + 2] * s;
        double bw = b[offset + 3];
        out[offset] = aw * bx + ax * bw + ay * bz - az * by;
        out[offset + 1] = aw * by - ax * bz + ay * bw + az * bx;
        out[offset + 2] = aw * bz + ax * by - ay * bx + az * bw;
        out[offset + 3] = aw * bw - ax * bx - ay * by - az * bz;
    }

    @Override
    void difference(double[] from, double[] to, double[] out) {
        multiply(from, to, true, out);
    }

    @Override
    void apply(double[] v, double[] difference) {
        multiply(difference, v, false, v);
    }

    @Override
    void scale(double[] difference, double part) {
        if (difference[offset + 3] < 0) {
            // the same rotation the shorter way
            for (int i = offset; i < offset + 4; i++) {
                difference[i] = -difference[i];
            }
        }
        double angle = Math.acos(Math.min(1, difference[offset + 3]));
        double vector = angle > 1e-4 ? Math.sin(angle * part) / Math.sin(angle) : part;
        for (int i = offset; i < offset + 3; i++) {
            difference[i] *= vector;
        }
        difference[offset + 3] = Math.cos(angle * part);
    }
}
