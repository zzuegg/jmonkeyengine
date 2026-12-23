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
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.TechniqueDef.LightMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.texture.Texture;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.jmonkeyengine.screenshottests.testframework.TestResolution;

/**
 * Renders the features of TerrainLighting, Terrain and HeightBasedTerrain with
 * their GLSL shaders and with their Slang shaders. Both must look the same.
 */
public class ScenarioTerrainFeatures {

    private ScenarioTerrainFeatures() {
    }

    /**
     * Shows TerrainLighting with all lights in one pass.
     */
    public static ScreenshotTest testSinglePass() {
        return createTest(LightMode.SinglePass);
    }

    /**
     * Shows TerrainLighting with a pass for each light.
     */
    public static ScreenshotTest testMultiPass() {
        return createTest(LightMode.MultiPass);
    }

    private static ScreenshotTest createTest(LightMode lightMode) {
        return MaterialFeatures.compareLanguages(
                useSlang -> new LightingFeatures(lightMode, useSlang))
                .setFramesToTakeScreenshotsOn(1).setTestResolution(new TestResolution(800, 800));
    }

    /**
     * Shows the materials that have no light.
     */
    public static ScreenshotTest testWithoutLight() {
        return MaterialFeatures.compareLanguages(UnlitFeatures::new)
                .setFramesToTakeScreenshotsOn(1);
    }

    private static class LightingFeatures extends GroundFeatures {

        private final LightMode lightMode;
        private Texture[] layers;
        private Texture normals;

        LightingFeatures(LightMode lightMode, boolean useSlang) {
            super("Common/MatDefs/Terrain/TerrainLighting.j3md", useSlang);
            this.lightMode = lightMode;
        }

        @Override
        protected void initialize(Application app) {
            app.getRenderManager().setPreferredLightMode(lightMode);
            app.getRenderManager().setSinglePassLightBatchSize(4);
            super.initialize(app);
        }

        private void setLayer(Material material, int layer) {
            String name = layer == 0 ? "DiffuseMap" : "DiffuseMap_" + layer;
            material.setTexture(name, layers[layer % layers.length]);
            material.setFloat("DiffuseMap_" + layer + "_scale", 1.5f + layer % 4 * 0.5f);
        }

        /**
         * Adds a hill of rock, grass and bricks.
         */
        private Material addLayers() {
            Material material = addGround();
            setAlphaMap(material);
            for (int layer = 0; layer < 3; layer++) {
                setLayer(material, layer);
            }
            return material;
        }

        private Material addShiny() {
            Material material = addLayers();
            material.setFloat("Shininess", 12);
            return material;
        }

        /**
         * Adds a hill with 12 layers.
         */
        private Material addAllLayers() {
            Material material = addGround();
            for (int layer = 0; layer < 12; layer++) {
                setLayer(material, layer);
            }
            material.setTexture("AlphaMap", load("Textures/Terrain/splat/alphamap.png"));
            material.setTexture("AlphaMap_1", load("Textures/Terrain/splat/alpha1.png"));
            material.setTexture("AlphaMap_2", load("Textures/Terrain/splat/alpha2.png"));
            return material;
        }

        @Override
        protected void addFeatures() {
            root.addLight(new AmbientLight(new ColorRGBA(0.2f, 0.2f, 0.25f, 1)));
            root.addLight(new DirectionalLight(new Vector3f(-0.3f, -0.6f, -1).normalizeLocal(),
                    new ColorRGBA(0.6f, 0.6f, 0.5f, 1)));
            root.addLight(new PointLight(new Vector3f(1, -3, 2), new ColorRGBA(0.9f, 0.3f, 0.3f, 1),
                    12));
            root.addLight(new SpotLight(new Vector3f(8, 0, 3), new Vector3f(-1, -0.7f, -0.6f)
                    .normalizeLocal(), 30, new ColorRGBA(0.3f, 0.5f, 1, 1), 0.2f, 0.4f));
            layers = new Texture[] {load("Textures/Terrain/Rock2/rock.jpg"),
                load("Textures/Terrain/splat/grass.jpg"),
                load("Textures/Terrain/BrickWall/BrickWall.jpg"),
                load("Interface/Logo/Monkey.png")};
            normals = load("Textures/Terrain/BrickWall/BrickWall_normal.jpg");

            addGround();
            addGround().setTexture("DiffuseMap", layers[2]);
            addLayers();
            addShiny();
            addShiny().setTexture("SpecularMap", load("Interface/Logo/Monkey.jpg"));

            Material shininess = addShiny();
            shininess.setTexture("SpecularMap", load("Interface/Logo/Monkey.jpg"));
            shininess.setBoolean("useSpecularMapAsShininess", true);
            addLayers().setBoolean("useTriPlanarMapping", true);
            addLayers().setBoolean("isTerrainGrid", true);
            Material alpha = addLayers();
            alpha.setTexture("DiffuseMap_1", layers[3]);
            alpha.setBoolean("useDiffuseAlpha", true);
            Material triPlanarAlpha = addLayers();
            triPlanarAlpha.setTexture("DiffuseMap_1", layers[3]);
            triPlanarAlpha.setBoolean("useDiffuseAlpha", true);
            triPlanarAlpha.setBoolean("useTriPlanarMapping", true);
            // Transparent where the first layer is weak.
            addLayers().getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
            addAllLayers();

            // On the first layer, on another one, and on all of them.
            addShiny().setTexture("NormalMap", normals);
            addShiny().setTexture("NormalMap_1", normals);
            Material allNormals = addShiny();
            allNormals.setTexture("NormalMap", normals);
            allNormals.setTexture("NormalMap_1", normals);
            allNormals.setTexture("NormalMap_2", normals);
            Material triPlanarNormals = addShiny();
            triPlanarNormals.setTexture("NormalMap_2", normals);
            triPlanarNormals.setBoolean("useTriPlanarMapping", true);
            addAllLayers().setBoolean("useTriPlanarMapping", true);

            Material lastNormals = addAllLayers();
            lastNormals.setTexture("NormalMap_4", normals);
            lastNormals.setTexture("NormalMap_9", normals);
            lastNormals.setTexture("NormalMap_11", normals);
            Material lastTriPlanarNormals = addAllLayers();
            lastTriPlanarNormals.setTexture("NormalMap_4", normals);
            lastTriPlanarNormals.setTexture("NormalMap_11", normals);
            lastTriPlanarNormals.setBoolean("useTriPlanarMapping", true);
        }
    }

    private static class UnlitFeatures extends GroundFeatures {

        UnlitFeatures(boolean useSlang) {
            super("Common/MatDefs/Terrain/Terrain.j3md", useSlang);
        }

        private Material addLayers() {
            Material material = addGround();
            material.setTexture("Alpha", load("Textures/Terrain/splat/alphamap.png"));
            String[] names = {"Rock2/rock", "splat/grass", "BrickWall/BrickWall"};
            for (int layer = 1; layer <= 3; layer++) {
                material.setTexture("Tex" + layer,
                        load("Textures/Terrain/" + names[layer - 1] + ".jpg"));
                material.setFloat("Tex" + layer + "Scale", 1 + layer * 0.5f);
            }
            return material;
        }

        private Material addRegions() {
            Material material = addGround();
            material.setFloat("terrainSize", 1);
            material.setTexture("slopeColorMap", load("Textures/Terrain/BrickWall/BrickWall.jpg"));
            material.setFloat("slopeTileFactor", 2);
            String[] names = {"road", "grass", "dirt", "grass"};
            for (int i = 0; i < names.length; i++) {
                material.setTexture("region" + (i + 1) + "ColorMap",
                        load("Textures/Terrain/splat/" + names[i] + ".jpg"));
                material.setVector3("region" + (i + 1),
                        new Vector3f(0.2f * i - 0.2f, 0.2f * i, 1 + i));
            }
            return material;
        }

        @Override
        protected void addFeatures() {
            addLayers();
            addLayers().setBoolean("useTriPlanarMapping", true);
            setDefinition("Common/MatDefs/Terrain/HeightBasedTerrain.j3md");
            addRegions();
            addRegions().setBoolean("HideTiling", true);
            addRegions();
            getLast().setLocalScale(1.2f, 0.7f, 1);
        }
    }
}
