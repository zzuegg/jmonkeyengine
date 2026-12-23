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
package com.jme3.anim.graph;

/**
 * A number that controls an {@link AnimationGraphControl}, such as the speed of
 * a character. Yes-or-no parameters are 1 or 0.
 */
public final class AnimationParameter {

    private final String name;
    private float value;
    private boolean trigger;

    AnimationParameter(String name) {
        this.name = name;
    }

    /**
     * Returns the name of this parameter.
     *
     * @return the name (not null)
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the current value.
     *
     * @return the value
     */
    public float get() {
        return value;
    }

    /**
     * Changes the value. NaN and infinite values are ignored, because they
     * would spread to the whole pose.
     *
     * @param value the desired value
     */
    public void set(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return;
        }
        this.value = value;
        this.trigger = false;
    }

    /**
     * Changes the value to 1 or 0.
     *
     * @param value true for 1, false for 0
     */
    public void set(boolean value) {
        set(value ? 1f : 0f);
    }

    /**
     * Sets the value to 1 until a state machine uses it for a transition.
     */
    public void trigger() {
        value = 1f;
        trigger = true;
    }

    /**
     * Copies the state of another parameter.
     */
    void copyFrom(AnimationParameter other) {
        value = other.value;
        trigger = other.trigger;
    }

    /**
     * Resets the value if it was set by {@link #trigger()}.
     */
    void consumeTrigger() {
        if (trigger) {
            value = 0f;
            trigger = false;
        }
    }
}
