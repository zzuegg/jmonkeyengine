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
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Saves the pictures of glyphs. Each glyph is stored by itself with the checksum
 * of its font file, so a changed fallback font only makes its own glyphs useless.
 */
final class AtlasFile {

    private static final int MAGIC = 0x6a554641; // "jUFA"
    /** Goes up whenever the format, or the way glyphs are drawn, changes. */
    private static final int VERSION = 1;
    private static final int MAX_SIZE = 1 << 13;

    private AtlasFile() {
    }

    static void write(OutputStream out, float emSize, float range, FontFile[] files, List<Entry> entries,
            GlyphAtlas atlas) throws IOException {
        DataOutputStream header = new DataOutputStream(out);
        header.writeInt(MAGIC);
        header.writeInt(VERSION);
        DeflaterOutputStream deflater = new DeflaterOutputStream(out);
        DataOutputStream data = new DataOutputStream(deflater);
        data.writeFloat(emSize);
        data.writeFloat(range);
        data.writeInt(files.length);
        for (FontFile file : files) {
            data.writeLong(file.getChecksum());
        }
        data.writeInt(entries.size());
        for (Entry entry : entries) {
            data.writeInt(entry.id);
            data.writeInt(entry.left);
            data.writeInt(entry.bottom);
            data.writeInt(entry.place.width);
            data.writeInt(entry.place.height);
            byte[] pixels = atlas.read(entry.place);
            // Differences between neighbors take half the space.
            for (int i = pixels.length - 1; i >= 4; i--) {
                pixels[i] -= pixels[i - 4];
            }
            data.write(pixels);
        }
        data.flush();
        deflater.finish();
        out.flush();
    }

    static void read(InputStream in, float emSize, float range, FontFile[] files, Receiver receiver)
            throws IOException {
        DataInputStream header = new DataInputStream(in);
        if (header.readInt() != MAGIC || header.readInt() != VERSION) {
            throw new IOException("Not a font atlas of this version");
        }
        DataInputStream data = new DataInputStream(new InflaterInputStream(in));
        if (data.readFloat() != emSize || data.readFloat() != range) {
            throw new IOException("The font atlas was made with other settings");
        }
        int numFiles = data.readInt();
        if (numFiles < 1 || numFiles > 1 << 15) {
            throw new IOException("Damaged font atlas");
        }
        int[] numbers = new int[numFiles];
        for (int i = 0; i < numbers.length; i++) {
            numbers[i] = find(files, data.readLong());
        }
        int count = data.readInt();
        for (int i = 0; i < count; i++) {
            int id = data.readInt();
            final int left = data.readInt();
            final int bottom = data.readInt();
            int width = data.readInt();
            int height = data.readInt();
            if (width < 1 || width > MAX_SIZE || height < 1 || height > MAX_SIZE || id >>> 16 >= numFiles) {
                throw new IOException("Damaged font atlas");
            }
            byte[] pixels = new byte[width * height * 4];
            data.readFully(pixels);
            for (int j = 4; j < pixels.length; j++) {
                pixels[j] += pixels[j - 4];
            }
            int number = numbers[id >>> 16];
            if (number >= 0 && (id & 0xffff) < files[number].getNumGlyphs()) {
                receiver.receive(number << 16 | id & 0xffff, left, bottom, width, height, pixels);
            }
        }
    }

    private static int find(FontFile[] files, long checksum) {
        for (int i = 0; i < files.length; i++) {
            if (files[i].getChecksum() == checksum) {
                return i;
            }
        }
        return -1;
    }

    /** Takes the glyphs of an atlas. */
    interface Receiver {
        void receive(int id, int left, int bottom, int width, int height, byte[] pixels);
    }

    /** A glyph in the atlas of a font. */
    static final class Entry {

        private final int id;
        private final int left;
        private final int bottom;
        private final GlyphAtlas.Place place;

        Entry(int id, int left, int bottom, GlyphAtlas.Place place) {
            this.id = id;
            this.left = left;
            this.bottom = bottom;
            this.place = place;
        }
    }
}
