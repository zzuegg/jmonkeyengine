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

import com.jme3.anim.PropertyTrack;
import com.jme3.anim.property.AnimatedProperty;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One animated property of a model, such as the color of one material. While no
 * clip animates it, the game can change its value.
 */
final class PropertySlot {

    /**
     * The instance with the most components.
     */
    private AnimatedProperty main;
    /**
     * All instances that the clips use for this property. Those for the
     * visibility can hide different additional spatials.
     */
    private final List<AnimatedProperty> instances = new ArrayList<>();
    private float[] rest;
    /**
     * True while the property has a value from an animation.
     */
    private boolean active = false;

    PropertySlot(AnimatedProperty property, float[] firstValue) {
        rest = new float[0];
        add(property, firstValue);
    }

    /**
     * Creates a slot for a value that is still animated.
     *
     * @param property the property
     * @param rest the value to go back to afterwards
     */
    static PropertySlot createActive(AnimatedProperty property, float[] rest) {
        PropertySlot result = new PropertySlot(property, rest);
        result.rest = rest.clone();
        result.active = true;
        return result;
    }

    /**
     * Finds the slots for a track, and adds missing ones.
     */
    static void addSlots(PropertyTrack track, List<PropertySlot> slots) {
        for (AnimatedProperty property : track.getTarget().split()) {
            PropertySlot slot = find(slots, property);
            if (slot == null) {
                slots.add(new PropertySlot(property, track.getValues()));
            } else {
                slot.add(property, track.getValues());
            }
        }
    }

    static PropertySlot find(List<PropertySlot> slots, AnimatedProperty property) {
        for (PropertySlot slot : slots) {
            if (slot.main.isSameProperty(property)) {
                return slot;
            }
        }
        return null;
    }

    private void add(AnimatedProperty property, float[] firstValue) {
        instances.add(property);
        if (property.getComponentCount() > rest.length) {
            main = property;
            // Used if the property has no value yet.
            rest = Arrays.copyOf(firstValue, property.getComponentCount());
            property.getValue(rest);
        }
    }

    /**
     * Continues where a slot of an earlier graph was.
     */
    void continueFrom(PropertySlot other) {
        active = other.active;
        if (active) {
            System.arraycopy(other.rest, 0, rest, 0, Math.min(rest.length, other.rest.length));
        }
    }

    AnimatedProperty getProperty() {
        return main;
    }

    int getComponentCount() {
        return rest.length;
    }

    float[] getRest() {
        return rest;
    }

    boolean isActive() {
        return active;
    }

    /**
     * Notices if the game has changed the value.
     */
    void updateRest() {
        if (!active) {
            main.getValue(rest);
        }
    }

    void apply(float[] value) {
        active = true;
        setValue(value);
    }

    /**
     * Goes back to the value from before the animation, if there was one.
     */
    void restore() {
        if (active) {
            active = false;
            setValue(rest);
        }
    }

    private void setValue(float[] value) {
        for (AnimatedProperty property : instances) {
            property.setValue(value);
        }
    }
}
