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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The value of every style property for one element, after rules, inline
 * values, inheritance and transitions have been applied.
 */
public final class ComputedStyle {

    static final Object INHERIT = new Object();
    /** A style in which every property has its initial value. */
    public static final ComputedStyle INITIAL = new ComputedStyle(new Object[0], Collections.emptyMap());

    private final Object[] values;
    private final Map<String, String> variables;
    private List<Animation> animations = Collections.emptyList();

    private static final class Animation {
        private final StyleProperty<Object> property;
        private final Object from;
        private final Object to;
        private final Transition transition;
        private float time;

        private Animation(StyleProperty<Object> property, Object from, Object to, Transition transition) {
            this.property = property;
            this.from = from;
            this.to = to;
            this.transition = transition;
        }
    }

    ComputedStyle(Object[] values, Map<String, String> variables) {
        this.values = values;
        this.variables = variables;
    }

    /**
     * Returns the value of a property.
     *
     * @param <T> the type of the value
     * @param property the property
     * @return the value (not null)
     */
    @SuppressWarnings("unchecked")
    public <T> T get(StyleProperty<T> property) {
        int i = property.getIndex();
        Object value = i < values.length ? values[i] : null;
        return value == null ? property.getInitial() : (T) value;
    }

    /**
     * Returns the value of a variable.
     *
     * @param name the name, with the two dashes
     * @return the text of the value, or null if it is not set
     */
    public String getVariable(String name) {
        return variables.get(name);
    }

    Map<String, String> getVariables() {
        return variables;
    }

    Object raw(int index) {
        return index < values.length ? values[index] : null;
    }

    /**
     * Compares with the style that the element had before, and starts the
     * transitions that this style asks for.
     *
     * @param before the previous style, or null for a new element
     * @param animated false to change at once
     * @return the most that has to be redone
     */
    @SuppressWarnings("unchecked")
    public StyleProperty.Effect startFrom(ComputedStyle before, boolean animated) {
        if (before == null) {
            return StyleProperty.Effect.LAYOUT;
        }
        StyleProperty.Effect effect = StyleProperty.Effect.NONE;
        List<Transition> transitions = get(Styles.TRANSITION);
        for (StyleProperty<?> p : StyleProperty.all()) {
            StyleProperty<Object> property = (StyleProperty<Object>) p;
            Object from = before.get(property);
            Object to = get(property);
            Animation running = animated ? before.findAnimation(property) : null;
            if (running != null && running.to.equals(to)) {
                // The goal is still the same: keep going from where it is.
                values[property.getIndex()] = from;
                addAnimation(running);
                continue;
            }
            if (from == to || from.equals(to)) {
                continue;
            }
            Transition transition = animated ? find(transitions, property) : null;
            if (transition != null && transition.getDuration() + transition.getDelay() > 0
                    && property.mix(from, to, 0.5f) != null) {
                values[property.getIndex()] = from;
                addAnimation(new Animation(property, from, to, transition));
            } else if (property.getEffect().compareTo(effect) > 0) {
                effect = property.getEffect();
            }
        }
        return effect;
    }

    private Animation findAnimation(StyleProperty<?> property) {
        for (int i = 0; i < animations.size(); i++) {
            if (animations.get(i).property == property) {
                return animations.get(i);
            }
        }
        return null;
    }

    private void addAnimation(Animation animation) {
        if (animations.isEmpty()) {
            animations = new ArrayList<>(2);
        }
        animations.add(animation);
    }

    private static Transition find(List<Transition> transitions, StyleProperty<?> property) {
        for (int i = transitions.size() - 1; i >= 0; i--) {
            if (transitions.get(i).matches(property)) {
                return transitions.get(i);
            }
        }
        return null;
    }

    /**
     * Tells whether children can see a difference to another style of the same
     * element.
     *
     * @param before the other style
     * @return true if an inherited value or a variable changed
     */
    public boolean passesOnMoreThan(ComputedStyle before) {
        if (!variables.equals(before.variables)) {
            return true;
        }
        for (StyleProperty<?> p : StyleProperty.all()) {
            if (p.isInherited() && !get(p).equals(before.get(p))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tells whether a transition of an inherited property is running.
     *
     * @return true if children must follow
     */
    public boolean isAnimatingInherited() {
        for (int i = 0; i < animations.size(); i++) {
            if (animations.get(i).property.isInherited()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tells whether transitions are running.
     *
     * @return true if {@link #animate(float)} has work to do
     */
    public boolean isAnimating() {
        return !animations.isEmpty();
    }

    /**
     * Moves the running transitions forward.
     *
     * @param tpf the time that passed, in seconds
     * @return the most that has to be redone
     */
    public StyleProperty.Effect animate(float tpf) {
        StyleProperty.Effect effect = StyleProperty.Effect.NONE;
        for (int i = animations.size() - 1; i >= 0; i--) {
            Animation a = animations.get(i);
            a.time += tpf;
            float t = a.time - a.transition.getDelay();
            float duration = a.transition.getDuration();
            Object value;
            if (t >= duration) {
                value = a.to;
                animations.remove(i);
            } else if (t <= 0) {
                continue;
            } else {
                value = a.property.mix(a.from, a.to, a.transition.getEasing().apply(t / duration));
            }
            values[a.property.getIndex()] = value;
            if (a.property.getEffect().compareTo(effect) > 0) {
                effect = a.property.getEffect();
            }
        }
        return effect;
    }
}
