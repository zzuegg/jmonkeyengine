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
 * Holds one value for each field of a {@link SyncSchema}. The fields read and
 * write it: <code>POSITION.set(values, spatial.getLocalTranslation())</code>.
 */
public final class SyncValues {

    static final int CUT_BITS = 3;

    final SyncSchema schema;
    final double[] slots;
    int cut;

    /**
     * Creates values that are all zero or false, and rotations that don't
     * rotate.
     *
     * @param schema the fields
     */
    public SyncValues(SyncSchema schema) {
        this.schema = schema;
        this.slots = new double[schema.slots];
        reset();
    }

    /**
     * Returns the schema these values belong to.
     *
     * @return the schema
     */
    public SyncSchema getSchema() {
        return schema;
    }

    /**
     * Copies all values.
     *
     * @param other values of the same schema
     */
    public void set(SyncValues other) {
        if (other.schema != schema) {
            throw new IllegalArgumentException("Values of " + other.schema + " don't fit " + schema);
        }
        System.arraycopy(other.slots, 0, slots, 0, slots.length);
    }

    /** Copies everything, also how often the object was moved at once. */
    void copy(SyncValues other) {
        set(other);
        cut = other.cut;
    }

    /**
     * Sets all values to zero or false, and rotations to no rotation.
     */
    public void reset() {
        java.util.Arrays.fill(slots, 0);
        for (SyncField<?> field : schema.fields) {
            field.defaults(slots);
        }
    }

    void cut() {
        cut = (cut + 1) & ((1 << CUT_BITS) - 1);
    }

    void quantize(int[] q) {
        for (SyncField<?> field : schema.fields) {
            field.quantize(slots, q);
        }
        q[slots.length] = cut;
    }

    void dequantize(int[] q) {
        for (SyncField<?> field : schema.fields) {
            field.dequantize(q, slots);
        }
        cut = q[slots.length];
    }

    /**
     * Mixes two sets of values into this one, unless the object was moved
     * without a transition in between.
     */
    void interpolate(SyncValues a, SyncValues b, double t) {
        if (a.cut != b.cut || t <= 0) {
            copy(t < 1 ? a : b);
            return;
        }
        for (SyncField<?> field : schema.fields) {
            field.interpolate(a.slots, b.slots, t, slots);
        }
        cut = b.cut;
    }

    boolean matches(SyncValues other) {
        if (cut != other.cut) {
            return false;
        }
        for (SyncField<?> field : schema.fields) {
            if (!field.matches(slots, other.slots)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String toString() {
        return schema + java.util.Arrays.toString(slots);
    }
}
