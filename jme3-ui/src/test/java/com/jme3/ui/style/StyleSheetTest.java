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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.ColorRGBA;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Tests parsing, matching and the cascade of style sheets.
 */
public class StyleSheetTest {

    private static final class Fake implements Styleable {
        private final String type;
        private final Fake parent;
        private final Set<String> names = new HashSet<>();
        private final List<Fake> children = new ArrayList<>();
        private String id;

        Fake(String type, Fake parent, String... names) {
            this.type = type;
            this.parent = parent;
            this.names.addAll(Arrays.asList(names));
            if (parent != null) {
                parent.children.add(this);
            }
        }

        @Override
        public boolean isStyleType(String t) {
            return t.equals(type);
        }

        @Override
        public String getStyleId() {
            return id;
        }

        @Override
        public boolean hasStyleClass(String c) {
            return names.contains(c);
        }

        @Override
        public boolean hasState(String s) {
            return names.contains(":" + s);
        }

        @Override
        public Styleable getStyleParent() {
            return parent;
        }

        @Override
        public int getStyleIndex() {
            return parent == null ? 0 : parent.children.indexOf(this);
        }

        @Override
        public int getStyleSiblingCount() {
            return parent == null ? 1 : parent.children.size();
        }
    }

    private static ComputedStyle resolve(StyleResolver r, Fake e, InlineStyle inline, ComputedStyle parent) {
        return r.resolve(e, Collections.singletonList(e.type), inline, parent, parent, 1000, 500);
    }

    private static StyleResolver resolver(String... sheets) {
        List<StyleSheet> list = new ArrayList<>();
        for (String s : sheets) {
            list.add(StyleSheet.parse(s));
        }
        return new StyleResolver(list);
    }

    @Test
    public void testSelectors() {
        Fake window = new Fake("window", null, "dark");
        Fake row = new Fake("row", window);
        Fake first = new Fake("button", row, "primary", ":hover");
        Fake second = new Fake("button", row);
        second.id = "ok";

        assertTrue(Selector.parse("window button").matches(first));
        assertFalse(Selector.parse("window > button").matches(first));
        assertTrue(Selector.parse("window.dark > row > button.primary:hover").matches(first));
        assertFalse(Selector.parse("button:hover").matches(second));
        assertTrue(Selector.parse("#ok").matches(second));
        assertTrue(Selector.parse("button:not(.primary)").matches(second));
        assertFalse(Selector.parse("button:not(.primary)").matches(first));
        assertTrue(Selector.parse("button:first-child").matches(first));
        assertTrue(Selector.parse("*:last-child").matches(second));
        assertTrue(Selector.parse("button:nth-child(even)").matches(second));
        assertTrue(Selector.parse("button:nth-child(2n+1)").matches(first));
        assertFalse(Selector.parse("button:nth-child(2n+1)").matches(second));
        assertThrows(IllegalArgumentException.class, () -> Selector.parse("button >"));
        assertThrows(IllegalArgumentException.class, () -> Selector.parse("but$ton"));
    }

    @Test
    public void testCascadeAndInheritance() {
        StyleResolver r = resolver("window { color: #ff0000; font-size: 20px; padding: 4px 8px }",
                "button { width: 2em; height: 50vh; background: #000 } .primary { background: #0000ff }"
                + "button { background: #00ff00 }");
        Fake window = new Fake("window", null);
        Fake button = new Fake("button", window, "primary");
        ComputedStyle w = resolve(r, window, null, null);
        ComputedStyle b = resolve(r, button, null, w);

        assertEquals(Length.px(4), w.get(Styles.PADDING_BOTTOM));
        assertEquals(Length.px(8), w.get(Styles.PADDING_LEFT));
        assertEquals(ColorRGBA.Red, b.get(Styles.COLOR));
        assertEquals(Length.ZERO, b.get(Styles.PADDING_LEFT));
        assertEquals(Length.px(40), b.get(Styles.WIDTH));
        assertEquals(Length.px(250), b.get(Styles.HEIGHT));
        assertEquals(ColorRGBA.Blue, b.get(Styles.BACKGROUND).getStart());

        InlineStyle inline = new InlineStyle();
        inline.set("background: #fff; width: 10%");
        ComputedStyle c = resolve(r, button, inline, w);
        assertEquals(ColorRGBA.White, c.get(Styles.BACKGROUND).getStart());
        assertEquals(Length.percent(10), c.get(Styles.WIDTH));
    }

    @Test
    public void testVariablesAndNesting() {
        StyleResolver r = resolver("window { --accent: #00f; --space: 6px;\n /* { */ button { color: var(--accent);"
                + " padding: var(--space) var(--missing, 3px); &:hover { --accent: #0f0; } } }");
        Fake window = new Fake("window", null);
        ComputedStyle w = resolve(r, window, null, null);
        ComputedStyle plain = resolve(r, new Fake("button", window), null, w);
        ComputedStyle hover = resolve(r, new Fake("button", window, ":hover"), null, w);
        assertEquals(ColorRGBA.Blue, plain.get(Styles.COLOR));
        assertEquals(Length.px(6), plain.get(Styles.PADDING_TOP));
        assertEquals(Length.px(3), plain.get(Styles.PADDING_LEFT));
        assertEquals(ColorRGBA.Green, hover.get(Styles.COLOR));
    }

    @Test
    public void testErrorsNameTheLine() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> StyleSheet.parse("button {\n  color: #fff;\n  colour: #000;\n}"));
        assertTrue(e.getMessage().startsWith("Line 3:"), e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> StyleSheet.parse("button { color: #fff"));
    }

    @Test
    public void testTransition() {
        StyleResolver r = resolver("button { opacity: 0; transition: opacity 1s linear }"
                + " button:hover { opacity: 1; width: 5px }");
        ComputedStyle before = resolve(r, new Fake("button", null), null, null);
        ComputedStyle after = resolve(r, new Fake("button", null, ":hover"), null, null);
        assertEquals(StyleProperty.Effect.LAYOUT, after.startFrom(before, true));
        assertEquals(0f, after.get(Styles.OPACITY));
        assertEquals(StyleProperty.Effect.PAINT, after.animate(0.25f));
        assertEquals(0.25f, after.get(Styles.OPACITY), 1e-6f);

        // Resolving again with the same goal must not restart the transition.
        ComputedStyle again = resolve(r, new Fake("button", null, ":hover"), null, null);
        again.startFrom(after, true);
        again.animate(0.25f);
        assertEquals(0.5f, again.get(Styles.OPACITY), 1e-6f);

        // Going back starts from the current value.
        ComputedStyle back = resolve(r, new Fake("button", null), null, null);
        back.startFrom(again, true);
        assertEquals(0.5f, back.get(Styles.OPACITY), 1e-6f);
        back.animate(2);
        assertEquals(0f, back.get(Styles.OPACITY));
        assertFalse(back.isAnimating());
    }

    @Test
    public void testValues() {
        assertEquals(new ColorRGBA(1, 0, 0, 0.5f), Values.color("rgba(255, 0, 0, 0.5)"));
        assertEquals(new ColorRGBA(0, 1, 0, 1), Values.color("hsl(120deg 100% 50%)"));
        List<Shadow> shadows = Values.shadows("0 4px 12px 2px rgba(0, 0, 0, 0.5), inset 0 -1px #fff");
        assertEquals(2, shadows.size());
        assertEquals(2f, shadows.get(0).getSpread());
        assertTrue(shadows.get(1).isInset());
        assertEquals(-1f, shadows.get(1).getY());
        Paint p = Values.paint("linear-gradient(90deg, #000, rgba(255, 255, 255, 1))");
        assertEquals(Paint.Kind.LINEAR, p.getKind());
        assertEquals(90f, p.getAngle());
        assertEquals(4, TrackSize.parseList("repeat(2, 1fr auto)").size());
    }
}
