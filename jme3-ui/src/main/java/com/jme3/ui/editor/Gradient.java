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

import com.jme3.math.ColorRGBA;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Colors along a line from 0 to 1, such as those of a particle during its life.
 * Objects of this class never change. The user edits them with a
 * {@link GradientField} or a {@link GradientEditor}.
 */
public final class Gradient {

    /**
     * A color at a place.
     */
    public static final class Stop {
        private final float position;
        private final ColorRGBA color;

        /**
         * Creates a stop.
         *
         * @param position the place, from 0 to 1
         * @param color the color in linear space, as the engine uses it
         */
        public Stop(float position, ColorRGBA color) {
            if (!(position >= 0 && position <= 1)) {
                throw new IllegalArgumentException("The position must be from 0 to 1, not " + position);
            }
            this.position = position;
            this.color = color.clone();
        }

        /**
         * Returns the place.
         *
         * @return the place, from 0 to 1
         */
        public float getPosition() {
            return position;
        }

        /**
         * Returns the color.
         *
         * @return a copy of the color, in linear space
         */
        public ColorRGBA getColor() {
            return color.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Stop && ((Stop) other).position == position && ((Stop) other).color.equals(color);
        }

        @Override
        public int hashCode() {
            return Objects.hash(position, color);
        }
    }

    private final List<Stop> stops;

    /**
     * Creates a gradient.
     *
     * @param stops at least one stop, in any order
     */
    public Gradient(List<Stop> stops) {
        if (stops.isEmpty()) {
            throw new IllegalArgumentException("A gradient needs a color");
        }
        List<Stop> sorted = new ArrayList<>(stops);
        // Stops at the same place keep their order, for a sharp edge.
        sorted.sort((a, b) -> Float.compare(a.position, b.position));
        this.stops = Collections.unmodifiableList(sorted);
    }

    /**
     * Creates a gradient of colors at equal distances.
     *
     * @param colors at least one color, in linear space
     */
    public Gradient(ColorRGBA... colors) {
        this(spread(Arrays.asList(colors)));
    }

    private static List<Stop> spread(List<ColorRGBA> colors) {
        List<Stop> stops = new ArrayList<>();
        for (int i = 0; i < colors.size(); i++) {
            stops.add(new Stop(i / (float) Math.max(1, colors.size() - 1), colors.get(i)));
        }
        return stops;
    }

    /**
     * Returns the stops.
     *
     * @return the stops from 0 to 1
     */
    public List<Stop> getStops() {
        return stops;
    }

    /**
     * Returns the color at a place.
     *
     * @param position the place, from 0 to 1
     * @return the color, in linear space
     */
    public ColorRGBA evaluate(float position) {
        Stop before = null;
        for (Stop stop : stops) {
            if (stop.position > position) {
                if (before == null) {
                    return stop.getColor();
                }
                float part = (position - before.position) / (stop.position - before.position);
                return new ColorRGBA().interpolateLocal(before.color, stop.color, part);
            }
            before = stop;
        }
        return before.getColor();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Gradient && ((Gradient) other).stops.equals(stops);
    }

    @Override
    public int hashCode() {
        return stops.hashCode();
    }
}
