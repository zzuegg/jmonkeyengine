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
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Picks the elements that a style rule applies to, for example
 * "window.dark > button:hover". Types, "#ids", ".classes", ":states", the
 * structural states ":first-child", ":last-child", ":nth-child(odd|even|n)" and
 * ":root", ":not(...)" with one simple selector, "*", descendants and direct
 * children are supported.
 */
public final class Selector {

    private static final Pattern PART
            = Pattern.compile("\\*|([.#]?)(-?[A-Za-z_][\\w-]*)|:([a-z-]+)(?:\\(([^)]*)\\))?");

    private final List<Compound> compounds = new ArrayList<>();
    private int specificity;

    private static final class Compound {
        private boolean directChild;
        private String type;
        private String id;
        private final List<String> classes = new ArrayList<>();
        private final List<String> states = new ArrayList<>();
        private final List<Compound> not = new ArrayList<>();
        private int nthStep = -1;
        private int nthOffset;

        private boolean matches(Styleable e) {
            if (type != null && !e.isStyleType(type) || id != null && !id.equals(e.getStyleId())) {
                return false;
            }
            for (int i = 0; i < classes.size(); i++) {
                if (!e.hasStyleClass(classes.get(i))) {
                    return false;
                }
            }
            for (int i = 0; i < states.size(); i++) {
                if (!inState(e, states.get(i))) {
                    return false;
                }
            }
            for (int i = 0; i < not.size(); i++) {
                if (not.get(i).matches(e)) {
                    return false;
                }
            }
            if (nthStep >= 0) {
                int n = e.getStyleIndex() + 1 - nthOffset;
                return nthStep == 0 ? n == 0 : n >= 0 && n % nthStep == 0;
            }
            return true;
        }

        private void collectStates(Set<String> target) {
            target.addAll(states);
            if (nthStep >= 0) {
                target.add("nth-child");
            }
        }

        private static boolean inState(Styleable e, String state) {
            switch (state) {
                case "first-child":
                    return e.getStyleIndex() == 0;
                case "last-child":
                    return e.getStyleIndex() == e.getStyleSiblingCount() - 1;
                case "root":
                    return e.getStyleParent() == null;
                default:
                    return e.hasState(state);
            }
        }
    }

    private Selector() {
    }

    /**
     * Parses one selector.
     *
     * @param text the text, without commas
     * @return the selector
     * @throws IllegalArgumentException if the text is not a selector
     */
    public static Selector parse(String text) {
        Selector selector = new Selector();
        boolean direct = false;
        for (String token : Values.split(text.replace(">", " > "), ' ')) {
            if (token.equals(">")) {
                direct = true;
                continue;
            }
            Compound compound = selector.parseCompound(token, text);
            compound.directChild = direct;
            direct = false;
            selector.compounds.add(compound);
        }
        if (selector.compounds.isEmpty() || direct) {
            throw new IllegalArgumentException("Not a selector: \"" + text + "\"");
        }
        return selector;
    }

    private Compound parseCompound(String token, String whole) {
        Compound c = new Compound();
        Matcher m = PART.matcher(token);
        int end = 0;
        while (m.find() && m.start() == end) {
            end = m.end();
            String name = m.group(2);
            String state = m.group(3);
            if (name != null) {
                if (m.group(1).equals(".")) {
                    c.classes.add(name);
                    specificity += 100;
                } else if (m.group(1).equals("#")) {
                    c.id = name;
                    specificity += 10000;
                } else {
                    c.type = name;
                    specificity += 1;
                }
            } else if (state != null) {
                if (state.equals("not")) {
                    c.not.add(parseCompound(m.group(4).trim(), whole));
                } else if (state.equals("nth-child")) {
                    nth(c, m.group(4).trim());
                    specificity += 100;
                } else {
                    c.states.add(state.equals("active") ? "pressed" : state);
                    specificity += 100;
                }
            }
        }
        if (end != token.length()) {
            throw new IllegalArgumentException("Not a selector: \"" + whole + "\"");
        }
        return c;
    }

    private static void nth(Compound c, String text) {
        if (text.equals("odd")) {
            c.nthStep = 2;
            c.nthOffset = 1;
        } else if (text.equals("even")) {
            c.nthStep = 2;
        } else if (text.contains("n")) {
            String[] parts = text.replace(" ", "").split("n", 2);
            c.nthStep = parts[0].isEmpty() ? 1 : Integer.parseInt(parts[0]);
            c.nthOffset = parts[1].isEmpty() ? 0 : Integer.parseInt(parts[1].replace("+", ""));
        } else {
            c.nthStep = 0;
            c.nthOffset = Integer.parseInt(text);
        }
    }

    /**
     * Returns how specific the selector is. The most specific rule wins.
     *
     * @return the weight of ids, then classes and states, then types
     */
    public int getSpecificity() {
        return specificity;
    }

    /**
     * Returns the type that an element needs, for finding rules quickly.
     *
     * @return the type name, or null for any type
     */
    String getSubjectType() {
        return compounds.get(compounds.size() - 1).type;
    }

    void collectStates(Set<String> own, Set<String> outer) {
        for (int i = 0; i < compounds.size(); i++) {
            Set<String> target = i == compounds.size() - 1 ? own : outer;
            compounds.get(i).collectStates(target);
            for (Compound c : compounds.get(i).not) {
                c.collectStates(target);
            }
        }
    }

    /**
     * Checks an element.
     *
     * @param element the element
     * @return true if the selector picks it
     */
    public boolean matches(Styleable element) {
        return matches(element, compounds.size() - 1);
    }

    private boolean matches(Styleable element, int index) {
        Compound compound = compounds.get(index);
        if (!compound.matches(element)) {
            return false;
        }
        if (index == 0) {
            return true;
        }
        for (Styleable p = element.getStyleParent(); p != null; p = p.getStyleParent()) {
            if (matches(p, index - 1)) {
                return true;
            }
            if (compound.directChild) {
                return false;
            }
        }
        return false;
    }
}
