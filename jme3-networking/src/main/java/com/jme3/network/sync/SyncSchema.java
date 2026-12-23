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

import java.util.ArrayList;
import java.util.List;

/**
 * Lists what is sent about one kind of object, and how precisely. The server
 * and the clients need the same schemas, so these usually are constants:
 *
 * <pre>
 * static final SyncSchema KART = new SyncSchema("kart");
 * static final VectorField POSITION = KART.vector("position", 0.005f);
 * static final RotationField ROTATION = KART.rotation("rotation", 11);
 * static final IntegerField ITEM = KART.integer("item");
 * static final VectorField VELOCITY = KART.vector("velocity", 0.01f).ownerOnly();
 * </pre>
 *
 * Only fields that changed are sent, and as the difference to what the client
 * already has. A lower precision therefore saves traffic.
 */
public final class SyncSchema {

    private final String name;
    final List<SyncField<?>> fields = new ArrayList<>();
    int slots;
    private boolean locked;
    private int[] defaults;

    /**
     * Creates a schema without fields.
     *
     * @param name a name to tell it from other schemas
     */
    public SyncSchema(String name) {
        if (name == null) {
            throw new IllegalArgumentException("The schema needs a name");
        }
        this.name = name;
    }

    /**
     * Returns the name of this schema.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Adds a vector, such as a position.
     *
     * @param name the name of the field
     * @param precision the size of the steps it is rounded to, for example
     * 0.005 for half centimeters
     * @return the new field
     */
    public VectorField vector(String name, float precision) {
        return add(new VectorField(this, name, positive(precision)));
    }

    /**
     * Adds a rotation in space.
     *
     * @param name the name of the field
     * @param bits the size of each of the three sent numbers, 6 to 20. With
     * 10, the error is about a tenth of a degree, and each more bit halves it.
     * @return the new field
     */
    public RotationField rotation(String name, int bits) {
        return add(new RotationField(this, name, range(bits, 6, 20)));
    }

    /**
     * Adds an angle, for objects that only turn around one axis.
     *
     * @param name the name of the field
     * @param bits the size, 4 to 24. With 12, the error is below a twentieth
     * of a degree.
     * @return the new field
     */
    public AngleField angle(String name, int bits) {
        return add(new AngleField(this, name, range(bits, 4, 24)));
    }

    /**
     * Adds a number with a fraction.
     *
     * @param name the name of the field
     * @param precision the size of the steps it is rounded to
     * @return the new field
     */
    public NumberField number(String name, float precision) {
        return add(new NumberField(this, name, positive(precision)));
    }

    /**
     * Adds a whole number.
     *
     * @param name the name of the field
     * @return the new field
     */
    public IntegerField integer(String name) {
        return add(new IntegerField(this, name));
    }

    /**
     * Adds something that is either true or false.
     *
     * @param name the name of the field
     * @return the new field
     */
    public FlagField flag(String name) {
        return add(new FlagField(this, name));
    }

    private static float positive(float precision) {
        if (!(precision > 0) || Float.isInfinite(precision)) {
            throw new IllegalArgumentException("The precision must be above 0: " + precision);
        }
        return precision;
    }

    private static int range(int bits, int min, int max) {
        if (bits < min || bits > max) {
            throw new IllegalArgumentException("Between " + min + " and " + max + " bits, not " + bits);
        }
        return bits;
    }

    private <F extends SyncField<F>> F add(F field) {
        requireOpen();
        fields.add(field);
        slots += field.slots;
        return field;
    }

    void requireOpen() {
        if (locked) {
            throw new IllegalStateException("The schema " + name + " is already in use and can't change");
        }
    }

    void lock() {
        locked = true;
    }

    String describe() {
        StringBuilder text = new StringBuilder(name);
        for (SyncField<?> field : fields) {
            text.append('\n').append(field.describe());
        }
        return text.toString();
    }

    // What is sent are whole numbers. After those of the fields there is one
    // more: it counts how often the object was moved without a transition.

    int quantizedSlots() {
        return slots + 1;
    }

    /** The values every object starts with. Must not be changed. */
    int[] quantizedDefaults() {
        if (defaults == null) {
            int[] q = new int[quantizedSlots()];
            new SyncValues(this).quantize(q);
            defaults = q;
        }
        return defaults;
    }

    /**
     * Writes the difference between two sets of values.
     */
    void write(BitWriter out, int[] base, int[] q, boolean owner) {
        for (SyncField<?> field : fields) {
            if (field.ownerOnly && !owner) {
                continue;
            }
            boolean changed = !field.same(base, q);
            out.bit(changed);
            if (changed) {
                field.write(out, base, q);
            }
        }
        boolean cut = base[slots] != q[slots];
        out.bit(cut);
        if (cut) {
            out.bits(q[slots], SyncValues.CUT_BITS);
        }
    }

    int[] read(BitReader in, int[] base, boolean owner) {
        int[] q = base.clone();
        for (SyncField<?> field : fields) {
            if ((owner || !field.ownerOnly) && in.bit()) {
                field.read(in, base, q);
            }
        }
        if (in.bit()) {
            q[slots] = in.bits(SyncValues.CUT_BITS);
        }
        return q;
    }

    @Override
    public String toString() {
        return name;
    }
}
