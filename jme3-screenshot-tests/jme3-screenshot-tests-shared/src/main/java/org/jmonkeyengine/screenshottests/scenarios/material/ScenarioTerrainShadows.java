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
package org.jmonkeyengine.screenshottests.scenarios.material;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.streaming.HeightMapTileSource;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.texture.Texture;
import org.jmonkeyengine.screenshottests.testframework.Scenario;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * Flies over a {@link TerrainQuad} and a {@link StreamingTerrain} that have the
 * same material and cast shadows. The GLSL and the Slang shaders must look the
 * same.
 */
public class ScenarioTerrainShadows {

    private ScenarioTerrainShadows() {
    }

    /**
     * @param definition the asset path of a terrain material definition
     */
    public static ScreenshotTest testTerrainShadows(String definition) {
        return new ScreenshotTest(
                new Scenario("GLSL", new Terrains(definition, false)),
                new Scenario("Slang", new Terrains(definition, true)))
                .setFramesToTakeScreenshotsOn(2, 3, 4, 20);
    }

    private static class Terrains extends BaseAppState {

        private static final int SIZE = 128;

        private final String definition;
        private final boolean useSlang;
        private AssetManager assetManager;
        private Application app;

        Terrains(String definition, boolean useSlang) {
            this.definition = definition;
            this.useSlang = useSlang;
        }

        @Override
        protected void initialize(Application app) {
            this.app = app;
            MaterialFeatures.selectLanguage(app, useSlang);
            assetManager = app.getAssetManager();
            app.getViewPort().setBackgroundColor(new ColorRGBA(0.3f, 0.4f, 0.6f, 1));

            Node root = ((SimpleApplication) app).getRootNode();
            root.setShadowMode(ShadowMode.CastAndReceive);
            float[] heights = createHeights();

            TerrainQuad quad = new TerrainQuad("Quad", 33, SIZE + 1, heights);
            quad.setMaterial(createMaterial());
            // The normals must not be stretched like the positions.
            quad.setLocalScale(0.5f, 1, 1);
            quad.setLocalTranslation(-35, 0, 0);
            root.attachChild(quad);

            StreamingTerrain streaming = new StreamingTerrain("Streaming",
                    new HeightMapTileSource(heights, 32));
            streaming.setMaterial(createMaterial());
            streaming.setCamera(app.getCamera());
            // Load at once, so that every run shows the same.
            streaming.setExecutor(Runnable::run);
            streaming.setMaxUploadsPerFrame(1000);
            streaming.setLodFadeTime(0);
            streaming.setLodDistance(40);
            streaming.setLocalTranslation(66, 0, 0);
            root.attachChild(streaming);

            DirectionalLight sun = new DirectionalLight(
                    new Vector3f(-0.8f, -0.5f, 0.3f).normalizeLocal(), new ColorRGBA(2, 2, 1.8f, 1));
            root.addLight(sun);
            root.addLight(new AmbientLight(new ColorRGBA(1, 1, 1.2f, 1)));
            DirectionalLightShadowRenderer shadows
                    = new DirectionalLightShadowRenderer(assetManager, 1024, 3);
            shadows.setLight(sun);
            shadows.setShadowIntensity(0.7f);
            // The shaders then use the normals too.
            shadows.setRenderBackFacesShadows(false);
            app.getViewPort().addProcessor(shadows);
            moveCamera(0);
        }

        private static float[] createHeights() {
            float[] heights = new float[(SIZE + 1) * (SIZE + 1)];
            for (int z = 0; z <= SIZE; z++) {
                for (int x = 0; x <= SIZE; x++) {
                    heights[z * (SIZE + 1) + x] = 5 * FastMath.sin(x * 0.13f)
                            * FastMath.cos(z * 0.11f) + 1.5f * FastMath.sin(x * 0.4f + z * 0.3f);
                }
            }
            return heights;
        }

        private Material createMaterial() {
            Material material = new Material(assetManager, definition);
            String[] names = {"grass", "dirt", "road"};
            for (int i = 0; i < names.length; i++) {
                Texture layer = load("splat/" + names[i] + ".jpg");
                if (definition.contains("PBR")) {
                    material.setTexture("AlbedoMap_" + i, layer);
                    material.setFloat("AlbedoMap_" + i + "_scale", 16);
                    material.setFloat("Metallic_" + i, 0);
                } else if (definition.contains("Lighting")) {
                    material.setTexture(i == 0 ? "DiffuseMap" : "DiffuseMap_" + i, layer);
                    material.setFloat("DiffuseMap_" + i + "_scale", 16);
                } else if (definition.contains("HeightBased")) {
                    // The middle of each region is as high as the end of the one before.
                    material.setTexture("region" + (i + 1) + "ColorMap", layer);
                    material.setVector3("region" + (i + 1), new Vector3f(5 * i - 10, 5 * i - 5, 8));
                    material.setTexture("region4ColorMap", layer);
                    material.setVector3("region4", new Vector3f(5, 10, 8));
                } else {
                    material.setTexture("Tex" + (i + 1), layer);
                    material.setFloat("Tex" + (i + 1) + "Scale", 16);
                }
            }
            if (definition.contains("HeightBased")) {
                material.setFloat("terrainSize", SIZE);
                material.setTexture("slopeColorMap", load("Rock2/rock.jpg"));
                material.setFloat("slopeTileFactor", 8);
            } else {
                String name = definition.contains("Lighting") || definition.contains("PBR")
                        ? "AlphaMap" : "Alpha";
                material.setTexture(name, load("splat/alphamap.png"));
            }
            return material;
        }

        private Texture load(String name) {
            Texture texture = assetManager.loadTexture(new TextureKey("Textures/Terrain/" + name, true));
            texture.setWrap(Texture.WrapMode.Repeat);
            return texture;
        }

        private void moveCamera(float distance) {
            app.getCamera().setLocation(new Vector3f(distance, 45, -95 + distance));
            app.getCamera().lookAt(new Vector3f(distance, -10, 0), Vector3f.UNIT_Y);
        }

        @Override
        public void update(float tpf) {
            // Independent of the time, so that every run shows the same.
            moveCamera(app.getCamera().getLocation().x + 1.5f);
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
    }
}
