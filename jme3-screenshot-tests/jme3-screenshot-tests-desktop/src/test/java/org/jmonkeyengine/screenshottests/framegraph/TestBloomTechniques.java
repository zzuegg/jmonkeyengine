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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.post.technique.Bloom;
import com.jme3.post.technique.FftBloom;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.ThresholdBloom;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Quad;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Measures the glow of single lights. */
@Tag("integration")
class TestBloomTechniques {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;

    private Geometry light;
    private FrameGraph graph;

    private void setUp(SimpleApplication app) {
        app.getViewPort().setBackgroundColor(new ColorRGBA(0f, 0f, 0f, 1f));
        app.getCamera().setParallelProjection(true);
        app.getCamera().setFrustum(1f, 100f, -WIDTH / 2f, WIDTH / 2f, HEIGHT / 2f, -HEIGHT / 2f);
        light = new Geometry("Light", new Quad(1f, 1f));
        light.setMaterial(new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md"));
        app.getRootNode().attachChild(light);
        graph = new FrameGraph(app.getAssetManager());
        app.getViewPort().setPipeline(graph);
    }

    /** Shows a square light, with its center and size in pixels. */
    private void light(float x, float y, float size, float brightness) {
        // The camera looks along the negative z axis, so x points to the right.
        light.setLocalScale(size);
        light.setLocalTranslation(x - size / 2f - WIDTH / 2f, y - size / 2f - HEIGHT / 2f, 0f);
        light.getMaterial().setColor("Color", new ColorRGBA(brightness, brightness, brightness, 1f));
    }

    private Bloom use(Bloom bloom, boolean stabilized) {
        bloom.setIntensity(1f);
        bloom.setStabilized(stabilized);
        graph.setTechnique(RenderSlots.BLOOM, bloom);
        return bloom;
    }

    @Test
    void glowKeepsTheAmountAndThePositionOfTheLight() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        List<Supplier<Bloom>> blooms = List.of(MipBloom::new, FftBloom::new);
        for (Supplier<Bloom> bloom : blooms) {
            steps.add(app -> {
                light(320f, 180f, 8f, 100f);
                use(bloom.get(), false);
            });
            steps.add(app -> light(4f, 180f, 8f, 100f));
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        for (int i = 0; i < blooms.size(); i++) {
            String name = blooms.get(i).get().toString();
            Frame center = frames.get(i * 2);
            center.save(name + "-light", 1f);
            for (int channel = 0; channel < 3; channel++) {
                double[] m = center.measure(channel);
                System.out.printf("%s channel %d: light %.0f, center %.2f %.2f%n", name, channel, m[0], m[1], m[2]);
                assertEquals(6400, m[0], 6400 * 0.05, name + " changes the amount of light");
                assertEquals(320, m[1], 1.5, name + " moves the light horizontally");
                assertEquals(180, m[2], 1.5, name + " moves the light vertically");
            }
            Frame edge = frames.get(i * 2 + 1);
            float near = edge.get(20, 180, 1);
            float opposite = 0f;
            for (int y = 0; y < HEIGHT; y++) {
                opposite = Math.max(opposite, edge.get(WIDTH - 1, y, 1));
            }
            System.out.printf("%s edge: near %.4f, opposite %.6f%n", name, near, opposite);
            assertTrue(opposite < near * 0.01f, name + " glows on the opposite side");
        }
    }

    @Test
    void glowOfASmallMovingLightIsSteady() throws Exception {
        int count = 32;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        List<Supplier<Bloom>> blooms = List.of(MipBloom::new, FftBloom::new, ThresholdBloom::new);
        for (Supplier<Bloom> bloom : blooms) {
            for (int i = 0; i < count; i++) {
                int step = i;
                steps.add(app -> {
                    if (step == 0) {
                        use(bloom.get(), true);
                    }
                    // Three pixels wide, moving by an eighth of a pixel per frame.
                    light(300f + step * 0.125f, 180f + step * 0.05f, 3f, 50f);
                });
            }
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        for (int b = 0; b < blooms.size(); b++) {
            double min = Double.MAX_VALUE;
            double max = 0;
            double largestStep = 0;
            double previous = -1;
            for (int i = 0; i < count; i++) {
                double glow = 0;
                // Only the glow around the light, not the light itself.
                Frame frame = frames.get(b * count + i);
                for (int y = 100; y < 260; y++) {
                    for (int x = 220; x < 380; x++) {
                        if (Math.hypot(x - 300 - i * 0.125, y - 180 - i * 0.05) > 12) {
                            glow += frame.get(x, y, 1);
                        }
                    }
                }
                min = Math.min(min, glow);
                max = Math.max(max, glow);
                if (previous > 0) {
                    largestStep = Math.max(largestStep, Math.abs(glow / previous - 1));
                }
                previous = glow;
            }
            String name = blooms.get(b).get().toString();
            System.out.printf("%s flicker: range %.1f%%, largest step %.1f%%%n", name,
                    (max / min - 1) * 100, largestStep * 100);
            assertTrue(max / min < 1.1, name + " flickers");
        }
    }

    @Test
    void evenImageStaysEvenUpToTheBorders() throws Exception {
        List<Supplier<Bloom>> blooms = List.of(MipBloom::new, FftBloom::new);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (Supplier<Bloom> bloom : blooms) {
            steps.add(app -> {
                light(320f, 180f, 1000f, 2f);
                use(bloom.get(), true);
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        for (int i = 0; i < blooms.size(); i++) {
            for (int p = 0; p < WIDTH * HEIGHT; p++) {
                // The FFT bloom has slightly tinted corners, at most 0.2% at its default intensity.
                assertEquals(2f, frames.get(i).rgba[p * 4], 0.07f, blooms.get(i).get() + " at pixel " + p);
            }
        }
    }

    @Test
    void neonGlowNeedsBrightThings() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> {
            light(320f, 180f, 40f, 0.45f);
            use(new ThresholdBloom(), true);
        });
        for (Quality quality : Quality.values()) {
            steps.add(app -> {
                light(320f, 180f, 40f, 5f);
                graph.setQuality(quality);
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        assertEquals(0f, frames.get(0).get(350, 180, 1), 0f);
        double usual = frames.get(2).measure(1)[0];
        for (Quality quality : Quality.values()) {
            Frame frame = frames.get(1 + quality.ordinal());
            frame.save("neon-" + quality, 1f);
            double[] m = frame.measure(1);
            System.out.printf("neon %s: light %.0f, 10 pixels away %.4f%n", quality, m[0], frame.get(350, 180, 1));
            assertTrue(frame.get(350, 180, 1) > 0.1f, quality + " does not glow");
            assertEquals(usual, m[0], usual * 0.05, quality + " glows differently");
            assertEquals(320, m[1], 1, quality + " glows to one side");
            assertEquals(180, m[2], 1, quality + " glows to one side");
        }
    }

    @Test
    void brokenPixelsDoNotSpread() throws Exception {
        List<Supplier<Bloom>> blooms = List.of(MipBloom::new, FftBloom::new, ThresholdBloom::new);
        // The first one becomes infinite in a 16 bit texture.
        float[] broken = {1e30f, -1f};
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (Supplier<Bloom> bloom : blooms) {
            for (float value : broken) {
                steps.add(app -> {
                    light(320f, 180f, 4f, value);
                    use(bloom.get(), true);
                });
            }
        }
        for (Frame frame : HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps)) {
            for (float value : frame.rgba) {
                assertTrue(value >= 0f && value < 61000f, "value " + value);
            }
        }
    }

    @Test
    void extremeViewPortShapes() throws Exception {
        for (int[] size : new int[][]{{1200, 4}, {4, 400}, {1, 1}}) {
            List<Frame> frames = HdrRenderer.render(size[0], size[1], this::setUp, List.of(
                    app -> {
                        light(320f, 180f, 1000f, 2f);
                        use(new MipBloom(), true);
                    },
                    app -> use(new FftBloom(), true),
                    app -> use(new ThresholdBloom(), true)));
            assertEquals(3, frames.size());
        }
    }
}
