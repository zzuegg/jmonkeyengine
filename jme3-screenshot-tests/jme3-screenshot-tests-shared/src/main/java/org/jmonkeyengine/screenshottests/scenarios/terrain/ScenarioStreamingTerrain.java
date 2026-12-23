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
package org.jmonkeyengine.screenshottests.scenarios.terrain;

import static org.jmonkeyengine.screenshottests.testframework.ScreenshotTestBase.screenshotTest;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.terrain.heightmap.ImageBasedHeightMap;
import com.jme3.terrain.streaming.HeightMapTileSource;
import com.jme3.terrain.streaming.NoiseTileSource;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.terrain.streaming.TerrainTileSource;
import com.jme3.texture.Texture;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

public class ScenarioStreamingTerrain {

    /**
     * Shows a bounded terrain with painted textures, or an endless one whose textures depend on
     * height and slope.
     */
    public static ScreenshotTest testStreamingTerrain(boolean endless) {
        return screenshotTest(new BaseAppState() {

            @Override
            protected void initialize(Application app) {
                SimpleApplication simpleApp = (SimpleApplication) app;
                AssetManager assetManager = app.getAssetManager();
                app.getViewPort().setBackgroundColor(new ColorRGBA(0.4f, 0.55f, 0.8f, 1f));

                TerrainTileSource source;
                if (endless) {
                    source = new NoiseTileSource(128, 6, 3, 1500f, 450f);
                    app.getCamera().setFrustumPerspective(55f, app.getCamera().getAspect(), 1f, 15000f);
                    app.getCamera().setLocation(new Vector3f(0f, 300f, 0f));
                } else {
                    Texture image = assetManager.loadTexture("Textures/Terrain/splat/mountains512.png");
                    ImageBasedHeightMap heightMap = new ImageBasedHeightMap(image.getImage(), 0.3f);
                    heightMap.load();
                    heightMap.smooth(0.9f, 1);
                    source = new HeightMapTileSource(heightMap.getHeightMap(), 64);
                    app.getCamera().setLocation(new Vector3f(0f, 160f, -200f));
                }
                app.getCamera().lookAtDirection(new Vector3f(0f, -0.4f, 1f), Vector3f.UNIT_Y);

                StreamingTerrain terrain = new StreamingTerrain("terrain", source);
                // Load at once, so that every run shows the same.
                terrain.setExecutor(Runnable::run);
                terrain.setMaxUploadsPerFrame(1000);
                terrain.setLodFadeTime(0f);
                terrain.setMaterial(endless ? createHeightBasedMaterial(assetManager)
                        : createPaintedMaterial(assetManager));
                terrain.setCamera(app.getCamera());
                terrain.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
                simpleApp.getRootNode().attachChild(terrain);

                DirectionalLight sun = new DirectionalLight(
                        new Vector3f(-0.8f, -0.5f, 0.35f).normalizeLocal(), ColorRGBA.White);
                simpleApp.getRootNode().addLight(sun);
                simpleApp.getRootNode().addLight(new AmbientLight(new ColorRGBA(0.3f, 0.3f, 0.35f, 1f)));
                // With fewer than 4 maps, one of the shader's samplers has no map of its own.
                DirectionalLightShadowRenderer shadows
                        = new DirectionalLightShadowRenderer(assetManager, 1024, 3);
                shadows.setLight(sun);
                shadows.setShadowZExtend(500f);
                app.getViewPort().addProcessor(shadows);
            }

            private Material createPaintedMaterial(AssetManager assetManager) {
                Material material
                        = new Material(assetManager, "Common/MatDefs/Terrain/TerrainLighting.j3md");
                material.setTexture("AlphaMap",
                        assetManager.loadTexture("Textures/Terrain/splat/alphamap.png"));
                String[] names = {"grass", "dirt", "road"};
                for (int i = 0; i < names.length; i++) {
                    material.setTexture(i == 0 ? "DiffuseMap" : "DiffuseMap_" + i,
                            loadTexture(assetManager, "splat/" + names[i] + ".jpg"));
                    material.setFloat("DiffuseMap_" + i + "_scale", 32f);
                }
                return material;
            }

            private Material createHeightBasedMaterial(AssetManager assetManager) {
                Material material
                        = new Material(assetManager, "Common/MatDefs/Terrain/HeightBasedTerrain.j3md");
                material.setFloat("terrainSize", 512f);
                material.setTexture("slopeColorMap", loadTexture(assetManager, "Rock2/rock.jpg"));
                material.setFloat("slopeTileFactor", 8f);
                material.setBoolean("HideTiling", true);
                String[] names = {"dirt", "grass", "grass", "road"};
                for (int i = 0; i < names.length; i++) {
                    material.setTexture("region" + (i + 1) + "ColorMap",
                            loadTexture(assetManager, "splat/" + names[i] + ".jpg"));
                    // Each region is strongest at its height, and blends into the next one.
                    float height = -150f + 100f * i;
                    material.setVector3("region" + (i + 1), new Vector3f(height - 100f, height, 8f));
                }
                return material;
            }

            private Texture loadTexture(AssetManager assetManager, String name) {
                Texture texture = assetManager.loadTexture("Textures/Terrain/" + name);
                texture.setWrap(Texture.WrapMode.Repeat);
                return texture;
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
        }).setFramesToTakeScreenshotsOn(20);
    }
}
