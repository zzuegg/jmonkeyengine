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

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.shader.VarType;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture.MagFilter;
import com.jme3.texture.Texture.MinFilter;
import com.jme3.texture.Texture.WrapMode;
import com.jme3.texture.TextureArray;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.jmonkeyengine.screenshottests.testframework.TestResolution;

/**
 * Renders the features of the physically based terrain materials with their
 * GLSL shaders and with their Slang shaders. Both must look the same.
 */
public class ScenarioPbrTerrainFeatures {

    private static final TestResolution RESOLUTION = new TestResolution(800, 800);

    private ScenarioPbrTerrainFeatures() {
    }

    /**
     * Shows the features of PBRTerrain.
     */
    public static ScreenshotTest testPbrTerrainFeatures() {
        return MaterialFeatures.compareLanguages(TerrainFeatures::new)
                .setFramesToTakeScreenshotsOn(1).setTestResolution(RESOLUTION);
    }

    /**
     * Shows the features of AdvancedPBRTerrain, which has texture arrays.
     */
    public static ScreenshotTest testAdvancedPbrTerrainFeatures() {
        return MaterialFeatures.compareLanguages(AdvancedTerrainFeatures::new)
                .setFramesToTakeScreenshotsOn(1).setTestResolution(RESOLUTION);
    }

    private static class TerrainFeatures extends GroundFeatures {

        private Texture bricks;
        private Texture brickNormals;
        private Texture grass;
        private Texture rock;
        private Texture packed;

        TerrainFeatures(boolean useSlang) {
            super("Common/MatDefs/Terrain/PBRTerrain.j3md", useSlang);
        }

        private void setLayer(Material material, int layer, Texture albedo, Texture normals) {
            material.setTexture("AlbedoMap_" + layer, albedo);
            material.setFloat("AlbedoMap_" + layer + "_scale", 1.5f + layer * 0.5f);
            material.setFloat("Roughness_" + layer, 0.4f + layer * 0.05f);
            material.setFloat("Metallic_" + layer, layer % 3 * 0.2f);
            if (normals != null) {
                material.setTexture("NormalMap_" + layer, normals);
            }
        }

        /**
         * Adds a hill of rock, grass and bricks.
         */
        private Material addLayers() {
            Material material = addGround();
            setAlphaMap(material);
            setLayer(material, 0, rock, null);
            setLayer(material, 1, grass, null);
            setLayer(material, 2, bricks, brickNormals);
            return material;
        }

        private Material addAffliction() {
            Material material = addLayers();
            material.setTexture("AfflictionAlphaMap", load("Textures/Terrain/splat/alpha1.png"));
            material.setInt("AfflictionSplatScale", 1);
            return material;
        }

        private Material addSplat() {
            Material material = addAffliction();
            // The GLSL shader lets the GPU choose the mipmap where the texture
            // coordinates jump.
            Texture albedo = bricks.clone();
            albedo.setMinFilter(MinFilter.BilinearNoMipMaps);
            Texture normals = brickNormals.clone();
            normals.setMinFilter(MinFilter.BilinearNoMipMaps);
            material.setTexture("SplatAlbedoMap", albedo);
            material.setTexture("SplatNormalMap", normals);
            material.setTexture("SplatRoughnessMetallicMap", packed);
            material.setTexture("SplatEmissiveMap", grass);
            material.setColor("AfflictionEmissiveColor", new ColorRGBA(0.3f, 0.1f, 0.4f, 1));
            material.setFloat("AfflictionRoughnessValue", 0.8f);
            material.setFloat("AfflictionMetallicValue", 0.5f);
            return material;
        }

        @Override
        protected void addFeatures() {
            addLights();
            bricks = load("Textures/Terrain/BrickWall/BrickWall.jpg");
            brickNormals = load("Textures/Terrain/BrickWall/BrickWall_normal.jpg");
            grass = load("Textures/Terrain/splat/grass.jpg");
            rock = load("Textures/Terrain/Rock2/rock.jpg");
            packed = load("Models/Tank/Tank_Occ_Rough_Metal.png");

            setLayer(addGround(), 0, bricks, null);
            setLayer(addGround(), 0, bricks, brickNormals);
            addLayers();
            addLayers().setFloat("NormalType", 1);

            Material allLayers = addGround();
            setAlphaMap(allLayers);
            allLayers.setTexture("AlphaMap_1", load("Textures/Terrain/splat/alpha1.png"));
            allLayers.setTexture("AlphaMap_2", load("Textures/Terrain/splat/alpha2.png"));
            Texture[] textures = {rock, grass, bricks};
            for (int layer = 0; layer < 12; layer++) {
                setLayer(allLayers, layer, textures[layer % 3], null);
            }

            addLayers().setBoolean("useTriPlanarMapping", true);
            addLayers().setBoolean("UseTriPlanarMapping_2", true);
            addLayers().setBoolean("HideTiling", true);
            Material hiddenTiling = addLayers();
            hiddenTiling.setBoolean("HideTiling", true);
            hiddenTiling.setBoolean("useTriPlanarMapping", true);

            Material emissive = addLayers();
            emissive.setColor("EmissiveColor_1", new ColorRGBA(0.1f, 0.4f, 0.8f, 0.5f));

            addAffliction();
            Material otherModes = addAffliction();
            otherModes.setInt("AfflictionMode_0", 0);
            otherModes.setInt("AfflictionMode_1", 9);
            addSplat();
            addSplat().setBoolean("useTriPlanarMapping", true);
            addSplat().setFloat("SplatNoiseVar", 0.8f);
            Material tile = addSplat();
            tile.setFloat("TileWidth", 6);
            tile.setVector3("TileLocation", new Vector3f(3, 0, 1));

            addLayers().setTexture("SunLightExposureMap", load("Interface/Logo/Monkey.jpg"));
            addLayers().setFloat("StaticSunExposure", 0.3f);
            Material vertexSun = addLayers();
            vertexSun.setBoolean("UseVertexColorsAsSunExposure", true);
            vertexSun.setBoolean("BrightenIndoorShadows", true);

            addLayers().setBoolean("UseSpecularAA", false);
            Material antiAliasing = addLayers();
            antiAliasing.setFloat("SpecularAASigma", 0.6f);
            antiAliasing.setFloat("SpecularAAKappa", 0.4f);

            addFog().setVector2("LinearFog", new Vector2f(10, 40));
            addFog().setFloat("ExpFog", 0.02f);
            addFog().setFloat("ExpSqFog", 0.03f);

            addLayers().setBoolean("UseFirstLayerAsTransparency", true);
            addLayers().setFloat("AlphaDiscardThreshold", 0.5f);
            for (int mode = 0; mode < 9; mode++) {
                addLayers().setInt("DebugValuesMode", mode);
            }
        }

        private Material addFog() {
            Material material = addLayers();
            material.setBoolean("UseFog", true);
            material.setColor("FogColor", new ColorRGBA(0.3f, 0.3f, 0.4f, 1));
            return material;
        }
    }

    private static class AdvancedTerrainFeatures extends GroundFeatures {

        private static final String FOLDER = "Textures/Terrain/PBR/";
        private TextureArray albedo;
        private TextureArray normals;
        private TextureArray metallicRoughness;

        AdvancedTerrainFeatures(boolean useSlang) {
            super("Common/MatDefs/Terrain/AdvancedPBRTerrain.j3md", useSlang);
        }

        private TextureArray loadArray(String... names) {
            List<Image> images = new ArrayList<>();
            for (String name : names) {
                images.add(load(FOLDER + name + ".png").getImage());
            }
            TextureArray array = new TextureArray(images);
            array.setWrap(WrapMode.Repeat);
            array.setMinFilter(MinFilter.Trilinear);
            array.setMagFilter(MagFilter.Bilinear);
            return array;
        }

        private Material addLayers() {
            Material material = addGround();
            setAlphaMap(material);
            material.setParam("AlbedoTextureArray", VarType.TextureArray, albedo);
            for (int layer = 0; layer < 3; layer++) {
                // The order differs, so that wrong indices show.
                material.setInt("AlbedoMap_" + layer, 2 - layer);
                material.setFloat("AlbedoMap_" + layer + "_scale", 1.5f + layer * 0.5f);
                material.setFloat("Roughness_" + layer, 0.7f);
                material.setFloat("Metallic_" + layer, 0.3f);
            }
            return material;
        }

        private Material addMappedLayers() {
            Material material = addLayers();
            material.setParam("NormalParallaxTextureArray", VarType.TextureArray, normals);
            material.setParam("MetallicRoughnessAoEiTextureArray", VarType.TextureArray,
                    metallicRoughness);
            for (int layer = 0; layer < 3; layer++) {
                material.setInt("NormalMap_" + layer, 2 - layer);
                material.setInt("MetallicRoughnessMap_" + layer, 2 - layer);
            }
            material.setColor("EmissiveColor_1", new ColorRGBA(0.1f, 0.4f, 0.8f, 0.7f));
            return material;
        }

        @Override
        protected void addFeatures() {
            addLights();
            albedo = loadArray("Rock035_1K_Color", "Tiles083_1K_Color", "Gravel015_1K_Color");
            normals = loadArray("Rock035_1K_Normal", "Tiles083_1K_Normal", "Gravel015_1K_Normal");
            metallicRoughness = loadArray("Rock035_PackedMetallicRoughnessMap",
                    "Tiles083_PackedMetallicRoughnessMap", "Gravel_015_PackedMetallicRoughnessMap");

            addLayers();
            addMappedLayers();
            addMappedLayers().setBoolean("useTriPlanarMapping", true);
            addMappedLayers().setBoolean("HideTiling", true);
            Material hiddenTiling = addMappedLayers();
            hiddenTiling.setBoolean("HideTiling", true);
            hiddenTiling.setBoolean("useTriPlanarMapping", true);
            addMappedLayers().setBoolean("UseTriPlanarMapping_1", true);
            Material affliction = addMappedLayers();
            affliction.setTexture("AfflictionAlphaMap", load("Textures/Terrain/splat/alpha1.png"));
        }
    }
}
