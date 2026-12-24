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
import com.jme3.light.AmbientLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.FastAmbientOcclusion;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.scene.shape.Box;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares the fast ambient occlusion with exact solutions and with a converged
 * {@link GroundTruthAmbientOcclusion}, in still and moving pictures.
 */
@Tag("integration")
class TestFastAmbientOcclusion {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;

    private final FastAmbientOcclusion fast = new FastAmbientOcclusion();
    private final GroundTruthAmbientOcclusion groundTruth = new GroundTruthAmbientOcclusion();
    private FrameGraph graph;

    private void start(SimpleApplication app) {
        graph = new FrameGraph(app.getAssetManager());
        useGBuffer(true);
        graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, fast);
        graph.setTechnique(RenderSlots.FINISHING, new TestAmbientOcclusion.Show(FrameKeys.AMBIENT_OCCLUSION));
        app.getViewPort().setPipeline(graph);
        TestAmbientOcclusion.perspective(app.getCamera());
    }

    private void useGBuffer(boolean gBuffer) {
        graph.setTechnique(RenderSlots.GEOMETRY, gBuffer ? new GBufferGeometry() : null);
        graph.setTechnique(RenderSlots.LIGHTING, gBuffer ? new DeferredLighting() : new ForwardLighting());
    }

    @Test
    void flatSurfacesAreNotOccluded() throws Exception {
        List<Consumer<SimpleApplication>> steps = List.of(
                app -> TestAmbientOcclusion.look(app.getCamera(), 0f, 2f, 5f, 0f, 0f, 0f),
                app -> useGBuffer(false),
                app -> TestAmbientOcclusion.look(app.getCamera(), 0f, 0.3f, 5f, 0f, 0f, -5f),
                app -> useGBuffer(true),
                app -> {
                    TestAmbientOcclusion.orthographic(app.getCamera(), 3f);
                    TestAmbientOcclusion.look(app.getCamera(), 3f, 2f, 5f, 0f, 0f, 0f);
                },
                app -> useGBuffer(false),
                // Most of the scene is behind the camera.
                app -> {
                    TestAmbientOcclusion.orthographic(app.getCamera(), 3f, -1000f, 1000f);
                    TestAmbientOcclusion.look(app.getCamera(), 0f, 0f, 0f, -3f, -2f, -5f);
                });
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app);
            TestAmbientOcclusion.add(app, "Floor", new Box(50f, 0.1f, 50f), 0f, -0.1f, 0f);
        }, steps);
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < frames.size(); i++) {
            float darkest = 1f;
            int dark = 0;
            for (int pixel = 0; pixel < WIDTH * HEIGHT; pixel++) {
                float value = frames.get(i).rgba[pixel * 4];
                darkest = Math.min(darkest, value);
                dark += value < 0.98f ? 1 : 0;
            }
            String result = String.format("fast flat %d: darkest %.4f, %d below 0.98%n", i, darkest, dark);
            System.out.print(result);
            if (darkest < 0.95f || dark > 20) {
                problems.append(result);
            }
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** The same wall as in {@link TestAmbientOcclusion}. */
    @Test
    void wallMatchesExactSolution() throws Exception {
        List<Consumer<SimpleApplication>> steps = List.of(
                app -> fast.setQuality(Quality.LOW),
                app -> fast.setQuality(Quality.MEDIUM),
                app -> fast.setQuality(Quality.HIGH),
                app -> fast.setQuality(Quality.ULTRA),
                app -> useGBuffer(false),
                app -> TestAmbientOcclusion.orthographic(app.getCamera(), 2.5f));
        Camera[] cameras = new Camera[steps.size()];
        List<Consumer<SimpleApplication>> stepsWithCamera = new ArrayList<>();
        for (int i = 0; i < cameras.length; i++) {
            int index = i;
            stepsWithCamera.add(steps.get(i).andThen(app -> cameras[index] = app.getCamera().clone()));
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app);
            fast.setRadius(6f);
            TestAmbientOcclusion.look(app.getCamera(), 0.5f, 3f, 5f, 0f, 0.5f, 0f);
            TestAmbientOcclusion.add(app, "Floor", new Box(60f, 0.1f, 60f), 0f, -0.1f, 0f);
            TestAmbientOcclusion.add(app, "Wall", new Box(60f, 0.5f, 1f), 0f, 0.5f, -1f);
        }, stepsWithCamera);
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < frames.size(); i++) {
            for (float distance : new float[]{0.05f, 0.1f, 0.25f, 0.5f, 1f, 2f}) {
                double expected = 1 - 0.5 * (1 - distance / Math.sqrt(distance * distance + 1));
                double sum = 0;
                double squares = 0;
                int count = 0;
                for (float x = -1.5f; x <= 1.5f; x += 0.02f) {
                    Vector3f screen = cameras[i].getScreenCoordinates(new Vector3f(x, 0f, distance));
                    float value = frames.get(i).get((int) screen.x, (int) screen.y, 0);
                    sum += value;
                    squares += (value - expected) * (value - expected);
                    count++;
                }
                String result = String.format("fast wall %d at %.2f: %.3f, expected %.3f, error %.3f%n", i, distance,
                        sum / count, expected, Math.sqrt(squares / count));
                System.out.print(result);
                if (Math.sqrt(squares / count) > (i == 0 ? 0.13 : 0.06)) {
                    problems.append(result);
                }
            }
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** With a parallel view that moves by exactly one pixel per frame, all other changes are flicker. */
    @Test
    void looksLikeTheGroundTruthAndStaysCalm() throws Exception {
        Vector3f[] start = new Vector3f[1];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (Quality quality : Quality.values()) {
            steps.add(app -> {
                app.getCamera().setLocation(start[0]);
                fast.setQuality(quality);
            });
            for (int i = 1; i <= 2; i++) {
                float shift = -5f / HEIGHT * i;
                steps.add(app -> app.getCamera().setLocation(
                        start[0].add(app.getCamera().getLeft().mult(shift))));
            }
        }
        steps.add(app -> {
            groundTruth.setQuality(Quality.ULTRA);
            graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, groundTruth);
        });
        TestAmbientOcclusion.repeat(steps, 47);
        List<Frame> frames = new ArrayList<>();
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app);
            TestAmbientOcclusion.createObjects(app);
            TestAmbientOcclusion.look(app.getCamera(), 0f, 3f, 6f, 0f, 0.5f, -1f);
            TestAmbientOcclusion.orthographic(app.getCamera(), 2.5f);
            start[0] = app.getCamera().getLocation().clone();
        }, steps, frame -> {
            if (frames.size() < 13) {
                frames.add(frame);
            } else {
                frames.set(12, frame);
            }
        });
        Frame reference = frames.get(12);
        TestAmbientOcclusion.save(reference, "fast-ao-reference");
        double[] noise = {0.055, 0.035, 0.03, 0.016};
        double[] flicker = {0.014, 0.014, 0.01, 0.007};
        StringBuilder problems = new StringBuilder();
        for (Quality quality : Quality.values()) {
            int i = quality.ordinal();
            TestAmbientOcclusion.save(frames.get(i * 3 + 2), "fast-ao-" + quality);
            TestAmbientOcclusion.check(problems, "fast " + quality + ", difference",
                    TestAmbientOcclusion.difference(frames.get(i * 3 + 2), reference, 0, 2), noise[i], 1);
            TestAmbientOcclusion.check(problems, "fast " + quality + ", flicker",
                    TestAmbientOcclusion.difference(frames.get(i * 3 + 2), frames.get(i * 3 + 1), 1, 2), flicker[i], 1);
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** Deferred lighting darkens the ambient light by exactly the occlusion, and forward lighting the image. */
    @Test
    void darkensTheScene() throws Exception {
        List<Consumer<SimpleApplication>> steps = List.of(
                app -> { },
                app -> graph.setTechnique(RenderSlots.FINISHING, null),
                app -> fast.setEnabled(false),
                app -> useGBuffer(false),
                app -> fast.setEnabled(true),
                app -> fast.setIntensity(0f));
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app);
            app.getRootNode().addLight(new AmbientLight(ColorRGBA.White));
            TestAmbientOcclusion.createObjects(app);
            Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/Lighting.j3md");
            material.setBoolean("UseMaterialColors", true);
            material.setColor("Ambient", ColorRGBA.Gray);
            material.setColor("Diffuse", ColorRGBA.Gray);
            app.getRootNode().setMaterial(material);
            TestAmbientOcclusion.look(app.getCamera(), 0f, 3f, 6f, 0f, 0.5f, -1f);
        }, steps);
        double occlusion = getMean(frames.get(0));
        double deferred = getMean(frames.get(1)) / getMean(frames.get(2));
        double forward = getMean(frames.get(4)) / getMean(frames.get(3));
        double none = getMean(frames.get(5)) / getMean(frames.get(3));
        System.out.printf("fast occlusion %.3f, deferred %.3f, forward %.3f, without intensity %.3f%n", occlusion,
                deferred, forward, none);
        assertEquals(occlusion, deferred, 0.01);
        assertEquals(occlusion, forward, 0.01);
        assertEquals(1, none, 0.001);
    }

    private static double getMean(Frame frame) {
        double sum = 0;
        for (int i = 0; i < frame.rgba.length; i += 4) {
            sum += frame.rgba[i];
        }
        return sum / (WIDTH * HEIGHT);
    }
}
