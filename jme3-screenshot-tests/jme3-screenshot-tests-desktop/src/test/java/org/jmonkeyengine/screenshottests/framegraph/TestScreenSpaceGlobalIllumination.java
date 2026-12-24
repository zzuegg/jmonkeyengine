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
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.ScreenSpaceGlobalIllumination;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares bounced light from the image with path tracing, and checks it for noise and trails.
 */
@Tag("integration")
class TestScreenSpaceGlobalIllumination {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    private static final ColorRGBA WHITE = new ColorRGBA(0.7f, 0.7f, 0.7f, 1f);
    private static final ColorRGBA RED = new ColorRGBA(0.7f, 0.08f, 0.05f, 1f);
    private static final ColorRGBA GREEN = new ColorRGBA(0.08f, 0.6f, 0.1f, 1f);

    private final ScreenSpaceGlobalIllumination illumination = new ScreenSpaceGlobalIllumination();
    private final DirectionalLight sun = new DirectionalLight(new Vector3f(-0.35f, -1f, -0.45f).normalizeLocal(),
            new ColorRGBA(12f, 11f, 9f, 1f));
    private FrameGraph graph;
    private Node boxes;

    /** A corner where all surfaces that reflect light are in the image. */
    private PathTracedBoxes createCorner() {
        return new PathTracedBoxes()
                .add(-3, -0.5, -3, 3, 0, 3, WHITE)
                .add(-3.4, -0.5, -3, -3, 3, 3, RED)
                .add(3, -0.5, -3, 3.4, 3, 3, GREEN)
                .add(-3.4, -0.5, -3.4, 3.4, 3, -3, WHITE)
                .add(-1.2, 0, -1.8, 0, 1.4, -0.6, WHITE)
                .add(1, 0, -0.5, 1.6, 0.6, 0.1, ColorRGBA.Black, new ColorRGBA(2f, 5f, 12f, 1f))
                .sun(sun);
    }

    private static void look(Camera camera, float x, float y, float z) {
        camera.setFrustumPerspective(50f, (float) WIDTH / HEIGHT, 0.1f, 200f);
        camera.setLocation(new Vector3f(x, y, z));
        camera.lookAt(new Vector3f(0f, 1f, -1f), Vector3f.UNIT_Y);
    }

    private void start(SimpleApplication app, PathTracedBoxes scene) {
        boxes = scene.createNode(app.getAssetManager());
        boxes.setShadowMode(ShadowMode.CastAndReceive);
        app.getRootNode().attachChild(boxes);
        app.getViewPort().setBackgroundColor(ColorRGBA.Black);
        graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        app.getViewPort().setPipeline(graph);
        look(app.getCamera(), 0f, 2.5f, 7f);
    }

    /** Returns the root mean square and mean of the difference, relative to the mean of the expected values. */
    private static double[] compare(String name, Frame expected, Frame actual) {
        double sum = 0;
        double squares = 0;
        double bias = 0;
        for (int i = 0; i < expected.rgba.length; i++) {
            if (i % 4 < 3) {
                double d = actual.rgba[i] - expected.rgba[i];
                sum += expected.rgba[i];
                squares += d * d;
                bias += d;
            }
        }
        int count = expected.rgba.length / 4 * 3;
        double[] result = {Math.sqrt(squares / count) / (sum / count), bias / sum};
        System.out.printf("%s: error %.1f %%, brightness %+.1f %%%n", name, result[0] * 100, result[1] * 100);
        return result;
    }

    /** Returns the means of squares of pixels, in which path tracing has little noise. */
    private static Frame shrink(Frame frame) {
        int size = 6;
        Frame result = new Frame(frame.width / size, frame.height / size);
        for (int y = 0; y < result.height * size; y++) {
            for (int x = 0; x < result.width * size; x++) {
                for (int c = 0; c < 4; c++) {
                    result.rgba[(y / size * result.width + x / size) * 4 + c] += frame.get(x, y, c) / (size * size);
                }
            }
        }
        return result;
    }

    private static Frame subtract(Frame a, Frame b) {
        Frame result = new Frame(a.width, a.height);
        for (int i = 0; i < a.rgba.length; i++) {
            result.rgba[i] = a.rgba[i] - b.rgba[i];
        }
        return result;
    }

    private static void idle(List<Consumer<SimpleApplication>> steps, int count) {
        for (int i = 0; i < count; i++) {
            steps.add(app -> { });
        }
    }

    @Test
    void cornerMatchesPathTracing() throws Exception {
        PathTracedBoxes scene = createCorner();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        idle(steps, 2);
        steps.add(app -> graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination));
        idle(steps, 59);
        for (Quality quality : Quality.values()) {
            steps.add(app -> illumination.setQuality(quality));
            idle(steps, 39);
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> start(app, scene), steps);
        Camera camera = new Camera(WIDTH, HEIGHT);
        look(camera, 0f, 2.5f, 7f);
        // Glowing surfaces are in both, and so is direct light.
        Frame expected = scene.traceBouncedLight(camera, WIDTH, HEIGHT, 100);
        expected.save("ssgi-expected", 1f);
        frames.get(1).save("ssgi-off", 0.3f);
        double lastError = Double.MAX_VALUE;
        for (Quality quality : Quality.values()) {
            Frame frame = frames.get(61 + 40 * (quality.ordinal() + 1));
            Frame before = frames.get(60 + 40 * (quality.ordinal() + 1));
            Frame bounced = subtract(frame, frames.get(1));
            bounced.save("ssgi-" + quality, 1f);
            double[] error = compare("ssgi " + quality, shrink(expected), shrink(bounced));
            // Light from surfaces that the camera doesn't see is missing, but there is never too much.
            assertTrue(error[1] > -0.5 && error[1] < 0.02, "brightness with " + quality);
            assertTrue(error[0] < lastError * 1.02, quality + " is worse than the level below");
            lastError = error[0];
            double flicker = compare("ssgi " + quality + " flicker", bounced, subtract(before, frames.get(1)))[0];
            assertTrue(flicker < (quality == Quality.LOW ? 0.08 : 0.04), "flicker with " + quality);
            if (quality == Quality.MEDIUM) {
                frame.save("ssgi-on", 0.3f);
            }
        }
    }

    /** Runs a sequence, then lets the light settle at its end. Returns the last frame, and two settled ones. */
    private Frame[] compareWithSettled(String name, PathTracedBoxes scene, Consumer<SimpleApplication> setup,
            int frames, Consumer<Float> animation) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        // The light needs some frames for its bounces.
        for (int i = -40; i < frames; i++) {
            float place = Math.max(i, 0);
            steps.add(app -> animation.accept(place));
        }
        idle(steps, 80);
        Frame[] result = new Frame[3];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, scene);
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
            setup.accept(app);
        }, steps, frame -> {
            int step = next[0]++;
            if (step == frames + 39) {
                result[0] = frame;
            } else if (step == steps.size() - 10) {
                result[1] = frame;
            } else if (step == steps.size() - 1) {
                result[2] = frame;
            }
        });
        result[0].save("ssgi-" + name, 0.5f);
        result[2].save("ssgi-" + name + "-settled", 0.5f);
        Frame error = subtract(result[0], result[2]);
        for (int i = 0; i < error.rgba.length; i++) {
            error.rgba[i] = 0.2f + error.rgba[i];
        }
        error.save("ssgi-" + name + "-error", 1f);
        return result;
    }

    @Test
    void movingCameraStaysClean() throws Exception {
        Camera[] camera = new Camera[1];
        Frame[] frames = compareWithSettled("moving-camera", createCorner(), app -> camera[0] = app.getCamera(), 40,
                i -> look(camera[0], -1f + 0.05f * i, 2.5f, 7f - 0.02f * i));
        assertTrue(compare("ssgi moving camera", frames[2], frames[0])[0] < 0.05);
        assertTrue(compare("ssgi resting camera", frames[2], frames[1])[0] < 0.02);
    }

    /** The light of a glowing object is only few frames behind it. */
    @Test
    void movingLightLeavesNoTrail() throws Exception {
        Spatial[] glow = new Spatial[1];
        // Without the sun, everything is lit by the object.
        sun.setColor(new ColorRGBA(0.05f, 0.05f, 0.05f, 1f));
        Frame[] frames = compareWithSettled("moving-light", createCorner(), app -> glow[0] = boxes.getChild(5), 40,
                i -> glow[0].setLocalTranslation(0.05f * i - 1f, 0f, 1.5f));
        assertTrue(compare("ssgi moving light", frames[2], frames[0])[0] < 0.35);
        // The walls see the small object with few rays, so noise would show here first.
        assertTrue(compare("ssgi resting light", frames[2], frames[1])[0] < 0.05);
    }

    /** Light between white surfaces has a limit, even if it is exaggerated. */
    @Test
    void bouncesDoNotGrowForever() throws Exception {
        PathTracedBoxes scene = new PathTracedBoxes()
                .add(-3, -0.5, -3, 3, 0, 3, ColorRGBA.White)
                .add(-3.4, -0.5, -3, -3, 3, 3, ColorRGBA.White)
                .add(3, -0.5, -3, 3.4, 3, 3, ColorRGBA.White)
                .add(-3.4, 3, -3, 3.4, 3.4, 3, ColorRGBA.White)
                .add(-3.4, -0.5, -3.4, 3.4, 3, -3, ColorRGBA.White)
                .sun(sun);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        idle(steps, 300);
        steps.add(app -> illumination.setIntensity(4f));
        idle(steps, 299);
        List<Double> brightness = new ArrayList<>();
        HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
            start(app, scene);
            sun.setDirection(new Vector3f(0f, -0.3f, -1f).normalizeLocal());
            look(app.getCamera(), 0f, 1.5f, 2.9f);
            illumination.setRadius(20f);
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
        }, steps, frame -> brightness.add(getMean(frame)));
        System.out.printf("ssgi white room: %.3f, %.3f, %.3f, exaggerated %.3f, %.3f%n", brightness.get(5),
                brightness.get(200), brightness.get(299), brightness.get(500), brightness.get(599));
        assertEquals(1, brightness.get(299) / brightness.get(200), 0.02);
        assertEquals(1, brightness.get(599) / brightness.get(500), 0.02);
        assertTrue(brightness.get(599) < 5 * brightness.get(299));
    }

    private static double getMean(Frame frame) {
        double sum = 0;
        for (int i = 0; i < frame.rgba.length; i += 4) {
            sum += frame.rgba[i] + frame.rgba[i + 1] + frame.rgba[i + 2];
        }
        return sum / (frame.rgba.length / 4 * 3);
    }

    /** Together with light probes, the order does not matter, and ambient occlusion darkens nothing twice. */
    @Test
    void worksTogetherWithOthers() throws Exception {
        PathTracedBoxes scene = createCorner().sky(new ColorRGBA(1.5f, 2f, 3f, 1f));
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        ProbeGlobalIllumination probes = new ProbeGlobalIllumination();
        probes.setProbesPerFrame(320);
        probes.setDrawCallsPerFrame(100000);
        List<Consumer<SimpleApplication>> views = List.of(
                app -> { },
                app -> graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, probes),
                app -> graph.addTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination),
                app -> {
                    graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
                    graph.addTechnique(RenderSlots.GLOBAL_ILLUMINATION, probes);
                },
                app -> graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, new GroundTruthAmbientOcclusion()));
        for (Consumer<SimpleApplication> view : views) {
            steps.add(view);
            idle(steps, 69);
        }
        Frame[] frames = new Frame[views.size()];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, scene);
            app.getViewPort().setBackgroundColor(scene.getSky());
        }, steps, frame -> frames[next[0]++ / 70] = frame);
        Camera camera = new Camera(WIDTH, HEIGHT);
        look(camera, 0f, 2.5f, 7f);
        Frame expected = scene.traceBouncedLight(camera, WIDTH, HEIGHT, 100);
        expected.save("ssgi-sky-expected", 0.5f);
        List<String> names = List.of("off", "probes", "both", "both-swapped", "both-with-occlusion");
        Frame[] bounced = new Frame[views.size()];
        double[] errors = new double[views.size()];
        for (int i = 1; i < bounced.length; i++) {
            bounced[i] = subtract(frames[i], frames[0]);
            bounced[i].save("ssgi-sky-" + names.get(i), 0.5f);
            errors[i] = compare("ssgi with sky, " + names.get(i), shrink(expected), shrink(bounced[i]))[0];
        }
        assertTrue(errors[2] < errors[1], "adding light from the image makes it worse");
        assertTrue(compare("ssgi with sky, swapped order", bounced[2], bounced[3])[0] < 0.03);
        assertTrue(Math.abs(compare("ssgi with sky, more occlusion", bounced[3], bounced[4])[1]) < 0.05);
    }

    /** If the lighting does not use the light, it is added afterwards. */
    @Test
    void forwardLightingGetsTheSameLight() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        idle(steps, 60);
        steps.add(app -> graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting()));
        idle(steps, 59);
        Frame[] frames = new Frame[2];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, createCorner());
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
        }, steps, frame -> frames[next[0]++ / 60] = frame);
        frames[1].save("ssgi-forward", 0.3f);
        assertTrue(compare("ssgi forward", frames[0], frames[1])[0] < 0.05);
    }
}
