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

import java.util.Objects;

/**
 * Says that a property should move to a new value over time.
 */
public final class Transition {

    private final String property;
    private final float duration;
    private final float delay;
    private final Easing easing;

    /**
     * Creates a transition.
     *
     * @param property the name of the property, or "all"
     * @param duration the time in seconds
     * @param delay the time before it starts, in seconds
     * @param easing the shape of the movement (not null)
     */
    public Transition(String property, float duration, float delay, Easing easing) {
        this.property = property;
        this.duration = duration;
        this.delay = delay;
        this.easing = easing;
    }

    /**
     * Tells whether this transition applies to a property.
     *
     * @param candidate the property to check
     * @return true if it applies
     */
    public boolean matches(StyleProperty<?> candidate) {
        String name = candidate.getName();
        if (property.equals("all") || name.equals(property) || name.startsWith(property + "-")) {
            return true;
        }
        // Short names whose parts are called differently.
        switch (property) {
            case "border-radius":
            case "border-color":
            case "border-width":
                String part = property.substring(property.indexOf('-'));
                return name.startsWith("border-") && name.endsWith(part);
            case "gap":
                return name.equals("row-gap") || name.equals("column-gap");
            case "size":
                return name.equals("width") || name.equals("height");
            case "inset":
                return name.equals("left") || name.equals("top") || name.equals("right") || name.equals("bottom");
            default:
                return false;
        }
    }

    /**
     * Returns the running time.
     *
     * @return the time in seconds
     */
    public float getDuration() {
        return duration;
    }

    /**
     * Returns the waiting time.
     *
     * @return the time in seconds
     */
    public float getDelay() {
        return delay;
    }

    /**
     * Returns the shape of the movement.
     *
     * @return the easing (not null)
     */
    public Easing getEasing() {
        return easing;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Transition)) {
            return false;
        }
        Transition t = (Transition) other;
        return t.property.equals(property) && t.duration == duration && t.delay == delay && t.easing == easing;
    }

    @Override
    public int hashCode() {
        return Objects.hash(property, duration, delay, easing);
    }
}
