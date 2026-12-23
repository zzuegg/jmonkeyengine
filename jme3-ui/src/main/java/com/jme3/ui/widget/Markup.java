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
package com.jme3.ui.widget;

import com.jme3.ui.UiElement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the tags of a {@link RichText}.
 */
final class Markup {

    private static final Pattern TAG = Pattern.compile("<(/?)([A-Za-z][\\w-]*)((?:[^<>\"'/]++|\"[^\"]*+\"|'[^']*+'|/(?!>))*+)(/?)>");
    private static final Pattern ATTRIBUTE = Pattern.compile("([\\w-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"']+))\\s*");
    private static final Map<String, Function<Function<String, String>, UiElement>> MAKERS = new ConcurrentHashMap<>();

    static {
        define("icon", a -> new Icon(need(a, "name")));
        define("key", a -> new UiElement("key-cap").add(new Label(need(a, "name"))));
        define("br", a -> new Span("\n"));
    }

    private final String text;
    private final List<UiElement> parts = new ArrayList<>();
    private final Deque<Span> open = new ArrayDeque<>();
    private final Deque<String> names = new ArrayDeque<>();

    Markup(String text) {
        this.text = text;
    }

    static void define(String tag, Function<Function<String, String>, UiElement> maker) {
        MAKERS.put(tag, maker);
    }

    private static String need(Function<String, String> attributes, String name) {
        String value = attributes.apply(name);
        value = value == null ? attributes.apply("") : value;
        if (value == null) {
            throw new IllegalArgumentException("The " + name + " is missing");
        }
        return value;
    }

    List<UiElement> parse() {
        Matcher tag = TAG.matcher(text);
        int at = 0;
        while (at < text.length()) {
            int next = text.indexOf('<', at);
            addText(text.substring(at, next < 0 ? text.length() : next));
            if (next < 0) {
                break;
            }
            if (!tag.region(next, text.length()).lookingAt()) {
                throw wrong(next, "This is not a tag. Write &lt; for the sign itself");
            }
            try {
                tag(tag.group(2), tag.group(3), !tag.group(1).isEmpty(), !tag.group(4).isEmpty());
            } catch (IllegalArgumentException ex) {
                throw wrong(next, ex.getMessage());
            }
            at = tag.end();
        }
        if (!open.isEmpty()) {
            throw wrong(text.length(), "<" + names.peek() + "> is not closed");
        }
        return parts;
    }

    private IllegalArgumentException wrong(int at, String message) {
        String near = text.substring(Math.max(0, at - 20), Math.min(text.length(), at + 20));
        return new IllegalArgumentException(message + ", near \"" + near + "\"");
    }

    private void tag(String name, String attributes, boolean closing, boolean alone) {
        if (closing) {
            if (!name.equals(names.peek())) {
                throw new IllegalArgumentException("</" + name + "> closes " + (names.isEmpty() ? "nothing"
                        : "<" + names.peek() + ">"));
            }
            names.pop();
            open.pop();
            return;
        }
        Function<Function<String, String>, UiElement> maker = MAKERS.get(name);
        // A link needs a text, so in <a href=http://a.b/> the slash belongs to the address.
        boolean slash = alone && maker == null && attributes.matches("(?s).*[^\\s\"']") && attributes.contains("=");
        Map<String, String> values = read((slash ? attributes + "/" : attributes).trim());
        if (maker != null) {
            append(maker.apply(values::get));
            return;
        }
        Span span = make(name, values);
        append(span);
        if (!alone || slash) {
            names.push(name);
            open.push(span);
        }
    }

    private static Span make(String name, Map<String, String> values) {
        Span span = name.equals("a") ? new Link(need(values::get, "href"), "") : new Span();
        if (name.equals("color")) {
            span.css("color: " + need(values::get, "value"));
        } else if (name.equals("size")) {
            String size = need(values::get, "value");
            span.css("font-size: " + size + (size.matches("[\\d.]+") ? "px" : ""));
        } else if (!name.equals("a") && !name.equals("span")) {
            span.addClass(name);
        }
        if (values.get("class") != null) {
            span.addClass(values.get("class").trim().split("\\s+"));
        }
        return span;
    }

    private static Map<String, String> read(String attributes) {
        Map<String, String> values = new HashMap<>();
        Matcher m = ATTRIBUTE.matcher(attributes);
        int at = 0;
        while (at < attributes.length()) {
            if (!m.region(at, attributes.length()).lookingAt()) {
                throw new IllegalArgumentException("\"" + attributes + "\" is not right");
            }
            values.put(m.group(1), decode(m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4)));
            at = m.end();
        }
        return values;
    }

    private void append(UiElement e) {
        if (open.isEmpty()) {
            parts.add(e);
        } else {
            open.peek().add(e);
        }
    }

    private void addText(String raw) {
        if (!raw.isEmpty()) {
            append(new Span(decode(raw)));
        }
    }

    private static String decode(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
                .replace("&nbsp;", "\u00a0").replace("&amp;", "&");
    }
}
