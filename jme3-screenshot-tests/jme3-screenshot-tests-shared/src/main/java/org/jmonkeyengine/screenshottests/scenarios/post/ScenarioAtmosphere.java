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
package org.jmonkeyengine.screenshottests.scenarios.post;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.atmosphere.AerialPerspectiveFilter;
import com.jme3.atmosphere.AtmosphereState;
import com.jme3.environment.EnvironmentProbeControl;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.ToneMapFilter;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Sphere;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.heightmap.AbstractHeightMap;
import com.jme3.terrain.heightmap.ImageBasedHeightMap;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.jmonkeyengine.screenshottests.testframework.TestResolution;

/**
 * A mountain range of 20 by 20 kilometers under a physically based sky.
 */
public class ScenarioAtmosphere {

    /** What to look at, and when. */
    public enum View {
        /** The sun is high and behind the viewer. */
        NOON(50f, 180f, 1.2f, -4f, 1f, 0),
        /** The sun is in view and close to the horizon. */
        SUNSET(4f, -24f, 1.2f, 2f, 1f, 0),
        /** The sun has set, but still lights the upper atmosphere. */
        TWILIGHT(-4f, 0f, 1.2f, 8f, 8f, 0),
        /** As noon, with every sample of a multisampled frame buffer. */
        NOON_MULTISAMPLED(50f, 180f, 1.2f, -4f, 1f, 4),
        /** From the altitude of an airliner. */
        AIRLINER(30f, 90f, 12f, -10f, 1f, 0),
        /** From the altitude of a space station. */
        SPACE(20f, 40f, 400f, -17f, 1f, 0),
        /** Straight down on the mountains from space. */
        NADIR(40f, 40f, 150f, -89f, 1f, 0);

        final float sunElevation;
        final float sunAzimuth;
        final float altitude;
        final float pitch;
        final float exposure;
        final int samples;

        View(float sunElevation, float sunAzimuth, float altitude, float pitch, float exposure, int samples) {
            this.sunElevation = sunElevation;
            this.sunAzimuth = sunAzimuth;
            this.altitude = altitude;
            this.pitch = pitch;
            this.exposure = exposure;
            this.samples = samples;
        }
    }

    public static ScreenshotTest testAtmosphere(View view) {
        return new ScreenshotTest(createState(view))
                .setTestResolution(new TestResolution(960, 540))
                .setBaseImageFileName("org.jmonkeyengine.screenshottests.post.TestAtmosphere." + view)
                .setFramesToTakeScreenshotsOn(2);
    }

    private static BaseAppState createState(View view) {
        return new BaseAppState() {
            @Override
            protected void initialize(Application app) {
                SimpleApplication application = (SimpleApplication) app;
                AssetManager assetManager = app.getAssetManager();
                Camera camera = app.getCamera();
                camera.setFrustumPerspective(60f, camera.getAspect(), 1f, Math.max(100000f, view.altitude * 1500f));
                camera.setLocation(new Vector3f(0f, view.altitude * 1000f, 9000f));
                float pitch = view.pitch * FastMath.DEG_TO_RAD;
                camera.lookAtDirection(new Vector3f(0f, FastMath.sin(pitch), -FastMath.cos(pitch)), Vector3f.UNIT_Y);

                DirectionalLight sun = new DirectionalLight();
                EnvironmentProbeControl probe = new EnvironmentProbeControl(assetManager, 128);
                application.getRootNode().addLight(sun);
                application.getRootNode().addControl(probe);
                application.getRootNode().attachChild(createTerrain(assetManager, camera));

                AtmosphereState state = new AtmosphereState(assetManager, sun);
                state.setSkyProbe(probe);
                state.getAtmosphere().setSunIlluminance(
                        new ColorRGBA(10f, 10f, 10f, 1f).multLocal(view.exposure));
                state.setSunAngles(view.sunAzimuth * FastMath.DEG_TO_RAD, view.sunElevation * FastMath.DEG_TO_RAD);
                getStateManager().attach(state);

                FilterPostProcessor processor = new FilterPostProcessor(assetManager);
                if (view.samples > 0) {
                    processor.setNumSamples(view.samples);
                }
                processor.addFilter(new AerialPerspectiveFilter(state.getAtmosphere()));
                processor.addFilter(new ToneMapFilter(new Vector3f(11.2f, 11.2f, 11.2f)));
                app.getViewPort().addProcessor(processor);
            }

            @Override
            protected void cleanup(Application app) {
            }

            @Override
            protected void onEnable() {
            }

            @Override
            protected void onDisable() {
            }
        };
    }

    private static Node createTerrain(AssetManager assetManager, Camera camera) {
        AbstractHeightMap heightMap = new ImageBasedHeightMap(
                assetManager.loadTexture("Textures/Terrain/splat/mountains512.png").getImage(), 1f);
        heightMap.load();
        Node scene = new Node("Scene");
        TerrainQuad terrain = new TerrainQuad("Terrain", 65, 513, heightMap.getHeightMap());
        terrain.setLocalScale(40f, 10f, 40f);
        Material rock = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        rock.setColor("BaseColor", new ColorRGBA(0.22f, 0.2f, 0.14f, 1f));
        rock.setFloat("Metallic", 0f);
        rock.setFloat("Roughness", 0.95f);
        terrain.setMaterial(rock);
        scene.attachChild(terrain);

        // Grey balls at growing distances show how the air covers them.
        Material grey = rock.clone();
        grey.setColor("BaseColor", new ColorRGBA(0.5f, 0.5f, 0.5f, 1f));
        for (int i = 0; i < 5; i++) {
            Geometry ball = new Geometry("Ball " + i, new Sphere(24, 48, 60f * (1 << i)));
            ball.setMaterial(grey);
            float distance = 500f * (1 << i);
            ball.setLocalTranslation((i - 2) * 0.35f * distance, 1100f + 0.08f * distance, 9000f - distance);
            scene.attachChild(ball);
        }
        return scene;
    }
}
