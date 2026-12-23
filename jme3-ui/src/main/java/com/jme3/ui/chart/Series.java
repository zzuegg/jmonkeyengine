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

import com.jme3.math.ColorRGBA;
import java.util.Arrays;

/**
 * Points that belong together in a {@link Chart}. Add points at the end at any
 * time; with a capacity, the oldest ones are dropped.
 */
public final class Series {

    /**
     * How points are drawn.
     */
    public enum Kind {
        /** A line through the points. */
        LINE,
        /** A line with the area below it filled. */
        AREA,
        /** A bar for each point. */
        BAR,
        /** A dot for each point. */
        POINT
    }

    private final String name;
    private final Kind kind;
    private final int capacity;
    private float[] xs = new float[16];
    private float[] ys = new float[16];
    private int start;
    private int count;
    private ColorRGBA color;
    private boolean shown = true;
    private int version;
    private boolean histogram;

    /**
     * Counts how many values lie in each of some equal ranges, and makes a
     * series of bars that touch each other.
     *
     * @param name the name in the legend
     * @param values the values; those that are not finite are left out
     * @param bars the number of ranges
     * @return a new series, where x is the middle of a range and y the number
     */
    public static Series histogram(String name, float[] values, int bars) {
        float min = Float.POSITIVE_INFINITY;
        float max = Float.NEGATIVE_INFINITY;
        for (float value : values) {
            if (Float.isFinite(value)) {
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
        }
        Series series = new Series(name, Kind.BAR);
        series.histogram = true;
        if (!(min <= max)) {
            return series;
        }
        float width = max > min ? (max - min) / bars : 1;
        float[] x = new float[bars];
        float[] y = new float[bars];
        for (int i = 0; i < bars; i++) {
            x[i] = min + width * (i + 0.5f);
        }
        for (float value : values) {
            if (Float.isFinite(value)) {
                y[Math.min(bars - 1, (int) ((value - min) / width))]++;
            }
        }
        return series.setPoints(x, y);
    }

    boolean isHistogram() {
        return histogram;
    }

    /**
     * Creates a series without points that can grow.
     *
     * @param name the name in the legend
     * @param kind how points are drawn
     */
    public Series(String name, Kind kind) {
        this(name, kind, Integer.MAX_VALUE);
    }

    /**
     * Creates a series without points that keeps only the newest ones.
     *
     * @param name the name in the legend
     * @param kind how points are drawn
     * @param capacity the largest number of points
     */
    public Series(String name, Kind kind, int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("The capacity must be positive");
        }
        this.name = name;
        this.kind = kind;
        this.capacity = capacity;
    }

    /**
     * Returns the name.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Returns how points are drawn.
     *
     * @return the kind
     */
    public Kind getKind() {
        return kind;
    }

    /**
     * Uses a color instead of the one from the "series-colors" style.
     *
     * @param color the color in sRGB, or null for the one from the style
     * @return this series
     */
    public Series setColor(ColorRGBA color) {
        this.color = color == null ? null : color.clone();
        version++;
        return this;
    }

    ColorRGBA getColor() {
        return color;
    }

    /**
     * Shows or hides the series. The user can do this in the legend.
     *
     * @param shown true to show it
     */
    public void setShown(boolean shown) {
        this.shown = shown;
        version++;
    }

    /**
     * Tells whether the series is shown.
     *
     * @return true if it is shown
     */
    public boolean isShown() {
        return shown;
    }

    /**
     * Adds a point. Except for points and bars, x must not be smaller than that
     * of the last point.
     *
     * @param x the x value
     * @param y the y value, or NaN to leave a gap
     */
    public void add(float x, float y) {
        if (count == capacity) {
            start = (start + 1) % xs.length;
            count--;
        } else if (count == xs.length) {
            grow(Math.min(capacity, count * 2));
        }
        int i = (start + count) % xs.length;
        xs[i] = x;
        ys[i] = y;
        count++;
        version++;
    }

    private void grow(int size) {
        float[] nx = new float[size];
        float[] ny = new float[size];
        for (int i = 0; i < count; i++) {
            nx[i] = getX(i);
            ny[i] = getY(i);
        }
        xs = nx;
        ys = ny;
        start = 0;
    }

    /**
     * Replaces all points. The values of x are 0, 1, 2 and so on.
     *
     * @param values the values of y
     * @return this series
     */
    public Series setValues(float... values) {
        float[] x = new float[values.length];
        for (int i = 0; i < x.length; i++) {
            x[i] = i;
        }
        return setPoints(x, values);
    }

    /**
     * Replaces all points.
     *
     * @param x the values of x, in rising order for lines
     * @param y the values of y, as many as x
     * @return this series
     */
    public Series setPoints(float[] x, float[] y) {
        if (x.length != y.length) {
            throw new IllegalArgumentException("There are " + x.length + " x and " + y.length + " y");
        }
        int from = Math.max(0, x.length - capacity);
        count = x.length - from;
        start = 0;
        xs = Arrays.copyOfRange(x, from, Math.max(x.length, from + 1));
        ys = Arrays.copyOfRange(y, from, Math.max(y.length, from + 1));
        version++;
        return this;
    }

    /**
     * Takes all points out.
     */
    public void clear() {
        start = 0;
        count = 0;
        version++;
    }

    /**
     * Returns the number of points.
     *
     * @return the number
     */
    public int size() {
        return count;
    }

    /**
     * Returns the x of a point.
     *
     * @param index the index, where 0 is the oldest point
     * @return the x value
     */
    public float getX(int index) {
        return xs[(start + index) % xs.length];
    }

    /**
     * Returns the y of a point.
     *
     * @param index the index, where 0 is the oldest point
     * @return the y value
     */
    public float getY(int index) {
        return ys[(start + index) % ys.length];
    }

    /** Changes with every change of the series. */
    int getVersion() {
        return version;
    }

    /** Finds the first point whose x is not smaller, in rising order. */
    int lowerBound(float x) {
        int low = 0;
        int high = count;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (getX(mid) < x) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }

    /** Finds the point whose x is closest, or -1. */
    int nearest(float x, Axis axis) {
        if (count == 0) {
            return -1;
        }
        int best = 0;
        if (kind == Kind.POINT || kind == Kind.BAR) {
            for (int i = 1; i < count; i++) {
                if (axis.distance(getX(i), x) < axis.distance(getX(best), x)) {
                    best = i;
                }
            }
            return best;
        }
        int i = lowerBound(x);
        if (i == count || i > 0 && axis.distance(getX(i - 1), x) < axis.distance(getX(i), x)) {
            i--;
        }
        return i;
    }
}
