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
import com.jme3.asset.TextureKey;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.material.TechniqueDef.LightMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture.WrapMode;
import com.jme3.util.TangentBinormalGenerator;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.jmonkeyengine.screenshottests.testframework.TestResolution;

/**
 * Renders the features of the Lighting material with its GLSL shaders and with
 * its Slang shaders. Both must look the same.
 */
public class ScenarioLightingFeatures {

    private ScenarioLightingFeatures() {
    }

    /**
     * Shows all lights in one pass.
     */
    public static ScreenshotTest testSinglePass() {
        return createTest(LightMode.SinglePass, 4);
    }

    /**
     * Shows two lights in each pass, so that the second pass adds to the first.
     */
    public static ScreenshotTest testSinglePassBatches() {
        return createTest(LightMode.SinglePass, 2);
    }

    /**
     * Shows each light in a pass of its own.
     */
    public static ScreenshotTest testMultiPass() {
        return createTest(LightMode.MultiPass, 1);
    }

    private static ScreenshotTest createTest(LightMode lightMode, int batchSize) {
        return MaterialFeatures.compareLanguages(
                useSlang -> new LightingFeatures(lightMode, batchSize, useSlang))
                .setTestResolution(new TestResolution(700, 800));
    }

    private static class LightingFeatures extends MaterialFeatures {

        private final LightMode lightMode;
        private final int batchSize;

        LightingFeatures(LightMode lightMode, int batchSize, boolean useSlang) {
            super("Common/MatDefs/Light/Lighting.j3md", useSlang);
            this.lightMode = lightMode;
            this.batchSize = batchSize;
        }

        @Override
        protected void initialize(Application app) {
            app.getRenderManager().setPreferredLightMode(lightMode);
            app.getRenderManager().setSinglePassLightBatchSize(batchSize);
            super.initialize(app);
        }

        private Texture load(String name) {
            Texture texture = assetManager.loadTexture(new TextureKey(name, true));
            texture.setWrap(WrapMode.Repeat);
            return texture;
        }

        /**
         * Adds a box with a highlight.
         */
        private Material addShiny() {
            Material material = add();
            setShiny(material);
            return material;
        }

        private static void setShiny(Material material) {
            material.setBoolean("UseMaterialColors", true);
            material.setColor("Ambient", new ColorRGBA(0.6f, 0.8f, 1, 1));
            material.setColor("Diffuse", new ColorRGBA(0.9f, 0.7f, 0.6f, 1));
            material.setColor("Specular", new ColorRGBA(0.5f, 0.6f, 0.4f, 1));
            material.setFloat("Shininess", 12);
        }

        private Material addReflecting(boolean isSphereMap) {
            Material material = addShiny();
            setReflecting(material, isSphereMap);
            return material;
        }

        private void setReflecting(Material material, boolean isSphereMap) {
            if (isSphereMap) {
                material.setTexture("EnvMap", load("Textures/Sky/St Peters/StPeters.jpg"));
                material.setBoolean("EnvMapAsSphereMap", true);
            } else {
                TextureKey key = new TextureKey("Textures/Sky/Bright/BrightSky.dds", true);
                key.setTextureTypeHint(Texture.Type.CubeMap);
                material.setTexture("EnvMap", assetManager.loadTexture(key));
            }
            material.setVector3("FresnelParams", new Vector3f(0.2f, 0.3f, 1.5f));
        }

        private Material addFoggy() {
            Material material = addShiny();
            material.setBoolean("UseFog", true);
            material.setColor("FogColor", new ColorRGBA(0.3f, 0.3f, 0.4f, 1));
            return material;
        }

        @Override
        protected void addFeatures() {
            root.addLight(new AmbientLight(new ColorRGBA(0.15f, 0.15f, 0.2f, 1)));
            root.addLight(new DirectionalLight(new Vector3f(-0.3f, -0.6f, -1).normalizeLocal(),
                    new ColorRGBA(0.4f, 0.4f, 0.35f, 1)));
            root.addLight(new PointLight(new Vector3f(1, -4, 3), new ColorRGBA(0.9f, 0.3f, 0.3f, 1),
                    12));
            root.addLight(new SpotLight(new Vector3f(9, -4, 6),
                    new Vector3f(-1, -0.5f, -0.9f).normalizeLocal(), 40,
                    new ColorRGBA(0.3f, 0.5f, 1, 1), 0.3f, 0.6f));

            Texture bricks = load("Textures/Terrain/BrickWall/BrickWall.jpg");
            Texture brickNormals = load("Textures/Terrain/BrickWall/BrickWall_normal.jpg");
            Texture brickHeights = load("Textures/Terrain/BrickWall/BrickWall_height.jpg");
            Texture normalsAndHeights
                    = load("Textures/Terrain/BrickWall/BrickWall_normal_parallax.dds");
            Texture monkey = load("Interface/Logo/Monkey.jpg");
            Texture ramp = assetManager.loadTexture("Textures/ColorRamp/toon.png");

            add();
            addShiny();
            addShiny().setTexture("DiffuseMap", bricks);

            Material colors = addShiny();
            colors.setBoolean("UseVertexColor", true);
            add().setBoolean("UseVertexColor", true);

            Material mapped = addShiny();
            mapped.setTexture("DiffuseMap", bricks);
            mapped.setTexture("NormalMap", brickNormals);
            mapped.setTexture("SpecularMap", monkey);

            Material otherNormals = addShiny();
            otherNormals.setTexture("NormalMap", brickNormals);
            otherNormals.setFloat("NormalType", 1);

            Material parallax = addShiny();
            parallax.setTexture("DiffuseMap", bricks);
            parallax.setTexture("NormalMap", brickNormals);
            parallax.setTexture("ParallaxMap", brickHeights);

            Material onlyParallax = addShiny();
            onlyParallax.setTexture("DiffuseMap", bricks);
            onlyParallax.setTexture("ParallaxMap", brickHeights);

            Material withoutTangents = addShiny();
            withoutTangents.setTexture("DiffuseMap", bricks);
            withoutTangents.setTexture("ParallaxMap", brickHeights);
            getLast().getMesh().clearBuffer(VertexBuffer.Type.Tangent);

            Material bumpsWithoutTangents = addShiny();
            bumpsWithoutTangents.setTexture("DiffuseMap", bricks);
            bumpsWithoutTangents.setTexture("NormalMap", brickNormals);
            bumpsWithoutTangents.setTexture("ParallaxMap", brickHeights);
            getLast().getMesh().clearBuffer(VertexBuffer.Type.Tangent);

            Material packedParallax = addShiny();
            packedParallax.setTexture("DiffuseMap", bricks);
            packedParallax.setTexture("NormalMap", normalsAndHeights);
            packedParallax.setBoolean("PackedNormalParallax", true);

            Material steepParallax = addShiny();
            steepParallax.setTexture("DiffuseMap", bricks);
            steepParallax.setTexture("NormalMap", brickNormals);
            steepParallax.setTexture("ParallaxMap", brickHeights);
            steepParallax.setBoolean("SteepParallax", true);

            Material steepPackedParallax = addShiny();
            steepPackedParallax.setTexture("DiffuseMap", bricks);
            // The GLSL shader lets the GPU choose the mipmap inside of a loop,
            // where the result is undefined.
            Texture withoutMipMaps = normalsAndHeights.clone();
            withoutMipMaps.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
            steepPackedParallax.setTexture("NormalMap", withoutMipMaps);
            steepPackedParallax.setBoolean("PackedNormalParallax", true);
            steepPackedParallax.setBoolean("SteepParallax", true);

            Material alphaMap = addShiny();
            alphaMap.setTexture("AlphaMap", monkey);
            alphaMap.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
            getLast().setQueueBucket(RenderQueue.Bucket.Transparent);

            Material discard = addShiny();
            discard.setBoolean("UseVertexColor", true);
            discard.setFloat("AlphaDiscardThreshold", 0.5f);
            discard.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);

            Material inside = addShiny();
            inside.setTexture("NormalMap", brickNormals);
            inside.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Front);

            Material rampMap = addShiny();
            rampMap.setTexture("ColorRamp", ramp);

            Material lightMap = addShiny();
            lightMap.setTexture("LightMap", monkey);

            Material separate = addShiny();
            separate.setTexture("DiffuseMap", bricks);
            separate.setTexture("LightMap", monkey);
            separate.setBoolean("SeparateTexCoord", true);

            addReflecting(false);
            Material sphereMap = addReflecting(true);
            sphereMap.setTexture("SpecularMap", bricks);
            addReflecting(false).setTexture("ColorRamp", ramp);

            Material hsv = addShiny();
            hsv.setTexture("DiffuseMap", monkey);
            hsv.setVector3("HSVOffset", new Vector3f(0.4f, 0.1f, 0.1f));

            addFoggy().setVector2("LinearFog", new Vector2f(10, 40));
            addFoggy().setFloat("ExpFog", 0.02f);
            addFoggy().setFloat("ExpSqFog", 0.03f);

            Material skinned = addSkinned();
            setShiny(skinned);
            skinned.setTexture("NormalMap", brickNormals);
            setReflecting(addSkinned(), false);
            addMorphed(2, 2).setTexture("DiffuseMap", monkey);
            addMorphed(1, 3).setTexture("NormalMap", brickNormals);
            addScaled().setTexture("NormalMap", brickNormals);
            // The poles of a sphere have no tangents, so this uses boxes.
            Mesh box = new Box(0.25f, 0.25f, 0.25f);
            TangentBinormalGenerator.generate(box);
            Material instanced = addInstanced(box);
            setShiny(instanced);
            instanced.setTexture("NormalMap", brickNormals);

            addShiny().setBoolean("VertexLighting", true);

            Material vertexRamp = addShiny();
            vertexRamp.setBoolean("VertexLighting", true);
            vertexRamp.setTexture("ColorRamp", ramp);

            Material vertexMaps = addShiny();
            vertexMaps.setBoolean("VertexLighting", true);
            vertexMaps.setBoolean("UseVertexColor", true);
            vertexMaps.setTexture("DiffuseMap", bricks);
            vertexMaps.setTexture("NormalMap", brickNormals);
            vertexMaps.setTexture("LightMap", monkey);

            Material vertexInstanced = addInstanced();
            setShiny(vertexInstanced);
            vertexInstanced.setBoolean("VertexLighting", true);

            Material vertexSkinned = addSkinned();
            setShiny(vertexSkinned);
            vertexSkinned.setBoolean("VertexLighting", true);

            addShiny().setTexture("DiffuseMap", monkey);
            getLast().setLocalScale(-1f, 1f, 1f);
            addShiny().setTexture("NormalMap", brickNormals);
            getLast().setLocalScale(-1f, 1f, 1f);
        }
    }
}
