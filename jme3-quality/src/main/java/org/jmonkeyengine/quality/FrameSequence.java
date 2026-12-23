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
package org.jmonkeyengine.quality;

import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Consecutive frames of one scene, as 8 bit sRGB pixels with the top row first.
 */
public final class FrameSequence {

    private static final int MAGIC = 0x4a514653;

    private final int width;
    private final int height;
    private final List<byte[]> frames = new ArrayList<>();

    public FrameSequence(int width, int height) {
        this.width = width;
        this.height = height;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int size() {
        return frames.size();
    }

    /**
     * Returns the pixels of a frame.
     *
     * @param index the frame, starting at 0
     * @return the frame's own array, with 3 bytes (red, green, blue) per pixel
     */
    public byte[] get(int index) {
        return frames.get(index);
    }

    public void add(byte[] rgb) {
        if (rgb.length != width * height * 3) {
            throw new IllegalArgumentException("Expected " + width * height * 3 + " bytes, got " + rgb.length);
        }
        frames.add(rgb);
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        try (DataOutputStream out = new DataOutputStream(
                new BufferedOutputStream(Files.newOutputStream(file), 1 << 20))) {
            out.writeInt(MAGIC);
            out.writeInt(width);
            out.writeInt(height);
            out.writeInt(frames.size());
            for (byte[] frame : frames) {
                out.write(frame);
            }
        }
    }

    public static FrameSequence load(Path file) throws IOException {
        try (DataInputStream in = new DataInputStream(
                new BufferedInputStream(Files.newInputStream(file), 1 << 20))) {
            if (in.readInt() != MAGIC) {
                throw new IOException(file + " is not a frame sequence");
            }
            FrameSequence sequence = new FrameSequence(in.readInt(), in.readInt());
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                byte[] frame = new byte[sequence.width * sequence.height * 3];
                in.readFully(frame);
                sequence.add(frame);
            }
            return sequence;
        }
    }

    public BufferedImage toImage(int index) {
        return toImage(get(index), width, height);
    }

    static BufferedImage toImage(byte[] rgb, int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = (rgb[i * 3] & 0xff) << 16 | (rgb[i * 3 + 1] & 0xff) << 8 | rgb[i * 3 + 2] & 0xff;
        }
        image.setRGB(0, 0, width, height, pixels, 0, width);
        return image;
    }

    /**
     * Averages blocks of pixels in linear light, which turns a recording made at a multiple of the
     * wanted resolution into an anti-aliased reference.
     *
     * @param factor how many pixels are averaged in each direction
     * @return the smaller sequence
     */
    public FrameSequence downsample(int factor) {
        FrameSequence result = new FrameSequence(width / factor, height / factor);
        for (byte[] frame : frames) {
            byte[] small = new byte[result.width * result.height * 3];
            for (int y = 0; y < result.height; y++) {
                for (int x = 0; x < result.width; x++) {
                    for (int c = 0; c < 3; c++) {
                        float sum = 0;
                        for (int sy = 0; sy < factor; sy++) {
                            int row = ((y * factor + sy) * width + x * factor) * 3 + c;
                            for (int sx = 0; sx < factor; sx++) {
                                sum += Srgb.toLinear(frame[row + sx * 3]);
                            }
                        }
                        small[(y * result.width + x) * 3 + c] = Srgb.fromLinear(sum / (factor * factor));
                    }
                }
            }
            result.add(small);
        }
        return result;
    }
}
