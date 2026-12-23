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
package com.jme3.ui.font.outline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.ui.font.ReferenceFont;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Compares what is read from font files with Java's own text system.
 */
public class FontFileTest {

    private static ReferenceFont font;

    @BeforeAll
    static void loadFont() throws Exception {
        font = new ReferenceFont(ReferenceFont.INTER_REGULAR);
    }

    @Test
    void mapsCharactersToGlyphs() {
        for (int codePoint = 0x20; codePoint < 0x3000; codePoint++) {
            if (Character.isLetterOrDigit(codePoint)) {
                assertEquals(font.glyphIndex(codePoint), font.file.getGlyphIndex(codePoint),
                        "U+" + Integer.toHexString(codePoint));
            }
        }
        assertEquals(0, font.file.getGlyphIndex(0x10fffd));
        assertTrue(font.file.getGlyphIndex(0x1f130) > 0, "a character that needs cmap format 12");
    }

    @Test
    void readsAdvancesAndBounds() throws IOException {
        for (int glyph = 0; glyph < font.file.getNumGlyphs(); glyph += 7) {
            assertEquals(font.advance(glyph), font.file.getAdvance(glyph), 0.6, "advance of glyph " + glyph);
            GlyphOutline outline = font.file.getOutline(glyph);
            Rectangle2D expected = font.outline(glyph).getBounds2D();
            assertEquals(expected.isEmpty(), outline.isEmpty(), "glyph " + glyph);
            if (!outline.isEmpty()) {
                // Bounds of the points on the curves: Inter has points at all extremes.
                double[] edge = new double[6];
                double minX = Double.MAX_VALUE;
                double maxY = -Double.MAX_VALUE;
                for (int i = 0; i < outline.getNumEdges(); i++) {
                    outline.getEdge(i, edge);
                    minX = Math.min(minX, edge[0]);
                    maxY = Math.max(maxY, edge[1]);
                }
                assertEquals(expected.getMinX(), minX, 1.5, "left of glyph " + glyph);
                assertEquals(-expected.getMinY(), maxY, 1.5, "top of glyph " + glyph);
            }
        }
    }

    @Test
    void kernsLikeJava() {
        String text = "AVTLYWPFoaevytrf.,-\"1740\u0410\u0422\u0423\u0393\u043e\u0434\u0391\u03a4\u03a5\u03bf";
        int kerned = 0;
        for (char left : text.toCharArray()) {
            for (char right : text.toCharArray()) {
                boolean mixed = Character.isLetter(left) && Character.isLetter(right)
                        && Character.UnicodeScript.of(left) != Character.UnicodeScript.of(right);
                if (mixed) {
                    continue; // layout never sees such a pair as one run
                }
                double expected = font.kerning(left, right);
                if (Double.isNaN(expected)) {
                    continue;
                }
                String script = script(Character.isLetter(left) ? left : right);
                int actual = font.file.getKerning(font.file.getGlyphIndex(left),
                        font.file.getGlyphIndex(right), script);
                assertEquals(expected, actual, 0.6, "" + left + right);
                kerned += actual == 0 ? 0 : 1;
            }
        }
        assertTrue(kerned > 100, "only " + kerned + " pairs are kerned");
    }

    private static String script(char letter) {
        switch (Character.UnicodeScript.of(letter)) {
            case LATIN:
                return "latn";
            case CYRILLIC:
                return "cyrl";
            case GREEK:
                return "grek";
            default:
                return "DFLT";
        }
    }

    @Test
    void rejectsDamagedFiles() throws IOException {
        byte[] bytes = ReferenceFont.read(ReferenceFont.INTER_REGULAR);
        assertThrows(IOException.class, () -> new FontFile(new byte[0]));
        assertThrows(IOException.class, () -> new FontFile(Arrays.copyOf(bytes, 1000)));
        assertThrows(IOException.class, () -> new FontFile("this is not a font file".getBytes("US-ASCII")));
    }
}
