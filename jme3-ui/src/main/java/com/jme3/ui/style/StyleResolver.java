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
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Finds the style of elements from a stack of style sheets.
 */
public final class StyleResolver {

    /** Being here, it makes sure that the built-in properties exist before their number is asked for. */
    private static final StyleProperty<Length> FONT_SIZE = Styles.FONT_SIZE;
    private static final Logger logger = Logger.getLogger(StyleResolver.class.getName());
    private static final int MAX_VARIABLE_DEPTH = 16;

    private final StyleSheet.Index index;
    private static final int MAX_PARSED = 512;

    /** The values of declarations with variables. Those that were not used for long are dropped. */
    private final Map<String, Map<StyleProperty<?>, Object>> parsed = new LinkedHashMap<>(64, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Map<StyleProperty<?>, Object>> eldest) {
            return size() > MAX_PARSED;
        }
    };
    private final List<StyleSheet.Index.Entry> matches = new ArrayList<>();
    /** Properties that are not inherited on their own, but were with the word "inherit". */
    private final Set<StyleProperty<?>> inheritedOnDemand = new HashSet<>();
    private boolean viewportUsed;
    private final float textScale;

    /**
     * Creates a resolver.
     *
     * @param sheets the style sheets, where later ones win over earlier ones
     */
    public StyleResolver(List<StyleSheet> sheets) {
        this(sheets, 1);
    }

    /**
     * Creates a resolver that makes texts larger.
     *
     * @param sheets the style sheets, where later ones win over earlier ones
     * @param textScale the factor for font sizes and lengths in "sp"
     */
    public StyleResolver(List<StyleSheet> sheets, float textScale) {
        this.textScale = textScale;
        index = new StyleSheet.Index(sheets);
    }

    /**
     * Finds the style of an element. Parents must be resolved before their
     * children.
     *
     * @param element the element
     * @param types all type names of the element
     * @param inline the values set on the element, or null
     * @param parent the style of the parent, or null for the root
     * @param root the style of the root, for "rem", or null for the root itself
     * @param rootWidth the width of the root, for "vw"
     * @param rootHeight the height of the root, for "vh"
     * @return the style
     */
    public ComputedStyle resolve(Styleable element, List<String> types, InlineStyle inline, ComputedStyle parent,
            ComputedStyle root, float rootWidth, float rootHeight) {
        Object[] values = new Object[StyleProperty.count()];
        Map<String, String> inherited = parent == null ? Collections.emptyMap() : parent.getVariables();
        matches.clear();
        index.find(element, types, matches);

        // Variables first, because any declaration can refer to them.
        Map<String, String> variables = inherited;
        for (int i = 0; i < matches.size(); i++) {
            variables = addVariables(matches.get(i).rule.declarations, variables, inherited);
        }
        if (inline != null) {
            variables = addVariables(inline.getWithVariables(), variables, inherited);
        }
        for (int i = 0; i < matches.size(); i++) {
            apply(matches.get(i).rule.declarations, null, variables, values);
        }
        if (inline != null) {
            for (Map.Entry<StyleProperty<?>, Object> e : inline.getValues().entrySet()) {
                values[e.getKey().getIndex()] = e.getValue();
            }
            apply(inline.getWithVariables(), inline, variables, values);
        }

        Object fontSize = values[FONT_SIZE.getIndex()];
        if (textScale != 1 && fontSize instanceof Length) {
            // The other units follow a size that is scaled already.
            values[FONT_SIZE.getIndex()] = ((Length) fontSize).scaleText(textScale);
        }
        List<StyleProperty<?>> all = StyleProperty.all();
        for (int i = 0; i < all.size() && i < values.length; i++) {
            if (values[i] == ComputedStyle.INHERIT && !all.get(i).isInherited()) {
                inheritedOnDemand.add(all.get(i));
            }
            if (values[i] == ComputedStyle.INHERIT || values[i] == null && all.get(i).isInherited()) {
                values[i] = parent == null ? null : parent.raw(i);
            }
        }
        makeAbsolute(values, parent, root, rootWidth, rootHeight);
        return new ComputedStyle(values, variables);
    }

    /**
     * Tells whether a style depends on the size of the root.
     *
     * @return true once "vw" or "vh" was used
     */
    public boolean usesViewport() {
        return viewportUsed;
    }

    /**
     * Tells whether elements inside need another style because the one of their
     * parent has changed.
     *
     * @param now the new style of the parent
     * @param before its old style
     * @return true if a value that is inherited differs
     */
    public boolean passesOnMore(ComputedStyle now, ComputedStyle before) {
        if (now.passesOnMoreThan(before)) {
            return true;
        }
        for (StyleProperty<?> p : inheritedOnDemand) {
            if (!now.get(p).equals(before.get(p))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tells whether a rule depends on a state, so that changes of other states
     * can be ignored.
     *
     * @param state the state, without the colon
     * @param forChildren true to ask only for rules that style other elements
     *     than the one in that state
     * @return true if there is such a rule
     */
    public boolean usesState(String state, boolean forChildren) {
        return index.usesState(state, forChildren);
    }

    private static Map<String, String> addVariables(List<Declaration> declarations, Map<String, String> variables,
            Map<String, String> inherited) {
        Map<String, String> result = variables;
        for (int i = 0; i < declarations.size(); i++) {
            Declaration d = declarations.get(i);
            if (d.isVariable()) {
                if (result == inherited) {
                    result = new HashMap<>(inherited);
                }
                result.put(d.name, d.text);
            }
        }
        return result;
    }

    private void apply(List<Declaration> declarations, InlineStyle inline, Map<String, String> variables,
            Object[] values) {
        for (int i = 0; i < declarations.size(); i++) {
            Declaration d = declarations.get(i);
            if (d.isVariable()) {
                continue;
            }
            Map<StyleProperty<?>, Object> parts = d.values;
            if (parts == null) {
                parts = parsed.computeIfAbsent(d.name + ':' + substitute(d.text, variables, 0),
                        k -> parseLate(d.name, k.substring(d.name.length() + 1)));
            }
            for (Map.Entry<StyleProperty<?>, Object> e : parts.entrySet()) {
                if (inline == null || !inline.isReplaced(d, e.getKey())) {
                    values[e.getKey().getIndex()] = e.getValue();
                }
            }
        }
    }

    private static Map<StyleProperty<?>, Object> parseLate(String name, String text) {
        try {
            return StyleSheet.parse(name, text);
        } catch (IllegalArgumentException e) {
            logger.log(Level.WARNING, "Ignored the style \"{0}: {1}\": {2}",
                    new Object[]{name, text, e.getMessage()});
            return Collections.emptyMap();
        }
    }

    private static String substitute(String text, Map<String, String> variables, int depth) {
        int start = text.indexOf("var(");
        if (start < 0 || depth > MAX_VARIABLE_DEPTH) {
            return text;
        }
        int end = start + 4;
        for (int open = 1; end < text.length(); end++) {
            char c = text.charAt(end);
            open += c == '(' ? 1 : c == ')' ? -1 : 0;
            if (open == 0) {
                break;
            }
        }
        List<String> args = Values.split(text.substring(start + 4, end), ',');
        String value = args.isEmpty() ? null : variables.get(args.get(0));
        if (value == null) {
            value = args.size() > 1 ? String.join(",", args.subList(1, args.size())) : "";
        }
        String whole = text.substring(0, start) + value + text.substring(Math.min(text.length(), end + 1));
        return substitute(whole, variables, depth + 1);
    }

    private void makeAbsolute(Object[] values, ComputedStyle parent, ComputedStyle root, float width,
            float height) {
        float initialSize = Styles.FONT_SIZE.getInitial().getValue() * textScale;
        if (parent == null && values[FONT_SIZE.getIndex()] == null) {
            values[FONT_SIZE.getIndex()] = Length.px(initialSize);
        }
        float rootFontSize = root == null ? initialSize : root.get(Styles.FONT_SIZE).getValue();
        float parentSize = parent == null ? initialSize
                : parent.get(Styles.FONT_SIZE).getValue();
        int sizeIndex = FONT_SIZE.getIndex();
        float em = parentSize;
        if (values[sizeIndex] != null) {
            viewportUsed |= ((Length) values[sizeIndex]).isOfViewport();
            Length size = ((Length) values[sizeIndex]).absolute(parentSize, rootFontSize, textScale, width, height);
            em = size.resolve(parentSize, parentSize);
            values[sizeIndex] = Length.px(em);
        }
        if (root == null) {
            rootFontSize = em;
        }
        for (int i = 0; i < values.length; i++) {
            if (values[i] instanceof Length) {
                viewportUsed |= ((Length) values[i]).isOfViewport();
                values[i] = ((Length) values[i]).absolute(em, rootFontSize, textScale, width, height);
            } else if (values[i] instanceof List && !((List<?>) values[i]).isEmpty()
                    && ((List<?>) values[i]).get(0) instanceof TrackSize) {
                List<TrackSize> tracks = new ArrayList<>();
                for (Object track : (List<?>) values[i]) {
                    viewportUsed |= ((TrackSize) track).getLength().isOfViewport();
                    tracks.add(
                            ((TrackSize) track)
                                    .absolute(em, rootFontSize, textScale, width, height));
                }
                values[i] = tracks;
            }
        }
    }
}
