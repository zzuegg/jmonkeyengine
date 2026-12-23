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

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A scalable font file: maps characters to glyphs, and gives the metrics and
 * the shape of each glyph. All sizes are in font units, of which there are
 * {@link #getUnitsPerEm()} in an em.
 *
 * <p>Reads TrueType outlines (.ttf) and CFF outlines (.otf). Variable fonts show
 * their default style.
 */
public final class FontFile {

    private static final Logger logger = Logger.getLogger(FontFile.class.getName());

    private static final int COLLECTION = FontData.tag("ttcf");
    private static final int USE_TYPO_METRICS = 1 << 7;

    private final FontData data;
    private final int directory;
    private final int unitsPerEm;
    private final int numGlyphs;
    private final int numAdvances;
    private final int hmtx;
    private final CharacterMap characters;
    private final OutlineTable outlines;
    private final PairKerning kerning;
    private final Shaping shaping;
    private final int ascent;
    private final int descent;
    private final int lineGap;

    /**
     * Reads the tables of a font. The array is kept and must not be changed.
     *
     * @param file the contents of the font file
     * @throws IOException if the file is damaged or of an unsupported kind
     */
    public FontFile(byte[] file) throws IOException {
        data = new FontData(file);
        try {
            directory = data.tag(0) == COLLECTION ? data.offset32(12) : 0;
            final int head = requireTable("head");
            final int hhea = requireTable("hhea");
            hmtx = requireTable("hmtx");
            unitsPerEm = data.u16(head + 18);
            if (unitsPerEm == 0) {
                throw new IOException("Malformed font file: no units per em");
            }
            numGlyphs = data.u16(requireTable("maxp") + 4);
            numAdvances = Math.max(1, data.u16(hhea + 34));
            characters = new CharacterMap(data, requireTable("cmap"));
            int cff = findTable("CFF ");
            outlines = cff != 0 ? new CompactOutlines(data, cff)
                    : new TrueTypeOutlines(data, requireTable("glyf"), requireTable("loca"),
                            data.u16(head + 50) != 0, numGlyphs);
            kerning = new PairKerning(data, findTable("GPOS"), findTable("kern"));
            shaping = new Shaping(data, findTable("GDEF"), findTable("GSUB"), findTable("GPOS"), kerning);

            int os2 = findTable("OS/2");
            boolean hheaEmpty = data.s16(hhea + 4) == 0 && data.s16(hhea + 6) == 0;
            if (os2 != 0 && (hheaEmpty || (data.u16(os2 + 62) & USE_TYPO_METRICS) != 0)) {
                ascent = data.s16(os2 + 68);
                descent = -data.s16(os2 + 70);
                lineGap = data.s16(os2 + 72);
            } else {
                ascent = data.s16(hhea + 4);
                descent = -data.s16(hhea + 6);
                lineGap = data.s16(hhea + 8);
            }
        } catch (IndexOutOfBoundsException ex) {
            throw FontData.malformed("a table is cut off", ex);
        }
    }

    /**
     * Returns a checksum by which to recognize the same file.
     *
     * @return the CRC-32 of the contents
     */
    public long getChecksum() {
        return data.checksum();
    }

    private int findTable(String name) {
        int tag = FontData.tag(name);
        int count = data.u16(directory + 4);
        for (int i = 0; i < count; i++) {
            int record = directory + 12 + i * 16;
            if (data.tag(record) == tag) {
                return data.offset32(record + 8);
            }
        }
        return 0;
    }

    private int requireTable(String name) throws IOException {
        int table = findTable(name);
        if (table == 0) {
            throw new IOException("Unsupported font file: it has no " + name + " table");
        }
        return table;
    }

    /**
     * Returns the glyph that shows a character.
     *
     * @param codePoint the Unicode code point
     * @return the glyph index, or 0 if the font does not have the character
     */
    public int getGlyphIndex(int codePoint) {
        int glyph = characters.getGlyphIndex(codePoint);
        return glyph < numGlyphs ? glyph : 0;
    }

    /**
     * Returns the number of glyphs in the font.
     *
     * @return the count
     */
    public int getNumGlyphs() {
        return numGlyphs;
    }

    /**
     * Returns the size of the em square.
     *
     * @return the number of font units per em
     */
    public int getUnitsPerEm() {
        return unitsPerEm;
    }

    /**
     * Returns how far the pen moves after a glyph.
     *
     * @param glyph the glyph index
     * @return the advance in font units
     */
    public int getAdvance(int glyph) {
        return data.u16(hmtx + Math.min(glyph, numAdvances - 1) * 4);
    }

    private int getLeftSideBearing(int glyph) {
        if (glyph < numAdvances) {
            return data.s16(hmtx + glyph * 4 + 2);
        }
        return data.s16(hmtx + numAdvances * 4 + (glyph - numAdvances) * 2);
    }

    /**
     * Returns the adjustment of the pen between two glyphs. Damaged kerning
     * data counts as no adjustment.
     *
     * @param left the first glyph
     * @param right the glyph that follows it
     * @param script the OpenType tag of the script of the text, such as "latn"
     *     (four characters)
     * @return the adjustment in font units
     */
    public int getKerning(int left, int right, String script) {
        try {
            return kerning.get(left, right, FontData.tag(script));
        } catch (IndexOutOfBoundsException ex) {
            return 0;
        }
    }

    /**
     * Chooses the final glyphs for a text and places them: joins letters, forms
     * ligatures, kerns, and puts marks on their letters.
     *
     * @param run the glyphs for the characters, in reading order; receives the
     *     result, still in reading order
     * @param script the OpenType tag of the script of the text (four characters)
     * @param rightToLeft true if the text runs from right to left
     * @param ligatures true to form optional ligatures too
     */
    public void shape(GlyphRun run, String script, boolean rightToLeft, boolean ligatures) {
        int tag = FontData.tag(script);
        try {
            shaping.substitute(run, tag, ligatures);
        } catch (IndexOutOfBoundsException ex) {
            logger.log(Level.FINE, "Damaged substitutions in font", ex);
        }
        for (int i = 0; i < run.length; i++) {
            if (run.glyphs[i] >= numGlyphs) {
                run.glyphs[i] = 0;
            }
            run.advances[i] = run.glyphs[i] < 0 ? 0 : getAdvance(run.glyphs[i]);
            run.offsetsX[i] = 0;
            run.offsetsY[i] = 0;
        }
        try {
            shaping.position(run, tag, rightToLeft);
        } catch (IndexOutOfBoundsException ex) {
            logger.log(Level.FINE, "Damaged positions in font", ex);
        }
    }

    /**
     * Reads the shape of a glyph.
     *
     * @param glyph the glyph index
     * @return a new outline in font units, empty if there is nothing to draw
     * @throws IOException if the glyph is damaged
     */
    public GlyphOutline getOutline(int glyph) throws IOException {
        try {
            return outlines.read(glyph, getLeftSideBearing(glyph));
        } catch (IndexOutOfBoundsException ex) {
            throw FontData.malformed("glyph " + glyph + " is cut off", ex);
        }
    }

    /**
     * Returns the height above the baseline that lines should reserve.
     *
     * @return the ascent in font units (positive)
     */
    public int getAscent() {
        return ascent;
    }

    /**
     * Returns the depth below the baseline that lines should reserve.
     *
     * @return the descent in font units (positive)
     */
    public int getDescent() {
        return descent;
    }

    /**
     * Returns the extra space between two lines.
     *
     * @return the gap in font units
     */
    public int getLineGap() {
        return lineGap;
    }
}
