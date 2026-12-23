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
package com.jme3.effect.gpu;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import java.io.IOException;
import java.util.Arrays;

/**
 * A value that changes over the life of a particle. Between its keys the value
 * changes linearly, before the first and after the last key it is constant.
 * Curves cannot be changed after they are created.
 */
public final class ParticleCurve implements Savable, Cloneable {

    private float[] times;
    private float[] values;

    /**
     * For serialization only. Do not use.
     */
    protected ParticleCurve() {
    }

    private ParticleCurve(float[] times, float[] values) {
        this.times = times;
        this.values = values;
    }

    /**
     * Creates a curve that always has the same value.
     *
     * @param value the value
     * @return a new curve
     */
    public static ParticleCurve constant(float value) {
        return new ParticleCurve(new float[]{0f}, new float[]{value});
    }

    /**
     * Creates a curve that changes evenly over the whole life.
     *
     * @param start the value at birth
     * @param end the value at death
     * @return a new curve
     */
    public static ParticleCurve linear(float start, float end) {
        return new ParticleCurve(new float[]{0f, 1f}, new float[]{start, end});
    }

    /**
     * Creates a curve from pairs of time and value.
     *
     * @param timesAndValues time (0 at birth to 1 at death, ascending), value,
     * time, value and so on
     * @return a new curve
     */
    public static ParticleCurve of(float... timesAndValues) {
        if (timesAndValues.length == 0 || timesAndValues.length % 2 != 0) {
            throw new IllegalArgumentException("Expected pairs of time and value.");
        }
        float[] times = new float[timesAndValues.length / 2];
        float[] values = new float[times.length];
        for (int i = 0; i < times.length; i++) {
            times[i] = timesAndValues[i * 2];
            values[i] = timesAndValues[i * 2 + 1];
        }
        checkTimes(times);
        return new ParticleCurve(times, values);
    }

    static void checkTimes(float[] times) {
        for (int i = 0; i < times.length; i++) {
            if (!(times[i] >= 0f && times[i] <= 1f)) {
                throw new IllegalArgumentException("Times must be between 0 and 1.");
            }
            if (i > 0 && times[i] < times[i - 1]) {
                throw new IllegalArgumentException("Times must be in ascending order.");
            }
        }
    }

    /**
     * Interpolates one component of an array of keys.
     */
    static float sample(float[] times, float[] values, int stride, int offset, float time) {
        int last = times.length - 1;
        if (time <= times[0]) {
            return values[offset];
        }
        for (int i = 1; i <= last; i++) {
            if (time < times[i]) {
                float from = values[(i - 1) * stride + offset];
                float to = values[i * stride + offset];
                return from + (to - from) * (time - times[i - 1]) / (times[i] - times[i - 1]);
            }
        }
        return values[last * stride + offset];
    }

    /**
     * Returns the value at a moment of the life.
     *
     * @param time from 0 at birth to 1 at death
     * @return the value
     */
    public float sample(float time) {
        return sample(times, values, 1, 0, time);
    }

    /**
     * Returns the largest value of the curve.
     *
     * @return the largest value
     */
    public float getMax() {
        float max = values[0];
        for (float value : values) {
            max = Math.max(max, value);
        }
        return max;
    }

    /**
     * Returns the smallest value of the curve.
     *
     * @return the smallest value
     */
    public float getMin() {
        float min = values[0];
        for (float value : values) {
            min = Math.min(min, value);
        }
        return min;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ParticleCurve
                && Arrays.equals(times, ((ParticleCurve) other).times)
                && Arrays.equals(values, ((ParticleCurve) other).values);
    }

    @Override
    public int hashCode() {
        return 31 * Arrays.hashCode(times) + Arrays.hashCode(values);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(times, "times", null);
        oc.write(values, "values", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        times = ic.readFloatArray("times", new float[]{0f});
        values = ic.readFloatArray("values", new float[]{0f});
    }
}
