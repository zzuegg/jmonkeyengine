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

import com.jme3.texture.Texture2D;
import com.jme3.ui.font.msdf.DistanceField;
import com.jme3.ui.font.msdf.DistanceFieldGenerator;
import com.jme3.ui.font.outline.FontFile;
import com.jme3.util.IntMap;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A font that draws glyphs from its font file into the atlas when they are
 * first used.
 */
public final class ScalableFont implements UiFont {

    private static final Logger logger = Logger.getLogger(ScalableFont.class.getName());

    private final String name;
    private final FontFile file;
    private final float unitsPerEm;
    private final float emSize;
    private final float range;
    private final DistanceFieldGenerator generator;
    private final GlyphAtlas atlas;
    private final IntMap<Glyph> glyphsByCodePoint = new IntMap<>();
    private final IntMap<Glyph> glyphsByIndex = new IntMap<>();

    /**
     * Creates a font with an empty atlas.
     *
     * @param key the name of the font and the settings of its atlas
     * @param file the outlines and metrics
     */
    public ScalableFont(UiFontKey key, FontFile file) {
        this.name = key.getName();
        this.file = file;
        unitsPerEm = file.getUnitsPerEm();
        emSize = key.getAtlasEmSize();
        range = key.getDistanceRange();
        generator = new DistanceFieldGenerator(emSize, range);
        atlas = new GlyphAtlas(name, key.getPageSize());
    }

    @Override
    public Glyph getGlyph(int codePoint) {
        Glyph glyph = glyphsByCodePoint.get(codePoint);
        if (glyph == null) {
            int index = file.getGlyphIndex(codePoint);
            glyph = index == 0 && isIgnorable(codePoint) ? new Glyph(0, 0) : getGlyphByIndex(index);
            glyphsByCodePoint.put(codePoint, glyph);
        }
        return glyph;
    }

    /** Tells whether a character should take no space when the font does not know it. */
    private static boolean isIgnorable(int codePoint) {
        int type = Character.getType(codePoint);
        return type == Character.CONTROL || type == Character.FORMAT
                || codePoint >= 0xfe00 && codePoint <= 0xfe0f // variation selectors
                || codePoint >= 0xe0100 && codePoint <= 0xe01ef;
    }

    private Glyph getGlyphByIndex(int index) {
        Glyph glyph = glyphsByIndex.get(index);
        if (glyph == null) {
            glyph = createGlyph(index);
            glyphsByIndex.put(index, glyph);
        }
        return glyph;
    }

    private Glyph createGlyph(int index) {
        float advance = file.getAdvance(index) / unitsPerEm;
        DistanceField field = null;
        try {
            field = generator.generate(file.getOutline(index), unitsPerEm);
        } catch (IOException ex) {
            logger.log(Level.WARNING, "Cannot draw glyph " + index + " of " + name, ex);
        }
        return field == null ? new Glyph(index, advance) : atlas.add(index, advance, field, emSize);
    }

    @Override
    public float getKerning(int leftCodePoint, int rightCodePoint) {
        int left = file.getGlyphIndex(leftCodePoint);
        int right = file.getGlyphIndex(rightCodePoint);
        if (left == 0 || right == 0) {
            return 0;
        }
        return file.getKerning(left, right, scriptOf(leftCodePoint, rightCodePoint)) / unitsPerEm;
    }

    /** Punctuation and spaces belong to the script of the letter next to them. */
    private static String scriptOf(int leftCodePoint, int rightCodePoint) {
        Character.UnicodeScript script = Character.UnicodeScript.of(leftCodePoint);
        if (script == Character.UnicodeScript.COMMON || script == Character.UnicodeScript.INHERITED) {
            script = Character.UnicodeScript.of(rightCodePoint);
        }
        switch (script) {
            case LATIN:
                return "latn";
            case GREEK:
                return "grek";
            case CYRILLIC:
                return "cyrl";
            case ARMENIAN:
                return "armn";
            case GEORGIAN:
                return "geor";
            case HEBREW:
                return "hebr";
            case ARABIC:
                return "arab";
            case THAI:
                return "thai";
            case HANGUL:
                return "hang";
            case HAN:
                return "hani";
            case HIRAGANA:
            case KATAKANA:
                return "kana";
            default:
                return "DFLT";
        }
    }

    @Override
    public float getAscent() {
        return file.getAscent() / unitsPerEm;
    }

    @Override
    public float getDescent() {
        return file.getDescent() / unitsPerEm;
    }

    @Override
    public float getLineHeight() {
        return (file.getAscent() + file.getDescent() + file.getLineGap()) / unitsPerEm;
    }

    @Override
    public float getDistanceRange() {
        return range;
    }

    @Override
    public float getAtlasEmSize() {
        return emSize;
    }

    @Override
    public Texture2D getPage(int page) {
        return atlas.getTexture(page);
    }

    @Override
    public String toString() {
        return "ScalableFont[" + name + "]";
    }
}
