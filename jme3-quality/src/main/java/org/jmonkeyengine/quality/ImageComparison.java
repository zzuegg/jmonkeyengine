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

import java.util.Arrays;
import java.util.Locale;

/**
 * How much one frame differs from another.
 */
public final class ImageComparison {

    /** Channel differences up to this value (of 255) are rounding. */
    public static final int TOLERANCE = 3;

    private final float differentPixels;
    private final float unexplainedPixels;
    private final float flipMean;
    private final float flipWorstPercent;
    private final float[] flip;

    private ImageComparison(float differentPixels, float unexplainedPixels, float[] flip) {
        this.differentPixels = differentPixels;
        this.unexplainedPixels = unexplainedPixels;
        this.flip = flip;
        float[] sorted = flip.clone();
        Arrays.sort(sorted);
        double sum = 0;
        for (float f : sorted) {
            sum += f;
        }
        this.flipMean = (float) (sum / sorted.length);
        this.flipWorstPercent = sorted[(int) (sorted.length * 0.99)];
    }

    public static ImageComparison of(byte[] reference, byte[] test, int width, int height) {
        int different = 0;
        int unexplained = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                if (difference(reference, i, test, i) > TOLERANCE) {
                    different++;
                    if (!hasNeighborLike(reference, test, i, x, y, width, height)
                            || !hasNeighborLike(test, reference, i, x, y, width, height)) {
                        unexplained++;
                    }
                }
            }
        }
        float pixels = width * height;
        return new ImageComparison(different / pixels, unexplained / pixels,
                Flip.compute(reference, test, width, height));
    }

    /** Whether the pixel of one image lies between the colors around the same place in the other. */
    private static boolean hasNeighborLike(byte[] image, byte[] other, int index, int x, int y, int width,
            int height) {
        for (int c = 0; c < 3; c++) {
            int min = 255;
            int max = 0;
            for (int ny = Math.max(0, y - 1); ny <= Math.min(height - 1, y + 1); ny++) {
                for (int nx = Math.max(0, x - 1); nx <= Math.min(width - 1, x + 1); nx++) {
                    int value = image[(ny * width + nx) * 3 + c] & 0xff;
                    min = Math.min(min, value);
                    max = Math.max(max, value);
                }
            }
            int value = other[index * 3 + c] & 0xff;
            if (value < min - TOLERANCE || value > max + TOLERANCE) {
                return false;
            }
        }
        return true;
    }

    private static int difference(byte[] a, int i, byte[] b, int j) {
        int worst = 0;
        for (int c = 0; c < 3; c++) {
            worst = Math.max(worst, Math.abs((a[i * 3 + c] & 0xff) - (b[j * 3 + c] & 0xff)));
        }
        return worst;
    }

    /**
     * @return the fraction of pixels that differ by more than rounding
     */
    public float getDifferentPixels() {
        return differentPixels;
    }

    /**
     * @return the fraction of pixels that differ and are not explained by an edge that moved by up to
     *         one pixel, which is as much as two correct rasterizers can disagree
     */
    public float getUnexplainedPixels() {
        return unexplainedPixels;
    }

    /**
     * @return the mean {@link Flip} error, 0 to 1
     */
    public float getFlipMean() {
        return flipMean;
    }

    /**
     * @return the {@link Flip} error that 99% of the pixels stay below
     */
    public float getFlipWorstPercent() {
        return flipWorstPercent;
    }

    public float[] getFlipMap() {
        return flip;
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%.3f%% differ, %.3f%% beyond a pixel shift, FLIP mean %.4f, p99 %.4f",
                differentPixels * 100, unexplainedPixels * 100, flipMean, flipWorstPercent);
    }
}
