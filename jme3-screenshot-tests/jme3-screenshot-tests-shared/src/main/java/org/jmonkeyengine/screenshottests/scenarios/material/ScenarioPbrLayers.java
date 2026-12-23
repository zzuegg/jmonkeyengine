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
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture.WrapMode;
import com.jme3.util.TangentBinormalGenerator;
import org.jmonkeyengine.screenshottests.testframework.Scenario;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * Renders the features of the PBRLighting material that only its Slang shaders
 * have. Each row shows one of them, from weak to strong.
 */
public class ScenarioPbrLayers {

    private static final int COLUMNS = 5;
    private static final ColorRGBA RED = new ColorRGBA(0.5f, 0.02f, 0.02f, 1);

    private ScenarioPbrLayers() {
    }

    /**
     * Shows clear coats, other indices of refraction, colored reflections and
     * fibers.
     */
    public static ScreenshotTest testPbrCoats() {
        return new ScreenshotTest(new Scenario("Coats", new PbrCoats()))
                .setFramesToTakeScreenshotsOn(1);
    }

    /**
     * Shows long highlights, thin films, thin leaves and reflectors.
     */
    public static ScreenshotTest testPbrEffects() {
        return new ScreenshotTest(new Scenario("Effects", new PbrEffects()))
                .setFramesToTakeScreenshotsOn(1);
    }

    /**
     * Shows the maps.
     */
    public static ScreenshotTest testPbrLayerMaps() {
        return new ScreenshotTest(new Scenario("Maps", new PbrLayerMaps()))
                .setFramesToTakeScreenshotsOn(1);
    }

    /**
     * Shows glass that blends with what is behind it.
     */
    public static ScreenshotTest testPbrBlendedGlass() {
        return new ScreenshotTest(new Scenario("Blended", new PbrGlass(false)))
                .setFramesToTakeScreenshotsOn(2);
    }

    /**
     * Shows glass that bends the light from behind.
     */
    public static ScreenshotTest testPbrRefraction() {
        return new ScreenshotTest(new Scenario("Refraction", new PbrGlass(true)))
                .setFramesToTakeScreenshotsOn(2);
    }

    /**
     * Shows that thin objects look the same from both sides, and glass in the
     * light of all light passes.
     */
    public static ScreenshotTest testPbrSides() {
        return new ScreenshotTest(new Scenario("Sides", new PbrSides()))
                .setFramesToTakeScreenshotsOn(1);
    }

    private abstract static class LayerFeatures extends MaterialFeatures {

        LayerFeatures() {
            super("Common/MatDefs/Light/PBRLighting.j3md", true);
        }

        protected void addLights() {
            LightProbe probe = (LightProbe) assetManager.loadAsset(
                    "Scenes/LightProbes/quarry_Probe.j3o");
            probe.getArea().setRadius(100);
            root.addLight(probe);
            root.addLight(new DirectionalLight(new Vector3f(-0.5f, -0.7f, -0.8f).normalizeLocal(),
                    new ColorRGBA(2, 2, 2, 1)));
        }

        protected Texture load(String name) {
            Texture texture = assetManager.loadTexture(new TextureKey(name, true));
            texture.setWrap(WrapMode.Repeat);
            return texture;
        }

        protected Material addSphere(ColorRGBA color, float metallic, float roughness) {
            Material material = add();
            Geometry geometry = getLast();
            Mesh sphere = new Sphere(48, 48, 0.85f);
            TangentBinormalGenerator.generate(sphere);
            geometry.setMesh(sphere);
            geometry.rotate(-1.4f, 0, 0);
            material.setColor("BaseColor", color);
            material.setFloat("Metallic", metallic);
            material.setFloat("Roughness", roughness);
            return material;
        }
    }

    private static class PbrCoats extends LayerFeatures {

        @Override
        protected void addFeatures() {
            addLights();
            for (int i = 0; i < COLUMNS; i++) {
                addSphere(RED, 0, 0.6f).setFloat("Clearcoat", i / 4f);
            }
            for (int i = 0; i < COLUMNS; i++) {
                Material material = addSphere(RED, 0, 0.3f);
                material.setFloat("Ior", 1 + i * 0.35f);
            }
            for (int i = 0; i < COLUMNS; i++) {
                Material material = addSphere(new ColorRGBA(0.02f, 0.02f, 0.02f, 1), 0, 0.3f);
                material.setFloat("SpecularFactor", i / 4f);
                material.setColor("SpecularColor", new ColorRGBA(1, 0.5f, 0.1f, 1));
            }
            for (int i = 0; i < COLUMNS; i++) {
                Material material = addSphere(RED, 0, 0.8f);
                material.setColor("SheenColor", new ColorRGBA(0.6f, 0.6f, 1, 1));
                material.setFloat("SheenRoughness", i / 4f);
            }
        }
    }

    private static class PbrEffects extends LayerFeatures {

        @Override
        protected void addFeatures() {
            addLights();
            for (int i = 0; i < COLUMNS; i++) {
                Material material = addSphere(new ColorRGBA(0.9f, 0.9f, 0.9f, 1), 1, 0.3f);
                material.setFloat("AnisotropyStrength", i < 3 ? i / 2f : 1);
                material.setFloat("AnisotropyRotation", i < 3 ? 0 : (i - 2) * 0.785f);
            }
            for (int i = 0; i < COLUMNS; i++) {
                Material material = addSphere(new ColorRGBA(0.3f, 0.3f, 0.3f, 1), 1, 0.15f);
                material.setFloat("Iridescence", 1);
                material.setFloat("IridescenceThicknessMax", 100 + i * 150);
            }
            root.addLight(new PointLight(new Vector3f(3.75f, -4.5f, -1.8f),
                    new ColorRGBA(8, 8, 8, 1), 6));
            for (int i = 0; i < COLUMNS; i++) {
                Material material = addSphere(new ColorRGBA(0.1f, 0.4f, 0.05f, 1), 0, 0.8f);
                material.setFloat("DiffuseTransmission", i / 4f);
                material.setColor("DiffuseTransmissionColor", new ColorRGBA(0.6f, 0.9f, 0.1f, 1));
            }
            for (int i = 0; i < COLUMNS; i++) {
                addSphere(new ColorRGBA(0.9f, 0.9f, 0.9f, 1), 1, 0.3f)
                        .setFloat("Retroreflection", i / 4f);
            }
        }
    }

    private static class PbrLayerMaps extends LayerFeatures {

        @Override
        protected void addFeatures() {
            addLights();
            Texture monkey = load("Interface/Logo/Monkey.jpg");
            Texture packed = load("Models/Tank/Tank_Occ_Rough_Metal.png");
            Texture brickNormals = load("Textures/Terrain/BrickWall/BrickWall_normal.jpg");
            Texture alpha = load("Textures/ColoredTex/Monkey.png");

            Material material = addSphere(RED, 0, 0.6f);
            material.setFloat("Clearcoat", 1);
            material.setTexture("ClearcoatMap", monkey);

            material = addSphere(RED, 0, 0.6f);
            material.setFloat("Clearcoat", 1);
            material.setFloat("ClearcoatRoughness", 1);
            material.setTexture("ClearcoatRoughnessMap", packed);

            material = addSphere(RED, 0, 0.6f);
            material.setFloat("Clearcoat", 1);
            material.setTexture("ClearcoatNormalMap", brickNormals);
            material.setFloat("ClearcoatNormalScale", 0.5f);

            material = addSphere(RED, 0, 0.6f);
            material.setFloat("Clearcoat", 1);
            material.setTexture("NormalMap", brickNormals);

            material = addSphere(RED, 0, 0.6f);
            material.setTexture("SpecularFactorMap", alpha);

            material = addSphere(ColorRGBA.Black, 0, 0.2f);
            material.setTexture("SpecularColorMap", monkey);
            material.setFloat("Ior", 2);

            material = addSphere(RED, 0, 0.6f);
            material.setColor("SheenColor", ColorRGBA.White);
            material.setFloat("SheenRoughness", 0.4f);
            material.setTexture("SheenColorMap", monkey);

            material = addSphere(RED, 0, 0.6f);
            material.setColor("SheenColor", ColorRGBA.White);
            material.setFloat("SheenRoughness", 1);
            material.setTexture("SheenRoughnessMap", alpha);

            material = addSphere(ColorRGBA.White, 1, 0.3f);
            material.setFloat("AnisotropyStrength", 1);
            material.setTexture("AnisotropyMap", brickNormals);

            material = addSphere(ColorRGBA.White, 1, 0.3f);
            material.setFloat("AnisotropyStrength", 0.8f);
            material.setTexture("NormalMap", brickNormals);

            material = addSphere(ColorRGBA.Gray, 1, 0.2f);
            material.setFloat("Iridescence", 1);
            material.setTexture("IridescenceMap", monkey);

            material = addSphere(ColorRGBA.Gray, 1, 0.2f);
            material.setFloat("Iridescence", 1);
            material.setTexture("IridescenceThicknessMap", monkey);

            material = addSphere(ColorRGBA.Green, 0, 0.6f);
            material.setFloat("DiffuseTransmission", 1);
            material.setTexture("DiffuseTransmissionMap", alpha);

            material = addSphere(ColorRGBA.Green, 0, 0.6f);
            material.setFloat("DiffuseTransmission", 1);
            material.setTexture("DiffuseTransmissionColorMap", monkey);

            material = addSphere(ColorRGBA.White, 1, 0.3f);
            material.setFloat("Retroreflection", 1);
            material.setTexture("RetroreflectionMap", monkey);
        }
    }

    private static class PbrSides extends LayerFeatures {

        @Override
        protected void addFeatures() {
            // One light in each pass
            getApplication().getRenderManager().setSinglePassLightBatchSize(1);
            // Shines through the objects, to the camera.
            root.addLight(new DirectionalLight(new Vector3f(0.3f, -0.4f, 1).normalizeLocal(),
                    new ColorRGBA(3, 3, 3, 1)));
            // Pairs of the front and the back of a leaf, and then a curtain
            for (int i = 0; i < 4; i++) {
                Material material = addQuad(new ColorRGBA(0.1f, 0.4f, 0.05f, 1), i % 2 == 1);
                material.setFloat("DiffuseTransmission", 0.8f);
                material.setColor("DiffuseTransmissionColor", new ColorRGBA(0.6f, 0.9f, 0.1f, 1));
                if (i > 1) {
                    material.setColor("SheenColor", ColorRGBA.White);
                    material.setFloat("SheenRoughness", 0.3f);
                }
            }
            // Clear glass has no diffuse part, so it stays dark.
            Material clear = addQuad(ColorRGBA.White, false);
            clear.setFloat("DiffuseTransmission", 1);
            clear.setFloat("Transmission", 1);

            // The highlights on the left and the right are as strong as each
            // other, though they are drawn in different passes.
            root.addLight(new PointLight(new Vector3f(-1, -2, 4), new ColorRGBA(8, 8, 8, 1), 30));
            root.addLight(new PointLight(new Vector3f(8.6f, -2, 4), new ColorRGBA(8, 8, 8, 1), 30));
            for (int i = 0; i < COLUMNS; i++) {
                Material material = addSphere(new ColorRGBA(1, 1, 1, 1 - i * 0.2f), 0, 0.4f);
                material.setFloat("Transmission", 1);
                material.getAdditionalRenderState().setBlendMode(BlendMode.PremultAlpha);
                getLast().setQueueBucket(RenderQueue.Bucket.Transparent);
            }
            // The second one of each pair is mirrored, which must not matter.
            for (int i = 0; i < 4; i++) {
                Material material = addSphere(new ColorRGBA(0.1f, 0.4f, 0.05f, 1), 0, 0.3f);
                material.setFloat("DiffuseTransmission", i < 2 ? 0.8f : 0);
                getLast().setLocalScale(i % 2 == 0 ? 1 : -1, 1, 1);
            }
        }

        private Material addQuad(ColorRGBA color, boolean fromBehind) {
            Material material = addSphere(color, 0, 0.8f);
            material.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
            Mesh quad = new Quad(1.6f, 1.6f);
            quad.setBuffer(VertexBuffer.Type.Position, 3, new float[]{
                -0.8f, -0.8f, 0, 0.8f, -0.8f, 0, 0.8f, 0.8f, 0, -0.8f, 0.8f, 0});
            TangentBinormalGenerator.generate(quad);
            getLast().setMesh(quad);
            getLast().setLocalRotation(new Quaternion().fromAngles(0, fromBehind ? FastMath.PI : 0, 0));
            return material;
        }
    }

    private static class PbrGlass extends LayerFeatures {

        private final boolean isRefracting;

        PbrGlass(boolean isRefracting) {
            this.isRefracting = isRefracting;
        }

        @Override
        protected void addFeatures() {
            addLights();
            Node background = new Node("Background");
            root.attachChild(background);
            Geometry wall = new Geometry("Wall", new Quad(16, 12));
            wall.setLocalTranslation(-4, -8.5f, -2.5f);
            wall.getMesh().scaleTextureCoordinates(new Vector2f(6, 5));
            Material bricks = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
            bricks.setTexture("BaseColorMap",
                    load("Textures/Terrain/BrickWall/BrickWall.jpg"));
            bricks.setFloat("Metallic", 0);
            wall.setMaterial(bricks);
            background.attachChild(wall);
            for (int i = 0; i < 3; i++) {
                Geometry pole = new Geometry("Pole", new Box(0.12f, 5, 0.12f));
                pole.setLocalTranslation(i * 3.8f + 0.2f, -3, -1.6f);
                Material paint = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
                paint.setColor("Color", new ColorRGBA(i % 2, 0.6f, 1 - i % 2, 1));
                pole.setMaterial(paint);
                background.attachChild(pole);
            }
            if (isRefracting) {
                getApplication().getViewPort().setPipeline(new FrameGraph(assetManager));
            }

            for (int i = 0; i < COLUMNS; i++) {
                addGlass(ColorRGBA.White, i / 6f);
            }
            for (int i = 0; i < COLUMNS; i++) {
                addGlass(ColorRGBA.White, 0).setFloat("Thickness", i * 0.4f);
            }
            for (int i = 0; i < COLUMNS; i++) {
                Material glass = addGlass(ColorRGBA.White, 0);
                glass.setFloat("Thickness", 1);
                glass.setColor("AttenuationColor", new ColorRGBA(0.1f, 0.7f, 0.4f, 1));
                glass.setFloat("AttenuationDistance", 2f / (i + 0.5f));
            }
            addGlass(new ColorRGBA(1, 0.5f, 0.1f, 1), 0);
            addGlass(ColorRGBA.White, 0).setTexture("TransmissionMap",
                    load("Interface/Logo/Monkey.jpg"));
            Material dispersion = addGlass(ColorRGBA.White, 0);
            dispersion.setFloat("Thickness", 1.5f);
            dispersion.setFloat("Dispersion", 5);
            Material frosted = addGlass(ColorRGBA.White, 0.5f);
            frosted.setFloat("Clearcoat", 1);
            Material bumpy = addGlass(ColorRGBA.White, 0.1f);
            bumpy.setTexture("NormalMap", load("Textures/Terrain/BrickWall/BrickWall_normal.jpg"));
            bumpy.setFloat("Thickness", 0.5f);
        }

        private Material addGlass(ColorRGBA color, float roughness) {
            Material material = addSphere(color, 0, roughness);
            material.setFloat("Transmission", 1);
            material.getAdditionalRenderState().setBlendMode(BlendMode.PremultAlpha);
            getLast().setQueueBucket(RenderQueue.Bucket.Transparent);
            if (isRefracting) {
                material.setBoolean("UseOpaqueColorMap", true);
            }
            return material;
        }
    }
}
