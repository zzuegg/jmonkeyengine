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
import com.jme3.math.ColorRGBA;
import java.io.IOException;
import java.util.Arrays;

/**
 * A color that changes over the life of a particle. Between its keys the color
 * changes linearly, before the first and after the last key it is constant.
 * Components may be larger than 1, for particles that glow with a bloom filter.
 * Gradients cannot be changed after they are created.
 */
public final class ParticleGradient implements Savable, Cloneable {

    private float[] times;
    private float[] colors;

    /**
     * For serialization only. Do not use.
     */
    protected ParticleGradient() {
    }

    /**
     * Creates a gradient from colors at the given times.
     *
     * @param times from 0 at birth to 1 at death, ascending
     * @param colors one color for each time (copied)
     */
    public ParticleGradient(float[] times, ColorRGBA... colors) {
        if (times.length == 0 || times.length != colors.length) {
            throw new IllegalArgumentException("Expected one color for each time.");
        }
        ParticleCurve.checkTimes(times);
        this.times = times.clone();
        this.colors = new float[colors.length * 4];
        for (int i = 0; i < colors.length; i++) {
            this.colors[i * 4] = colors[i].r;
            this.colors[i * 4 + 1] = colors[i].g;
            this.colors[i * 4 + 2] = colors[i].b;
            this.colors[i * 4 + 3] = colors[i].a;
        }
    }

    /**
     * Creates a gradient from colors that are spread evenly over the life.
     *
     * @param colors at least one color (copied)
     * @return a new gradient
     */
    public static ParticleGradient of(ColorRGBA... colors) {
        float[] times = new float[colors.length];
        for (int i = 1; i < times.length; i++) {
            times[i] = i / (times.length - 1f);
        }
        return new ParticleGradient(times, colors);
    }

    /**
     * Returns the color at a moment of the life.
     *
     * @param time from 0 at birth to 1 at death
     * @param store storage for the result (modified if not null)
     * @return the color (either store or a new instance)
     */
    public ColorRGBA sample(float time, ColorRGBA store) {
        ColorRGBA result = store == null ? new ColorRGBA() : store;
        return result.set(
                ParticleCurve.sample(times, colors, 4, 0, time),
                ParticleCurve.sample(times, colors, 4, 1, time),
                ParticleCurve.sample(times, colors, 4, 2, time),
                ParticleCurve.sample(times, colors, 4, 3, time));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ParticleGradient
                && Arrays.equals(times, ((ParticleGradient) other).times)
                && Arrays.equals(colors, ((ParticleGradient) other).colors);
    }

    @Override
    public int hashCode() {
        return 31 * Arrays.hashCode(times) + Arrays.hashCode(colors);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(times, "times", null);
        oc.write(colors, "colors", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        times = ic.readFloatArray("times", new float[]{0f});
        colors = ic.readFloatArray("colors", new float[4]);
    }
}
