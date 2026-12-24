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
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.AutoExposure;
import com.jme3.post.technique.CameraExposure;
import com.jme3.post.technique.LocalToneMapping;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Quad;
import com.jme3.util.SkyFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Measures the curves of the tone mapping, and the local version. */
@Tag("integration")
class TestToneMapping {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;

    private FrameGraph graph;

    private void setUp(SimpleApplication app) {
        graph = new FrameGraph(app.getAssetManager());
        app.getViewPort().setPipeline(graph);
    }

    private static void addSky(SimpleApplication app) {
        app.getRootNode().attachChild(SkyFactory.createSky(app.getAssetManager(),
                "Textures/Sky/Path.hdr", SkyFactory.EnvMapType.EquirectMap));
        look(app, 0f);
    }

    private static void look(SimpleApplication app, float angle) {
        app.getCamera().lookAtDirection(new Vector3f(FastMath.sin(angle), 0.1f, -FastMath.cos(angle)),
                Vector3f.UNIT_Y);
    }

    private static ToneMapping withoutDither(ToneMapping toneMapping) {
        toneMapping.setDithered(false);
        return toneMapping;
    }

    /** A brighter gray must stay brighter, and black and very bright gray must be near the ends. */
    @Test
    void curvesRiseWithTheBrightness() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        int count = 20;
        for (ToneMapping.Curve curve : ToneMapping.Curve.values()) {
            for (int i = 0; i < count; i++) {
                float gray = 0.18f * FastMath.pow(2f, i - 10);
                steps.add(app -> {
                    app.getViewPort().setBackgroundColor(new ColorRGBA(gray, gray, gray, 1f));
                    graph.setTechnique(RenderSlots.TONE_MAPPING, withoutDither(new ToneMapping(curve)));
                });
            }
        }
        List<Frame> frames = HdrRenderer.render(16, 16, this::setUp, steps);
        for (ToneMapping.Curve curve : ToneMapping.Curve.values()) {
            float previous = -1f;
            StringBuilder values = new StringBuilder();
            for (int i = 0; i < count; i++) {
                Frame frame = frames.get(curve.ordinal() * count + i);
                float value = frame.get(8, 8, 1);
                values.append(String.format(" %.3f", value));
                assertTrue(value >= previous - 1e-4f, curve + " falls at step " + i);
                assertEquals(value, frame.get(8, 8, 0), 0.02f, curve + " colors gray");
                assertEquals(value, frame.get(8, 8, 2), 0.02f, curve + " colors gray");
                previous = value;
            }
            System.out.println(curve + ":" + values);
            assertTrue(frames.get(curve.ordinal() * count).get(8, 8, 1) < 0.01f, curve + " is not black");
            assertTrue(previous > 0.95f, curve + " is not white: " + previous);
        }
    }

    @Test
    void curvesInAScene() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (ToneMapping.Curve curve : ToneMapping.Curve.values()) {
            names.add("curve-" + curve);
            steps.add(app -> graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping(curve)));
            names.add("curve-" + curve + "-local");
            steps.add(app -> graph.setTechnique(RenderSlots.TONE_MAPPING, new LocalToneMapping(curve)));
        }
        for (Quality quality : Quality.values()) {
            names.add("curve-local-" + quality);
            steps.add(app -> {
                graph.setTechnique(RenderSlots.TONE_MAPPING, new LocalToneMapping());
                graph.setQuality(quality);
            });
        }
        List<Frame> frames = HdrRenderer.render(960, 540, app -> {
            setUp(app);
            addSky(app);
            graph.setTechnique(RenderSlots.EXPOSURE, new AutoExposure());
        }, steps);
        for (int i = 0; i < names.size(); i++) {
            frames.get(i).save(names.get(i), 1f);
            for (float value : frames.get(i).rgba) {
                assertTrue(value >= 0f && value <= 1.001f, names.get(i) + " has the value " + value);
            }
        }
    }

    /** Shows two gray areas next to each other. */
    private static void showEdge(SimpleApplication app, float dark, float bright) {
        app.getViewPort().setBackgroundColor(new ColorRGBA(dark, dark, dark, 1f));
        app.getCamera().setParallelProjection(true);
        app.getCamera().setFrustum(1f, 100f, -WIDTH / 2f, WIDTH / 2f, HEIGHT / 2f, -HEIGHT / 2f);
        Geometry area = new Geometry("Area", new Quad(WIDTH, HEIGHT));
        area.setMaterial(new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md"));
        area.getMaterial().setColor("Color", new ColorRGBA(bright, bright, bright, 1f));
        area.setLocalTranslation(0f, -HEIGHT / 2f, 0f);
        app.getRootNode().attachChild(area);
    }

    /**
     * Dark and bright areas have to get closer to each other, without halos at the edge.
     */
    @Test
    void localExposureLeavesNoHalos() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> graph.setTechnique(RenderSlots.TONE_MAPPING, withoutDither(new ToneMapping())));
        for (Quality quality : Quality.values()) {
            steps.add(app -> {
                graph.setQuality(quality);
                graph.setTechnique(RenderSlots.TONE_MAPPING, withoutDither(new LocalToneMapping()));
            });
        }
        steps.add(app -> {
            LocalToneMapping none = new LocalToneMapping();
            none.setShadows(0f);
            none.setHighlights(0f);
            graph.setTechnique(RenderSlots.TONE_MAPPING, withoutDither(none));
        });
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            showEdge(app, 0.02f, 4f);
        }, steps);
        int row = HEIGHT / 2;
        Frame usual = frames.get(0);
        for (int i = 1; i <= Quality.values().length; i++) {
            Frame frame = frames.get(i);
            float darkest = 1f;
            float brightest = 0f;
            float darkMost = 0f;
            float brightLeast = 1f;
            for (int x = 0; x < WIDTH; x++) {
                float value = FastMath.pow(frame.get(x, row, 1), 1f / 2.2f);
                if (x < WIDTH / 2) {
                    darkest = Math.min(darkest, value);
                    darkMost = Math.max(darkMost, value);
                } else {
                    brightest = Math.max(brightest, value);
                    brightLeast = Math.min(brightLeast, value);
                }
            }
            String name = Quality.values()[i - 1].toString();
            System.out.printf("%s: dark %.3f to %.3f, was %.3f, bright %.3f to %.3f, was %.3f%n", name,
                    darkest, darkMost, FastMath.pow(usual.get(20, row, 1), 1f / 2.2f), brightLeast, brightest,
                    FastMath.pow(usual.get(WIDTH - 20, row, 1), 1f / 2.2f));
            assertTrue(frame.get(20, row, 1) > usual.get(20, row, 1) * 1.3f, name + " leaves shadows dark");
            assertTrue(frame.get(WIDTH - 20, row, 1) < usual.get(WIDTH - 20, row, 1), name + " leaves highlights bright");
            assertTrue(darkMost - darkest < 0.1f, name + " has a halo in the dark area");
            assertTrue(brightest - brightLeast < 0.1f, name + " has a halo in the bright area");
        }
        for (int i = 0; i < usual.rgba.length; i++) {
            assertEquals(usual.rgba[i], frames.get(frames.size() - 1).rgba[i], 0.003f, "without changes");
        }
    }

    /** Turns the camera slowly, and compares how much the pixels jump with the usual tone mapping. */
    @Test
    void localExposureStaysCalm() throws Exception {
        int count = 30;
        double[] jumps = new double[2];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int run = 0; run < 2; run++) {
            ToneMapping toneMapping = withoutDither(run == 0 ? new ToneMapping() : new LocalToneMapping());
            for (int i = 0; i < count; i++) {
                int now = i;
                steps.add(app -> {
                    if (now == 0) {
                        graph.setTechnique(RenderSlots.TONE_MAPPING, toneMapping);
                    }
                    look(app, now * 0.0004f);
                });
            }
        }
        Frame[] last = new Frame[2];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            addSky(app);
        }, steps, frame -> {
            int step = next[0]++;
            if (step % count >= 2) {
                double sum = 0;
                for (int i = 1; i < frame.rgba.length; i += 4) {
                    sum += Math.abs(display(frame, i) - 2 * display(last[0], i) + display(last[1], i));
                }
                jumps[step / count] += sum / (WIDTH * HEIGHT) / (count - 2);
            }
            last[1] = last[0];
            last[0] = frame;
        });
        System.out.printf("jumps: %.6f usual, %.6f local%n", jumps[0], jumps[1]);
        // Details in shadows are easier to see, so they also move more visibly.
        assertTrue(jumps[1] < jumps[0] * 1.6, jumps[1] + " instead of " + jumps[0]);
    }

    private static double display(Frame frame, int index) {
        return Math.pow(Math.max(0f, frame.rgba[index]), 1 / 2.2);
    }

    @Test
    void cameraExposureFollowsTheSettings() throws Exception {
        CameraExposure exposure = new CameraExposure();
        List<Consumer<SimpleApplication>> steps = List.of(app -> { },
                app -> exposure.setExposureTime(1f / 30f),
                app -> exposure.setFStop(8f),
                app -> exposure.setSensitivity(200f));
        List<Frame> frames = HdrRenderer.render(16, 16, app -> {
            setUp(app);
            app.getViewPort().setBackgroundColor(new ColorRGBA(0.18f, 0.18f, 0.18f, 1f));
            graph.setTechnique(RenderSlots.EXPOSURE, exposure);
            graph.setTechnique(RenderSlots.TONE_MAPPING, withoutDither(new ToneMapping(ToneMapping.Curve.CLAMP)));
        }, steps);
        float[] factors = {1f, 2f, 0.5f, 1f};
        for (int i = 0; i < factors.length; i++) {
            assertEquals(0.18f * factors[i], frames.get(i).get(8, 8, 1), 0.18f * factors[i] * 0.02f, "step " + i);
        }
    }
}
