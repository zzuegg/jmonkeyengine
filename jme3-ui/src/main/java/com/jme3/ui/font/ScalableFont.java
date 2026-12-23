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
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A font that draws glyphs from its font file into the atlas when they are
 * first used.
 */
public final class ScalableFont implements UiFont {

    private static final Logger logger = Logger.getLogger(ScalableFont.class.getName());

    private final String name;
    /** The main font, then its fallbacks. */
    private final FontFile[] files;
    private final float emSize;
    private final float range;
    private final boolean background;
    private final DistanceFieldGenerator generator;
    private final GlyphAtlas atlas;
    private final IntMap<Glyph> glyphsByCodePoint = new IntMap<>();
    private final IntMap<Glyph> glyphsById = new IntMap<>();
    private final List<AtlasFile.Entry> entries = new ArrayList<>();
    private final Queue<Picture> finished = new ConcurrentLinkedQueue<>();
    /** The number of pictures that are not in the atlas yet. */
    private int unfinished;

    /**
     * Creates a font with an empty atlas.
     *
     * @param key the name of the font and the settings of its atlas
     * @param file the outlines and metrics
     * @param fallbacks the fonts that provide missing characters
     */
    public ScalableFont(UiFontKey key, FontFile file, FontFile... fallbacks) {
        this.name = key.getName();
        files = new FontFile[fallbacks.length + 1];
        files[0] = file;
        System.arraycopy(fallbacks, 0, files, 1, fallbacks.length);
        emSize = key.getAtlasEmSize();
        range = key.getDistanceRange();
        background = key.isBackgroundLoading();
        generator = new DistanceFieldGenerator(emSize, range);
        atlas = new GlyphAtlas(name, key.getPageSize());
    }

    /**
     * Returns the file that this font was made from.
     *
     * @return the outlines and metrics
     */
    public FontFile getFile() {
        return files[0];
    }

    @Override
    public Glyph getGlyph(int codePoint) {
        return getGlyph(codePoint, background);
    }

    private Glyph getGlyph(int codePoint, boolean later) {
        Glyph glyph = glyphsByCodePoint.get(codePoint);
        if (glyph == null) {
            int id = findGlyph(codePoint);
            glyph = id == 0 && isIgnorable(codePoint) ? new Glyph(0, 0) : getGlyphById(id, later);
            glyphsByCodePoint.put(codePoint, glyph);
        }
        return glyph;
    }

    /**
     * Finds the first font that has a character.
     *
     * @return the number of the font in the upper and the glyph index in the
     *     lower 16 bits, or 0 if no font has it
     */
    private int findGlyph(int codePoint) {
        for (int i = 0; i < files.length; i++) {
            int index = files[i].getGlyphIndex(codePoint);
            if (index != 0) {
                return i << 16 | index;
            }
        }
        return 0;
    }

    /** Tells whether a character should take no space when the font does not know it. */
    private static boolean isIgnorable(int codePoint) {
        int type = Character.getType(codePoint);
        return type == Character.CONTROL || type == Character.FORMAT
                || codePoint >= 0xfe00 && codePoint <= 0xfe0f // variation selectors
                || codePoint >= 0xe0100 && codePoint <= 0xe01ef;
    }

    private Glyph getGlyphById(int id, boolean later) {
        Glyph glyph = glyphsById.get(id);
        if (glyph == null) {
            glyph = createGlyph(id, later);
            glyphsById.put(id, glyph);
        }
        return glyph;
    }

    private Glyph createGlyph(int id, boolean later) {
        FontFile file = files[id >>> 16];
        int index = id & 0xffff;
        float unitsPerEm = file.getUnitsPerEm();
        float advance = file.getAdvance(index) / unitsPerEm;
        DistanceField field = null;
        try {
            field = generator.measure(file.getOutline(index), unitsPerEm);
        } catch (IOException ex) {
            logger.log(Level.WARNING, "Cannot draw glyph " + index + " of " + name, ex);
        }
        if (field == null) {
            return new Glyph(index, advance);
        }
        GlyphAtlas.Place place = atlas.reserve(field.getWidth(), field.getHeight());
        Picture picture = new Picture(id, place, field);
        unfinished++;
        if (later) {
            GlyphThreads.execute(() -> drawLater(picture));
        } else {
            field.draw();
            finish(picture);
        }
        entries.add(new AtlasFile.Entry(id, field.getLeft(), field.getBottom(), place));
        return place.createGlyph(index, advance, field.getLeft(), field.getBottom(), emSize);
    }

    private void drawLater(Picture picture) {
        try {
            picture.field.draw();
        } catch (RuntimeException ex) {
            logger.log(Level.WARNING, "Cannot draw glyph " + (picture.id & 0xffff) + " of " + name, ex);
        } finally {
            finished.add(picture);
        }
    }

    private void finish(Picture picture) {
        atlas.draw(picture.place, picture.field.getPixels());
        unfinished--;
    }

    @Override
    public void update() {
        if (unfinished > 0) {
            Picture picture = finished.poll();
            while (picture != null) {
                finish(picture);
                picture = finished.poll();
            }
        }
    }

    /**
     * Creates the glyphs of a text, using several threads, and waits until they
     * are done. Call this from a loading screen with the characters that will be
     * needed, so that they do not have to be drawn while the application runs.
     *
     * @param text the characters, in any order
     */
    public void preload(CharSequence text) {
        text.codePoints().forEach(codePoint -> getGlyph(codePoint, true));
        finishAll();
    }

    private void finishAll() {
        update();
        while (unfinished > 0) {
            GlyphThreads.pause();
            update();
        }
    }

    /**
     * Writes the glyphs that have been used so far. Applications can keep the file
     * as an asset or in their storage folder, and load it with
     * {@link UiFontKey#setAtlasName(String)}.
     *
     * @param out where to write; it stays open
     * @throws IOException if writing fails
     */
    public void saveAtlas(OutputStream out) throws IOException {
        finishAll();
        AtlasFile.write(out, emSize, range, files, entries, atlas);
    }

    /**
     * Adds the glyphs of a saved atlas.
     *
     * @param in where to read from; it stays open
     * @throws IOException if reading fails, or if the file is not an atlas with
     *     the settings of this font
     */
    public void loadAtlas(InputStream in) throws IOException {
        AtlasFile.read(in, emSize, range, files, (id, left, bottom, width, height, pixels) -> {
            if (glyphsById.containsKey(id)) {
                return;
            }
            FontFile file = files[id >>> 16];
            int index = id & 0xffff;
            GlyphAtlas.Place place = atlas.reserve(width, height);
            atlas.draw(place, pixels);
            entries.add(new AtlasFile.Entry(id, left, bottom, place));
            float advance = file.getAdvance(index) / (float) file.getUnitsPerEm();
            glyphsById.put(id, place.createGlyph(index, advance, left, bottom, emSize));
        });
    }

    @Override
    public float getKerning(int leftCodePoint, int rightCodePoint) {
        int left = findGlyph(leftCodePoint);
        int right = findGlyph(rightCodePoint);
        if (left == 0 || right == 0 || left >>> 16 != right >>> 16) {
            return 0;
        }
        FontFile file = files[left >>> 16];
        return file.getKerning(left & 0xffff, right & 0xffff, scriptOf(leftCodePoint, rightCodePoint))
                / (float) file.getUnitsPerEm();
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
        return files[0].getAscent() / (float) files[0].getUnitsPerEm();
    }

    @Override
    public float getDescent() {
        return files[0].getDescent() / (float) files[0].getUnitsPerEm();
    }

    @Override
    public float getLineHeight() {
        FontFile file = files[0];
        return (file.getAscent() + file.getDescent() + file.getLineGap()) / (float) file.getUnitsPerEm();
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

    /** A picture on its way into the atlas. */
    private static final class Picture {

        private final int id;
        private final GlyphAtlas.Place place;
        private final DistanceField field;

        Picture(int id, GlyphAtlas.Place place, DistanceField field) {
            this.id = id;
            this.place = place;
            this.field = field;
        }
    }
}
