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
package com.jme3.ui.chart;

import java.util.Locale;
import java.util.function.DoubleFunction;

/**
 * One direction of a {@link Chart}: the range that it shows, and the texts
 * along it.
 */
public final class Axis {

    private float fixedMin = Float.NaN;
    private float fixedMax = Float.NaN;
    private float min;
    private float max = 1;
    private float step = 1;
    private String unit = "";
    private boolean shown = true;
    private DoubleFunction<String> format;
    private int version;

    Axis() {
    }

    /**
     * Always shows the same range.
     *
     * @param min the smallest value, or NaN to follow the data
     * @param max the largest value, or NaN to follow the data
     * @return this axis
     */
    public Axis setRange(float min, float max) {
        if (Float.compare(fixedMin, min) != 0 || Float.compare(fixedMax, max) != 0) {
            fixedMin = min;
            fixedMax = max;
            version++;
        }
        return this;
    }

    /**
     * Adds a unit to all numbers.
     *
     * @param unit the unit, with a space in front if there should be one
     * @return this axis
     */
    public Axis setUnit(String unit) {
        this.unit = unit;
        version++;
        return this;
    }

    /**
     * Writes values in another way, for example as dates.
     *
     * @param format makes the text for a value, or null for plain numbers
     * @return this axis
     */
    public Axis setFormat(DoubleFunction<String> format) {
        this.format = format;
        version++;
        return this;
    }

    /**
     * Shows or hides the lines and texts of the axis.
     *
     * @param shown true to show them
     * @return this axis
     */
    public Axis setShown(boolean shown) {
        this.shown = shown;
        version++;
        return this;
    }

    float getFixedMin() {
        return fixedMin;
    }

    float getFixedMax() {
        return fixedMax;
    }

    boolean isShown() {
        return shown;
    }

    int getVersion() {
        return version;
    }

    /**
     * Returns the smallest value that is shown now.
     *
     * @return the start of the range
     */
    public float getMin() {
        return min;
    }

    /**
     * Returns the largest value that is shown now.
     *
     * @return the end of the range
     */
    public float getMax() {
        return max;
    }

    /** Returns the distance between two lines of the grid. */
    float getStep() {
        return step;
    }

    /** Finds the range for data, with whole steps at the ends if there is room for them. */
    void fit(float dataMin, float dataMax, int steps, boolean round) {
        float low = Float.isNaN(fixedMin) ? dataMin : fixedMin;
        float high = Float.isNaN(fixedMax) ? dataMax : fixedMax;
        if (!(low <= high)) {
            low = 0;
            high = 1;
        }
        if (high - low <= Math.abs(high) * 1e-6f) {
            float extra = high == 0 ? 1 : Math.abs(high) * 0.5f;
            low = Float.isNaN(fixedMin) ? low - (low == 0 ? 0 : extra) : low;
            high += extra;
        }
        step = niceStep((high - low) / Math.max(1, steps));
        min = round && Float.isNaN(fixedMin) ? (float) Math.floor(low / step + 1e-4f) * step : low;
        max = round && Float.isNaN(fixedMax) ? (float) Math.ceil(high / step - 1e-4f) * step : high;
    }

    /** Rounds up to 1, 2 or 5 times a power of ten. */
    static float niceStep(float rough) {
        if (!(rough > 0)) {
            return 1;
        }
        double power = Math.pow(10, Math.floor(Math.log10(rough)));
        double part = rough / power;
        return (float) ((part <= 1.0001 ? 1 : part <= 2.0001 ? 2 : part <= 5.0001 ? 5 : 10) * power);
    }

    /** Returns the text of a line of the grid. */
    String tickText(float value) {
        return format != null ? format.apply(value) : number(value, step) + unit;
    }

    /** Returns the text of a value of the data, which is more exact than those of the grid. */
    String valueText(float value) {
        return format != null ? format.apply(value) : number(value, step * 0.1f) + unit;
    }

    private String number(float value, float exactness) {
        float largest = Math.max(Math.abs(min), Math.abs(max));
        float divisor = 1;
        String suffix = "";
        if (largest >= 10_000) {
            // One style for the whole axis.
            divisor = largest >= 1e9f ? 1e9f : largest >= 1e6f ? 1e6f : 1e3f;
            suffix = largest >= 1e9f ? "B" : largest >= 1e6f ? "M" : "K";
        }
        int decimals = 0;
        for (double e = exactness / divisor; e < 0.9999 && decimals < 6; e *= 10) {
            decimals++;
        }
        float shownValue = value / divisor;
        if (shownValue == 0) {
            return "0";
        }
        return String.format(Locale.ROOT, "%,." + decimals + "f", shownValue) + suffix;
    }
}
