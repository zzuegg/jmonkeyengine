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
import com.jme3.asset.AssetManager;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.CloudShadowTechnique;
import com.jme3.atmosphere.CloudsTechnique;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.system.NanoTimer;
import com.jme3.texture.Image;
import com.jme3.light.DirectionalLight;
import com.jme3.post.technique.VolumetricLight;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Checks the shadows of clouds against the clouds themselves: where the sun is behind a
 * cloud, there must be a shadow.
 */
@Tag("integration")
public class TestCloudShadows {

    private static final int SIZE = 32;

    /** Every frame takes the same time, so that two runs show the same. */
    private static final class SteadyTimer extends NanoTimer {
        @Override
        public float getTimePerFrame() {
            return 1f / 30f;
        }
    }

    /** Shows what the camera sees next to how much sunlight reaches the camera. */
    private static final class Probe extends RenderTechnique {
        private Material material;

        @Override
        protected void initialize(AssetManager assetManager, RenderManager renderManager) {
            material = new Material(assetManager, "TestMatDefs/CloudShadowProbe.j3md");
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            FrameTexture result = builder.createTexture("Probe", TextureDesc.screen(Image.Format.RGBA32F));
            builder.get(FrameKeys.SUN_LIGHT_MAP).bind(builder.addPass("Probe").write(result)
                    .fullscreen(material).texture("Scene", builder.get(FrameKeys.SCENE_COLOR)));
            builder.publish(FrameKeys.SCENE_COLOR, result);
        }

        @Override
        protected void cleanup(RenderManager renderManager) {
        }
    }

    /**
     * Looks at the sun from many places, while the wind moves the clouds and the sun moves too.
     * It gives no light, so that clouds are black in front of a white sky.
     */
    @Test
    public void shadowsAreWhereCloudsHideTheSun() throws Exception {
        CloudsTechnique[] clouds = new CloudsTechnique[1];
        Consumer<SimpleApplication> setup = app -> {
            // Otherwise the speed of the computer decides which views have clouds.
            app.setTimer(new SteadyTimer());
            Atmosphere atmosphere = new Atmosphere(app.getAssetManager());
            atmosphere.setSunIlluminance(new ColorRGBA(1e-6f, 1e-6f, 1e-6f, 1f));
            clouds[0] = new CloudsTechnique(atmosphere);
            clouds[0].setResolutionScale(1f);
            clouds[0].getParameters().setCoverage(0.6f);
            // Several hundred meters per frame
            clouds[0].getParameters().setWind(new Vector2f(9000f, -5000f));
            FrameGraph graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.SHADOWS, new CloudShadowTechnique(clouds[0]));
            graph.setTechnique(RenderSlots.CLOUDS, clouds[0]);
            graph.setTechnique(RenderSlots.FINISHING, new Probe());
            app.getViewPort().setPipeline(graph);
            app.getViewPort().setBackgroundColor(ColorRGBA.White);
            app.getCamera().setFrustumPerspective(1f, 1f, 1f, 1000f);
        };
        Random random = new Random(5);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 90; i++) {
            boolean sunMoves = i % 6 == 0;
            boolean near = i % 5 != 0;
            steps.add(app -> {
                Atmosphere atmosphere = clouds[0].getAtmosphere();
                if (sunMoves) {
                    float elevation = (15f + 70f * random.nextFloat()) * FastMath.DEG_TO_RAD;
                    float azimuth = random.nextFloat() * FastMath.TWO_PI;
                    atmosphere.setSunDirection(new Vector3f(FastMath.cos(azimuth) * FastMath.cos(elevation),
                            FastMath.sin(elevation), FastMath.sin(azimuth) * FastMath.cos(elevation)));
                }
                float range = near ? 1500f : 200000f;
                app.getCamera().setLocation(new Vector3f(range * (random.nextFloat() - 0.5f),
                        1400f * random.nextFloat(), range * (random.nextFloat() - 0.5f)));
                app.getCamera().lookAtDirection(atmosphere.getSunDirection(null), Vector3f.UNIT_Z);
                clouds[0].resetHistory();
            });
        }

        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, setup, steps);
        double difference = 0;
        double brighter = 0;
        int shaded = 0;
        int lit = 0;
        int wrong = 0;
        for (HdrRenderer.Frame frame : frames) {
            double visible = frame.measure(0)[0] / (SIZE * SIZE);
            double light = frame.get(0, 0, 1);
            difference += Math.abs(visible - light) / frames.size();
            brighter += (light - visible) / frames.size();
            shaded += visible < 0.1 ? 1 : 0;
            lit += visible > 0.9 ? 1 : 0;
            wrong += Math.abs(visible - light) > 0.5 ? 1 : 0;
        }
        String message = "difference " + difference + ", brighter by " + brighter + ", " + lit + " in the sun, " + shaded
                + " in the shadow, " + wrong + " wrong";
        System.out.println(message);
        assertTrue(lit > 15 && shaded > 15, message);
        // The clouds have a little noise, and the map has less detail at their edges.
        assertEquals(0.0, difference, 0.05, message);
        assertEquals(0.0, brighter, 0.03, message);
        assertTrue(wrong <= 3, message);
    }

    /** Fog around the camera is as dark as the shadow of the cloud that it is in. */
    @Test
    public void cloudsDarkenTheFog() throws Exception {
        Vector3f toSun = new Vector3f(0.3f, 0.8f, 0.4f).normalizeLocal();
        Consumer<SimpleApplication> setup = app -> {
            Atmosphere atmosphere = new Atmosphere(app.getAssetManager());
            atmosphere.setSunDirection(toSun);
            CloudsTechnique clouds = new CloudsTechnique(atmosphere);
            clouds.getParameters().setCoverage(0.6f);
            DirectionalLight sun = new DirectionalLight(toSun.negate(), ColorRGBA.White);
            app.getRootNode().addLight(sun);
            VolumetricLight fog = new VolumetricLight();
            fog.setDensity(0.1f);
            fog.setDistance(30f);
            FrameGraph graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.SHADOWS, new CloudShadowTechnique(clouds));
            graph.addTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
            graph.setTechnique(RenderSlots.VOLUMETRICS, fog);
            graph.setTechnique(RenderSlots.FINISHING, new Probe());
            app.getViewPort().setPipeline(graph);
            app.getViewPort().setBackgroundColor(ColorRGBA.Black);
        };
        Random random = new Random(7);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            steps.add(app -> {
                app.getCamera().setLocation(new Vector3f(20000f * random.nextFloat(), 100f, 20000f * random.nextFloat()));
                app.getCamera().lookAtDirection(Vector3f.UNIT_X, Vector3f.UNIT_Y);
            });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, setup, steps);
        // The brightness of fog without clouds
        double full = 0;
        for (HdrRenderer.Frame frame : frames) {
            if (frame.get(0, 0, 1) > 0.5f) {
                full = Math.max(full, frame.get(SIZE / 2, SIZE / 2, 0) / frame.get(0, 0, 1));
            }
        }
        assertTrue(full > 0.01, "no fog: " + full);
        double darkest = 1;
        double difference = 0;
        for (HdrRenderer.Frame frame : frames) {
            double fog = frame.get(SIZE / 2, SIZE / 2, 0) / full;
            darkest = Math.min(darkest, fog);
            difference = Math.max(difference, Math.abs(fog - frame.get(0, 0, 1)));
        }
        String message = "darkest fog " + darkest + ", largest difference " + difference;
        System.out.println(message);
        assertTrue(darkest < 0.3, message);
        assertTrue(difference < 0.1, message);
    }
}
