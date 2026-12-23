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
 * A soft shadow or glow of a box or of text. Shadows are immutable.
 */
public final class Shadow {

    private final float x;
    private final float y;
    private final float blur;
    private final float spread;
    private final ColorRGBA color;
    private final boolean inset;

    /**
     * Creates a shadow.
     *
     * @param x how far the shadow moves to the right
     * @param y how far the shadow moves down
     * @param blur the width of the soft edge
     * @param spread how much larger than the box the shadow is
     * @param color the color, in sRGB
     * @param inset true to draw inside of the box instead of around it
     */
    public Shadow(float x, float y, float blur, float spread, ColorRGBA color, boolean inset) {
        this.x = x;
        this.y = y;
        this.blur = Math.max(0, blur);
        this.spread = spread;
        this.color = color.clone();
        this.inset = inset;
    }

    /**
     * Returns the horizontal offset.
     *
     * @return the offset to the right
     */
    public float getX() {
        return x;
    }

    /**
     * Returns the vertical offset.
     *
     * @return the offset, positive for down
     */
    public float getY() {
        return y;
    }

    /**
     * Returns the width of the soft edge.
     *
     * @return the blur width (not negative)
     */
    public float getBlur() {
        return blur;
    }

    /**
     * Returns how much the shadow grows.
     *
     * @return the growth on every side
     */
    public float getSpread() {
        return spread;
    }

    /**
     * Returns the color.
     *
     * @return the color; do not modify it
     */
    public ColorRGBA getColor() {
        return color;
    }

    /**
     * Tells whether the shadow is inside of the box.
     *
     * @return true for an inner shadow
     */
    public boolean isInset() {
        return inset;
    }

    static Shadow mix(Shadow a, Shadow b, float t) {
        return new Shadow(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.blur + (b.blur - a.blur) * t,
                a.spread + (b.spread - a.spread) * t, Paint.mix(a.color, b.color, t), b.inset);
    }

    Shadow transparent() {
        return new Shadow(x, y, blur, spread, new ColorRGBA(color.r, color.g, color.b, 0), inset);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Shadow)) {
            return false;
        }
        Shadow s = (Shadow) other;
        return s.x == x && s.y == y && s.blur == blur && s.spread == spread && s.inset == inset
                && s.color.equals(color);
    }

    @Override
    public int hashCode() {
        return Objects.hash(x, y, blur, spread, color, inset);
    }
}
