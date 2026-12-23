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
package com.jme3.ui.editor;

import com.jme3.math.FastMath;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * A number that changes over time, such as the size of a particle or the volume
 * of a sound. It runs through keys, which the user can change in a {@link
 * CurveEditor} or a {@link Timeline}. Before the first and after the last key
 * it stays the same.
 */
public final class Curve {

    private static final int NUMBERS = 5;

    /**
     * How the curve passes a key.
     */
    public enum Shape {
        /** Without a corner, and never beyond the values of the keys. */
        SMOOTH,
        /** Straight on to both neighbors. */
        LINEAR,
        /** The value stays until the next key. */
        CONSTANT,
        /** With the slopes that the user has chosen. */
        FREE
    }

    /**
     * A point that the curve runs through.
     */
    public static final class Key {
        private final Curve curve;
        float time;
        float value;
        Shape shape = Shape.SMOOTH;
        float slopeIn;
        float slopeOut;

        private Key(Curve curve, float time, float value) {
            this.curve = curve;
            this.time = time;
            this.value = value;
        }

        /**
         * Returns the time.
         *
         * @return the time
         */
        public float getTime() {
            return time;
        }

        /**
         * Returns the value.
         *
         * @return the value
         */
        public float getValue() {
            return value;
        }

        /**
         * Returns how the curve passes this key.
         *
         * @return the shape
         */
        public Shape getShape() {
            return shape;
        }

        /**
         * Chooses how the curve passes this key.
         *
         * @param shape the shape
         * @return this key
         */
        public Key setShape(Shape shape) {
            this.shape = shape;
            curve.version++;
            return this;
        }

        /**
         * Sets the slopes, and the shape to {@link Shape#FREE}.
         *
         * @param in the change of the value for each unit of time before the key
         * @param out the same after the key
         * @return this key
         */
        public Key setSlopes(float in, float out) {
            shape = Shape.FREE;
            slopeIn = in;
            slopeOut = out;
            curve.version++;
            return this;
        }
    }

    private final List<Key> keys = new ArrayList<>();
    private int version;

    /**
     * Creates a curve without keys, which is 0 everywhere.
     */
    public Curve() {
    }

    /**
     * Creates a curve through some points.
     *
     * @param points the time and the value of each point
     */
    public Curve(float... points) {
        for (int i = 0; i + 1 < points.length; i += 2) {
            add(points[i], points[i + 1]);
        }
    }

    /**
     * Adds a key.
     *
     * @param time the time
     * @param value the value
     * @return the new key
     */
    public Key add(float time, float value) {
        Key key = new Key(this, time, value);
        keys.add(key);
        sort();
        return key;
    }

    /**
     * Takes a key out.
     *
     * @param key the key
     */
    public void remove(Key key) {
        keys.remove(key);
        version++;
    }

    /**
     * Moves a key.
     *
     * @param key a key of this curve
     * @param time its new time
     * @param value its new value
     */
    public void move(Key key, float time, float value) {
        key.time = time;
        key.value = value;
        sort();
    }

    private void sort() {
        keys.sort(Comparator.comparingDouble(key -> key.time));
        version++;
    }

    /** Returns a number that grows with every change, for the editors that show this curve. */
    int getVersion() {
        return version;
    }

    /**
     * Returns the keys.
     *
     * @return the keys in the order of their times
     */
    public List<Key> getKeys() {
        return Collections.unmodifiableList(keys);
    }

    /**
     * Returns the value at a time.
     *
     * @param time the time
     * @return the value
     */
    public float evaluate(float time) {
        if (keys.isEmpty()) {
            return 0;
        }
        // Finds the last key that is not after the time.
        int low = 0;
        int high = keys.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (keys.get(middle).time <= time) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        if (low == 0) {
            return keys.get(0).value;
        }
        Key a = keys.get(low - 1);
        if (low == keys.size() || a.shape == Shape.CONSTANT) {
            return a.value;
        }
        Key b = keys.get(low);
        float length = b.time - a.time;
        float t = (time - a.time) / length;
        float t2 = t * t;
        float t3 = t2 * t;
        return (2 * t3 - 3 * t2 + 1) * a.value + (t3 - 2 * t2 + t) * length * getSlope(low - 1, true)
                + (3 * t2 - 2 * t3) * b.value + (t3 - t2) * length * getSlope(low, false);
    }

    /** Returns the slope of the curve on one side of a key. */
    float getSlope(int index, boolean after) {
        Key key = keys.get(index);
        if (key.shape == Shape.FREE) {
            return after ? key.slopeOut : key.slopeIn;
        }
        float before = index > 0 ? slope(keys.get(index - 1), key) : 0;
        float next = index < keys.size() - 1 ? slope(key, keys.get(index + 1)) : 0;
        if (key.shape == Shape.SMOOTH) {
            // At a peak or a valley the curve is flat, so it never runs beyond it.
            return before * next <= 0 ? 0 : 2 * before * next / (before + next);
        }
        return after ? next : before;
    }

    private static float slope(Key a, Key b) {
        return (b.value - a.value) / Math.max(FastMath.FLT_EPSILON, b.time - a.time);
    }

    /**
     * Writes the curve as numbers, for example to keep it in a file.
     *
     * @return the numbers, which {@link #load} reads
     */
    public List<Float> save() {
        List<Float> numbers = new ArrayList<>();
        for (Key key : keys) {
            Collections.addAll(numbers, key.time, key.value, (float) key.shape.ordinal(), key.slopeIn, key.slopeOut);
        }
        return numbers;
    }

    private static int keptCount(Key[] kept) {
        int count = 0;
        for (Key key : kept) {
            count += key == null ? 0 : 1;
        }
        return count;
    }

    /**
     * Replaces all keys. Those at a time that had one already stay the same
     * objects, so that they stay selected in editors.
     *
     * @param numbers what {@link #save()} has returned
     */
    public void load(List<Float> numbers) {
        if (numbers.size() % NUMBERS != 0) {
            throw new IllegalArgumentException("These are not the numbers of a curve");
        }
        List<Key> old = new ArrayList<>(keys);
        keys.clear();
        Key[] kept = new Key[numbers.size() / NUMBERS];
        for (int i = 0; i < kept.length; i++) {
            float time = numbers.get(i * NUMBERS);
            int at = 0;
            while (at < old.size() && old.get(at).time < time) {
                at++;
            }
            if (at < old.size() && old.get(at).time == time) {
                kept[i] = old.remove(at);
            }
        }
        boolean moved = old.size() + keptCount(kept) == kept.length;
        for (int i = 0; i < numbers.size(); i += NUMBERS) {
            Key key = kept[i / NUMBERS];
            if (key == null) {
                // With as many keys as before, those without a match were moved.
                key = moved ? old.remove(0) : new Key(this, 0, 0);
            }
            key.time = numbers.get(i);
            key.value = numbers.get(i + 1);
            key.shape = Shape.values()[Math.round(numbers.get(i + 2))];
            key.slopeIn = numbers.get(i + 3);
            key.slopeOut = numbers.get(i + 4);
            keys.add(key);
        }
        sort();
    }
}
