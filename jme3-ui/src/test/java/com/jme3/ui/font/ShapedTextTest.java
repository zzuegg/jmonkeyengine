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
package com.jme3.ui.font;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.font.GlyphVector;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests the layout of glyphs in a line. Lines with one direction are compared
 * with Java's own text system.
 */
public class ShapedTextTest {

    private static final String SHALOM = "\u05e9\u05dc\u05d5\u05dd";

    private static ReferenceFont inter;
    private static ReferenceFont dejaVu;
    private static UiFont interFont;
    private static UiFont dejaVuFont;

    @BeforeAll
    static void loadFonts() throws Exception {
        inter = new ReferenceFont(ReferenceFont.INTER_REGULAR);
        dejaVu = new ReferenceFont(ReferenceFont.DEJAVU);
        interFont = new ScalableFont(new UiFontKey("inter"), inter.file);
        dejaVuFont = new ScalableFont(new UiFontKey("dejavu"), dejaVu.file);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "AVATAR Type, Wave",
        "10:30 (A) H-H -> =>", // Inter replaces signs depending on their neighbors
        "a\u0301 e\u0323\u0302 Se\u0301bastien", // marks that become one character with their letter
        "x\u0308\u0304 q\u0307\u0323 A\u0302\u0301 j\u030c", // marks that do not
        "\u0410\u0301\u0422\u0423 \u0433\u043e\u0434",
    })
    void shapesLikeJava(String text) {
        compare(inter, interFont, text, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "office waffle",
        "x\u0308\u0304 A\u0302\u0301",
        "\u03b1\u0301\u03a4\u03bf",
    })
    void shapesOtherFontsLikeJava(String text) {
        compare(dejaVu, dejaVuFont, text, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "\u0627\u0644\u0633\u0644\u0627\u0645 \u0639\u0644\u064a\u0643\u0645", // joined letters
        "\u0644\u0627 \u0644\u0623 \u0641\u0644\u0627", // ligatures
        "\u0645\u064f\u062d\u064e\u0645\u0651\u064e\u062f\u064c", // marks on joined letters
        "\u0644\u064e\u0627\u0650 \u0644\u0651\u064e\u0627", // marks on ligatures
        "\u0628\u0640\u0640\u0628 \u0645\u06cc\u200c\u062e\u0648\u0627\u0647\u0645 \u0628\u200d",
        SHALOM,
        "\u05d1\u05b0\u05bc\u05e8\u05b5\u05d0\u05e9\u05b4\u05c1\u05d9\u05ea",
    })
    void shapesRightToLeftLikeJava(String text) {
        compare(dejaVu, dejaVuFont, text, true);
    }

    /** Compares all visible glyphs, no matter in which order marks and letters come. */
    private static void compare(ReferenceFont reference, UiFont font, String text, boolean rightToLeft) {
        int space = reference.file.getGlyphIndex(' ');
        List<String> expected = new ArrayList<>();
        GlyphVector vector = reference.layout(text, rightToLeft);
        for (int i = 0; i < vector.getNumGlyphs(); i++) {
            int glyph = vector.getGlyphCode(i);
            boolean joiner = glyph >= 0xfffe || glyph == reference.file.getGlyphIndex(0x200c)
                    || glyph == reference.file.getGlyphIndex(0x200d);
            if (glyph != space && (glyph == 0 || !joiner)) {
                expected.add(describe(glyph, vector.getGlyphPosition(i).getX(), -vector.getGlyphPosition(i).getY()));
            }
        }
        List<String> actual = new ArrayList<>();
        ShapedText shaped = font.shape(text, 0, text.length());
        double unitsPerEm = reference.file.getUnitsPerEm();
        float end = 0;
        for (int i = 0; i < shaped.getGlyphCount(); i++) {
            Glyph glyph = shaped.getGlyph(i);
            if (glyph.isVisible()) {
                actual.add(describe(glyph.getIndex(), shaped.getX(i) * unitsPerEm, shaped.getY(i) * unitsPerEm));
            }
            assertEquals(rightToLeft, shaped.isRightToLeft(i));
            end += shaped.getAdvance(i);
        }
        Collections.sort(expected);
        Collections.sort(actual);
        assertEquals(expected, actual);
        assertEquals(shaped.getWidth(), end, 1e-5f);
        checkChars(shaped, text.length());
    }

    /** Two texts are the same if no glyph is more than a few units away. */
    private static String describe(int glyph, double x, double y) {
        return glyph + " at " + Math.round(x / 4) + ", " + Math.round(y / 4);
    }

    private static void checkChars(ShapedText shaped, int length) {
        boolean[] found = new boolean[length];
        for (int i = 0; i < shaped.getGlyphCount(); i++) {
            assertTrue(shaped.getCharCount(i) > 0);
            for (int j = 0; j < shaped.getCharCount(i); j++) {
                found[shaped.getCharIndex(i) + j] = true;
            }
        }
        for (int i = 0; i < length; i++) {
            assertTrue(found[i], "char " + i + " has no glyph");
        }
    }

    @Test
    void ordersMixedDirections() {
        // The number and the brackets belong to the Hebrew words around them.
        String text = "ab " + SHALOM + " 12 (" + SHALOM + ") cd";
        assertEquals("ab )MOLS( 12 MOLS cd", seen(text, 0, text.length()));
        // The same words in a Hebrew sentence start on the right.
        text = SHALOM + " ab (cd) 12";
        assertEquals("ab (cd) 12 MOLS", seen(text, 0, text.length()));
        assertTrue(dejaVuFont.shape(text, 0, text.length()).isRightToLeft());
        // Brackets turn around with the direction.
        ShapedText shaped = dejaVuFont.shape("(" + SHALOM + ")", 0, 6);
        assertEquals(dejaVu.file.getGlyphIndex('('), shaped.getGlyph(0).getIndex());
        assertEquals(5, shaped.getCharIndex(0));
    }

    @Test
    void takesTheDirectionFromTheParagraph() {
        String text = "abc\n" + SHALOM + " ab cd ef";
        assertFalse(dejaVuFont.shape(text, 0, 3).isRightToLeft());
        assertTrue(dejaVuFont.shape(text, 4, 8).isRightToLeft());
        ShapedText second = dejaVuFont.shape(text, 9, text.length());
        assertTrue(second.isRightToLeft(), "a line within a Hebrew paragraph");
        assertFalse(second.isRightToLeft(0), "but its letters run from left to right");
        assertEquals(0, second.getCharIndex(0), "indexes count from the start of the line");
    }

    /** Returns the chars in the order in which they are seen, with Hebrew letters as S, L, O and M. */
    private static String seen(String text, int start, int end) {
        ShapedText shaped = dejaVuFont.shape(text, start, end);
        StringBuilder seen = new StringBuilder();
        float x = -1;
        for (int i = 0; i < shaped.getGlyphCount(); i++) {
            assertTrue(shaped.getX(i) > x);
            x = shaped.getX(i);
            char c = text.charAt(start + shaped.getCharIndex(i));
            int letter = SHALOM.indexOf(c);
            seen.append(letter < 0 ? c : "SLOM".charAt(letter));
        }
        return seen.toString();
    }

    @Test
    void tellsWhichCharsAGlyphStandsFor() {
        // Lam and alef form one glyph, on which two marks sit.
        String text = "\u0628\u0644\u064e\u0627\u0650";
        ShapedText shaped = dejaVuFont.shape(text, 0, text.length());
        assertEquals(4, shaped.getGlyphCount());
        for (int i = 0; i < 3; i++) {
            assertEquals(1, shaped.getCharIndex(i));
            assertEquals(4, shaped.getCharCount(i));
        }
        assertEquals(0, shaped.getCharIndex(3));
        assertEquals(1, shaped.getCharCount(3));
    }

    @Test
    void leavesOutOptionalLigatures() {
        String text = "office";
        assertTrue(dejaVuFont.shape(text, 0, 6).getGlyphCount() < 6);
        ShapedText apart = dejaVuFont.shape(text, 0, 6, false);
        assertEquals(6, apart.getGlyphCount());
        for (int i = 0; i < 6; i++) {
            assertEquals(dejaVu.file.getGlyphIndex(text.charAt(i)), apart.getGlyph(i).getIndex());
        }
        // Arabic needs its ligature of lam and alef, and its joined letters.
        String arabic = "\u0628\u0644\u0627 \u0628\u0628";
        ShapedText expected = dejaVuFont.shape(arabic, 0, arabic.length());
        ShapedText actual = dejaVuFont.shape(arabic, 0, arabic.length(), false);
        assertEquals(arabic.length() - 1, actual.getGlyphCount());
        for (int i = 0; i < actual.getGlyphCount(); i++) {
            assertEquals(expected.getGlyph(i).getIndex(), actual.getGlyph(i).getIndex());
        }
    }

    @Test
    void mixesFonts() {
        UiFont font = new ScalableFont(new UiFontKey("mixed"), inter.file, dejaVu.file);
        String text = "To " + SHALOM + " T.";
        ShapedText shaped = font.shape(text, 0, text.length());
        assertEquals(text.length(), shaped.getGlyphCount());
        assertEquals(inter.file.getGlyphIndex('T'), shaped.getGlyph(0).getIndex());
        assertEquals(dejaVu.file.getGlyphIndex(SHALOM.charAt(3)), shaped.getGlyph(3).getIndex());
        float expected = interFont.shape("To ", 0, 3).getWidth() + dejaVuFont.shape(SHALOM, 0, 4).getWidth()
                + interFont.shape(" T.", 0, 3).getWidth();
        assertEquals(expected, shaped.getWidth(), 1e-5f);
    }

    @Test
    void handlesSpecialCharacters() {
        assertEquals(0, interFont.shape("", 0, 0).getGlyphCount());
        float space = interFont.getGlyph(' ').getAdvance();
        ShapedText shaped = interFont.shape("\t\n\ud83d", 0, 3);
        assertEquals(4 * space, shaped.getAdvance(0), 1e-5f);
        assertEquals(0, shaped.getAdvance(1));
        assertEquals(3, shaped.getGlyphCount(), "half a character is shown as missing");
        assertTrue(shaped.getGlyph(2).isVisible());
        assertEquals(1, interFont.shape("\u0301", 0, 1).getGlyphCount(), "a mark without a letter");
    }

    @Test
    void remembersTexts() {
        ShapedText shaped = interFont.shape("some text", 0, 9);
        assertSame(shaped, interFont.shape(new StringBuilder("in some text here"), 3, 12));
    }
}
