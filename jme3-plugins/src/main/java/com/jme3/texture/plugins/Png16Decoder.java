/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.texture.plugins;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * Decodes PNG files with 16 bits per channel, of which the stb-image library keeps only 8.
 */
final class Png16Decoder {

    private static final long SIGNATURE = 0x89504E470D0A1A0AL;
    private static final int IHDR = 0x49484452;
    private static final int IDAT = 0x49444154;
    private static final int IEND = 0x49454E44;
    private static final int TRNS = 0x74524E53;

    /** For each pass of an interlaced image: the first column and row, and the steps between them. */
    private static final int[][] PASSES = {
        {0, 0, 8, 8}, {4, 0, 8, 8}, {0, 4, 4, 8}, {2, 0, 4, 4}, {0, 2, 2, 4}, {1, 0, 2, 2}, {0, 1, 1, 2}
    };
    private static final int[][] SINGLE_PASS = {{0, 0, 1, 1}};

    private final int width;
    private final int height;
    private final int numChannels;
    private final boolean interlaced;
    /** The color that stands for transparent pixels, or null for none. */
    private short[] transparent;
    private final List<InputStream> compressed = new ArrayList<>();

    private Png16Decoder(int width, int height, int numChannels, boolean interlaced) {
        this.width = width;
        this.height = height;
        this.numChannels = numChannels;
        this.interlaced = interlaced;
    }

    /**
     * Opens a file.
     *
     * @param data the content of the file (not null)
     * @return a new decoder, or null if this isn't a PNG with 16 bits per channel
     * @throws IOException if the file is damaged
     */
    static Png16Decoder open(byte[] data) throws IOException {
        ByteBuffer buffer = ByteBuffer.wrap(data);
        if (data.length < 33 || buffer.getLong() != SIGNATURE) {
            return null;
        }
        buffer.getInt();
        if (buffer.getInt() != IHDR) {
            return null;
        }
        int width = buffer.getInt();
        int height = buffer.getInt();
        int bitDepth = buffer.get();
        int colorType = buffer.get();
        int compression = buffer.get();
        int filter = buffer.get();
        int interlace = buffer.get();
        if (bitDepth != 16) {
            return null;
        }
        int numChannels;
        switch (colorType) {
            case 0: numChannels = 1; break;
            case 2: numChannels = 3; break;
            case 4: numChannels = 2; break;
            case 6: numChannels = 4; break;
            default: throw new IOException("Wrong color type in PNG: " + colorType);
        }
        if (width <= 0 || height <= 0 || compression != 0 || filter != 0 || interlace < 0 || interlace > 1
                || 2L * numChannels * width * height > Integer.MAX_VALUE) {
            throw new IOException("Unsupported PNG header");
        }

        Png16Decoder result = new Png16Decoder(width, height, numChannels, interlace == 1);
        buffer.getInt();
        while (buffer.remaining() >= 12) {
            int length = buffer.getInt();
            int type = buffer.getInt();
            if (length < 0 || length > buffer.remaining() - 4 || type == IEND) {
                break;
            }
            if (type == TRNS && numChannels % 2 == 1 && length >= 2 * numChannels) {
                result.transparent = new short[numChannels];
                buffer.duplicate().asShortBuffer().get(result.transparent);
            } else if (type == IDAT) {
                result.compressed.add(new ByteArrayInputStream(data, buffer.position(), length));
            }
            buffer.position(buffer.position() + length + 4);
        }
        return result;
    }

    int getWidth() {
        return width;
    }

    int getHeight() {
        return height;
    }

    /**
     * Returns the number of channels that {@link #decode(boolean)} returns. A transparent color
     * becomes an alpha channel.
     */
    int getNumChannels() {
        return transparent == null ? numChannels : numChannels + 1;
    }

    /**
     * Decodes the pixels. Can be called only once.
     *
     * @param flipY true to start with the last row
     * @return the values of all channels, row by row
     * @throws IOException if the file is damaged
     */
    short[] decode(boolean flipY) throws IOException {
        short[] result = new short[numChannels * width * height];
        Inflater inflater = new Inflater();
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(
                new SequenceInputStream(Collections.enumeration(compressed)), inflater, 1 << 16))) {
            for (int[] pass : interlaced ? PASSES : SINGLE_PASS) {
                int passWidth = (width - pass[0] + pass[2] - 1) / pass[2];
                int passHeight = (height - pass[1] + pass[3] - 1) / pass[3];
                if (passWidth > 0 && passHeight > 0) {
                    decodePass(in, pass, passWidth, passHeight, flipY, result);
                }
            }
        } finally {
            inflater.end();
        }
        return transparent == null ? result : addAlpha(result);
    }

    private short[] addAlpha(short[] pixels) {
        int newChannels = numChannels + 1;
        short[] result = new short[Math.multiplyExact(newChannels, width * height)];
        for (int i = 0; i < width * height; i++) {
            boolean same = true;
            for (int channel = 0; channel < numChannels; channel++) {
                short value = pixels[i * numChannels + channel];
                result[i * newChannels + channel] = value;
                same &= value == transparent[channel];
            }
            result[i * newChannels + numChannels] = (short) (same ? 0 : 0xFFFF);
        }
        return result;
    }

    private void decodePass(DataInputStream in, int[] pass, int passWidth, int passHeight, boolean flipY,
            short[] result) throws IOException {
        int bytesPerPixel = 2 * numChannels;
        // The first pixel is an empty one on the left of the image, for the filters.
        byte[] row = new byte[(passWidth + 1) * bytesPerPixel];
        byte[] above = new byte[row.length];
        for (int passY = 0; passY < passHeight; passY++) {
            int filter = in.read();
            in.readFully(row, bytesPerPixel, row.length - bytesPerPixel);
            removeFilter(filter, row, above, bytesPerPixel);

            int y = pass[1] + passY * pass[3];
            int rowStart = (flipY ? height - 1 - y : y) * width;
            int source = bytesPerPixel;
            for (int passX = 0; passX < passWidth; passX++) {
                int target = (rowStart + pass[0] + passX * pass[2]) * numChannels;
                for (int channel = 0; channel < numChannels; channel++) {
                    result[target + channel] = (short) ((row[source] & 0xFF) << 8 | row[source + 1] & 0xFF);
                    source += 2;
                }
            }
            byte[] previous = above;
            above = row;
            row = previous;
            Arrays.fill(row, 0, bytesPerPixel, (byte) 0);
        }
    }

    private static void removeFilter(int filter, byte[] row, byte[] above, int bytesPerPixel) throws IOException {
        switch (filter) {
            case 0:
                break;
            case 1:
                for (int i = bytesPerPixel; i < row.length; i++) {
                    row[i] += row[i - bytesPerPixel];
                }
                break;
            case 2:
                for (int i = bytesPerPixel; i < row.length; i++) {
                    row[i] += above[i];
                }
                break;
            case 3:
                for (int i = bytesPerPixel; i < row.length; i++) {
                    row[i] += (byte) (((row[i - bytesPerPixel] & 0xFF) + (above[i] & 0xFF)) / 2);
                }
                break;
            case 4:
                for (int i = bytesPerPixel; i < row.length; i++) {
                    row[i] += (byte) predict(row[i - bytesPerPixel] & 0xFF, above[i] & 0xFF,
                            above[i - bytesPerPixel] & 0xFF);
                }
                break;
            default:
                throw new IOException("Unknown filter in PNG: " + filter);
        }
    }

    /** Returns the one that is closest to left + up - corner, as the PNG standard describes. */
    private static int predict(int left, int up, int corner) {
        int estimate = left + up - corner;
        int distanceLeft = Math.abs(estimate - left);
        int distanceUp = Math.abs(estimate - up);
        int distanceCorner = Math.abs(estimate - corner);
        if (distanceLeft <= distanceUp && distanceLeft <= distanceCorner) {
            return left;
        }
        return distanceUp <= distanceCorner ? up : corner;
    }
}
