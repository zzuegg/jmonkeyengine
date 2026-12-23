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

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares global illumination with path tracing, and checks it for flicker and leaks.
 */
@Tag("integration")
class TestGlobalIllumination {

    private static final int WIDTH = 160;
    private static final int HEIGHT = 90;
    /** Enough for all probes and several bounces. */
    private static final int SETTLE = 90;

    private static final ColorRGBA WHITE = new ColorRGBA(0.7f, 0.7f, 0.7f, 1f);
    private static final ColorRGBA RED = new ColorRGBA(0.7f, 0.08f, 0.05f, 1f);
    private static final ColorRGBA GREEN = new ColorRGBA(0.08f, 0.6f, 0.1f, 1f);

    private FrameGraph graph;
    private ProbeGlobalIllumination illumination;

    /** A room with a hole in the roof, two colored walls and a block. */
    private static PathTracedBoxes createRoom() {
        return new PathTracedBoxes()
                .add(-20, -0.5, -20, 20, 0, 20, WHITE)
                .add(-4.4, 0, -4.4, -4, 4.4, 4.4, RED)
                .add(4, 0, -4.4, 4.4, 4.4, 4.4, GREEN)
                .add(-4, 0, -4.4, 4, 4.4, -4, WHITE)
                .add(-4, 0, 4, 4, 4.4, 4.4, WHITE)
                .add(-4, 4, -4, 4, 4.4, -1, WHITE)
                .add(-4, 4, 1.5, 4, 4.4, 4, WHITE)
                .add(-1.5, 0, -2.5, 0, 2, -1, WHITE)
                .sun(new DirectionalLight(new Vector3f(-0.35f, -1f, -0.45f).normalizeLocal(), new ColorRGBA(12f, 11f, 9f, 1f)))
                .sky(new ColorRGBA(0.3f, 0.45f, 0.8f, 1f));
    }

    private void setUp(SimpleApplication app, PathTracedBoxes scene, Vector3f eye, Vector3f target) {
        app.getRootNode().attachChild(scene.createNode(app.getAssetManager()));
        app.getViewPort().setBackgroundColor(scene.getSky());
        look(app.getCamera(), eye, target);
        graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        app.getViewPort().setPipeline(graph);
        illumination = new ProbeGlobalIllumination();
        illumination.setProbesPerFrame(320);
        illumination.setDrawCallsPerFrame(100000);
        illumination.setReactionTime(0f);
    }

    private static void look(Camera camera, Vector3f eye, Vector3f target) {
        camera.setFrustumPerspective(65f, (float) WIDTH / HEIGHT, 0.1f, 200f);
        camera.setLocation(eye);
        camera.lookAt(target, Vector3f.UNIT_Y);
    }

    private static HdrRenderer.Frame subtract(HdrRenderer.Frame a, HdrRenderer.Frame b) {
        HdrRenderer.Frame result = new HdrRenderer.Frame(a.width, a.height);
        for (int i = 0; i < a.rgba.length; i++) {
            result.rgba[i] = a.rgba[i] - b.rgba[i];
        }
        return result;
    }

    /** Returns the frames without and with global illumination. */
    private List<HdrRenderer.Frame> render(PathTracedBoxes scene, Vector3f eye, Vector3f target) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> { });
        steps.add(app -> graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination));
        for (int i = 0; i < SETTLE; i++) {
            steps.add(app -> { });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> setUp(app, scene, eye, target), steps);
        return List.of(frames.get(0), frames.get(frames.size() - 1));
    }

    private static double compare(String name, HdrRenderer.Frame expected, HdrRenderer.Frame actual) {
        double sum = 0;
        double error = 0;
        double bias = 0;
        for (int i = 0; i < expected.rgba.length; i++) {
            if (i % 4 < 3) {
                sum += expected.rgba[i];
                error += Math.abs(expected.rgba[i] - actual.rgba[i]);
                bias += actual.rgba[i] - expected.rgba[i];
            }
        }
        System.out.printf("%s: mean error %.1f %%, brightness %+.1f %%%n", name, error / sum * 100, bias / sum * 100);
        return error / sum;
    }

    @Test
    void roomMatchesPathTracing() throws Exception {
        PathTracedBoxes scene = createRoom();
        Vector3f eye = new Vector3f(1.5f, 1.9f, 3.7f);
        Vector3f target = new Vector3f(-0.6f, 1.5f, -2f);
        List<HdrRenderer.Frame> frames = render(scene, eye, target);
        Camera camera = new Camera(WIDTH, HEIGHT);
        look(camera, eye, target);
        HdrRenderer.Frame expected = scene.traceBouncedLight(camera, WIDTH, HEIGHT, 400);
        HdrRenderer.Frame actual = subtract(frames.get(1), frames.get(0));
        expected.save("gi-room-expected", 1.5f);
        actual.save("gi-room-actual", 1.5f);
        double error = compare("room", expected, actual);
        assertTrue(error < 0.2, "differs from path tracing by " + error);
    }

    /** A dark room next to a bright yard. Only the wall between them keeps the light out. */
    @Test
    void wallsKeepLightOut() throws Exception {
        PathTracedBoxes scene = new PathTracedBoxes()
                .add(-20, -0.5, -20, 20, 0, 20, WHITE)
                .add(-3.2, 0, -3.2, -3, 3.2, 3.2, WHITE)
                .add(3, 0, -3.2, 3.2, 3.2, 3.2, WHITE)
                .add(-3, 0, -3.2, 3, 3.2, -3, WHITE)
                .add(-3, 0, 3, 3, 3.2, 3.2, WHITE)
                .add(-3, 3, -3, 3, 3.2, 3, WHITE)
                .sun(new DirectionalLight(new Vector3f(-0.35f, -1f, -0.45f).normalizeLocal(), new ColorRGBA(12f, 11f, 9f, 1f)))
                .sky(new ColorRGBA(0.3f, 0.45f, 0.8f, 1f));
        List<HdrRenderer.Frame> inside = render(scene, new Vector3f(2.2f, 1.6f, 2.3f), new Vector3f(-1f, 1.2f, -1f));
        HdrRenderer.Frame leaked = subtract(inside.get(1), inside.get(0));
        leaked.save("gi-leak", 1.5f);
        double mean = 0;
        double largest = 0;
        for (int i = 0; i < leaked.rgba.length; i += 4) {
            mean += leaked.rgba[i + 1] / (WIDTH * HEIGHT);
            largest = Math.max(largest, leaked.rgba[i + 1]);
        }
        // The ground outside reflects about 2.5.
        System.out.printf("leak: mean %.4f, largest %.4f%n", mean, largest);
        assertTrue(mean < 0.01 && largest < 0.05, "light leaks: " + mean + ", " + largest);
    }

    /** Time that does not depend on the speed of the computer. */
    private static final class SteadyTimer extends com.jme3.system.Timer {
        private long frame;

        @Override
        public long getTime() {
            return frame;
        }

        @Override
        public long getResolution() {
            return 60;
        }

        @Override
        public float getFrameRate() {
            return 60f;
        }

        @Override
        public float getTimePerFrame() {
            return 1f / 60f;
        }

        @Override
        public void update() {
            frame++;
        }

        @Override
        public void reset() {
            frame = 0;
        }
    }

    /**
     * Moves the camera through steps of the grid, then keeps it still, and then changes the
     * sun.
     */
    @Test
    void staysCalmAndFollowsLights() throws Exception {
        PathTracedBoxes scene = createRoom();
        DirectionalLight sun = new DirectionalLight(new Vector3f(-0.35f, -1f, -0.45f).normalizeLocal(), new ColorRGBA(12f, 11f, 9f, 1f));
        scene.sun(sun);
        int moving = 120;
        int still = 20;
        int change = 60;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < SETTLE; i++) {
            steps.add(app -> { });
        }
        for (int i = 0; i < moving; i++) {
            float x = 2.6f - i * 0.03f;
            steps.add(app -> {
                // The same as in a game.
                illumination.setReactionTime(0.1f);
                app.getCamera().setLocation(new Vector3f(x, 1.9f, 3.7f));
            });
        }
        for (int i = 0; i < still; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> sun.setColor(new ColorRGBA(3f, 1.5f, 0.5f, 1f)));
        for (int i = 1; i < change; i++) {
            steps.add(app -> { });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            app.setTimer(new SteadyTimer());
            setUp(app, scene, new Vector3f(2.6f, 1.9f, 3.7f), new Vector3f(0.5f, 1.5f, -2f));
            illumination.setProbesPerFrame(96);
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
        }, steps);

        double[] differences = new double[moving];
        double usual = 0;
        double worst = 0;
        int worstFrame = 0;
        for (int i = 1; i < moving; i++) {
            differences[i] = getDifference(frames.get(SETTLE + i - 1), frames.get(SETTLE + i));
            usual += differences[i] / (moving - 1);
            if (differences[i] > worst) {
                worst = differences[i];
                worstFrame = i;
            }
        }
        frames.get(SETTLE + worstFrame - 1).save("gi-move-before", 0.8f);
        frames.get(SETTLE + worstFrame).save("gi-move-after", 0.8f);
        System.out.printf("moving: usual change %.5f, largest %.5f in frame %d%n", usual, worst, worstFrame);
        int stillStart = SETTLE + moving + still - 3;
        double flicker = getDifference(frames.get(stillStart), frames.get(stillStart + 2));
        System.out.printf("still: change %.6f%n", flicker);

        int changeStart = SETTLE + moving + still;
        HdrRenderer.Frame last = frames.get(frames.size() - 1);
        // Compared with the frame after the change, because direct light changes at once.
        double whole = getDifference(frames.get(changeStart), last);
        int reaction = 0;
        while (getDifference(frames.get(changeStart + reaction), last) > whole * 0.1) {
            reaction++;
        }
        System.out.printf("sun: 90 %% of a change after %d frames%n", reaction);
        assertTrue(worst < usual * 3, "the picture jumps while the camera moves: " + worst + " instead of " + usual);
        assertTrue(flicker < 1e-3, "flickers: " + flicker);
        assertTrue(reaction < 45, "reacts slowly: " + reaction + " frames");
    }

    /**
     * Walks through a street with the default settings, so that all levels move and new probes
     * come into use all the time.
     */
    @Test
    void doesNotPopWhileWalking() throws Exception {
        PathTracedBoxes scene = new PathTracedBoxes()
                .add(-60, -0.5, -60, 60, 0, 60, WHITE)
                .sun(new DirectionalLight(new Vector3f(-0.75f, -0.6f, -0.3f).normalizeLocal(), new ColorRGBA(9f, 8f, 6f, 1f)))
                .sky(new ColorRGBA(0.3f, 0.45f, 0.8f, 1f));
        java.util.Random random = new java.util.Random(3);
        for (int i = 0; i < 24; i++) {
            double z = i / 2 * 5 - 40;
            double x = i % 2 == 0 ? -7 : 3;
            ColorRGBA color = new ColorRGBA(0.2f + random.nextFloat() * 0.6f, 0.2f + random.nextFloat() * 0.6f, 0.2f + random.nextFloat() * 0.6f, 1f);
            scene.add(x, 0, z, x + 4, 2 + random.nextInt(5), z + 3.5 + random.nextDouble(), color);
        }
        int walking = 150;
        int resting = 150;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        int settle = 320;
        for (int i = 0; i < settle; i++) {
            steps.add(app -> { });
        }
        for (int i = 0; i < walking; i++) {
            float z = 14f - i * 0.1f;
            steps.add(app -> app.getCamera().setLocation(new Vector3f(0f, 1.8f, z)));
        }
        for (int i = 0; i < resting; i++) {
            steps.add(app -> { });
        }
        List<HdrRenderer.Frame> frames = new ArrayList<>();
        int[] index = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            app.setTimer(new SteadyTimer());
            setUp(app, scene, new Vector3f(0f, 1.8f, 14f), new Vector3f(-0.3f, 2.2f, 4f));
            illumination = new ProbeGlobalIllumination();
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
        }, steps, frame -> {
            if (index[0]++ >= settle) {
                frames.add(frame);
            }
        });
        double usual = 0;
        double worst = 0;
        int worstFrame = 0;
        StringBuilder all = new StringBuilder();
        for (int i = 1; i < walking; i++) {
            double difference = getDifference(frames.get(i - 1), frames.get(i));
            all.append(String.format("%.4f ", difference));
            usual += difference / (walking - 1);
            if (difference > worst) {
                worst = difference;
                worstFrame = i;
            }
        }
        frames.get(worstFrame - 1).save("gi-walk-before", 0.8f);
        frames.get(worstFrame).save("gi-walk-after", 0.8f);
        HdrRenderer.Frame arrived = frames.get(walking - 1);
        HdrRenderer.Frame rested = frames.get(frames.size() - 1);
        arrived.save("gi-walk-arrived", 0.8f);
        rested.save("gi-walk-rested", 0.8f);
        System.out.println("walks: " + all);
        System.out.printf("walking: usual change %.5f, largest %.5f in frame %d%n", usual, worst, worstFrame);
        double late = getDifference(arrived, rested);
        System.out.printf("walking: %.5f different from the finished light%n", late);
        assertTrue(worst < usual * 3, "the picture jumps while the camera moves: " + worst + " instead of " + usual);
        assertTrue(late < 0.01, "the light is late: " + late);
    }

    /** Returns the mean difference as seen on a display. */
    private static double getDifference(HdrRenderer.Frame a, HdrRenderer.Frame b) {
        double sum = 0;
        for (int i = 0; i < a.rgba.length; i++) {
            if (i % 4 < 3) {
                sum += Math.abs(display(a.rgba[i]) - display(b.rgba[i]));
            }
        }
        return sum / (a.width * a.height * 3);
    }

    private static double display(float value) {
        return Math.pow(Math.max(0, Math.min(1, value * 0.8)), 1 / 2.2);
    }
}
