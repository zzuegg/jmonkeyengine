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

/**
 * Shapes the speed of an animation over its time.
 */
@FunctionalInterface
public interface Easing {

    /** Constant speed. */
    Easing LINEAR = t -> t;
    /** Slow start and slow end. */
    Easing EASE = t -> t * t * (3 - 2 * t);
    /** Slow start. */
    Easing EASE_IN = t -> t * t * t;
    /** Slow end, which feels the most responsive. */
    Easing EASE_OUT = t -> 1 - (1 - t) * (1 - t) * (1 - t);
    /** Goes a little too far and comes back. */
    Easing BACK_OUT = t -> 1 + 2.70158f * (t - 1) * (t - 1) * (t - 1) + 1.70158f * (t - 1) * (t - 1);
    /** Swings around the end value before it settles. */
    Easing ELASTIC_OUT = t -> t <= 0 ? 0 : t >= 1 ? 1
            : (float) (Math.pow(2, -10 * t) * Math.sin((t * 10 - 0.75) * (2 * Math.PI) / 3) + 1);

    /**
     * Maps time to progress.
     *
     * @param t the elapsed part of the time, from 0 to 1
     * @return the progress, which is 0 at 0 and 1 at 1
     */
    float apply(float t);

    /**
     * Finds an easing by the name it has in style sheets.
     *
     * @param name for example "ease-out"
     * @return the easing, or null if there is none with that name
     */
    static Easing byName(String name) {
        switch (name) {
            case "linear":
                return LINEAR;
            case "ease":
            case "ease-in-out":
                return EASE;
            case "ease-in":
                return EASE_IN;
            case "ease-out":
                return EASE_OUT;
            case "back-out":
                return BACK_OUT;
            case "elastic-out":
                return ELASTIC_OUT;
            default:
                return null;
        }
    }
}
