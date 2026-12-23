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

import com.jme3.math.ColorRGBA;
import java.util.Objects;

/**
 * What fills a box: nothing, one color, or a gradient between two colors.
 * Paints are immutable. Colors are written the way designers pick them, in
 * sRGB, whatever the color space of the frame buffer is.
 */
public final class Paint {

    /**
     * How the colors spread.
     */
    public enum Kind {
        /** The first color everywhere. */
        SOLID,
        /** From one side to the other, at an angle. */
        LINEAR,
        /** From the center to the corners. */
        RADIAL
    }

    /** A paint that draws nothing. */
    public static final Paint NONE = color(new ColorRGBA(0, 0, 0, 0));

    private final Kind kind;
    private final ColorRGBA start;
    private final ColorRGBA end;
    private final float angle;

    private Paint(Kind kind, ColorRGBA start, ColorRGBA end, float angle) {
        this.kind = kind;
        this.start = start.clone();
        this.end = end.clone();
        this.angle = angle;
    }

    /**
     * Creates a paint of one color.
     *
     * @param color the color, in sRGB
     * @return the paint
     */
    public static Paint color(ColorRGBA color) {
        return new Paint(Kind.SOLID, color, color, 0);
    }

    /**
     * Creates a linear gradient.
     *
     * @param degrees the direction: 0 goes up, 90 goes right, 180 goes down
     * @param start the color where the gradient starts, in sRGB
     * @param end the color where the gradient ends, in sRGB
     * @return the paint
     */
    public static Paint linear(float degrees, ColorRGBA start, ColorRGBA end) {
        return new Paint(Kind.LINEAR, start, end, degrees);
    }

    /**
     * Creates a gradient that goes from the center of the box to its corners.
     *
     * @param center the color at the center, in sRGB
     * @param edge the color at the corners, in sRGB
     * @return the paint
     */
    public static Paint radial(ColorRGBA center, ColorRGBA edge) {
        return new Paint(Kind.RADIAL, center, edge, 0);
    }

    /**
     * Returns how the colors spread.
     *
     * @return the kind (not null)
     */
    public Kind getKind() {
        return kind;
    }

    /**
     * Returns the first color.
     *
     * @return the color; do not modify it
     */
    public ColorRGBA getStart() {
        return start;
    }

    /**
     * Returns the last color.
     *
     * @return the color; do not modify it
     */
    public ColorRGBA getEnd() {
        return end;
    }

    /**
     * Returns the direction of a linear gradient.
     *
     * @return the angle in degrees, where 0 goes up and 90 goes right
     */
    public float getAngle() {
        return angle;
    }

    /**
     * Tells whether anything is drawn.
     *
     * @return false if both colors are fully transparent
     */
    public boolean isVisible() {
        return start.a > 0 || end.a > 0;
    }

    /**
     * Blends two paints.
     *
     * @param from the paint at 0
     * @param to the paint at 1
     * @param t the position between them
     * @return the blended paint
     */
    static Paint mix(Paint from, Paint to, float t) {
        // A solid color counts as a gradient of any kind, so it can blend into one.
        Kind kind = to.kind == Kind.SOLID ? from.kind : to.kind;
        boolean ownAngle = to.kind == Kind.LINEAR && from.kind == Kind.LINEAR;
        float angle = ownAngle ? from.angle + (to.angle - from.angle) * t
                : to.kind == Kind.LINEAR ? to.angle : from.angle;
        return new Paint(kind, mix(from.start, to.start, t), mix(from.end, to.end, t), angle);
    }

    /**
     * Blends two colors by their premultiplied values, so that fading from
     * transparent does not pass through the color of the transparent side.
     *
     * @param from the color at 0
     * @param to the color at 1
     * @param t the position between them
     * @return a new color
     */
    static ColorRGBA mix(ColorRGBA from, ColorRGBA to, float t) {
        float a = from.a + (to.a - from.a) * t;
        if (a <= 0) {
            return new ColorRGBA(to.r, to.g, to.b, 0);
        }
        float wf = from.a * (1 - t) / a;
        float wt = to.a * t / a;
        return new ColorRGBA(from.r * wf + to.r * wt, from.g * wf + to.g * wt, from.b * wf + to.b * wt, a);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Paint)) {
            return false;
        }
        Paint p = (Paint) other;
        return p.kind == kind && p.angle == angle && p.start.equals(start) && p.end.equals(end);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, start, end, angle);
    }

    @Override
    public String toString() {
        return kind + "(" + start + ", " + end + ", " + angle + ")";
    }
}
