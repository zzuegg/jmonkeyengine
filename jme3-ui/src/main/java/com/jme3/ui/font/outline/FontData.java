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
import java.util.zip.CRC32;

/**
 * Random access to the big-endian values of a font file. Reading outside the
 * file throws an {@link IndexOutOfBoundsException}.
 */
final class FontData {

    private final byte[] bytes;

    FontData(byte[] bytes) {
        this.bytes = bytes;
    }

    int length() {
        return bytes.length;
    }

    long checksum() {
        CRC32 crc = new CRC32();
        crc.update(bytes, 0, bytes.length);
        return crc.getValue();
    }

    int u8(int at) {
        return bytes[at] & 0xff;
    }

    int s8(int at) {
        return bytes[at];
    }

    int u16(int at) {
        return (bytes[at] & 0xff) << 8 | bytes[at + 1] & 0xff;
    }

    int s16(int at) {
        return (short) u16(at);
    }

    long u32(int at) {
        return (long) u16(at) << 16 | u16(at + 2);
    }

    /** Reads an offset, which can not lie beyond the largest array. */
    int offset32(int at) {
        long value = u32(at);
        if (value > bytes.length) {
            throw new IndexOutOfBoundsException("Offset " + value + " is outside the font file");
        }
        return (int) value;
    }

    int tag(int at) {
        return u16(at) << 16 | u16(at + 2);
    }

    /** Returns the place of a glyph in a coverage table, or -1. */
    int coverageIndex(int table, int glyph) {
        boolean ranges = u16(table) == 2;
        int size = ranges ? 6 : 2;
        int low = 0;
        int high = u16(table + 2) - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int at = table + 4 + mid * size;
            int first = u16(at);
            int last = ranges ? u16(at + 2) : first;
            if (glyph < first) {
                high = mid - 1;
            } else if (glyph > last) {
                low = mid + 1;
            } else {
                return ranges ? u16(at + 4) + glyph - first : mid;
            }
        }
        return -1;
    }

    /** Returns the class that a class definition table gives a glyph, or 0. */
    int glyphClass(int table, int glyph) {
        if (u16(table) == 1) {
            int index = glyph - u16(table + 2);
            return index >= 0 && index < u16(table + 4) ? u16(table + 6 + index * 2) : 0;
        }
        int low = 0;
        int high = u16(table + 2) - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int at = table + 4 + mid * 6;
            if (glyph < u16(at)) {
                high = mid - 1;
            } else if (glyph > u16(at + 2)) {
                low = mid + 1;
            } else {
                return u16(at + 4);
            }
        }
        return 0;
    }

    static int tag(String name) {
        return name.charAt(0) << 24 | name.charAt(1) << 16 | name.charAt(2) << 8 | name.charAt(3);
    }

    static IOException malformed(String what, RuntimeException cause) {
        return new IOException("Malformed font file: " + what, cause);
    }
}
