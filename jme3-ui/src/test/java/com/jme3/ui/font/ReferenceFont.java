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

import com.jme3.ui.font.outline.FontFile;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.TextAttribute;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/**
 * The same font read twice: by this module, and by Java's own text system,
 * which the tests compare with.
 */
public final class ReferenceFont {

    public static final String INTER_REGULAR = "/Interface/Fonts/Inter/Inter-Regular.ttf";
    public static final String INTER_BOLD = "/Interface/Fonts/Inter/Inter-Bold.ttf";

    /** A few letters of Inter with CFF outlines, which the full font does not have. */
    public static final String INTER_CFF = "/Interface/Fonts/InterSubset/InterSubset.otf";

    /** Latin, Greek, Hebrew and Arabic letters with marks and ligatures. */
    public static final String DEJAVU = "/Interface/Fonts/DejaVuSubset/DejaVuSubset.ttf";

    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);

    public final FontFile file;
    private final Font java;
    private final Font kerned;

    public ReferenceFont(String resource) throws IOException, FontFormatException {
        byte[] bytes = read(resource);
        file = new FontFile(bytes);
        // One point is one font unit, so that nothing gets scaled.
        java = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(bytes))
                .deriveFont((float) file.getUnitsPerEm());
        kerned = java.deriveFont(Map.of(TextAttribute.KERNING, TextAttribute.KERNING_ON,
                TextAttribute.LIGATURES, TextAttribute.LIGATURES_ON));
    }

    public static byte[] read(String resource) throws IOException {
        try (InputStream in = ReferenceFont.class.getResourceAsStream(resource)) {
            return in.readAllBytes();
        }
    }

    public int glyphIndex(int codePoint) {
        return java.createGlyphVector(CONTEXT, Character.toChars(codePoint)).getGlyphCode(0);
    }

    public double advance(int glyph) {
        return java.createGlyphVector(CONTEXT, new int[] {glyph}).getGlyphMetrics(0).getAdvanceX();
    }

    /** Returns the outline in font units, with y pointing down. */
    public Shape outline(int glyph) {
        return java.createGlyphVector(CONTEXT, new int[] {glyph}).getOutline();
    }

    /**
     * Returns the space that Java's layout adds between two characters, or NaN
     * if it replaces one of them, as Inter does for a hyphen next to capitals.
     */
    public double kerning(char left, char right) {
        char[] text = {left, right};
        GlyphVector vector = kerned.layoutGlyphVector(CONTEXT, text, 0, 2, Font.LAYOUT_LEFT_TO_RIGHT);
        if (vector.getNumGlyphs() != 2 || vector.getGlyphCode(0) != glyphIndex(left)
                || vector.getGlyphCode(1) != glyphIndex(right)) {
            return Double.NaN;
        }
        return vector.getGlyphPosition(1).getX() - advance(vector.getGlyphCode(0));
    }

    /** Lets Java place the glyphs of a text that has only one direction. */
    public GlyphVector layout(String text, boolean rightToLeft) {
        return kerned.layoutGlyphVector(CONTEXT, text.toCharArray(), 0, text.length(),
                rightToLeft ? Font.LAYOUT_RIGHT_TO_LEFT : Font.LAYOUT_LEFT_TO_RIGHT);
    }
}
