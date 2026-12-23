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
package com.jme3.terrain.vegetation;

import com.jme3.math.FastMath;

/**
 * One picture of an {@link Impostor}, while it is being made.
 */
final class ImpostorFrame {

    private static final int COMPONENTS = 8;
    private static final float ALPHA_THRESHOLD = 0.5f;

    private final int size;
    /**
     * Linear color, surface (normal X, normal Y, depth, translucency) and normal Z, multiplied by
     * alpha.
     */
    private final float[] values;
    private final float[] alpha;

    private ImpostorFrame(int size) {
        this.size = size;
        this.values = new float[size * size * COMPONENTS];
        this.alpha = new float[size * size];
    }

    /**
     * @param colors the colors in sRGB, with alpha
     * @param surfaces the normal, depth and translucency
     */
    ImpostorFrame(int size, byte[] colors, byte[] surfaces) {
        this(size);
        for (int i = 0; i < size * size; i++) {
            if ((colors[4 * i + 3] & 0xFF) < 128) {
                continue;
            }
            alpha[i] = 1f;
            for (int c = 0; c < 3; c++) {
                values[COMPONENTS * i + c] = toLinear((colors[4 * i + c] & 0xFF) / 255f);
            }
            for (int c = 0; c < 4; c++) {
                values[COMPONENTS * i + 3 + c] = (surfaces[4 * i + c] & 0xFF) / 255f;
            }
            float normalX = 2f * values[COMPONENTS * i + 3] - 1f;
            float normalY = 2f * values[COMPONENTS * i + 4] - 1f;
            values[COMPONENTS * i + 7] = FastMath.sqrt(
                    Math.max(0f, 1f - normalX * normalX - normalY * normalY));
        }
    }

    private static float toLinear(float value) {
        return value <= 0.04045f ? value / 12.92f : FastMath.pow((value + 0.055f) / 1.055f, 2.4f);
    }

    private static float toSrgb(float value) {
        return value <= 0.0031308f ? value * 12.92f
                : 1.055f * FastMath.pow(value, 1f / 2.4f) - 0.055f;
    }

    /**
     * Averages blocks of pixels.
     */
    ImpostorFrame shrink(int factor) {
        ImpostorFrame result = new ImpostorFrame(size / factor);
        float weight = 1f / (factor * factor);
        for (int y = 0; y < result.size * factor; y++) {
            for (int x = 0; x < result.size * factor; x++) {
                int source = y * size + x;
                int target = y / factor * result.size + x / factor;
                result.alpha[target] += weight * alpha[source];
                for (int c = 0; c < COMPONENTS; c++) {
                    result.values[COMPONENTS * target + c]
                            += weight * values[COMPONENTS * source + c];
                }
            }
        }
        return result;
    }

    /**
     * Creates smaller versions, each covering the same area as this one after the alpha test.
     *
     * @return the levels, starting with this one
     */
    ImpostorFrame[] createMipmaps(int numLevels) {
        ImpostorFrame[] levels = new ImpostorFrame[numLevels];
        levels[0] = this;
        for (int i = 1; i < numLevels; i++) {
            levels[i] = levels[i - 1].shrink(2);
        }
        for (int i = numLevels - 2; i >= 0; i--) {
            levels[i].fillGaps(levels[i + 1]);
        }
        float total = 0f;
        for (float value : alpha) {
            total += value;
        }
        for (ImpostorFrame level : levels) {
            level.scaleAlpha(total / alpha.length);
        }
        return levels;
    }

    /**
     * Gives transparent pixels the color of their surroundings, because the texture filter mixes
     * it into the edges. Also undoes the multiplication by alpha.
     *
     * @param coarser the next mipmap level, whose gaps were not filled yet if it is the last one
     */
    private void fillGaps(ImpostorFrame coarser) {
        if (coarser.size <= 4) {
            coarser.fillLastLevel();
        }
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int target = y * size + x;
                int source = y / 2 * coarser.size + x / 2;
                float a = alpha[target];
                for (int c = 0; c < COMPONENTS; c++) {
                    int index = COMPONENTS * target + c;
                    values[index] = a > 1e-3f ? values[index] / a
                            : coarser.values[COMPONENTS * source + c];
                }
            }
        }
    }

    private void fillLastLevel() {
        float[] average = new float[COMPONENTS];
        float total = 1e-6f;
        for (int i = 0; i < alpha.length; i++) {
            total += alpha[i];
            for (int c = 0; c < COMPONENTS; c++) {
                average[c] += values[COMPONENTS * i + c];
            }
        }
        for (int i = 0; i < alpha.length; i++) {
            for (int c = 0; c < COMPONENTS; c++) {
                int index = COMPONENTS * i + c;
                values[index] = alpha[i] > 1e-3f ? values[index] / alpha[i] : average[c] / total;
            }
        }
    }

    /**
     * Scales alpha until the given fraction of the pixels passes the alpha test.
     */
    private void scaleAlpha(float coverage) {
        if (coverage <= 0f) {
            return;
        }
        float low = 0f;
        float high = 8f;
        for (int i = 0; i < 12; i++) {
            float scale = 0.5f * (low + high);
            int count = 0;
            for (float value : alpha) {
                if (value * scale >= ALPHA_THRESHOLD) {
                    count++;
                }
            }
            if (count > coverage * alpha.length) {
                high = scale;
            } else {
                low = scale;
            }
        }
        float scale = FastMath.clamp(0.5f * (low + high), 0.5f, 6f);
        for (int i = 0; i < alpha.length; i++) {
            alpha[i] = Math.min(1f, alpha[i] * scale);
        }
    }

    /**
     * Copies the picture into its place in the textures.
     */
    void store(byte[] colors, byte[] surfaces, int width, int column, int row) {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int source = y * size + x;
                int target = 4 * ((row * size + y) * width + column * size + x);
                // Where the original has many different normals, their average is shorter than 1,
                // and the surface reflects less light than a smooth one would.
                float normalX = 2f * values[COMPONENTS * source + 3] - 1f;
                float normalY = 2f * values[COMPONENTS * source + 4] - 1f;
                float normalZ = values[COMPONENTS * source + 7];
                float length = FastMath.sqrt(
                        normalX * normalX + normalY * normalY + normalZ * normalZ);
                float brightness = Math.min(1f, length);
                for (int c = 0; c < 3; c++) {
                    colors[target + c]
                            = toByte(toSrgb(brightness * values[COMPONENTS * source + c]));
                }
                if (length > 1e-3f) {
                    normalX /= length;
                    normalY /= length;
                }
                colors[target + 3] = toByte(alpha[source]);
                surfaces[target] = toByte(0.5f + 0.5f * normalX);
                surfaces[target + 1] = toByte(0.5f + 0.5f * normalY);
                surfaces[target + 2] = toByte(values[COMPONENTS * source + 5]);
                surfaces[target + 3] = toByte(values[COMPONENTS * source + 6]);
            }
        }
    }

    private static byte toByte(float value) {
        return (byte) Math.round(255f * FastMath.saturate(value));
    }
}
