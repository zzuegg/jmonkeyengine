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
package org.jmonkeyengine.screenshottests.framegraph;

import com.jme3.app.SimpleApplication;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.post.technique.AutoExposure;
import com.jme3.post.technique.ColorGrading;
import com.jme3.post.technique.ColorLookup;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture3D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Compares the colors of {@link ColorGrading} and {@link ColorLookup} with calculated ones. */
@Tag("integration")
class TestColorGrading {

    private static final int SIZE = 16;
    /** The techniques cut off brighter colors, which a 16 bit float could not hold. */
    private static final float LIMIT = 60000f;

    private final ColorGrading grading = new ColorGrading();
    private final ColorLookup lookup = new ColorLookup();
    private final List<Consumer<SimpleApplication>> steps = new ArrayList<>();
    private final List<float[]> expected = new ArrayList<>();
    private final List<String> names = new ArrayList<>();
    private FrameGraph graph;

    /** Fills the picture with a color, and expects another one. */
    private void add(String name, float[] color, float[] result, Runnable change) {
        steps.add(app -> {
            change.run();
            app.getViewPort().setBackgroundColor(new ColorRGBA(color[0], color[1], color[2], 1f));
        });
        expected.add(result);
        names.add(name + " " + color[0] + " " + color[1] + " " + color[2]);
    }

    private void check(float tolerance) throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, app -> {
            graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.COLOR_GRADING, grading);
            graph.setTechnique(RenderSlots.FINISHING, lookup);
            app.getViewPort().setPipeline(graph);
        }, steps);
        float worst = 0f;
        for (int i = 0; i < frames.size(); i++) {
            for (int c = 0; c < 3; c++) {
                float value = frames.get(i).get(SIZE / 2, SIZE / 2, c);
                float wanted = expected.get(i)[c];
                float difference = Math.abs(value - wanted) / Math.max(1f, Math.abs(wanted));
                worst = Math.max(worst, difference);
                assertTrue(difference <= tolerance,
                        names.get(i) + ", channel " + c + ": " + value + " instead of " + wanted);
            }
        }
        System.out.printf("grading: largest difference %.6f in %d colors%n", worst, frames.size());
    }

    private static float[] gray(float value) {
        return new float[]{value, value, value};
    }

    private static float[] times(float[] color, ColorRGBA factor) {
        return new float[]{color[0] * factor.r, color[1] * factor.g, color[2] * factor.b};
    }

    @Test
    void contrastKeepsMiddleGray() throws Exception {
        float[] values = {0f, 0.001f, 0.02f, 0.18f, 1f, 30f, 1000f};
        for (float value : values) {
            add("neutral", gray(value), gray(value), () -> { });
        }
        for (float contrast : new float[]{0.5f, 1.5f}) {
            for (float value : values) {
                float result = Math.min(LIMIT, 0.18f * FastMath.pow(value / 0.18f, contrast));
                add("contrast", gray(value), gray(result), () -> grading.setContrast(contrast));
            }
        }
        // The exposure turns 0.045 into middle gray.
        for (float value : values) {
            float result = Math.min(LIMIT, 0.045f * FastMath.pow(value / 0.045f, 1.5f));
            add("exposure", gray(value), gray(result), () -> {
                if (graph.getTechnique(RenderSlots.EXPOSURE) == null) {
                    AutoExposure exposure = new AutoExposure();
                    exposure.setLimits(2f, 2f);
                    graph.setTechnique(RenderSlots.EXPOSURE, exposure);
                }
            });
        }
        // Too bright for the image, and must not become infinite.
        add("very bright", gray(50000f), gray(LIMIT), () -> grading.setContrast(2f));
        check(0.002f);
    }

    @Test
    void saturationKeepsTheBrightness() throws Exception {
        float[][] colors = {{1f, 0f, 0f}, {0f, 1f, 0f}, {0f, 0f, 1f}, {0.3f, 0.5f, 0.1f}, {40f, 2f, 9f}};
        for (float saturation : new float[]{0f, 0.5f, 1.2f}) {
            for (float[] color : colors) {
                float brightness = 0.2126f * color[0] + 0.7152f * color[1] + 0.0722f * color[2];
                float[] result = new float[3];
                for (int c = 0; c < 3; c++) {
                    result[c] = Math.max(0f, brightness + saturation * (color[c] - brightness));
                }
                add("saturation", color, result, () -> grading.setSaturation(saturation));
            }
        }
        check(0.002f);
    }

    /** Light of a color temperature must look white with that setting. */
    @Test
    void whiteBalanceTurnsLightWhite() throws Exception {
        // Published coordinates of glowing bodies in the CIE 1931 diagram.
        float[] neutral = toRgb(0.3135f, 0.3237f);
        float[][] lights = {{3000f, 0.4369f, 0.4041f}, {4000f, 0.3805f, 0.3768f}, {10000f, 0.2807f, 0.2884f}};
        for (float[] light : lights) {
            add("light of " + light[0] + " kelvin", toRgb(light[1], light[2]), neutral,
                    () -> grading.setTemperature(light[0]));
        }
        check(0.01f);
    }

    @Test
    void tintAndTemperatureHaveTheRightDirection() throws Exception {
        for (int i = 0; i < 4; i++) {
            int step = i;
            steps.add(app -> {
                app.getViewPort().setBackgroundColor(new ColorRGBA(0.5f, 0.5f, 0.5f, 1f));
                grading.setTemperature(step == 0 ? 9000f : step == 1 ? 4500f : 6500f);
                grading.setTint(step == 2 ? 1f : step == 3 ? -1f : 0f);
            });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, app -> {
            graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.COLOR_GRADING, grading);
            app.getViewPort().setPipeline(graph);
        }, steps);
        float[][] colors = new float[4][];
        for (int i = 0; i < 4; i++) {
            HdrRenderer.Frame frame = frames.get(i);
            colors[i] = new float[]{frame.get(8, 8, 0), frame.get(8, 8, 1), frame.get(8, 8, 2)};
        }
        assertTrue(colors[0][0] > colors[0][2] * 1.1f, "warm");
        assertTrue(colors[1][0] < colors[1][2] * 0.9f, "cold");
        assertTrue(colors[2][1] < Math.min(colors[2][0], colors[2][2]) * 0.97f, "magenta");
        assertTrue(colors[3][1] > Math.max(colors[3][0], colors[3][2]) * 1.03f, "green");
    }

    private static float[] toRgb(float x, float y) {
        float bigX = x / y;
        float bigZ = (1f - x - y) / y;
        return new float[]{3.2409699f * bigX - 1.5373832f - 0.4986108f * bigZ,
                -0.9692436f * bigX + 1.8759675f + 0.0415551f * bigZ,
                0.0556301f * bigX - 0.2039770f + 1.0569715f * bigZ};
    }

    @Test
    void colorsOfShadowsAndHighlights() throws Exception {
        ColorRGBA shadows = new ColorRGBA(0.5f, 0.8f, 2f, 1f);
        ColorRGBA midtones = new ColorRGBA(1f, 1.1f, 0.9f, 1f);
        ColorRGBA highlights = new ColorRGBA(2f, 1f, 0.5f, 1f);
        Runnable change = () -> {
            grading.setShadows(shadows);
            grading.setMidtones(midtones);
            grading.setHighlights(highlights);
        };
        add("shadows", gray(0.01f), times(gray(0.01f), shadows), change);
        add("midtones", gray(0.18f), times(gray(0.18f), midtones), change);
        add("highlights", gray(2f), times(gray(2f), highlights), change);
        check(0.002f);
    }

    /** With the strongest settings, a brighter gray must never become darker than another one. */
    @Test
    void gradientsStayInOrder() throws Exception {
        int count = 100;
        for (int run = 0; run < 2; run++) {
            float dark = run == 0 ? 2f : 0.5f;
            for (int i = 0; i < count; i++) {
                float value = 0.18f * FastMath.pow(2f, (i - count / 2) * 0.08f);
                steps.add(app -> {
                    grading.setShadows(new ColorRGBA(dark, dark, dark, 1f));
                    grading.setMidtones(new ColorRGBA(1f / dark, 1f / dark, 1f / dark, 1f));
                    grading.setHighlights(new ColorRGBA(dark, dark, dark, 1f));
                    app.getViewPort().setBackgroundColor(new ColorRGBA(value, value, value, 1f));
                });
            }
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, app -> {
            graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.COLOR_GRADING, grading);
            app.getViewPort().setPipeline(graph);
        }, steps);
        for (int i = 1; i < frames.size(); i++) {
            if (i != count) {
                float before = frames.get(i - 1).get(8, 8, 1);
                assertTrue(frames.get(i).get(8, 8, 1) >= before * 0.998f, "step " + i);
            }
        }
    }

    @Test
    void lookupFindsTheColors() throws Exception {
        float[][] colors = {{0f, 0f, 0f}, {1f, 1f, 1f}, {0.5f, 0.5f, 0.5f}, {0.9f, 0.4f, 0.1f}, {0.9f, 0.1f, 0.4f},
                {0.4f, 0.9f, 0.1f}, {0.1f, 0.9f, 0.4f}, {0.4f, 0.1f, 0.9f}, {0.1f, 0.4f, 0.9f}, {0.003f, 0.02f, 0.2f},
                {3f, 0.2f, 0.7f}};
        // Exact also between the entries, because these changes are linear.
        List<UnaryOperator<float[]>> looks = new ArrayList<>();
        looks.add(c -> c);
        looks.add(c -> new float[]{c[2], c[0], c[1]});
        looks.add(c -> new float[]{1f - c[0], 0.5f * c[1] + 0.25f, 0.3f * c[0] + 0.7f * c[2]});
        for (int size : new int[]{2, 17, 33}) {
            for (UnaryOperator<float[]> look : looks) {
                Texture table = createTable(size, look);
                for (float strength : new float[]{1f, 0.25f, 0f}) {
                    for (float[] color : colors) {
                        float[] encoded = new float[3];
                        for (int c = 0; c < 3; c++) {
                            encoded[c] = encode(Math.min(1f, color[c]));
                        }
                        float[] changed = look.apply(encoded);
                        float[] result = new float[3];
                        for (int c = 0; c < 3; c++) {
                            result[c] = strength == 0f ? color[c]
                                    : decode(encoded[c] + strength * (changed[c] - encoded[c]));
                        }
                        add("table of size " + size + " with strength " + strength, color, result, () -> {
                            lookup.setTable(table);
                            lookup.setStrength(strength);
                        });
                    }
                }
            }
        }
        check(0.002f);
    }

    /** A table that only makes gray darker or brighter must not give it a color. */
    @Test
    void lookupKeepsGrayFreeOfColor() throws Exception {
        Texture table = createTable(9, c -> new float[]{c[0] * c[0], c[1] * c[1], c[2] * c[2]});
        for (int i = 0; i <= 60; i++) {
            float value = i / 60f;
            steps.add(app -> {
                lookup.setTable(table);
                app.getViewPort().setBackgroundColor(new ColorRGBA(value, value, value, 1f));
            });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, app -> {
            graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.FINISHING, lookup);
            app.getViewPort().setPipeline(graph);
        }, steps);
        for (int i = 0; i <= 60; i++) {
            HdrRenderer.Frame frame = frames.get(i);
            float encoded = encode(i / 60f);
            assertEquals(frame.get(8, 8, 0), frame.get(8, 8, 1), 1e-4f);
            assertEquals(frame.get(8, 8, 0), frame.get(8, 8, 2), 1e-4f);
            // A straight line between the entries of a square is off by at most 1 / 8² / 4.
            assertEquals(encoded * encoded, encode(frame.get(8, 8, 1)), 1f / 256f + 0.001f);
        }
    }

    private static Texture createTable(int size, UnaryOperator<float[]> look) {
        ByteBuffer data = BufferUtils.createByteBuffer(size * size * size * 8);
        for (int i = 0; i < size * size * size; i++) {
            float[] color = look.apply(new float[]{i % size / (size - 1f), i / size % size / (size - 1f),
                    i / size / size / (size - 1f)});
            for (float value : color) {
                data.putShort(FastMath.convertFloatToHalf(value));
            }
            data.putShort(FastMath.convertFloatToHalf(1f));
        }
        data.flip();
        return new Texture3D(new Image(Image.Format.RGBA16F, size, size, size, new ArrayList<>(List.of(data)), null,
                ColorSpace.Linear));
    }

    private static float encode(float value) {
        return value < 0.0031308f ? value * 12.92f : 1.055f * FastMath.pow(value, 1f / 2.4f) - 0.055f;
    }

    private static float decode(float value) {
        return value < 0.04045f ? value / 12.92f : FastMath.pow((value + 0.055f) / 1.055f, 2.4f);
    }
}
