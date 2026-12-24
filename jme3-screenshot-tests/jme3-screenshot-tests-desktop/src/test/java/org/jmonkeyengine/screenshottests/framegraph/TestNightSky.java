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
package org.jmonkeyengine.screenshottests.framegraph;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.atmosphere.AerialPerspectiveTechnique;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.AtmosphereState;
import com.jme3.atmosphere.CloudsTechnique;
import com.jme3.atmosphere.NightSky;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Sphere;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Checks the moon and the stars of an {@link Atmosphere}.
 */
@Tag("integration")
class TestNightSky {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    private static final float SUN = 4f;

    private AtmosphereState sky;
    private NightSky night;
    private FrameGraph graph;

    private void setUp(SimpleApplication app) {
        DirectionalLight light = new DirectionalLight();
        app.getRootNode().addLight(light);
        sky = new AtmosphereState(app.getAssetManager(), light);
        sky.getAtmosphere().setSunIlluminance(new ColorRGBA(SUN, SUN, SUN, 1f));
        night = new NightSky();
        night.setMoonDirection(new Vector3f(0.25f, 0.35f, -1f));
        night.setStarRotation(new Quaternion().fromAngles(0.9f, 0.4f, 0f));
        sky.getAtmosphere().setNightSky(night);
        app.getStateManager().attach(sky);
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", ColorRGBA.LightGray);
        material.setFloat("Metallic", 0f);
        Geometry ball = new Geometry("Ball", new Sphere(24, 32, 1f));
        ball.setMaterial(material);
        ball.setLocalTranslation(-2f, 0f, -6f);
        app.getRootNode().attachChild(ball);
        app.getCamera().setFrustumPerspective(60f, WIDTH / (float) HEIGHT, 0.1f, 10000f);
        app.getCamera().setLocation(new Vector3f(0f, 1f, 0f));
        app.getCamera().lookAtDirection(new Vector3f(0f, 0.35f, -1f), Vector3f.UNIT_Y);
        graph = new FrameGraph(app.getAssetManager());
        app.getViewPort().setPipeline(graph);
    }

    private void addClouds() {
        Atmosphere atmosphere = sky.getAtmosphere();
        CloudsTechnique clouds = new CloudsTechnique(atmosphere);
        clouds.getParameters().setWind(new Vector2f());
        graph.setTechnique(RenderSlots.CLOUDS, clouds);
        graph.setTechnique(RenderSlots.ATMOSPHERE, new AerialPerspectiveTechnique(atmosphere));
    }

    /** Puts the sun behind the camera. */
    private void setSun(float degrees) {
        sky.setSunAngles(FastMath.PI + 0.4f, degrees * FastMath.DEG_TO_RAD);
    }

    private static double mean(HdrRenderer.Frame frame) {
        double sum = 0;
        for (int i = 0; i < frame.rgba.length; i++) {
            sum += i % 4 != 3 ? frame.rgba[i] : 0;
        }
        return sum / (frame.height * frame.width * 3);
    }

    @Test
    void lights() throws Exception {
        float[] heights = {20f, 0f, -5f, -8f, -12f, -30f};
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (float height : heights) {
            steps.add(app -> setSun(height));
        }
        steps.add(app -> night.setMoonBrightness(0f));
        steps.add(app -> night.setStarBrightness(0f));
        steps.add(app -> {
            // A big half moon
            night.setStarBrightness(1f);
            night.setMoonBrightness(0.1f);
            night.setMoonAngularRadius(0.15f);
            night.setMoonDirection(new Vector3f(0.1f, 0.4f, -1f));
            sky.getAtmosphere().setSunDirection(new Vector3f(1f, -0.5f, -0.3f));
        });
        // The same moon by day
        steps.add(app -> sky.getAtmosphere().setSunDirection(new Vector3f(1f, 0.8f, -0.3f)));
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        for (int i = 0; i < frames.size(); i++) {
            frames.get(i).save("night-" + i, i == frames.size() - 1 ? 1f : 2f);
            System.out.printf("picture %d: mean %.6f%n", i, mean(frames.get(i)));
        }
        double moonlit = mean(frames.get(5));
        double starlit = mean(frames.get(6));
        double dark = mean(frames.get(7));
        assertTrue(moonlit > 2 * starlit, "The moon gives no light: " + moonlit);
        assertTrue(starlit > 2 * dark, "The stars give no light: " + starlit);
        assertTrue(mean(frames.get(0)) > 4 * moonlit, "The night is as bright as the day");
    }

    /** From day to night, with clouds and haze, nothing may jump. */
    @Test
    void nightfall() throws Exception {
        int start = 20;
        int count = 120;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < start + count; i++) {
            float height = -4f - Math.max(0, i - start) * 0.1f;
            steps.add(app -> {
                if (graph.getTechnique(CloudsTechnique.class) == null) {
                    addClouds();
                }
                setSun(height);
            });
        }
        List<Double> means = new ArrayList<>();
        List<HdrRenderer.Frame> kept = new ArrayList<>();
        HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps, frame -> {
            int step = means.size();
            means.add(mean(frame));
            if (step == start || step == start + 40 || step == start + count - 1) {
                kept.add(frame);
            }
        });
        for (int i = 0; i < kept.size(); i++) {
            kept.get(i).save("nightfall-" + i, 2f);
        }
        double largest = 0;
        for (int i = start + 1; i < means.size(); i++) {
            largest = Math.max(largest, Math.abs(means.get(i) - means.get(i - 1)) / means.get(i - 1));
        }
        System.out.printf("nightfall: from %.5f over %.5f to %.5f, largest step %.3f%n", means.get(start),
                means.get(start + 40), means.get(means.size() - 1), largest);
        assertTrue(largest < 0.12, "The light jumps by " + largest);
    }

    /** Stars must not flicker while the camera turns slowly. */
    @Test
    void calmStars() throws Exception {
        for (boolean smooth : new boolean[]{false, true}) {
            int start = 16;
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int i = 0; i < start + 40; i++) {
                boolean first = i == 0;
                float angle = Math.max(0, i - start) * 0.0004f;
                steps.add(app -> {
                    if (first) {
                        night.setMoonBrightness(0f);
                        setSun(-30f);
                        graph.setTechnique(RenderSlots.ANTI_ALIASING, smooth ? new TemporalAntiAliasing() : null);
                    }
                    app.getCamera().lookAtDirection(new Vector3f(angle, 0.8f + 0.4f * angle, -1f), Vector3f.UNIT_Y);
                });
            }
            List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
            frames.get(frames.size() - 1).save("night-stars" + (smooth ? "-smooth" : ""), 2f);
            // The light of blocks that are larger than the movement changes only if stars flicker.
            double change = 0;
            double light = 0;
            for (int y = 0; y + 30 <= HEIGHT; y += 30) {
                for (int x = 0; x + 30 <= WIDTH; x += 30) {
                    double last = 0;
                    for (int i = start; i < frames.size(); i++) {
                        double sum = 0;
                        for (int row = y; row < y + 30; row++) {
                            for (int column = x; column < x + 30; column++) {
                                sum += frames.get(i).rgba[(row * WIDTH + column) * 4 + 1];
                            }
                        }
                        change += i > start ? Math.abs(sum - last) : 0;
                        light += sum;
                        last = sum;
                    }
                }
            }
            double flicker = change / light;
            System.out.printf("stars: flicker %.4f %s anti-aliasing%n", flicker, smooth ? "with" : "without");
            assertTrue(flicker < 0.03, "The stars flicker: " + flicker);
        }
    }
}
