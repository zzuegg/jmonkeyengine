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

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetLoader;
import com.jme3.asset.AssetManager;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A list of style rules, written in a language close to CSS and usually loaded
 * from a .jss file through the asset manager:
 * <pre>
 * &#64;import "Interface/Styles/colors.jss";
 * button {
 *     background: var(--accent);
 *     border-radius: 6px;
 *     transition: background 0.15s ease-out;
 *     &amp;:hover { background: #4a8cff; }
 * }
 * </pre>
 * Rules can be nested. Names that start with two dashes are variables, which
 * the elements inside inherit.
 */
public final class StyleSheet {

    /**
     * One property and its value.
     */
    static final class Declaration {
        final String name;
        final String text;
        /** The parsed values, or null if the text refers to variables. */
        final Map<StyleProperty<?>, Object> values;

        Declaration(String name, String text) {
            this.name = name;
            this.text = text;
            this.values = isVariable() || text.contains("var(") ? null : parse(name, text);
        }

        boolean isVariable() {
            return name.startsWith("--");
        }
    }

    /**
     * A selector with its declarations.
     */
    static final class Rule {
        final Selector selector;
        final List<Declaration> declarations;

        Rule(Selector selector, List<Declaration> declarations) {
            this.selector = selector;
            this.declarations = declarations;
        }
    }

    private final List<Rule> rules = new ArrayList<>();

    private StyleSheet() {
    }

    /**
     * Parses a style sheet.
     *
     * @param text the text of the sheet
     * @return the sheet
     * @throws IllegalArgumentException if the text has an error; the message
     *     gives the line
     */
    public static StyleSheet parse(String text) {
        return parse(text, (AssetManager) null);
    }

    /**
     * Parses a style sheet that can import others.
     *
     * @param text the text of the sheet
     * @param assetManager loads the imported sheets, or null if there are none
     * @return the sheet
     * @throws IllegalArgumentException if the text has an error; the message
     *     gives the line
     */
    public static StyleSheet parse(String text, AssetManager assetManager) {
        StyleSheet sheet = new StyleSheet();
        new Parser(text, sheet, assetManager).parseSheet();
        return sheet;
    }

    /**
     * Reads the declarations of an inline style, such as "color: red; flex: 1".
     *
     * @param text the text, without braces
     * @return the declarations
     */
    static List<Declaration> parseInline(String text) {
        List<Declaration> result = new ArrayList<>();
        for (String one : Values.split(text, ';')) {
            result.add(declaration(one));
        }
        return result;
    }

    static Declaration declaration(String text) {
        int colon = text.indexOf(':');
        if (colon < 0) {
            throw new IllegalArgumentException("Expected \"name: value\" but found \"" + text.trim() + "\"");
        }
        return new Declaration(text.substring(0, colon).trim(), text.substring(colon + 1).trim());
    }

    static Map<StyleProperty<?>, Object> parse(String name, String text) {
        Map<StyleProperty<?>, Object> values = new LinkedHashMap<>();
        for (Map.Entry<StyleProperty<?>, String> e : Styles.expand(name, text).entrySet()) {
            values.put(e.getKey(), e.getValue().equals("inherit") ? ComputedStyle.INHERIT
                    : e.getKey().parse(e.getValue()));
        }
        return values;
    }

    List<Rule> getRules() {
        return Collections.unmodifiableList(rules);
    }

    /**
     * Loads style sheets for the asset manager.
     */
    public static class Loader implements AssetLoader {

        @Override
        public Object load(AssetInfo info) throws IOException {
            String text;
            try (InputStream in = info.openStream()) {
                text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            try {
                return parse(text, info.getManager());
            } catch (IllegalArgumentException e) {
                throw new IOException(info.getKey() + ": " + e.getMessage(), e);
            }
        }
    }

    private static final class Parser {
        private final String text;
        private final StyleSheet sheet;
        private final AssetManager assets;
        private int pos;

        Parser(String text, StyleSheet sheet, AssetManager assets) {
            this.text = blankComments(text);
            this.sheet = sheet;
            this.assets = assets;
        }

        /** Replaces comments by spaces, so that line numbers stay right. */
        private static String blankComments(String s) {
            StringBuilder out = new StringBuilder(s);
            int from = s.indexOf("/*");
            while (from >= 0) {
                int to = s.indexOf("*/", from + 2);
                to = to < 0 ? s.length() : to + 2;
                for (int i = from; i < to; i++) {
                    if (out.charAt(i) != '\n') {
                        out.setCharAt(i, ' ');
                    }
                }
                from = s.indexOf("/*", to);
            }
            return out.toString();
        }

        private IllegalArgumentException error(int at, String message, Throwable cause) {
            int line = 1;
            for (int i = 0; i < Math.min(at, text.length()); i++) {
                line += text.charAt(i) == '\n' ? 1 : 0;
            }
            return new IllegalArgumentException("Line " + line + ": " + message, cause);
        }

        private void parseSheet() {
            while (skipSpace()) {
                int start = pos;
                if (text.startsWith("@import", pos)) {
                    int end = text.indexOf(';', pos);
                    if (end < 0) {
                        throw error(start, "The import does not end with a semicolon", null);
                    }
                    if (assets == null) {
                        throw error(start, "Imports need an asset manager", null);
                    }
                    String name = Values.string(text.substring(pos + 7, end));
                    StyleSheet other = assets.loadAsset(new AssetKey<StyleSheet>(name));
                    sheet.rules.addAll(other.rules);
                    pos = end + 1;
                    continue;
                }
                int open = text.indexOf('{', pos);
                if (open < 0) {
                    throw error(start, "Expected a rule but found \"" + text.substring(pos).trim() + "\"", null);
                }
                String selectors = text.substring(pos, open);
                pos = open + 1;
                parseBlock(Values.split(selectors, ','), start);
            }
        }

        private boolean skipSpace() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
            return pos < text.length();
        }

        private void parseBlock(List<String> selectors, int blockStart) {
            List<Declaration> declarations = new ArrayList<>();
            for (String s : selectors) {
                try {
                    sheet.rules.add(new Rule(Selector.parse(s), declarations));
                } catch (IllegalArgumentException e) {
                    throw error(blockStart, e.getMessage(), e);
                }
            }
            while (true) {
                if (!skipSpace()) {
                    throw error(blockStart, "The rule does not end with }", null);
                }
                if (text.charAt(pos) == '}') {
                    pos++;
                    return;
                }
                int start = pos;
                char stop = 0;
                char quote = 0;
                for (; pos < text.length(); pos++) {
                    char c = text.charAt(pos);
                    if (quote != 0) {
                        quote = c == quote ? 0 : quote;
                    } else if (c == '"' || c == '\'') {
                        quote = c;
                    } else if (c == ';' || c == '{' || c == '}') {
                        stop = c;
                        break;
                    }
                }
                String part = text.substring(start, Math.min(pos, text.length()));
                if (stop == '{') {
                    pos++;
                    parseBlock(nest(selectors, Values.split(part, ',')), start);
                } else {
                    try {
                        if (!part.trim().isEmpty()) {
                            declarations.add(declaration(part));
                        }
                    } catch (IllegalArgumentException e) {
                        throw error(start, e.getMessage(), e);
                    }
                    if (stop == ';') {
                        pos++;
                    }
                }
            }
        }

        private static List<String> nest(List<String> outer, List<String> inner) {
            List<String> result = new ArrayList<>();
            for (String o : outer) {
                for (String i : inner) {
                    result.add(i.contains("&") ? i.replace("&", o) : o + " " + i);
                }
            }
            return result;
        }
    }

    /**
     * The rules of several sheets, sorted so that finding the ones for an
     * element is quick.
     */
    static final class Index {
        private static final List<Entry> EMPTY = Collections.emptyList();
        private final Map<String, List<Entry>> byType = new HashMap<>();
        private final Set<String> ownStates = new HashSet<>();
        private final Set<String> outerStates = new HashSet<>();

        static final class Entry implements Comparable<Entry> {
            final Rule rule;
            final int order;

            Entry(Rule rule, int order) {
                this.rule = rule;
                this.order = order;
            }

            @Override
            public int compareTo(Entry o) {
                int c = Integer.compare(rule.selector.getSpecificity(), o.rule.selector.getSpecificity());
                return c != 0 ? c : Integer.compare(order, o.order);
            }
        }

        Index(List<StyleSheet> sheets) {
            int order = 0;
            for (StyleSheet s : sheets) {
                for (Rule rule : s.rules) {
                    String type = rule.selector.getSubjectType();
                    rule.selector.collectStates(ownStates, outerStates);
                    byType.computeIfAbsent(type == null ? "*" : type, k -> new ArrayList<>())
                            .add(new Entry(rule, order++));
                }
            }
        }

        boolean usesState(String state, boolean forChildren) {
            return outerStates.contains(state) || !forChildren && ownStates.contains(state);
        }

        void find(Styleable element, List<String> types, List<Entry> out) {
            collect(element, "*", out);
            for (int i = 0; i < types.size(); i++) {
                collect(element, types.get(i), out);
            }
            Collections.sort(out);
        }

        private void collect(Styleable element, String type, List<Entry> out) {
            List<Entry> entries = byType.getOrDefault(type, EMPTY);
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).rule.selector.matches(element)) {
                    out.add(entries.get(i));
                }
            }
        }
    }
}
