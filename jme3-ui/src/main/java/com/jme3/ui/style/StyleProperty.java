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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One thing that a style can set, such as the text color. The built-in ones are
 * in {@link Styles}. Custom widgets can create more, which then work in style
 * sheets, inline styles and transitions like the built-in ones.
 *
 * @param <T> the type of the values, which must be immutable
 */
public final class StyleProperty<T> {

    /**
     * What has to be redone when a value changes.
     */
    public enum Effect {
        /** Nothing: the widget reads the value when it needs it. */
        NONE,
        /** The place of the element and everything in it. */
        TRANSFORM,
        /** The picture of the element. */
        PAINT,
        /** The sizes and places of the elements around it. */
        LAYOUT
    }

    /**
     * Reads a value from a style sheet.
     *
     * @param <T> the type of the values
     */
    @FunctionalInterface
    public interface Parser<T> {
        /**
         * Reads a value.
         *
         * @param text the text after the colon, without the semicolon
         * @return the value (not null)
         * @throws IllegalArgumentException if the text is not valid
         */
        T parse(String text);
    }

    /**
     * Blends two values for a transition.
     *
     * @param <T> the type of the values
     */
    @FunctionalInterface
    public interface Mixer<T> {
        /**
         * Blends two values.
         *
         * @param from the value at 0
         * @param to the value at 1
         * @param t the position, which can go a little outside of 0 to 1
         * @return the blend, or null if these values can't be blended
         */
        T mix(T from, T to, float t);
    }

    private static final Map<String, StyleProperty<?>> BY_NAME = new HashMap<>();
    private static final List<StyleProperty<?>> ALL = new ArrayList<>();
    private static volatile List<StyleProperty<?>> snapshot;

    private final int index;
    private final String name;
    private final T initial;
    private final boolean inherited;
    private final Effect effect;
    private final Parser<T> parser;
    private final Mixer<T> mixer;

    private StyleProperty(int index, String name, T initial, boolean inherited, Effect effect,
            Parser<T> parser, Mixer<T> mixer) {
        this.index = index;
        this.name = name;
        this.initial = initial;
        this.inherited = inherited;
        this.effect = effect;
        this.parser = parser;
        this.mixer = mixer;
    }

    /**
     * Creates a property and makes it known to style sheets. Do this once, in a
     * static field.
     *
     * @param <T> the type of the values
     * @param name the name in style sheets, in lower case with dashes
     * @param initial the value when no style sets one (not null)
     * @param inherited true if elements take the value of their parent
     * @param effect what a change makes necessary
     * @param parser reads values from style sheets
     * @param mixer blends values for transitions, or null to switch at once
     * @return the new property
     * @throws IllegalArgumentException if the name is taken
     */
    public static <T> StyleProperty<T> create(String name, T initial, boolean inherited, Effect effect,
            Parser<T> parser, Mixer<T> mixer) {
        synchronized (BY_NAME) {
            if (BY_NAME.containsKey(name)) {
                throw new IllegalArgumentException("There already is a style property named " + name);
            }
            StyleProperty<T> property = new StyleProperty<>(ALL.size(), name, initial, inherited, effect,
                    parser, mixer);
            ALL.add(property);
            snapshot = null;
            BY_NAME.put(name, property);
            return property;
        }
    }

    /**
     * Finds a property by its name.
     *
     * @param name the name in style sheets
     * @return the property, or null if there is none
     */
    public static StyleProperty<?> byName(String name) {
        Styles.init();
        synchronized (BY_NAME) {
            return BY_NAME.get(name);
        }
    }

    static List<StyleProperty<?>> all() {
        List<StyleProperty<?>> result = snapshot;
        if (result == null) {
            synchronized (BY_NAME) {
                result = Collections.unmodifiableList(new ArrayList<>(ALL));
                snapshot = result;
            }
        }
        return result;
    }

    static int count() {
        synchronized (BY_NAME) {
            return ALL.size();
        }
    }

    int getIndex() {
        return index;
    }

    /**
     * Returns the name in style sheets.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the value that applies when nothing sets one.
     *
     * @return the value (not null)
     */
    public T getInitial() {
        return initial;
    }

    /**
     * Tells whether elements take the value of their parent.
     *
     * @return true if inherited
     */
    public boolean isInherited() {
        return inherited;
    }

    /**
     * Returns what a change makes necessary.
     *
     * @return the effect (not null)
     */
    public Effect getEffect() {
        return effect;
    }

    /**
     * Reads a value.
     *
     * @param text the text of the value
     * @return the value
     * @throws IllegalArgumentException if the text is not valid
     */
    public T parse(String text) {
        return parser.parse(text);
    }

    /**
     * Blends two values.
     *
     * @param from the value at 0
     * @param to the value at 1
     * @param t the position
     * @return the blend, or null if the values can't be blended
     */
    public T mix(T from, T to, float t) {
        return mixer == null ? null : mixer.mix(from, to, t);
    }

    @Override
    public String toString() {
        return name;
    }
}
