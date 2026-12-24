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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.LensEffects;
import com.jme3.post.technique.LensFlares;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Quad;
import com.jme3.system.NanoTimer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Compares vignette, color fringes, film grain and lens flares with their formulas. */
@Tag("integration")
class TestLensEffects {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;

    private FrameGraph graph;

    /** Makes the length of a frame independent of the computer. */
    private static final class Clock extends NanoTimer {
        @Override
        public float getTimePerFrame() {
            return 1f / 60f;
        }

        @Override
        public float getFrameRate() {
            return 60f;
        }
    }

    /** One unit is one pixel, with 0 at the lower left corner. */
    private void setUp(SimpleApplication app) {
        app.setTimer(new Clock());
        app.getCamera().setParallelProjection(true);
        app.getCamera().setLocation(new Vector3f(WIDTH / 2f, HEIGHT / 2f, 10f));
        app.getCamera().lookAtDirection(new Vector3f(0f, 0f, -1f), Vector3f.UNIT_Y);
        app.getCamera().setFrustum(1f, 100f, -WIDTH / 2f, WIDTH / 2f, HEIGHT / 2f, -HEIGHT / 2f);
        graph = new FrameGraph(app.getAssetManager());
        app.getViewPort().setPipeline(graph);
    }

    private static Geometry add(SimpleApplication app, float brightness, float x, float y, float width, float height) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", new ColorRGBA(brightness, brightness, brightness, 1f));
        Geometry geometry = new Geometry("Area", new Quad(width, height));
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, 0f);
        app.getRootNode().attachChild(geometry);
        return geometry;
    }

    private static LensEffects create(float vignette, float fringes, float grain, Quality quality) {
        LensEffects result = new LensEffects();
        result.setVignette(vignette);
        result.setFringes(fringes);
        result.setGrain(grain);
        result.setQuality(quality);
        return result;
    }

    @Test
    void cornersAreDarkerAsInALens() throws Exception {
        float vignette = 0.6f;
        HdrRenderer.Frame frame = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            add(app, 0.5f, 0f, 0f, WIDTH, HEIGHT);
            graph.setTechnique(RenderSlots.LENS_EFFECTS, create(vignette, 0f, 0f, Quality.MEDIUM));
        }, List.of(app -> { })).get(0);
        frame.save("lens-vignette", 1f);
        double tangent2 = 1.0 / Math.sqrt(1.0 - vignette) - 1.0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                double distance2 = (Math.pow(x + 0.5 - WIDTH / 2.0, 2) + Math.pow(y + 0.5 - HEIGHT / 2.0, 2))
                        / (WIDTH * WIDTH / 4.0 + HEIGHT * HEIGHT / 4.0);
                double angle = Math.atan(Math.sqrt(tangent2 * distance2));
                assertEquals(0.5 * Math.pow(Math.cos(angle), 4), frame.get(x, y, 1), 0.001, x + ", " + y);
            }
        }
        assertEquals(0.5 * (1.0 - vignette), frame.get(0, 0, 0), 0.003);
    }

    /** Red moves away from the center and blue towards it, by the square of the distance. */
    @ParameterizedTest
    @EnumSource(Quality.class)
    void fringesGrowTowardsTheCorners(Quality quality) throws Exception {
        float fringes = 0.02f;
        int[] bars = {WIDTH / 2 - 2, 420, 520, 600};
        HdrRenderer.Frame frame = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            for (int bar : bars) {
                add(app, 0.5f, bar, 0f, 4f, HEIGHT);
            }
            graph.setTechnique(RenderSlots.LENS_EFFECTS, create(0f, fringes, 0f, quality));
        }, List.of(app -> { })).get(0);
        frame.save("lens-fringes-" + quality, 1f);
        double corner2 = (WIDTH * WIDTH + HEIGHT * HEIGHT) / 4.0;
        for (int bar : bars) {
            double[] centers = new double[3];
            for (int channel = 0; channel < 3; channel++) {
                double sum = 0;
                double light = 0;
                for (int x = bar - 25; x < Math.min(bar + 29, WIDTH); x++) {
                    double value = frame.get(x, HEIGHT / 2, channel);
                    sum += value * (x + 0.5);
                    light += value;
                }
                centers[channel] = sum / light;
                assertEquals(2.0, light, 0.1, "light of the bar at " + bar);
            }
            double distance = bar + 2 - WIDTH / 2.0;
            double expected = fringes * HEIGHT * distance * distance / corner2;
            System.out.printf("%s fringes at %d: red %.2f, green %.2f, blue %.2f from the bar, truth %.2f%n", quality, bar,
                    centers[0] - bar - 2, centers[1] - bar - 2, centers[2] - bar - 2, expected);
            assertEquals(bar + 2, centers[1], 0.15);
            // Red is taken from closer to the center, so its picture is larger.
            assertEquals(expected, centers[0] - centers[1], 0.4);
            assertEquals(expected, centers[1] - centers[2], 0.4);
        }
    }

    /** Grain has the strength that was set, in the middle tones, and never changes the brightness. */
    @ParameterizedTest
    @EnumSource(Quality.class)
    void grainKeepsTheBrightness(Quality quality) throws Exception {
        float grain = 0.05f;
        float[] tones = {0f, 0.05f, 0.21763764f, 0.6f, 1f};
        int count = 12;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            steps.add(app -> { });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            for (int i = 0; i < tones.length; i++) {
                add(app, tones[i], i * WIDTH / tones.length, 0f, WIDTH / tones.length, HEIGHT);
            }
            graph.setTechnique(RenderSlots.LENS_EFFECTS, create(0f, 0f, grain, quality));
        }, steps);
        frames.get(0).save("lens-grain-" + quality, 1f);
        int changes = 0;
        for (int i = 0; i < count; i++) {
            HdrRenderer.Frame frame = frames.get(i);
            for (int tone = 0; tone < tones.length; tone++) {
                double sum = 0;
                double displayed = 0;
                double squares = 0;
                int pixels = 0;
                for (int y = 0; y < HEIGHT; y++) {
                    for (int x = tone * WIDTH / tones.length; x < (tone + 1) * WIDTH / tones.length; x++) {
                        double value = frame.get(x, y, 0);
                        double onDisplay = Math.pow(value, 1 / 2.2);
                        sum += value;
                        displayed += onDisplay;
                        squares += onDisplay * onDisplay;
                        pixels++;
                    }
                }
                double deviation = Math.sqrt(Math.max(squares / pixels - Math.pow(displayed / pixels, 2), 0));
                double brightness = Math.pow(tones[tone], 1 / 2.2);
                double truth = grain * 4 * brightness * (1 - brightness);
                if (i == 0) {
                    System.out.printf("%s grain at %.2f: light %.5f, deviation %.4f, truth %.4f%n", quality, tones[tone],
                            sum / pixels, deviation, truth);
                }
                assertEquals(tones[tone], sum / pixels, tones[tone] * 0.01 + 1e-4, "brightness");
                assertEquals(truth, deviation, truth * 0.12 + 0.001, "strength");
            }
            if (i > 0 && !Arrays.equals(frame.rgba, frames.get(i - 1).rgba)) {
                changes++;
            }
        }
        // 24 times a second.
        assertTrue(changes >= 4 && changes <= 5, "changes: " + changes);
    }

    @Test
    void nothingChangesWithEverythingOff() throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            add(app, 0.5f, 100f, 100f, 300f, 100f);
        }, List.of(app -> { }, app -> {
            LensFlares flares = new LensFlares();
            flares.setIntensity(0f);
            graph.setTechnique(RenderSlots.LENS_FLARES, flares);
            graph.setTechnique(RenderSlots.LENS_EFFECTS, create(0f, 0f, 0f, Quality.MEDIUM));
        }));
        assertArrayEquals(frames.get(0).rgba, frames.get(1).rgba);
    }

    /** A lamp at the edge must not smear over the borders of the smaller reflections. */
    @Test
    void lampsAtTheEdgeLeaveNoBars() throws Exception {
        HdrRenderer.Frame frame = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            add(app, 20000f, WIDTH / 2f + 98f, HEIGHT * 0.97f - 2f, 4f, 4f);
            LensFlares flares = new LensFlares();
            flares.setIntensity(1f);
            graph.setTechnique(RenderSlots.LENS_FLARES, flares);
        }, List.of(app -> { })).get(0);
        frame.save("lens-flares-edge", 0.05f);
        int x = (int) (WIDTH / 2 + 0.35 * 100);
        double reflection = frame.get(x, (int) (HEIGHT * (0.5 + 0.35 * 0.47)), 2);
        double outside = frame.get(x, (int) (HEIGHT * 0.75), 2);
        System.out.printf("flare at the edge: %.3f, and %.3f outside of it%n", reflection, outside);
        assertTrue(reflection > 0.5, "there is no flare");
        assertTrue(outside < reflection * 0.05, "there is a bar: " + outside);
    }

    /** A second view must not make the grain change more often. */
    @Test
    void grainKeepsItsSpeedWithTwoViews() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            int now = i;
            steps.add(app -> {
                if (now == 3) {
                    app.getRenderManager().createPreView("Second", app.getCamera().clone()).setPipeline(graph);
                }
            });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            add(app, 0.2f, 0f, 0f, WIDTH, HEIGHT);
            graph.setTechnique(RenderSlots.LENS_EFFECTS, create(0f, 0f, 0.05f, Quality.MEDIUM));
        }, steps);
        int changes = 0;
        for (int i = 6; i < frames.size(); i++) {
            changes += Arrays.equals(frames.get(i).rgba, frames.get(i - 1).rgba) ? 0 : 1;
        }
        // 24 frames of 1/60 s
        System.out.println("grain changes with two views: " + changes);
        assertTrue(changes >= 9 && changes <= 10, "changes: " + changes);
    }

    /** Saturated and very bright colors must keep their light, too. */
    @Test
    void grainKeepsTheLightOfColors() throws Exception {
        ColorRGBA[] colors = {new ColorRGBA(1f, 0f, 0f, 1f), new ColorRGBA(0.9f, 0.1f, 0f, 1f),
            new ColorRGBA(0f, 0f, 0.8f, 1f), new ColorRGBA(0.002f, 0.002f, 0.002f, 1f)};
        HdrRenderer.Frame frame = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            for (int i = 0; i < colors.length; i++) {
                add(app, 0f, i * WIDTH / 4f, 0f, WIDTH / 4f, HEIGHT).getMaterial().setColor("Color", colors[i]);
            }
            graph.setTechnique(RenderSlots.LENS_EFFECTS, create(0f, 0f, 0.1f, Quality.MEDIUM));
        }, List.of(app -> { })).get(0);
        for (int i = 0; i < colors.length; i++) {
            int channel = colors[i].b > colors[i].r ? 2 : 0;
            double truth = colors[i].toArray(null)[channel];
            double sum = 0;
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = i * WIDTH / 4; x < (i + 1) * WIDTH / 4; x++) {
                    sum += frame.get(x, y, channel);
                }
            }
            double light = sum / (WIDTH / 4 * HEIGHT);
            System.out.printf("grain on color %d: light %.5f, truth %.5f%n", i, light, truth);
            assertEquals(truth, light, truth * 0.01);
        }
    }

    /**
     * The reflections of a lamp must be where the lens puts them. While the lamp moves by parts of
     * a pixel, their light must not flicker.
     */
    @ParameterizedTest
    @EnumSource(Quality.class)
    void flaresFollowTheLamp(Quality quality) throws Exception {
        float[] magnifications = {-0.45f, -1.3f};
        int count = 24;
        Geometry[] lamp = new Geometry[1];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            float x = 440f + i * 0.37f;
            steps.add(app -> lamp[0].setLocalTranslation(x, 230f, 0f));
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            lamp[0] = add(app, 2000f, 0f, 0f, 4f, 4f);
            LensFlares flares = new LensFlares();
            flares.setIntensity(1f);
            flares.setQuality(quality);
            graph.setTechnique(RenderSlots.LENS_FLARES, flares);
        }, steps);
        frames.get(0).save("lens-flares-" + quality, 0.05f);
        for (float magnification : magnifications) {
            double[] light = new double[count];
            double largestError = 0;
            for (int i = 0; i < count; i++) {
                double centerX = WIDTH / 2.0 + magnification * (442.0 + i * 0.37 - WIDTH / 2.0);
                double centerY = HEIGHT / 2.0 + magnification * (232.0 - HEIGHT / 2.0);
                double radius = 0.035 * HEIGHT * Math.abs(magnification) + 10;
                double sumX = 0;
                double sumY = 0;
                for (int y = (int) (centerY - radius); y <= centerY + radius; y++) {
                    for (int x = (int) (centerX - radius); x <= centerX + radius; x++) {
                        double value = frames.get(i).get(x, y, 1);
                        light[i] += value;
                        sumX += value * (x + 0.5);
                        sumY += value * (y + 0.5);
                    }
                }
                largestError = Math.max(largestError,
                        Math.hypot(sumX / light[i] - centerX, sumY / light[i] - centerY));
            }
            double flicker = 0;
            for (int i = 1; i < count - 1; i++) {
                flicker = Math.max(flicker, Math.abs(light[i - 1] - 2 * light[i] + light[i + 1]) / light[i]);
            }
            System.out.printf("%s flare %.2f: truth is up to %.2f pixels away, light jumps by up to %.4f%n", quality,
                    magnification, largestError, flicker);
            assertTrue(light[0] > 1.0, "there is no flare");
            assertTrue(largestError < 2.0, "wrong place by " + largestError);
            assertTrue(flicker < 0.02, "flicker: " + flicker);
        }
    }
}
