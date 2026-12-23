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
package com.jme3.ktx;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Creates the smaller mipmap levels of an RGBA8 image with a Kaiser filter, which
 * keeps more detail than averaging 2x2 pixels and aliases less.
 *
 * <p>sRGB colors are filtered in linear space and weighted with alpha, so that the
 * hidden color of transparent pixels doesn't bleed into their neighbors.
 */
final class MipmapFilter {

    /** Filter radius in pixels of the smaller level, for images without transparency. */
    private static final double RADIUS = 3;
    private static final double KAISER_ALPHA = 4;
    /** Weight of fully transparent pixels, so that their color survives in transparent areas. */
    private static final float MIN_ALPHA = 1f / 255f;

    private final boolean srgb;
    private final boolean normalMap;
    private final boolean tiling;
    private final float[] toLinear = new float[256];

    MipmapFilter(boolean srgb, boolean normalMap, boolean tiling) {
        this.srgb = srgb;
        this.normalMap = normalMap;
        this.tiling = tiling;
        for (int i = 0; i < 256; i++) {
            float value = i / 255f;
            toLinear[i] = !srgb ? value
                    : value <= 0.04045f ? value / 12.92f : (float) Math.pow((value + 0.055) / 1.055, 2.4);
        }
    }

    /**
     * Returns all levels down to 1x1, starting with the given one.
     */
    List<byte[]> createLevels(byte[] base, int width, int height) {
        // Negative weights can't be combined with the weights from alpha.
        double radius = srgb && !isOpaque(base) ? 1 : RADIUS;
        List<byte[]> levels = new ArrayList<>();
        levels.add(base);
        float[] previous = null;
        while (width > 1 || height > 1) {
            int newWidth = Math.max(1, width / 2);
            int newHeight = Math.max(1, height / 2);
            previous = reduce(previous, base, width, height, newWidth, newHeight, radius);
            width = newWidth;
            height = newHeight;
            levels.add(encode(previous, width * height));
        }
        return levels;
    }

    private static boolean isOpaque(byte[] pixels) {
        for (int i = 3; i < pixels.length; i += 4) {
            if (pixels[i] != (byte) 255) {
                return false;
            }
        }
        return true;
    }

    private float[] reduce(float[] source, byte[] base, int width, int height, int newWidth, int newHeight,
            double radius) {
        Kernel horizontal = new Kernel(width, newWidth, radius, tiling);
        Kernel vertical = new Kernel(height, newHeight, radius, tiling);
        // Rows first, straight from the bytes for the first level, to save memory for large images.
        float[] rows = new float[newWidth * height * 4];
        IntStream.range(0, height).parallel().forEach(y -> {
            float[] row = new float[width * 4];
            if (source == null) {
                decode(base, y * width * 4, row);
            } else {
                System.arraycopy(source, y * width * 4, row, 0, row.length);
            }
            for (int x = 0; x < newWidth; x++) {
                for (int c = 0; c < 4; c++) {
                    rows[(y * newWidth + x) * 4 + c] = horizontal.filter(row, c, 4, x);
                }
            }
        });
        float[] result = new float[newWidth * newHeight * 4];
        int stride = newWidth * 4;
        IntStream.range(0, newHeight).parallel().forEach(y -> {
            for (int x = 0; x < stride; x++) {
                result[y * stride + x] = vertical.filter(rows, x, stride, y);
            }
        });
        return result;
    }

    private void decode(byte[] pixels, int offset, float[] out) {
        for (int i = 0; i < out.length; i += 4) {
            float alpha = (pixels[offset + i + 3] & 0xff) / 255f;
            // Alpha of linear images can be any data, so only colors are weighted with it.
            float weight = srgb ? MIN_ALPHA + (1 - MIN_ALPHA) * alpha : 1;
            for (int c = 0; c < 3; c++) {
                float value = toLinear[pixels[offset + i + c] & 0xff];
                out[i + c] = (normalMap ? value * 2 - 1 : value) * weight;
            }
            out[i + 3] = srgb ? weight : alpha;
        }
    }

    private byte[] encode(float[] pixels, int count) {
        byte[] out = new byte[count * 4];
        IntStream.range(0, count).parallel().forEach(p -> {
            int i = p * 4;
            float r = pixels[i];
            float g = pixels[i + 1];
            float b = pixels[i + 2];
            float alpha = pixels[i + 3];
            if (normalMap) {
                float length = (float) Math.sqrt(r * r + g * g + b * b);
                if (length < 1e-4f) {
                    r = 0;
                    g = 0;
                    b = 1;
                    length = 1;
                }
                r = r / length * 0.5f + 0.5f;
                g = g / length * 0.5f + 0.5f;
                b = b / length * 0.5f + 0.5f;
            } else if (srgb) {
                float weight = Math.max(alpha, MIN_ALPHA);
                r = toSrgb(r / weight);
                g = toSrgb(g / weight);
                b = toSrgb(b / weight);
                alpha = (weight - MIN_ALPHA) / (1 - MIN_ALPHA);
            }
            out[i] = toByte(r);
            out[i + 1] = toByte(g);
            out[i + 2] = toByte(b);
            out[i + 3] = toByte(alpha);
        });
        return out;
    }

    private static float toSrgb(float value) {
        return value <= 0.0031308f ? value * 12.92f : (float) (1.055 * Math.pow(value, 1 / 2.4) - 0.055);
    }

    private static byte toByte(float value) {
        return (byte) Math.round(Math.max(0, Math.min(1, value)) * 255);
    }

    /** The source pixels and their weights for each pixel of the smaller level. */
    private static final class Kernel {
        private final int size;
        private final int[] indices;
        private final float[] weights;
        /** The covered pixels and their direct neighbors, as range in the indices of each pixel. */
        private final int[] nearStart;
        private final int[] nearEnd;

        Kernel(int length, int newLength, double newRadius, boolean tiling) {
            nearStart = new int[newLength];
            nearEnd = new int[newLength];
            if (length == newLength) {
                size = 1;
                indices = IntStream.range(0, length).toArray();
                weights = new float[length];
                Arrays.fill(weights, 1);
                Arrays.fill(nearEnd, 1);
                return;
            }
            double scale = (double) length / newLength;
            double radius = newRadius * scale;
            size = (int) Math.ceil(radius * 2) + 1;
            indices = new int[newLength * size];
            weights = new float[newLength * size];
            for (int x = 0; x < newLength; x++) {
                double center = (x + 0.5) * scale;
                int first = (int) Math.floor(center - radius);
                nearStart[x] = Math.max(0, (int) Math.ceil(center - scale - 0.5) - first);
                nearEnd[x] = Math.min(size, (int) Math.floor(center + scale - 0.5) - first + 1);
                double sum = 0;
                double[] values = new double[size];
                for (int i = 0; i < size; i++) {
                    values[i] = weight((first + i + 0.5 - center) / scale, newRadius);
                    sum += values[i];
                }
                for (int i = 0; i < size; i++) {
                    int index = first + i;
                    indices[x * size + i] = tiling ? Math.floorMod(index, length)
                            : Math.max(0, Math.min(length - 1, index));
                    weights[x * size + i] = (float) (values[i] / sum);
                }
            }
        }

        /**
         * Returns the value of one pixel of the smaller level. It stays between the values
         * of the closest pixels, because sharp filters create halos around edges otherwise.
         */
        float filter(float[] source, int offset, int stride, int pixel) {
            int start = pixel * size;
            float sum = 0;
            for (int i = start; i < start + size; i++) {
                sum += weights[i] * source[offset + indices[i] * stride];
            }
            float min = Float.MAX_VALUE;
            float max = -Float.MAX_VALUE;
            for (int i = start + nearStart[pixel]; i < start + nearEnd[pixel]; i++) {
                float value = source[offset + indices[i] * stride];
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
            return Math.max(min, Math.min(max, sum));
        }

        private static double weight(double x, double radius) {
            double t = x / radius;
            if (t <= -1 || t >= 1) {
                return 0;
            }
            double sinc = Math.abs(x) < 1e-6 ? 1 : Math.sin(Math.PI * x) / (Math.PI * x);
            return sinc * bessel(KAISER_ALPHA * Math.sqrt(1 - t * t)) / bessel(KAISER_ALPHA);
        }

        /** Modified Bessel function of the first kind, order 0. */
        private static double bessel(double x) {
            double sum = 1;
            double term = 1;
            for (int k = 1; term > sum * 1e-12; k++) {
                term *= (x / (2 * k)) * (x / (2 * k));
                sum += term;
            }
            return sum;
        }
    }
}
