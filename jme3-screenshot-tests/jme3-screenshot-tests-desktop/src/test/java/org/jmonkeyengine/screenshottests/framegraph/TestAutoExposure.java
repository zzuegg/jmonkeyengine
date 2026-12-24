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
import com.jme3.post.technique.AdaptiveExposure;
import com.jme3.post.technique.AutoExposure;
import com.jme3.post.technique.AverageExposure;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.system.Timer;
import com.jme3.util.SkyFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Tests the automatic exposure against the brightness it should reach.
 */
@Tag("integration")
class TestAutoExposure {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    private static final float TPF = 1f / 60f;

    private AdaptiveExposure exposure = new AutoExposure();
    private Geometry lamp;

    /** Makes all frames equally long. */
    private static class FixedTimer extends Timer {
        private long time;

        @Override
        public long getTime() {
            return time;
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
            return TPF;
        }

        @Override
        public void update() {
            time++;
        }

        @Override
        public void reset() {
            time = 0;
        }
    }

    private void setUp(SimpleApplication app) {
        app.setTimer(new FixedTimer());
        FrameGraph graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.EXPOSURE, exposure);
        ToneMapping toneMapping = new ToneMapping(ToneMapping.Curve.CLAMP);
        toneMapping.setDithered(false);
        graph.setTechnique(RenderSlots.TONE_MAPPING, toneMapping);
        app.getViewPort().setPipeline(graph);
    }

    private static void setBrightness(SimpleApplication app, float brightness) {
        app.getViewPort().setBackgroundColor(new ColorRGBA(brightness, brightness, brightness, 1f));
    }

    private static float center(HdrRenderer.Frame frame) {
        return frame.get(WIDTH / 2, HEIGHT / 2, 0);
    }

    @Test
    void averageAdaptsSmoothly() throws Exception {
        exposure = new AverageExposure();
        adaptsSmoothly();
    }

    @Test
    void averageStaysCalm() throws Exception {
        exposure = new AverageExposure();
        staysCalm();
    }

    @Test
    void adaptsSmoothly() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> {
            exposure.setStrength(1f);
            setBrightness(app, 0.18f * 8f);
        });
        for (int i = 1; i < 240; i++) {
            float brightness = i < 120 ? 0.18f * 8f : 0.18f * 8f / 16f;
            steps.add(app -> setBrightness(app, brightness));
        }
        steps.add(app -> exposure.reset());
        steps.add(app -> {
            // Beyond the limit.
            setBrightness(app, 0.18f / 256f);
            exposure.reset();
        });
        steps.add(app -> {
            setBrightness(app, 0.18f / 16f);
            exposure.setStrength(0.5f);
            exposure.reset();
        });
        // Nothing to measure, so it stays as it is.
        steps.add(app -> setBrightness(app, 0f));
        steps.add(app -> setBrightness(app, 0.18f / 16f));
        // Adapts at once after a reset, even if nothing is visible at first.
        steps.add(app -> {
            setBrightness(app, 0f);
            exposure.setStrength(1f);
            exposure.reset();
        });
        steps.add(app -> setBrightness(app, 0.18f * 16f));
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        for (int i = 0; i < 120; i++) {
            assertEquals(0.18f, center(frames.get(i)), 0.002f, "frame " + i);
        }
        // Four stops darker: the way that is left shrinks by the same factor in each frame.
        for (int i = 120; i < 240; i++) {
            float left = 4f * FastMath.exp(-(i - 119) * TPF / exposure.getBrighteningTime());
            assertEquals(left, FastMath.log(0.18f / center(frames.get(i)), 2f), 0.05f, "frame " + i);
        }
        assertEquals(0.18f, center(frames.get(240)), 0.002f, "after a reset");
        assertEquals(0.18f / 4f, center(frames.get(241)), 0.001f, "at the limit");
        assertEquals(0.18f / 4f, center(frames.get(242)), 0.001f, "half the strength");
        assertEquals(0f, center(frames.get(243)), 0f);
        assertEquals(0.18f / 4f, center(frames.get(244)), 0.001f, "after a black frame");
        assertEquals(0.18f, center(frames.get(246)), 0.002f, "after a reset in the dark");
    }

    /**
     * Turns the camera slowly in a scene with a small, very bright lamp that goes on and
     * off, and measures how much the exposure trembles.
     */
    @Test
    void staysCalm() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            int now = i;
            steps.add(app -> {
                if (now == 0) {
                    app.getRootNode().attachChild(SkyFactory.createSky(app.getAssetManager(),
                            "Textures/Sky/Path.hdr", SkyFactory.EnvMapType.EquirectMap));
                    Material light = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
                    light.setColor("Color", new ColorRGBA(3000f, 3000f, 3000f, 1f));
                    lamp = new Geometry("Lamp", new Box(0.1f, 0.1f, 0.1f));
                    lamp.setMaterial(light);
                    app.getRootNode().attachChild(lamp);
                    // The brightness of this one shows the exposure.
                    Material gray = light.clone();
                    gray.setColor("Color", new ColorRGBA(0.1f, 0.1f, 0.1f, 1f));
                    Geometry card = new Geometry("Card", new Box(0.05f, 0.05f, 0.05f));
                    card.setMaterial(gray);
                    app.getGuiNode().detachAllChildren();
                    app.getRootNode().attachChild(card);
                    ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
                }
                float angle = now * 0.002f;
                Vector3f forward = new Vector3f(FastMath.sin(angle), 0f, -FastMath.cos(angle));
                app.getCamera().setLocation(Vector3f.ZERO);
                app.getCamera().lookAtDirection(forward, Vector3f.UNIT_Y);
                app.getRootNode().getChild("Card").setLocalTranslation(forward.mult(2f));
                lamp.setLocalTranslation(now / 5 % 2 == 0 ? 1.5f : 100f, 0.5f, -5f);
            });
        }
        List<Double> stops = new ArrayList<>();
        HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps, frame -> {
            stops.add(Math.log(center(frame) / 0.1) / Math.log(2));
            if (stops.size() == steps.size()) {
                frame.saveUnchecked(exposure.getClass().getSimpleName(), 1f);
            }
        });
        double largest = 0;
        for (int i = 11; i < stops.size(); i++) {
            largest = Math.max(largest, Math.abs(stops.get(i) - stops.get(i - 1)));
        }
        System.out.printf(exposure.getClass().getSimpleName() + ": %.3f to %.3f stops, largest step %.4f stops%n", stops.get(10),
                stops.get(stops.size() - 1), largest);
        // Differences of 0.01 stops are far below what is visible.
        assertTrue(largest < 0.01, "The exposure trembles by " + largest + " stops");
    }
}
