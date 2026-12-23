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
package com.jme3.ui.text;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.ui.UiContext;
import com.jme3.ui.font.UiFont;
import com.jme3.ui.font.UiFontKey;
import com.jme3.ui.style.Styles.TextAlign;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Tests how text is broken into lines, and where its carets are.
 */
public class TextLayoutTest {

    private static final float NO_LIMIT = Float.POSITIVE_INFINITY;
    /** The Hebrew word shalom, with four letters. */
    private static final String SHALOM = "\u05e9\u05dc\u05d5\u05dd";

    private static UiFont inter;
    private static UiFont dejaVu;

    /**
     * Loads the fonts.
     */
    @BeforeAll
    public static void loadFonts() {
        AssetManager assets = new DesktopAssetManager(true);
        UiContext.registerLoaders(assets);
        inter = assets.loadAsset(new UiFontKey("Interface/Fonts/Inter/Inter-Regular.ttf"));
        dejaVu = assets.loadAsset(new UiFontKey("Interface/Fonts/DejaVuSubset/DejaVuSubset.ttf"));
    }

    private static TextLayout wrapped(String text, float width) {
        return new TextLayout(text, inter, 20, 1, 0, width, true, false);
    }

    private static TextLayout single(String text, UiFont font) {
        return new TextLayout(text, font, 20, 1, 0, NO_LIMIT, false, false);
    }

    private static String line(TextLayout t, int line) {
        return t.getText().substring(t.getLineStart(line), t.getLineEnd(line));
    }

    private static float widthOf(String text) {
        return single(text, inter).getWidth();
    }

    @Test
    public void testBreaksAtSpacesAndLineFeeds() {
        TextLayout t = wrapped("one two three\n\nfour", widthOf("one two") + 1);
        assertEquals(4, t.getLineCount());
        assertEquals("one two", line(t, 0));
        assertEquals("three", line(t, 1));
        assertEquals("", line(t, 2));
        assertEquals("four", line(t, 3));
    }

    @Test
    public void testSpacesHangOverTheEdge() {
        float width = widthOf("one two");
        TextLayout t = wrapped("one two    three", width);
        assertEquals(2, t.getLineCount());
        assertEquals(width, t.getWidth(), 0.01f);
        assertEquals("three", t.getText().substring(t.getLineStart(1)));
    }

    @Test
    public void testLongWordsBreakAnywhereButNotInsideCharacters() {
        // Each letter is followed by an accent that has no combined form.
        String text = "x\u0308x\u0308x\u0308x\u0308x\u0308x\u0308";
        TextLayout t = wrapped(text, widthOf("xxx") + 0.5f);
        assertEquals(2, t.getLineCount());
        assertEquals(6, t.getLineStart(1));
    }

    @Test
    public void testNothingFits() {
        TextLayout t = wrapped("abc", 1);
        assertEquals(3, t.getLineCount());
        assertEquals(2, t.getLineStart(2));
    }

    @Test
    public void testLineFeedAtTheEndStartsALine() {
        TextLayout t = wrapped("a\n", 100);
        assertEquals(2, t.getLineCount());
        assertEquals(1, t.getCaretLine(2));
        assertEquals(0, t.getCaretX(2), 0);
        assertEquals(0, t.getCaretLine(1));
        assertEquals(1, new TextLayout("", inter, 20, 1, 0, 100, true, false).getLineCount());
    }

    @Test
    public void testEllipsis() {
        String text = "A name that is too long";
        TextLayout t = new TextLayout(text, inter, 20, 1, 0, 100, false, true);
        assertEquals(1, t.getLineCount());
        assertTrue(t.getWidth() <= 100);
        assertTrue(t.getWidth() > 80);
        assertEquals(inter.getGlyph(0x2026), t.getGlyph(t.getGlyphCount() - 1));
        assertEquals(t.getCaretX(text.length()), t.getCaretX(text.length() - 1), 0);
        float full = widthOf(text);
        assertEquals(full, new TextLayout(text, inter, 20, 1, 0, full, false, true).getWidth(), 0.01f);
    }

    @Test
    public void testLetterSpacing() {
        TextLayout t = new TextLayout("abc", inter, 20, 1, 0.1f, NO_LIMIT, false, false);
        assertEquals(widthOf("abc") + 2 * 2, t.getWidth(), 0.01f);
        assertEquals(single("abc", inter).getCaretX(2) + 4, t.getCaretX(2), 0.01f);
    }

    @Test
    public void testCaretsInsideLigaturesAndCharacters() {
        TextLayout t = single("ffi", dejaVu);
        assertEquals(1, t.getGlyphCount(), "The font joins these letters");
        assertEquals(t.getWidth() / 3, t.getCaretX(1), 0.01f);
        assertEquals(1, t.getIndexAt(t.getWidth() / 3 + 1, 5));
        String text = "a\ud83d\udc4d\ud83c\udffdx\u0308";
        int[] stops = {0, 1, 5, 7};
        int next = 0;
        for (int i = 0; i <= text.length(); i++) {
            boolean stop = next < stops.length && stops[next] == i;
            next += stop ? 1 : 0;
            assertEquals(stop, TextLayout.isCaretStop(text, i), "at " + i);
        }
    }

    @Test
    public void testRightToLeft() {
        TextLayout t = single(SHALOM, dejaVu);
        assertTrue(t.isRightToLeft(0));
        assertEquals(t.getWidth(), t.getCaretX(0), 0.01f);
        assertEquals(0, t.getCaretX(4), 0.01f);
        assertTrue(t.getCaretX(1) > t.getCaretX(2));
        assertEquals(4, t.getIndexAt(-5, 5));
        t.align(TextAlign.START, 200);
        assertEquals(200, t.getCaretX(0), 1);
        t.align(TextAlign.END, 200);
        assertEquals(t.getWidth(), t.getCaretX(0), 0.01f);
    }

    @Test
    public void testBothDirectionsInOneLine() {
        TextLayout t = single("ab " + SHALOM + " cd", dejaVu);
        assertFalse(t.isRightToLeft(0));
        float left = single("ab ", dejaVu).getWidth();
        float right = left + single(SHALOM, dejaVu).getWidth();
        assertArrayEquals(new float[]{left, right}, t.getRanges(0, 3, 7), 0.01f);
        // The first half of the word is on its right side.
        float[] ranges = t.getRanges(0, 0, 5);
        assertEquals(4, ranges.length);
        assertEquals(0, ranges[0], 0.01f);
        assertEquals(left, ranges[1], 0.01f);
        assertTrue(ranges[2] > left);
        assertEquals(right, ranges[3], 0.01f);
    }

    @Test
    public void testRightToLeftWrapsAndHangsToTheLeft() {
        TextLayout one = single(SHALOM, dejaVu);
        TextLayout t = new TextLayout(SHALOM + "  " + SHALOM, dejaVu, 20, 1, 0, one.getWidth() + 1, true, false);
        assertEquals(2, t.getLineCount());
        assertEquals(one.getWidth(), t.getWidth(), 0.01f);
        for (int g = 0; g < 4; g++) {
            assertEquals(one.getGlyphX(g), t.getGlyphX(g), 0.01f);
        }
    }

    @Test
    public void testVeryLongLine() {
        String text = "0123456789".repeat(10_000);
        assertEquals(text.length(), single(text, inter).getGlyphCount());
    }
}
