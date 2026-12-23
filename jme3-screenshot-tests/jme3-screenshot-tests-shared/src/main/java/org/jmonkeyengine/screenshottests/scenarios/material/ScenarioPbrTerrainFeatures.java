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

import com.jme3.asset.TextureKey;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.shader.VarType;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture.MagFilter;
import com.jme3.texture.Texture.MinFilter;
import com.jme3.texture.Texture.WrapMode;
import com.jme3.texture.TextureArray;
import com.jme3.util.BufferUtils;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.jmonkeyengine.screenshottests.testframework.TestResolution;

/**
 * Renders the features of the physically based terrain materials with their
 * GLSL shaders and with their Slang shaders. Both must look the same.
 */
public class ScenarioPbrTerrainFeatures {

    private static final int CELLS = 24;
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

    /**
     * Creates ground with a hill, which is steep enough for tri-planar mapping.
     */
    private static Mesh createGround() {
        int size = CELLS + 1;
        Vector3f[] positions = new Vector3f[size * size];
        Vector3f[] normals = new Vector3f[size * size];
        Vector2f[] texCoords = new Vector2f[size * size];
        ColorRGBA[] colors = new ColorRGBA[size * size];
        int[] indices = new int[CELLS * CELLS * 6];
        int next = 0;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int vertex = z * size + x;
                float u = (float) x / CELLS;
                float v = (float) z / CELLS;
                float fromX = u - 0.5f;
                float fromZ = v - 0.5f;
                float height = 0.7f * (float) Math.exp(-12 * (fromX * fromX + fromZ * fromZ));
                positions[vertex] = new Vector3f(1.6f * fromX, height, 1.6f * fromZ);
                normals[vertex] = new Vector3f(24 * fromX * height / 1.6f, 1,
                        24 * fromZ * height / 1.6f).normalizeLocal();
                texCoords[vertex] = new Vector2f(u, 1 - v);
                colors[vertex] = new ColorRGBA(u, v, 1, 1);
                if (x < CELLS && z < CELLS) {
                    int[] cell = {vertex, vertex + size, vertex + 1,
                        vertex + 1, vertex + size, vertex + size + 1};
                    for (int index : cell) {
                        indices[next++] = index;
                    }
                }
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, BufferUtils.createFloatBuffer(positions));
        mesh.setBuffer(VertexBuffer.Type.Normal, 3, BufferUtils.createFloatBuffer(normals));
        mesh.setBuffer(VertexBuffer.Type.TexCoord, 2, BufferUtils.createFloatBuffer(texCoords));
        mesh.setBuffer(VertexBuffer.Type.Color, 4, BufferUtils.createFloatBuffer(colors));
        mesh.setBuffer(VertexBuffer.Type.Index, 3, indices);
        mesh.updateBound();
        return mesh;
    }

    private abstract static class GroundFeatures extends MaterialFeatures {

        private final Mesh ground = createGround();

        GroundFeatures(String definition, boolean useSlang) {
            super(definition, useSlang);
        }

        protected Texture load(String name) {
            Texture texture = assetManager.loadTexture(new TextureKey(name, true));
            texture.setWrap(WrapMode.Repeat);
            return texture;
        }

        /**
         * Adds a hill with a new material.
         */
        protected Material addGround() {
            Material material = add();
            getLast().setMesh(ground);
            getLast().rotate(0.5f, 0, 0);
            return material;
        }

        protected void addLights() {
            LightProbe probe = (LightProbe) assetManager.loadAsset(
                    "Scenes/LightProbes/quarry_Probe.j3o");
            probe.setAreaType(LightProbe.AreaType.Spherical);
            probe.setPosition(new Vector3f(3, -4, 2));
            probe.getArea().setRadius(30);
            root.addLight(probe);
            root.addLight(new AmbientLight(new ColorRGBA(0.6f, 0.6f, 0.7f, 1)));
            root.addLight(new DirectionalLight(new Vector3f(-0.3f, -0.6f, -1).normalizeLocal(),
                    new ColorRGBA(1.5f, 1.4f, 1.2f, 1)));
            root.addLight(new PointLight(new Vector3f(1, -3, 2), new ColorRGBA(8, 1, 1, 1), 6));
            root.addLight(new SpotLight(new Vector3f(8, 0, 3), new Vector3f(-1, -0.7f, -0.6f)
                    .normalizeLocal(), 20, new ColorRGBA(8, 8, 40, 1), 0.2f, 0.4f));
        }

        /**
         * Lets the first layers of a material blend.
         */
        protected void setAlphaMap(Material material) {
            material.setTexture("AlphaMap", load("Textures/Terrain/splat/alphamap.png"));
        }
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
