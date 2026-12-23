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
package com.jme3.ui.style;

import java.util.Locale;

/**
 * A size in a style: a number with a unit, or "auto". Lengths are immutable.
 */
public final class Length {

    /**
     * The units that a length can have.
     */
    public enum Unit {
        /** Panel units, which are pixels on an unscaled 2D panel. */
        PX("px"),
        /** Percent of the matching size of the parent. */
        PERCENT("%"),
        /** Multiples of the font size of the element. */
        EM("em"),
        /** Multiples of the font size of the root. */
        REM("rem"),
        /** One pixel, or more if the user wants larger texts. */
        SP("sp"),
        /** Percent of the root's width. */
        VW("vw"),
        /** Percent of the root's height. */
        VH("vh"),
        /** Decided by the layout. */
        AUTO("auto");

        private final String suffix;

        Unit(String suffix) {
            this.suffix = suffix;
        }
    }

    /** A length that the layout decides. */
    public static final Length AUTO = new Length(0, Unit.AUTO);
    /** A length of zero. */
    public static final Length ZERO = new Length(0, Unit.PX);

    private final float value;
    private final Unit unit;

    /** Makes a font size larger, unless it follows from another one or does it by itself. */
    Length scaleText(float scale) {
        return unit == Unit.PX || isOfViewport() ? new Length(value * scale, unit) : this;
    }

    boolean isOfViewport() {
        return unit == Unit.VW || unit == Unit.VH;
    }

    /**
     * Creates a length.
     *
     * @param value the number
     * @param unit the unit (not null)
     */
    public Length(float value, Unit unit) {
        this.value = value;
        this.unit = unit;
    }

    /**
     * Creates a length in panel units.
     *
     * @param value the number of units
     * @return the length
     */
    public static Length px(float value) {
        return value == 0 ? ZERO : new Length(value, Unit.PX);
    }

    /**
     * Creates a length relative to the size of the parent.
     *
     * @param value the percentage, where 100 is the full size
     * @return the length
     */
    public static Length percent(float value) {
        return new Length(value, Unit.PERCENT);
    }

    /**
     * Parses a length, such as "12px", "50%", "1.5em" or "auto". A bare number
     * is read as panel units.
     *
     * @param text the text to parse
     * @return the length
     * @throws IllegalArgumentException if the text is not a length
     */
    public static Length parse(String text) {
        String s = text.trim().toLowerCase(Locale.ROOT);
        if (s.equals("auto") || s.equals("none")) {
            return AUTO;
        }
        for (Unit unit : new Unit[]{Unit.REM, Unit.PX, Unit.PERCENT, Unit.EM, Unit.SP, Unit.VW, Unit.VH}) {
            if (s.endsWith(unit.suffix)) {
                return new Length(number(s.substring(0, s.length() - unit.suffix.length()), text), unit);
            }
        }
        return px(number(s, text));
    }

    private static float number(String s, String whole) {
        try {
            return Float.parseFloat(s.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Not a length: \"" + whole + "\"", e);
        }
    }

    /**
     * Returns the number.
     *
     * @return the number, in the unit of this length
     */
    public float getValue() {
        return value;
    }

    /**
     * Returns the unit.
     *
     * @return the unit (not null)
     */
    public Unit getUnit() {
        return unit;
    }

    /**
     * Tells whether the layout decides this length.
     *
     * @return true for auto
     */
    public boolean isAuto() {
        return unit == Unit.AUTO;
    }

    /**
     * Converts to panel units.
     *
     * @param parentSize the size that percentages refer to, or NaN if unknown
     * @return the size in panel units, or NaN if it is auto or not known yet
     */
    public float resolve(float parentSize) {
        switch (unit) {
            case PX:
                return value;
            case PERCENT:
                return value * 0.01f * parentSize;
            case AUTO:
                return Float.NaN;
            default:
                throw new IllegalStateException(this + " was not resolved with the style");
        }
    }

    /**
     * Converts to panel units, with a value to use for auto.
     *
     * @param parentSize the size that percentages refer to, or NaN if unknown
     * @param fallback the result when this length is auto or unknown
     * @return the size in panel units
     */
    public float resolve(float parentSize, float fallback) {
        float result = resolve(parentSize);
        return Float.isNaN(result) ? fallback : result;
    }

    /**
     * Replaces the units that depend on fonts or on the root by panel units.
     *
     * @param em the font size of the element
     * @param rem the font size of the root
     * @param rootWidth the width of the root
     * @param rootHeight the height of the root
     * @return a length in panel units, percent or auto
     */
    Length absolute(float em, float rem, float sp, float rootWidth, float rootHeight) {
        switch (unit) {
            case EM:
                return px(value * em);
            case REM:
                return px(value * rem);
            case SP:
                return px(value * sp);
            case VW:
                return px(value * 0.01f * rootWidth);
            case VH:
                return px(value * 0.01f * rootHeight);
            default:
                return this;
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Length && ((Length) other).unit == unit && ((Length) other).value == value;
    }

    @Override
    public int hashCode() {
        return Float.hashCode(value) * 31 + unit.hashCode();
    }

    @Override
    public String toString() {
        return isAuto() ? "auto" : value + unit.suffix;
    }
}
