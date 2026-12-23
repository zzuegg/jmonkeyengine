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

import com.jme3.ui.style.StyleSheet.Declaration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The style values that are set on one element directly. They win over the
 * rules of style sheets.
 */
public final class InlineStyle {

    private final Map<StyleProperty<?>, Object> values = new HashMap<>();
    private final List<Declaration> withVariables = new ArrayList<>();
    /** The properties that were set again after a declaration with variables. */
    private final Map<Declaration, Set<StyleProperty<?>>> replaced = new IdentityHashMap<>();

    /**
     * Sets a property.
     *
     * @param <T> the type of the value
     * @param property the property
     * @param value the value, or null to go back to the style sheets
     */
    public <T> void set(StyleProperty<T> property, T value) {
        if (value == null) {
            values.remove(property);
        } else {
            values.put(property, value);
        }
        replace(property);
    }

    private void replace(StyleProperty<?> property) {
        for (Declaration d : withVariables) {
            if (!d.isVariable()) {
                replaced.computeIfAbsent(d, k -> new HashSet<>()).add(property);
            }
        }
    }

    /** Tells whether a value was set after a declaration that would set it too. */
    boolean isReplaced(Declaration declaration, StyleProperty<?> property) {
        Set<StyleProperty<?>> later = replaced.get(declaration);
        return later != null && later.contains(property);
    }

    /**
     * Returns the value that was set for a property.
     *
     * @param <T> the type of the value
     * @param property the property
     * @return the value, or null if none was set
     */
    @SuppressWarnings("unchecked")
    public <T> T get(StyleProperty<T> property) {
        return (T) values.get(property);
    }

    /**
     * Sets properties from text, such as "padding: 8px; color: #fff".
     *
     * @param text the declarations, as in a style sheet
     */
    public void set(String text) {
        for (Declaration d : StyleSheet.parseInline(text)) {
            withVariables.removeIf(old -> old.name.equals(d.name));
            replaced.keySet().retainAll(withVariables);
            if (d.values == null) {
                withVariables.add(d);
            } else {
                values.putAll(d.values);
                d.values.keySet().forEach(this::replace);
            }
        }
    }

    Map<StyleProperty<?>, Object> getValues() {
        return values;
    }

    List<Declaration> getWithVariables() {
        return withVariables;
    }
}
