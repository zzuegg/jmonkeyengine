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
 * One value of a {@link SyncSchema}. Fields are created by the schema and are
 * then used to read and write that value in any {@link SyncValues} of the same
 * schema.
 *
 * @param <F> the type of the field itself
 */
public abstract class SyncField<F extends SyncField<F>> {

    final SyncSchema schema;
    final String name;
    final int offset;
    final int slots;
    boolean ownerOnly;
    double tolerance;

    SyncField(SyncSchema schema, String name, int slots, double tolerance) {
        this.schema = schema;
        this.name = name;
        this.offset = schema.slots;
        this.slots = slots;
        this.tolerance = tolerance;
    }

    @SuppressWarnings("unchecked")
    private F self() {
        return (F) this;
    }

    /**
     * Sends this field only to the client that owns the object. Use it for
     * what that client needs to predict the object, but nobody needs to draw
     * it, and for secrets of a player. On all other clients the field keeps
     * its default.
     *
     * @return this field
     */
    public F ownerOnly() {
        schema.requireOpen();
        ownerOnly = true;
        return self();
    }

    /**
     * Sets by how much a predicted value may differ from the server's before
     * the prediction is corrected. The default is the precision of the field.
     *
     * @param tolerance the largest accepted difference, in the unit of the
     * field. For rotations, the difference of a quaternion component.
     * @return this field
     */
    public F tolerance(double tolerance) {
        schema.requireOpen();
        if (!(tolerance >= 0)) {
            throw new IllegalArgumentException("The tolerance can't be negative: " + tolerance);
        }
        this.tolerance = tolerance;
        return self();
    }

    /**
     * Returns the name given when the field was created.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    double[] slots(SyncValues values) {
        if (values.schema != schema) {
            throw new IllegalArgumentException("The field " + this + " doesn't belong to " + values.schema);
        }
        return values.slots;
    }

    double finite(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            throw new IllegalArgumentException("Not a usable value for " + this + ": " + value);
        }
        return value;
    }

    static int round(double value) {
        // casting limits the value to the range of an int
        return (int) Math.rint(value);
    }

    /** Describes everything both sides have to agree on. */
    String describe() {
        return getClass().getSimpleName() + ' ' + name + ' ' + ownerOnly;
    }

    void defaults(double[] v) {
    }

    abstract void quantize(double[] v, int[] q);

    abstract void dequantize(int[] q, double[] v);

    void write(BitWriter out, int[] base, int[] q) {
        for (int i = offset; i < offset + slots; i++) {
            out.signed(q[i] - base[i]);
        }
    }

    void read(BitReader in, int[] base, int[] q) {
        for (int i = offset; i < offset + slots; i++) {
            q[i] = base[i] + in.signed();
        }
    }

    boolean same(int[] a, int[] b) {
        for (int i = offset; i < offset + slots; i++) {
            if (a[i] != b[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Mixes two values. A t above 1 continues the movement. Values that have
     * nothing in between keep the first one until t is 1.
     */
    void interpolate(double[] a, double[] b, double t, double[] out) {
        System.arraycopy(t < 1 ? a : b, offset, out, offset, slots);
    }

    boolean matches(double[] a, double[] b) {
        for (int i = offset; i < offset + slots; i++) {
            if (Math.abs(a[i] - b[i]) > tolerance) {
                return false;
            }
        }
        return true;
    }

    /** Stores the difference that turns "to" into "from". */
    void difference(double[] from, double[] to, double[] out) {
    }

    /** Applies a difference. */
    void apply(double[] v, double[] difference) {
    }

    /** Shrinks a difference. */
    void scale(double[] difference, double part) {
        for (int i = offset; i < offset + slots; i++) {
            difference[i] *= part;
        }
    }

    /** The size of a difference as a distance, or 0 if it isn't one. */
    double distance(double[] difference) {
        return 0;
    }

    @Override
    public String toString() {
        return schema.getName() + '.' + name;
    }
}
