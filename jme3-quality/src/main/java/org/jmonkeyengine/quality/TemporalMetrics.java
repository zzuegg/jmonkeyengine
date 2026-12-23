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
 * Finds what still pictures hide: noise, flicker and ghosting in a sequence of frames.
 *
 * <p>The sequence is compared with a reference that shows the same moments without those artifacts,
 * usually the same renderer given time to settle on every frame. What remains after subtracting the
 * reference is the error, and each artifact leaves its own pattern in it:
 * <ul>
 * <li>noise is error that differs between neighboring pixels,
 * <li>flicker is error that differs between consecutive frames,
 * <li>ghosting is error that looks like the frames that came before. Blur looks as much like the
 * frames that follow, so only the surplus over those counts.
 * </ul>
 */
public final class TemporalMetrics {

    /** Compared in tiles, so that a small ghost is not averaged away by a large still background. */
    private static final int TILE = 16;

    /** How far back, in frames, ghosts are looked for. */
    private static final int[] GHOST_DISTANCES = {1, 2, 4, 8};

    private final float noise;
    private final float flicker;
    private final float worstFlicker;
    private final float ghosting;
    private final float worstGhosting;
    private final byte[] flickerMap;

    private TemporalMetrics(float noise, float flicker, float worstFlicker, float ghosting, float worstGhosting,
            byte[] flickerMap) {
        this.noise = noise;
        this.flicker = flicker;
        this.worstFlicker = worstFlicker;
        this.ghosting = ghosting;
        this.worstGhosting = worstGhosting;
        this.flickerMap = flickerMap;
    }

    public static TemporalMetrics of(FrameSequence reference, FrameSequence test) {
        int width = reference.getWidth();
        int height = reference.getHeight();
        int count = reference.size();
        if (test.getWidth() != width || test.getHeight() != height || test.size() != count) {
            throw new IllegalArgumentException("The sequences must have the same size and length");
        }

        float[][] expected = new float[count][];
        float[][] errors = new float[count][];
        double noiseSum = 0;
        for (int t = 0; t < count; t++) {
            expected[t] = luma(reference.get(t));
            float[] error = luma(test.get(t));
            for (int i = 0; i < error.length; i++) {
                error[i] -= expected[t][i];
            }
            errors[t] = error;
            noiseSum += highFrequencyEnergy(error, width, height);
        }

        double flickerSum = 0;
        float[] flickerPerPixel = new float[width * height];
        for (int t = 1; t < count; t++) {
            for (int i = 0; i < flickerPerPixel.length; i++) {
                float change = errors[t][i] - errors[t - 1][i];
                flickerSum += change * change;
                flickerPerPixel[i] += change * change;
            }
        }
        int transitions = Math.max(1, count - 1);
        byte[] map = new byte[width * height * 3];
        float[] sorted = new float[flickerPerPixel.length];
        for (int i = 0; i < sorted.length; i++) {
            sorted[i] = (float) Math.sqrt(flickerPerPixel[i] / transitions);
            // 8/255 of flicker is plainly visible, so it is drawn white.
            byte shade = (byte) Math.min(255, Math.round(sorted[i] * 32));
            map[3 * i] = shade;
            map[3 * i + 1] = shade;
            map[3 * i + 2] = shade;
        }
        Arrays.sort(sorted);

        float ghosting = 0;
        float worst = 0;
        for (int distance : GHOST_DISTANCES) {
            float[] found = ghosting(expected, errors, width, height, distance);
            ghosting = Math.max(ghosting, found[0]);
            worst = Math.max(worst, found[1]);
        }
        return new TemporalMetrics((float) Math.sqrt(noiseSum / count),
                (float) Math.sqrt(flickerSum / transitions / flickerPerPixel.length),
                sorted[(int) (sorted.length * 0.999)], ghosting, worst, map);
    }

    private static float[] luma(byte[] rgb) {
        float[] result = new float[rgb.length / 3];
        for (int i = 0; i < result.length; i++) {
            result[i] = 0.2126f * (rgb[3 * i] & 0xff) + 0.7152f * (rgb[3 * i + 1] & 0xff)
                    + 0.0722f * (rgb[3 * i + 2] & 0xff);
        }
        return result;
    }

    /** The mean squared difference between a pixel and the average of its 3x3 surroundings. */
    private static double highFrequencyEnergy(float[] image, int width, int height) {
        double sum = 0;
        for (int y = 1; y < height - 1; y++) {
            for (int x = 1; x < width - 1; x++) {
                int i = y * width + x;
                float mean = (image[i - width - 1] + image[i - width] + image[i - width + 1]
                        + image[i - 1] + image[i] + image[i + 1]
                        + image[i + width - 1] + image[i + width] + image[i + width + 1]) / 9;
                sum += (image[i] - mean) * (image[i] - mean);
            }
        }
        return sum / ((width - 2) * (height - 2));
    }

    /**
     * Finds how much of an earlier frame is left in the current one.
     *
     * @return the opacity of the ghost over all moving pixels, and in the worst tile
     */
    private static float[] ghosting(float[][] expected, float[][] errors, int width, int height, int distance) {
        double totalPast = 0;
        double totalFuture = 0;
        double totalPastEnergy = 0;
        double totalFutureEnergy = 0;
        float worst = 0;
        int columns = (width + TILE - 1) / TILE;
        int rows = (height + TILE - 1) / TILE;
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                double past = 0;
                double future = 0;
                double pastEnergy = 0;
                double futureEnergy = 0;
                for (int t = distance; t < expected.length - distance; t++) {
                    for (int y = row * TILE; y < Math.min(height, (row + 1) * TILE); y++) {
                        for (int x = column * TILE; x < Math.min(width, (column + 1) * TILE); x++) {
                            int i = y * width + x;
                            float toPast = expected[t - distance][i] - expected[t][i];
                            float toFuture = expected[t + distance][i] - expected[t][i];
                            past += errors[t][i] * toPast;
                            future += errors[t][i] * toFuture;
                            pastEnergy += toPast * toPast;
                            futureEnergy += toFuture * toFuture;
                        }
                    }
                }
                totalPast += past;
                totalFuture += future;
                totalPastEnergy += pastEnergy;
                totalFutureEnergy += futureEnergy;
                // Tiles in which hardly anything moves cannot show a ghost, only amplified rounding.
                double enough = 25.0 * TILE * TILE * Math.max(1, expected.length - 2 * distance);
                if (pastEnergy > enough && futureEnergy > enough) {
                    worst = Math.max(worst, surplus(past, pastEnergy, future, futureEnergy));
                }
            }
        }
        return new float[] {surplus(totalPast, totalPastEnergy, totalFuture, totalFutureEnergy), worst};
    }

    private static float surplus(double past, double pastEnergy, double future, double futureEnergy) {
        if (pastEnergy < 1 || futureEnergy < 1) {
            return 0;
        }
        return (float) Math.max(0, past / pastEnergy - Math.max(0, future / futureEnergy));
    }

    /**
     * @return the strength of the noise, in steps of 1/255
     */
    public float getNoise() {
        return noise;
    }

    /**
     * @return how much the error changes from one frame to the next, in steps of 1/255
     */
    public float getFlicker() {
        return flicker;
    }

    /**
     * @return the flicker that 99.9% of the pixels stay below, which reveals fireflies and flickering
     *         edges that are too small to move the average
     */
    public float getWorstFlicker() {
        return worstFlicker;
    }

    /**
     * @return the opacity, 0 to 1, with which earlier frames show through
     */
    public float getGhosting() {
        return ghosting;
    }

    /**
     * @return the ghosting in the worst part of the picture
     */
    public float getWorstGhosting() {
        return worstGhosting;
    }

    /**
     * @return a picture of where the flicker is, 3 bytes per pixel
     */
    public byte[] getFlickerMap() {
        return flickerMap;
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "noise %.2f, flicker %.2f (p99.9 %.2f), ghosting %.3f (worst tile %.3f)",
                noise, flicker, worstFlicker, ghosting, worstGhosting);
    }
}
