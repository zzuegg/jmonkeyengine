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
    private boolean logarithmic;
    /** Whether so little of a logarithmic axis is shown that powers of ten say nothing. */
    private boolean closeUp;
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

    /**
     * Gives each power of ten the same room, for values of very different size.
     * Values that are not above zero are left out then.
     *
     * @param logarithmic true for a logarithmic axis
     * @return this axis
     */
    public Axis setLogarithmic(boolean logarithmic) {
        this.logarithmic = logarithmic;
        version++;
        return this;
    }

    /**
     * Tells whether the axis is logarithmic.
     *
     * @return true if each power of ten has the same room
     */
    public boolean isLogarithmic() {
        return logarithmic;
    }

    /** Converts a value to a number that is even along the axis. */
    float scale(float value) {
        return !logarithmic ? value : value > 0 ? (float) Math.log10(value) : Float.NEGATIVE_INFINITY;
    }

    float unscale(float scaled) {
        return logarithmic ? (float) Math.pow(10, scaled) : scaled;
    }

    /** Returns how far two values are from each other along the axis. */
    float distance(float a, float b) {
        return a == b ? 0 : Math.abs(scale(a) - scale(b));
    }

    /** Returns where a value is, from 0 to 1 for those that are shown. */
    float toPart(float value) {
        float low = scale(min);
        float part = (scale(value) - low) / (scale(max) - low);
        // Bars start here if there is no zero.
        return Float.isInfinite(part) ? -0.01f : part;
    }

    float fromPart(float part) {
        float low = scale(min);
        return unscale(low + part * (scale(max) - low));
    }

    /** Tells whether the axis can show a value at all. */
    boolean accepts(float value) {
        return Float.isFinite(value) && (!logarithmic || value > 0);
    }

    /** Returns the values that get a line and a text. */
    float[] ticks() {
        if (logarithmic && !closeUp) {
            return logTicks();
        }
        // The ends are less exact if the range is tiny compared with the values.
        double from = min / (double) step;
        double to = max / (double) step;
        int first = (int) Math.ceil(from - 1e-3 - Math.abs(from) * 2.4e-7);
        int last = (int) Math.floor(to + 1e-3 + Math.abs(to) * 2.4e-7);
        float[] result = new float[Math.max(0, Math.min(200, last - first + 1))];
        for (int i = 0; i < result.length; i++) {
            result[i] = (first + i) * step;
        }
        return result;
    }

    private float[] logTicks() {
        // The step counts powers of ten here. With little to show, there are lines between them too.
        int every = Math.max(1, Math.round(step));
        float[] parts = scale(max) - scale(min) < 2.5f ? new float[]{1, 2, 5} : new float[]{1};
        float[] result = new float[200];
        int count = 0;
        for (int e = (int) Math.floor(scale(min)); e <= scale(max) + 1e-3f && count < result.length - 3; e++) {
            for (float part : parts) {
                float v = (float) (part * Math.pow(10, e));
                if (Math.floorMod(e, every) == 0 && v >= min * 0.999f && v <= max * 1.001f) {
                    result[count++] = v;
                }
            }
        }
        return java.util.Arrays.copyOf(result, count);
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

    /** Finds the range for data, with whole steps at the ends if there is room for them. */
    void fit(float dataMin, float dataMax, int steps, boolean round) {
        float low = Float.isNaN(fixedMin) ? dataMin : fixedMin;
        float high = Float.isNaN(fixedMax) ? dataMax : fixedMax;
        if (!(low <= high)) {
            low = 0;
            high = 1;
        }
        show(low, high, steps, round);
    }

    /** Shows a range without regard to a fixed one. */
    void show(float low, float high, int steps, boolean round) {
        closeUp = false;
        if (logarithmic) {
            fitPowers(low, high, steps, round);
            return;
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

    /**
     * Gives two axes beside the same plot the same lines, and the same place for
     * zero if both show it, unless zero is only at their ends and in the data of
     * none. Does nothing if one of them has a range or powers of ten that can't be
     * moved.
     *
     * @param steps about how many lines there is room for
     */
    static void align(Axis a, float[] rangeA, Axis b, float[] rangeB, int steps) {
        if (!a.isFree() || !b.isFree()) {
            return;
        }
        long most = steps > 3 ? steps * 3L / 2 : steps;
        double[] first = a.wanted(rangeA);
        double[] second = b.wanted(rangeB);
        if (a.min <= 0 && a.max >= 0 && b.min <= 0 && b.max >= 0 && (hasZero(first) || hasZero(second))) {
            long under = Math.max(Math.round(-a.min / (double) a.step), Math.round(-b.min / (double) b.step));
            long above = Math.max(Math.round(a.max / (double) a.step), Math.round(b.max / (double) b.step));
            // The lines of both together can be too many.
            while (under + above > most && Math.max(under, above) > 1) {
                under = (under + 1) / 2;
                above = (above + 1) / 2;
            }
            a.showAroundZero(first, under, above);
            b.showAroundZero(second, under, above);
        } else {
            long lines = Math.max(Math.round((a.max - (double) a.min) / a.step),
                    Math.round((b.max - (double) b.min) / b.step));
            a.showSteps(first, Math.min(most, lines));
            b.showSteps(second, Math.min(most, lines));
        }
    }

    private static boolean hasZero(double[] range) {
        return range[0] <= 0 && range[1] >= 0;
    }

    private boolean isFree() {
        return !logarithmic && Float.isNaN(fixedMin) && Float.isNaN(fixedMax);
    }

    /** Returns the range of the data, or the one around it if it has no size. */
    private double[] wanted(float[] range) {
        return range[1] - range[0] > Math.abs(range[1]) * 1e-6f ? new double[]{range[0], range[1]}
                : new double[]{min, max};
    }

    private void showAroundZero(double[] range, long under, long above) {
        double rough = Math.max(above > 0 ? range[1] / above : 0, under > 0 ? -range[0] / under : 0);
        step = niceStep((float) rough);
        min = -under * step;
        max = above * step;
    }

    private void showSteps(double[] range, long lines) {
        float size = niceStep((float) ((range[1] - range[0]) / lines));
        double start = Math.floor(range[0] / size + 1e-4);
        while ((start + lines) * size < range[1] - size * 1e-3) {
            size = niceStep(size * 1.5f);
            start = Math.floor(range[0] / size + 1e-4);
        }
        step = size;
        min = (float) (start * size);
        max = (float) ((start + lines) * size);
    }

    private void fitPowers(float low, float high, int steps, boolean round) {
        min = low > 0 ? low : high > 0 ? high * 1e-3f : 1;
        max = high > min ? high : min * 10;
        if (round) {
            min = Float.isNaN(fixedMin) ? (float) Math.pow(10, Math.floor(Math.log10(min) + 1e-4)) : min;
            max = Float.isNaN(fixedMax) ? (float) Math.pow(10, Math.ceil(Math.log10(max) - 1e-4)) : max;
        }
        step = (float) Math.ceil((Math.log10(max) - Math.log10(min)) / Math.max(1, steps));
        if (logTicks().length < 2) {
            closeUp = true;
            step = niceStep((max - min) / Math.max(1, steps));
        }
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
        return format != null ? format.apply(value) : logarithmic && !closeUp ? single(value, 1) + unit
                : number(value, step) + unit;
    }

    /** Returns the text of a value of the data, which is more exact than those of the grid. */
    String valueText(float value) {
        return format != null ? format.apply(value) : logarithmic && !closeUp ? single(value, 3) + unit
                : number(value, step * 0.1f) + unit;
    }

    /** Writes a number without looking at the others of the axis, which can have any size. */
    static String single(float value, int digits) {
        float size = Math.abs(value);
        float divisor = size >= 1e9f ? 1e9f : size >= 1e6f ? 1e6f : size >= 1e4f ? 1e3f : 1;
        String suffix = size >= 1e9f ? "B" : size >= 1e6f ? "M" : size >= 1e4f ? "K" : "";
        if (size == 0 || !Float.isFinite(value)) {
            return size == 0 ? "0" : "" + value;
        }
        int decimals = Math.max(0, Math.min(6, digits - 1 - (int) Math.floor(Math.log10(size / divisor) + 1e-5)));
        return String.format(Locale.ROOT, "%,." + decimals + "f", value / divisor) + suffix;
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
