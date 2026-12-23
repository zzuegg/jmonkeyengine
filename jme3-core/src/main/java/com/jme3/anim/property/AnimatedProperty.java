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
package com.jme3.anim.property;

import com.jme3.export.Savable;
import com.jme3.util.clone.JmeCloneable;

/**
 * Something that a {@link com.jme3.anim.PropertyTrack} can animate, such as a
 * material parameter. Its value consists of one or more numbers. Cloning a
 * model must also clone its properties, so that they affect the clone instead
 * of the original.
 */
public interface AnimatedProperty extends Savable, JmeCloneable {

    /**
     * Returns the length of the value.
     *
     * @return the number of components (&ge;1)
     */
    int getComponentCount();

    /**
     * Reads the current value.
     *
     * @param store storage for the value. It stays unchanged if the property
     * has no value yet.
     */
    void getValue(float[] store);

    /**
     * Changes the current value.
     *
     * @param value the new value, which may be longer than necessary (not
     * modified, no alias created)
     */
    void setValue(float[] value);

    /**
     * Blends 2 values. The default is to interpolate each component linearly.
     *
     * @param store the first value, gets replaced with the result
     * @param other the second value (not modified)
     * @param weight the weight of the second value (&ge;0, &le;1)
     */
    default void blendValues(float[] store, float[] other, float weight) {
        for (int i = 0; i < getComponentCount(); ++i) {
            store[i] += (other[i] - store[i]) * weight;
        }
    }

    /**
     * Divides a property that changes several things at once, such as the same
     * parameter of several materials, so that each can have its own value.
     *
     * @return properties for one thing each, in a new array. The default is
     * this instance.
     */
    default AnimatedProperty[] split() {
        return new AnimatedProperty[]{this};
    }

    /**
     * Tests whether another instance changes the same thing. Each clip of a
     * model may have its own instance.
     *
     * @param other the instance to compare with, from {@link #split()} like
     * this one (not null)
     * @return true if both change the same thing, even if one of them has fewer
     * components. The default only recognizes this instance.
     */
    default boolean isSameProperty(AnimatedProperty other) {
        return this == other;
    }
}
