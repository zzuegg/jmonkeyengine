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

/**
 * The FLIP image difference for low dynamic range images (Andersson et al., "FLIP: A Difference
 * Evaluator for Alternating Images", 2020). It estimates, per pixel, how visible the difference is to
 * somebody flipping between the two images: 0 is invisible and 1 is black against white.
 */
public final class Flip {

    /** Pixels per degree of visual angle: a 0.7 m wide 4K monitor seen from 0.7 m. */
    private static final double PIXELS_PER_DEGREE = 67.0206;

    private static final double QC = 0.7;
    private static final double PC = 0.4;
    private static final double PT = 0.95;
    private static final double QF = 0.5;
    private static final double FEATURE_WIDTH = 0.082;

    private static final float[] WHITE = {0.950428545f, 1f, 1.088900371f};

    private Flip() {
    }

    /**
     * Computes the per-pixel error.
     *
     * @param reference 3 bytes per pixel
     * @param test 3 bytes per pixel, of the same size
     * @param width the width in pixels
     * @param height the height in pixels
     * @return one error between 0 and 1 per pixel
     */
    public static float[] compute(byte[] reference, byte[] test, int width, int height) {
        float[][] opponentReference = toOpponent(reference);
        float[][] opponentTest = toOpponent(test);

        float[] featuresReference = features(opponentReference[0], width, height);
        float[] featuresTest = features(opponentTest[0], width, height);
        float[][] labReference = toFilteredLab(opponentReference, width, height);
        float[][] labTest = toFilteredLab(opponentTest, width, height);

        double maximum = Math.pow(hyab(huntLab(0, 1, 0), huntLab(0, 0, 1)), QC);
        double limit = PC * maximum;
        float[] error = new float[width * height];
        float[] a = new float[3];
        float[] b = new float[3];
        for (int i = 0; i < error.length; i++) {
            for (int c = 0; c < 3; c++) {
                a[c] = labReference[c][i];
                b[c] = labTest[c][i];
            }
            double color = Math.pow(hyab(a, b), QC);
            color = color < limit ? PT / limit * color
                    : PT + (color - limit) / (maximum - limit) * (1 - PT);
            double edge = Math.abs(featuresReference[2 * i] - featuresTest[2 * i]);
            double point = Math.abs(featuresReference[2 * i + 1] - featuresTest[2 * i + 1]);
            double feature = Math.pow(Math.max(edge, point) / Math.sqrt(2), QF);
            error[i] = (float) Math.pow(Math.min(1, color), 1 - Math.min(1, feature));
        }
        return error;
    }

    /** Converts to YCxCz, one array per channel. */
    private static float[][] toOpponent(byte[] rgb) {
        int count = rgb.length / 3;
        float[][] result = new float[3][count];
        float[] xyz = new float[3];
        for (int i = 0; i < count; i++) {
            toXyz(Srgb.toLinear(rgb[3 * i]), Srgb.toLinear(rgb[3 * i + 1]), Srgb.toLinear(rgb[3 * i + 2]), xyz);
            float x = xyz[0] / WHITE[0];
            float y = xyz[1] / WHITE[1];
            float z = xyz[2] / WHITE[2];
            result[0][i] = 116 * y - 16;
            result[1][i] = 500 * (x - y);
            result[2][i] = 200 * (y - z);
        }
        return result;
    }

    private static void toXyz(float r, float g, float b, float[] store) {
        store[0] = 0.41238656f * r + 0.35759149f * g + 0.18045049f * b;
        store[1] = 0.21263682f * r + 0.71518298f * g + 0.0721802f * b;
        store[2] = 0.01933062f * r + 0.11919716f * g + 0.95037259f * b;
    }

    /** Blurs as much as the eye does at the viewing distance, then converts to Hunt-adjusted Lab. */
    private static float[][] toFilteredLab(float[][] opponent, int width, int height) {
        int radius = (int) Math.ceil(3 * Math.sqrt(0.04 / (2 * Math.PI * Math.PI)) * PIXELS_PER_DEGREE);
        float[] y = blur(opponent[0], width, height, contrastKernel(0.0047, radius));
        float[] cx = blur(opponent[1], width, height, contrastKernel(0.0053, radius));
        // The blue-yellow sensitivity is a sum of two Gaussians, so it is not separable as a whole.
        float[] cz1 = blur(opponent[2], width, height, contrastKernel(0.04, radius));
        float[] cz2 = blur(opponent[2], width, height, contrastKernel(0.025, radius));
        double weight1 = 34.1 * Math.sqrt(Math.PI / 0.04) * kernelSum(0.04, radius);
        double weight2 = 13.5 * Math.sqrt(Math.PI / 0.025) * kernelSum(0.025, radius);
        float w1 = (float) (weight1 / (weight1 + weight2));

        float[][] lab = new float[3][y.length];
        for (int i = 0; i < y.length; i++) {
            float cz = w1 * cz1[i] + (1 - w1) * cz2[i];
            float ny = (y[i] + 16) / 116;
            float nx = ny + cx[i] / 500;
            float nz = ny - cz / 200;
            float px = nx * WHITE[0];
            float py = ny * WHITE[1];
            float pz = nz * WHITE[2];
            float r = 3.241003275f * px - 1.537398934f * py - 0.498615861f * pz;
            float g = -0.969224334f * px + 1.875930071f * py + 0.041554224f * pz;
            float b = 0.055639423f * px - 0.204011202f * py + 1.057148933f * pz;
            float[] adjusted = huntLab(clamp(r), clamp(g), clamp(b));
            lab[0][i] = adjusted[0];
            lab[1][i] = adjusted[1];
            lab[2][i] = adjusted[2];
        }
        return lab;
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    private static float[] huntLab(float r, float g, float b) {
        float[] xyz = new float[3];
        toXyz(r, g, b, xyz);
        double fx = labCurve(xyz[0] / WHITE[0]);
        double fy = labCurve(xyz[1] / WHITE[1]);
        double fz = labCurve(xyz[2] / WHITE[2]);
        double l = 116 * fy - 16;
        xyz[0] = (float) l;
        xyz[1] = (float) (0.01 * l * 500 * (fx - fy));
        xyz[2] = (float) (0.01 * l * 200 * (fy - fz));
        return xyz;
    }

    private static double labCurve(double t) {
        double delta = 6.0 / 29.0;
        return t > delta * delta * delta ? Math.cbrt(t) : t / (3 * delta * delta) + 4.0 / 29.0;
    }

    private static double hyab(float[] a, float[] b) {
        double da = a[1] - b[1];
        double db = a[2] - b[2];
        return Math.abs(a[0] - b[0]) + Math.sqrt(da * da + db * db);
    }

    private static float[] contrastKernel(double b, int radius) {
        float[] kernel = new float[2 * radius + 1];
        double sum = 0;
        for (int i = -radius; i <= radius; i++) {
            double d = i / PIXELS_PER_DEGREE;
            kernel[i + radius] = (float) Math.exp(-Math.PI * Math.PI * d * d / b);
            sum += kernel[i + radius];
        }
        for (int i = 0; i < kernel.length; i++) {
            kernel[i] /= (float) sum;
        }
        return kernel;
    }

    /** The sum of the two-dimensional, not normalised kernel. */
    private static double kernelSum(double b, int radius) {
        double sum = 0;
        for (int i = -radius; i <= radius; i++) {
            double d = i / PIXELS_PER_DEGREE;
            sum += Math.exp(-Math.PI * Math.PI * d * d / b);
        }
        return sum * sum;
    }

    /** Returns the strength of edges and of points for each pixel, interleaved. */
    private static float[] features(float[] y, int width, int height) {
        double sd = 0.5 * FEATURE_WIDTH * PIXELS_PER_DEGREE;
        int radius = (int) Math.ceil(3 * sd);
        float[] gauss = new float[2 * radius + 1];
        float[] first = new float[2 * radius + 1];
        float[] second = new float[2 * radius + 1];
        double gaussSum = 0;
        double firstSum = 0;
        double positive = 0;
        double negative = 0;
        for (int i = -radius; i <= radius; i++) {
            double g = Math.exp(-i * i / (2 * sd * sd));
            double f = -i * g;
            double s = (i * i / (sd * sd) - 1) * g;
            gauss[i + radius] = (float) g;
            first[i + radius] = (float) f;
            second[i + radius] = (float) s;
            gaussSum += g;
            firstSum += Math.max(0, f);
            positive += Math.max(0, s);
            negative -= Math.min(0, s);
        }
        for (int i = 0; i < gauss.length; i++) {
            gauss[i] /= (float) gaussSum;
            first[i] /= (float) firstSum;
            second[i] /= (float) (second[i] > 0 ? positive : negative);
        }

        float[] normalized = new float[y.length];
        for (int i = 0; i < y.length; i++) {
            normalized[i] = (y[i] + 16) / 116;
        }
        float[] edgeX = convolve(normalized, width, height, first, gauss);
        float[] edgeY = convolve(normalized, width, height, gauss, first);
        float[] pointX = convolve(normalized, width, height, second, gauss);
        float[] pointY = convolve(normalized, width, height, gauss, second);
        float[] result = new float[2 * y.length];
        for (int i = 0; i < y.length; i++) {
            result[2 * i] = (float) Math.hypot(edgeX[i], edgeY[i]);
            result[2 * i + 1] = (float) Math.hypot(pointX[i], pointY[i]);
        }
        return result;
    }

    private static float[] blur(float[] source, int width, int height, float[] kernel) {
        return convolve(source, width, height, kernel, kernel);
    }

    /** Convolves with a separable kernel, repeating the border pixels. */
    private static float[] convolve(float[] source, int width, int height, float[] kernelX, float[] kernelY) {
        int radius = kernelX.length / 2;
        float[] rows = new float[source.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float sum = 0;
                for (int k = -radius; k <= radius; k++) {
                    int sx = Math.max(0, Math.min(width - 1, x + k));
                    sum += source[y * width + sx] * kernelX[k + radius];
                }
                rows[y * width + x] = sum;
            }
        }
        float[] result = new float[source.length];
        for (int y = 0; y < height; y++) {
            for (int k = -radius; k <= radius; k++) {
                int row = Math.max(0, Math.min(height - 1, y + k)) * width;
                float weight = kernelY[k + radius];
                for (int x = 0; x < width; x++) {
                    result[y * width + x] += rows[row + x] * weight;
                }
            }
        }
        return result;
    }
}
