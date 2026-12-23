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
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.light.OrientedBoxProbeArea;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture.WrapMode;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * Renders the features of the PBRLighting material with its GLSL shaders and
 * with its Slang shaders. Both must look the same.
 */
public class ScenarioPbrFeatures {

    private ScenarioPbrFeatures() {
    }

    /**
     * Shows the maps and parameters of the material in the light of one probe
     * and of several lights, which need more than one pass.
     */
    public static ScreenshotTest testPbrFeatures() {
        return MaterialFeatures.compareLanguages(PbrFeatures::new).setFramesToTakeScreenshotsOn(1);
    }

    /**
     * Shows how light probes blend, and light that depends on the sun.
     */
    public static ScreenshotTest testPbrEnvironment() {
        return MaterialFeatures.compareLanguages(PbrEnvironment::new)
                .setFramesToTakeScreenshotsOn(1);
    }

    private abstract static class LitFeatures extends MaterialFeatures {

        LitFeatures(boolean useSlang) {
            super("Common/MatDefs/Light/PBRLighting.j3md", useSlang);
        }

        protected Texture load(String name) {
            Texture texture = assetManager.loadTexture(new TextureKey(name, true));
            texture.setWrap(WrapMode.Repeat);
            return texture;
        }

        /**
         * Adds a box that is neither a mirror nor completely dull.
         */
        protected Material addSmooth(float metallic) {
            Material material = add();
            material.setFloat("Metallic", metallic);
            material.setFloat("Roughness", 0.35f);
            return material;
        }

        protected LightProbe addProbe(Vector3f position, float radius) {
            LightProbe asset = (LightProbe) assetManager.loadAsset(
                    "Scenes/LightProbes/quarry_Probe.j3o");
            LightProbe probe = (LightProbe) asset.clone();
            probe.setAreaType(LightProbe.AreaType.Spherical); // creates an area of its own
            probe.setPosition(position);
            probe.getArea().setRadius(radius);
            root.addLight(probe);
            return probe;
        }

        protected void addSun() {
            root.addLight(new DirectionalLight(new Vector3f(-0.3f, -0.6f, -1).normalizeLocal(),
                    new ColorRGBA(1.5f, 1.4f, 1.2f, 1)));
        }
    }

    private static class PbrFeatures extends LitFeatures {

        PbrFeatures(boolean useSlang) {
            super(useSlang);
        }

        @Override
        protected void addFeatures() {
            addProbe(new Vector3f(3, -4, 2), 30);
            addSun();
            root.addLight(new PointLight(new Vector3f(1, -3, 2), new ColorRGBA(8, 1, 1, 1), 6));
            root.addLight(new PointLight(new Vector3f(6, -8, 2), new ColorRGBA(1, 8, 1, 1), 0));
            root.addLight(new SpotLight(new Vector3f(8, 0, 3), new Vector3f(-1, -0.7f, -0.6f)
                    .normalizeLocal(), 20, new ColorRGBA(8, 8, 40, 1), 0.2f, 0.4f));

            Texture bricks = load("Textures/Terrain/BrickWall/BrickWall.jpg");
            Texture brickNormals = load("Textures/Terrain/BrickWall/BrickWall_normal.jpg");
            Texture brickHeights = load("Textures/Terrain/BrickWall/BrickWall_height.jpg");
            Texture normalsAndHeights
                    = load("Textures/Terrain/BrickWall/BrickWall_normal_parallax.dds");
            Texture monkey = load("Interface/Logo/Monkey.jpg");
            Texture packed = load("Models/Tank/Tank_Occ_Rough_Metal.png");
            Texture roughness = load("Textures/Terrain/PBR/Tiles083_1K_Roughness.png");

            addSmooth(0);
            addSmooth(1).setColor("BaseColor", new ColorRGBA(1, 0.7f, 0.3f, 1));

            Material mapped = addSmooth(0);
            mapped.setTexture("BaseColorMap", bricks);
            mapped.setTexture("NormalMap", brickNormals);

            Material scaled = addSmooth(0);
            scaled.setTexture("NormalMap", brickNormals);
            scaled.setFloat("NormalType", 1);
            scaled.setFloat("NormalScale", 2);

            Material separateMaps = add();
            separateMaps.setTexture("RoughnessMap", roughness);
            separateMaps.setTexture("MetallicMap", monkey);

            Material packedMaps = add();
            packedMaps.setTexture("MetallicRoughnessMap", packed);
            packedMaps.setBoolean("AoPackedInMRMap", true);
            packedMaps.setFloat("AoStrength", 0.7f);

            Material specular = add();
            specular.setBoolean("UseSpecGloss", true);
            specular.setTexture("SpecularMap", monkey);
            specular.setTexture("GlossinessMap", roughness);
            specular.setColor("Specular", new ColorRGBA(1, 0.6f, 0.2f, 1));

            Material packedSpecular = add();
            packedSpecular.setBoolean("UseSpecGloss", true);
            packedSpecular.setTexture("SpecularGlossinessMap", monkey);
            packedSpecular.setFloat("Glossiness", 0.6f);

            Material parallax = addSmooth(0);
            parallax.setTexture("BaseColorMap", bricks);
            parallax.setTexture("NormalMap", brickNormals);
            parallax.setTexture("ParallaxMap", brickHeights);

            Material steepParallax = addSmooth(0);
            steepParallax.setTexture("BaseColorMap", bricks);
            steepParallax.setTexture("NormalMap", normalsAndHeights);
            steepParallax.setBoolean("PackedNormalParallax", true);
            steepParallax.setBoolean("SteepParallax", true);

            Material lightMap = addSmooth(0);
            lightMap.setTexture("LightMap", monkey);

            Material occlusion = addSmooth(0);
            occlusion.setTexture("LightMap", monkey);
            occlusion.setBoolean("LightMapAsAOMap", true);
            occlusion.setBoolean("SeparateTexCoord", true);

            Material emissive = addSmooth(0);
            emissive.setTexture("EmissiveMap", monkey);
            emissive.setColor("Emissive", new ColorRGBA(0.2f, 1, 0.2f, 0.8f));
            emissive.setFloat("EmissiveIntensity", 1);

            Material colors = addSmooth(0);
            colors.setBoolean("UseVertexColor", true);
            colors.setTexture("BaseColorMap", monkey);
            colors.setVector3("HSVOffset", new Vector3f(0.4f, 0.1f, 0.1f));

            Material discard = addSmooth(0);
            discard.setBoolean("UseVertexColor", true);
            discard.setFloat("AlphaDiscardThreshold", 0.5f);

            Material transparent = addSmooth(0);
            transparent.setColor("BaseColor", new ColorRGBA(1, 0.2f, 0.2f, 0.4f));
            transparent.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
            getLast().setQueueBucket(RenderQueue.Bucket.Transparent);

            Material linearFog = addSmooth(0);
            linearFog.setBoolean("UseFog", true);
            linearFog.setColor("FogColor", new ColorRGBA(0.6f, 0.6f, 0.7f, 1));
            linearFog.setVector2("LinearFog", new Vector2f(5, 25));

            Material fog = addSmooth(0);
            fog.setBoolean("UseFog", true);
            fog.setColor("FogColor", new ColorRGBA(0.6f, 0.6f, 0.7f, 1));
            fog.setFloat("ExpFog", 0.05f);

            Material squaredFog = addSmooth(0);
            squaredFog.setBoolean("UseFog", true);
            squaredFog.setColor("FogColor", new ColorRGBA(0.6f, 0.6f, 0.7f, 1));
            squaredFog.setFloat("ExpSqFog", 0.05f);

            Material antiAliased = addSmooth(1);
            antiAliased.setTexture("NormalMap", brickNormals);
            antiAliased.setFloat("SpecularAASigma", 0.5f);
            antiAliased.setFloat("SpecularAAKappa", 0.3f);

            Material aliased = addSmooth(1);
            aliased.setTexture("NormalMap", brickNormals);
            aliased.setBoolean("UseSpecularAA", false);
            aliased.setBoolean("HorizonFade", true);

            // The camera sees the inner sides.
            Material inside = addSmooth(0);
            inside.setBoolean("TwoSidedLighting", true);
            inside.setTexture("NormalMap", brickNormals);
            inside.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Front);

            addSkinned().setTexture("NormalMap", brickNormals);
            addMorphed(2, 2).setTexture("BaseColorMap", monkey);
            addMorphed(2, 3).setTexture("NormalMap", brickNormals);
            addInstanced().setTexture("NormalMap", brickNormals);
            addScaled().setTexture("NormalMap", brickNormals);
        }
    }

    private static class PbrEnvironment extends LitFeatures {

        PbrEnvironment(boolean useSlang) {
            super(useSlang);
        }

        @Override
        protected void addFeatures() {
            addSun();
            root.addLight(new PointLight(new Vector3f(1, -3, 2), new ColorRGBA(8, 1, 1, 1), 6));
            addProbe(new Vector3f(0, -2, 0), 6);
            LightProbe box = addProbe(new Vector3f(6, -2, 0), 1);
            box.setAreaType(LightProbe.AreaType.OrientedBox);
            box.getArea().setCenter(new Vector3f(6, -2, 0));
            ((OrientedBoxProbeArea) box.getArea())
                    .setExtent(new Vector3f(5, 6, 4));
            addProbe(new Vector3f(3, -6, 1), 7);

            Texture monkey = load("Interface/Logo/Monkey.jpg");
            for (int i = 0; i < 5; i++) {
                Material mirror = addSmooth(1);
                mirror.setFloat("Roughness", 0.1f + 0.2f * i);
            }

            addSmooth(0).setFloat("StaticSunIntensity", 0.3f);
            addSmooth(0).setTexture("SunLightExposureMap", monkey);
            addSmooth(0).setBoolean("UseVertexColorsAsSunIntensity", true);
            Material indoor = addSmooth(0);
            indoor.setFloat("StaticSunIntensity", 0);
            indoor.setBoolean("BrightenIndoorShadows", true);
            Material dark = addSmooth(0);
            dark.setFloat("StaticSunIntensity", 0);

            for (int mode = -1; mode <= 8; mode++) {
                Material debug = add();
                debug.setTexture("MetallicRoughnessMap",
                        load("Models/Tank/Tank_Occ_Rough_Metal.png"));
                debug.setBoolean("AoPackedInMRMap", true);
                debug.setTexture("BaseColorMap", monkey);
                debug.setTexture("EmissiveMap", monkey);
                debug.setTexture("NormalMap",
                        load("Textures/Terrain/BrickWall/BrickWall_normal.jpg"));
                debug.setInt("DebugValuesMode", mode);
            }
        }
    }
}
