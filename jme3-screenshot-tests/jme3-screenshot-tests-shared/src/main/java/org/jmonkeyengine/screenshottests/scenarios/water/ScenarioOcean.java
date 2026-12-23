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
package org.jmonkeyengine.screenshottests.scenarios.water;

import static org.jmonkeyengine.screenshottests.testframework.ScreenshotTestBase.screenshotTest;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.atmosphere.AerialPerspectiveFilter;
import com.jme3.atmosphere.AtmosphereState;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.ToneMapFilter;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.util.SkyFactory;
import com.jme3.util.SkyFactory.EnvMapType;
import com.jme3.water.ocean.HullVolume;
import com.jme3.water.ocean.Ocean;
import com.jme3.water.ocean.OceanFilter;
import com.jme3.water.ocean.OceanFloatControl;
import com.jme3.water.ocean.WaterType;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * An ocean with a floating boat, a pole that stands on the ground, and a
 * shallow, sandy bottom.
 */
public class ScenarioOcean {

    private ScenarioOcean() {
    }

    /**
     * Reflections, the sun's glitter, shadows, foam, and the bottom seen through the water
     */
    public static ScreenshotTest testAbove() {
        return scene(new Vector3f(7f, 3.5f, 9f), new Vector3f(-0.55f, -0.22f, -1f));
    }

    /**
     * The window to the sky, and light patterns on the bottom
     */
    public static ScreenshotTest testBelow() {
        return scene(new Vector3f(7f, -3.5f, 9f), new Vector3f(-0.55f, 0.22f, -1f));
    }

    /**
     * The sea up to the horizon from a height of 600 meters, with hills 2, 6 and
     * 18 kilometers away
     *
     * @param sunElevation the angle of the sun above the horizon (in degrees)
     */
    public static ScreenshotTest testAir(float sunElevation) {
        return screenshotTest(new BaseAppState() {
            @Override
            protected void initialize(Application app) {
                Node rootNode = ((SimpleApplication) app).getRootNode();
                AssetManager assetManager = app.getAssetManager();
                DirectionalLight sun = new DirectionalLight();
                AmbientLight skyLight = new AmbientLight();
                rootNode.addLight(sun);
                rootNode.addLight(skyLight);
                AtmosphereState sky = new AtmosphereState(assetManager, sun);
                sky.setSkyLight(skyLight);
                sky.setSunAngles(20f * FastMath.DEG_TO_RAD, sunElevation * FastMath.DEG_TO_RAD);
                sky.getAtmosphere().setSunIlluminance(new ColorRGBA(10f, 10f, 10f, 1f));
                getStateManager().attach(sky);

                Material material = createMaterial(assetManager, new ColorRGBA(0.2f, 0.19f, 0.13f, 1f));
                for (int i = 0; i < 3; i++) {
                    float distance = 2000f * FastMath.pow(3f, i);
                    Geometry hill = new Geometry("hill " + i, new Sphere(32, 64, 1f));
                    hill.setMaterial(material);
                    hill.setLocalScale(0.12f * distance, 0.05f * distance, 0.12f * distance);
                    hill.setLocalTranslation(0.42f * (i - 1.2f) * distance, 0f, -distance);
                    rootNode.attachChild(hill);
                }

                Ocean ocean = new Ocean();
                ocean.setAtmosphere(sky.getAtmosphere());
                ocean.getWaves().setTime(30.0);
                FilterPostProcessor fpp = new FilterPostProcessor(assetManager);
                fpp.addFilter(new AerialPerspectiveFilter(sky.getAtmosphere()));
                fpp.addFilter(new OceanFilter(ocean));
                fpp.addFilter(new ToneMapFilter(new Vector3f(11.2f, 11.2f, 11.2f)));
                app.getViewPort().addProcessor(fpp);

                Camera camera = app.getCamera();
                camera.setFrustumPerspective(55f, camera.getAspect(), 2f, 200_000f);
                camera.setLocation(new Vector3f(0f, 600f, 0f));
                camera.lookAtDirection(new Vector3f(0f, -0.12f, -1f), Vector3f.UNIT_Y);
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
        }).setFramesToTakeScreenshotsOn(3);
    }

    private static Material createMaterial(AssetManager assetManager, ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        return material;
    }

    private static ScreenshotTest scene(Vector3f location, Vector3f direction) {
        return screenshotTest(new BaseAppState() {
            @Override
            protected void initialize(Application app) {
                SimpleApplication simpleApplication = (SimpleApplication) app;
                Node rootNode = simpleApplication.getRootNode();
                AssetManager assetManager = simpleApplication.getAssetManager();

                rootNode.attachChild(SkyFactory.createSky(assetManager,
                        "Scenes/Beach/FullskiesSunset0068.dds", EnvMapType.CubeMap));
                Vector3f sunDirection = new Vector3f(-4.92f, -4f, 5.9f).normalizeLocal();
                rootNode.addLight(new DirectionalLight(sunDirection, ColorRGBA.White.mult(1.3f)));
                rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.3f)));

                Geometry bottom = new Geometry("bottom", new Quad(400f, 400f));
                bottom.setMaterial(createMaterial(assetManager, new ColorRGBA(0.75f, 0.68f, 0.5f, 1f)));
                bottom.rotate(-FastMath.HALF_PI, 0f, 0f);
                bottom.setLocalTranslation(-200f, -7f, 200f);
                rootNode.attachChild(bottom);

                Geometry pole = new Geometry("pole", new Box(0.3f, 7f, 0.3f));
                pole.setMaterial(createMaterial(assetManager, ColorRGBA.Red));
                pole.setLocalTranslation(3f, 0f, -8f);
                pole.setShadowMode(RenderQueue.ShadowMode.Cast);
                rootNode.attachChild(pole);

                Ocean ocean = new Ocean();
                ocean.setWaterType(WaterType.Tropical);
                ocean.setShadowDistance(200f);
                ocean.getWaves().getSpectrum().setWindSpeed(7f);
                ocean.getWaves().getSpectrum().setFetch(20_000f);
                ocean.getWaves().setTime(30.0);

                Spatial boat = assetManager.loadModel("Models/Boat/boat.j3o");
                boat.setLocalTranslation(-3f, 0f, -5f);
                boat.setShadowMode(RenderQueue.ShadowMode.Cast);
                OceanFloatControl control = new OceanFloatControl(ocean.getWaves(), 5f, 2f);
                control.setHeading(0.9f);
                boat.addControl(control);
                rootNode.attachChild(boat);
                ocean.addDryVolume(HullVolume.attachTo((Node) boat));

                FilterPostProcessor fpp = new FilterPostProcessor(assetManager);
                fpp.addFilter(new OceanFilter(ocean));
                simpleApplication.getViewPort().addProcessor(fpp);

                Camera camera = simpleApplication.getCamera();
                camera.setLocation(location);
                camera.lookAtDirection(direction, Vector3f.UNIT_Y);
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
        }).setFramesToTakeScreenshotsOn(3, 60);
    }
}
