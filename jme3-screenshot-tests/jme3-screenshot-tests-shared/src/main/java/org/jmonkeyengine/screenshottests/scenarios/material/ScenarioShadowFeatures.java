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
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.shadow.AbstractShadowRenderer;
import com.jme3.shadow.CompareMode;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.shadow.EdgeFilteringMode;
import com.jme3.shadow.PointLightShadowRenderer;
import com.jme3.shadow.SpotLightShadowRenderer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.screenshottests.testframework.Scenario;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.jmonkeyengine.screenshottests.testframework.TestResolution;

/**
 * Renders shadows with the GLSL shaders and with the Slang shaders of the
 * shadow passes: every filter and compare mode, every type of light, and
 * objects that are transparent, skinned, morphed and instanced. Both must look
 * the same.
 */
public class ScenarioShadowFeatures {

    private static final int COLUMNS = 6;
    private static final int ROWS = 4;

    private ScenarioShadowFeatures() {
    }

    public static ScreenshotTest testShadowFeatures() {
        return new ScreenshotTest(
                new Scenario("GLSL", new ShadowFeatures(false)),
                new Scenario("Slang", new ShadowFeatures(true)))
                .setTestResolution(new TestResolution(COLUMNS * 200, ROWS * 160))
                .setFramesToTakeScreenshotsOn(2);
    }

    /**
     * Has a view for each kind of shadow, each with a scene of its own.
     */
    private static class ShadowFeatures extends BaseAppState {

        private static final Vector3f SUN = new Vector3f(0.9f, -1, -0.1f).normalizeLocal();

        private final boolean useSlang;
        private final List<Node> scenes = new ArrayList<>();
        private AssetManager assetManager;
        private RenderManager renderManager;
        private Texture2D holes;

        ShadowFeatures(boolean useSlang) {
            this.useSlang = useSlang;
        }

        @Override
        protected void initialize(Application app) {
            MaterialFeatures.selectLanguage(app, useSlang);
            assetManager = app.getAssetManager();
            renderManager = app.getRenderManager();
            holes = createHoles();

            for (CompareMode compareMode : CompareMode.values()) {
                for (EdgeFilteringMode filter : EdgeFilteringMode.values()) {
                    configure(addSun(createScene("Common/MatDefs/Light/Lighting.j3md"), 3),
                            compareMode, filter);
                }
            }

            configure(addSpot(createScene("Common/MatDefs/Light/Lighting.j3md")),
                    CompareMode.Hardware, EdgeFilteringMode.PCF4);
            configure(addSpot(createScene("Common/MatDefs/Misc/Unshaded.j3md")),
                    CompareMode.Software, EdgeFilteringMode.Bilinear);
            configure(addPoint(createScene("Common/MatDefs/Light/Lighting.j3md")),
                    CompareMode.Hardware, EdgeFilteringMode.Bilinear);
            configure(addPoint(createScene("Common/MatDefs/Misc/Unshaded.j3md")),
                    CompareMode.Software, EdgeFilteringMode.PCFPOISSON);

            // Only the sides that face the light receive shadows.
            configure(addSun(createScene("Common/MatDefs/Misc/Unshaded.j3md"), 4),
                    CompareMode.Hardware, EdgeFilteringMode.PCF4)
                    .setRenderBackFacesShadows(false);
            configure(addSpot(createScene("Common/MatDefs/Light/Lighting.j3md")),
                    CompareMode.Hardware, EdgeFilteringMode.PCF4)
                    .setRenderBackFacesShadows(false);
            configure(addPoint(createScene("Common/MatDefs/Misc/Unshaded.j3md")),
                    CompareMode.Hardware, EdgeFilteringMode.PCF4)
                    .setRenderBackFacesShadows(false);

            // The shadows fade out in the distance.
            AbstractShadowRenderer fading = configure(
                    addSun(createScene("Common/MatDefs/Light/Lighting.j3md"), 2),
                    CompareMode.Hardware, EdgeFilteringMode.Bilinear);
            fading.setShadowZExtend(14);
            fading.setShadowZFadeLength(8);
            fading.setShadowIntensity(1);

            configure(addSun(createScene("Common/MatDefs/Light/PBRLighting.j3md"), 1),
                    CompareMode.Hardware, EdgeFilteringMode.PCF4);

            // One material without shadow passes makes the renderer use its own.
            Node other = createScene("Common/MatDefs/Misc/Unshaded.j3md");
            Geometry floor = (Geometry) other.getChild("Floor");
            floor.setMaterial(new Material(assetManager, "Common/MatDefs/Misc/ShowNormals.j3md"));
            configure(addSun(other, 3), CompareMode.Hardware, EdgeFilteringMode.Bilinear);
        }

        private AbstractShadowRenderer configure(AbstractShadowRenderer shadows,
                CompareMode compareMode, EdgeFilteringMode filter) {
            shadows.setShadowCompareMode(compareMode);
            shadows.setEdgeFilteringMode(filter);
            return shadows;
        }

        private AbstractShadowRenderer addSun(Node scene, int splits) {
            DirectionalLight light = new DirectionalLight(SUN, new ColorRGBA(0.7f, 0.7f, 0.6f, 1));
            scene.addLight(light);
            DirectionalLightShadowRenderer shadows
                    = new DirectionalLightShadowRenderer(assetManager, 256, splits);
            shadows.setLight(light);
            addView(scene).addProcessor(shadows);
            return shadows;
        }

        private AbstractShadowRenderer addSpot(Node scene) {
            SpotLight light = new SpotLight(new Vector3f(3, 6, 3),
                    new Vector3f(-3, -6, -3).normalizeLocal(), 30);
            light.setSpotInnerAngle(0.4f);
            light.setSpotOuterAngle(0.5f);
            scene.addLight(light);
            SpotLightShadowRenderer shadows = new SpotLightShadowRenderer(assetManager, 256);
            shadows.setLight(light);
            addView(scene).addProcessor(shadows);
            return shadows;
        }

        private AbstractShadowRenderer addPoint(Node scene) {
            PointLight light = new PointLight(new Vector3f(0.2f, 2.5f, 0.3f), ColorRGBA.White, 30);
            scene.addLight(light);
            PointLightShadowRenderer shadows = new PointLightShadowRenderer(assetManager, 256);
            shadows.setLight(light);
            addView(scene).addProcessor(shadows);
            return shadows;
        }

        private ViewPort addView(Node scene) {
            int index = scenes.size();
            int column = index % COLUMNS;
            int row = ROWS - 1 - index / COLUMNS;
            Camera camera = new Camera(COLUMNS * 200, ROWS * 160);
            camera.setViewPort(column / (float) COLUMNS, (column + 1) / (float) COLUMNS,
                    row / (float) ROWS, (row + 1) / (float) ROWS);
            camera.setFrustumPerspective(45, 200f / 160f, 1, 60);
            camera.setLocation(new Vector3f(4, 6, 8));
            camera.lookAt(new Vector3f(0, 0.3f, 0), Vector3f.UNIT_Y);
            ViewPort view = renderManager.createMainView("Shadows " + index, camera);
            view.setBackgroundColor(new ColorRGBA(0.1f, 0.1f, 0.15f, 1));
            view.setClearFlags(false, false, false);
            view.attachScene(scene);
            scenes.add(scene);
            return view;
        }

        private Node createScene(String definition) {
            Node scene = new Node("Scene");
            scene.setShadowMode(ShadowMode.CastAndReceive);
            scene.addLight(new AmbientLight(new ColorRGBA(0.2f, 0.2f, 0.25f, 1)));

            Geometry floor = new Geometry("Floor", new Box(12, 0.1f, 12));
            floor.setMaterial(createMaterial(definition, false));
            floor.setLocalTranslation(0, -0.1f, 0);
            // If it cast shadows too, rounding would decide whether it shades itself.
            floor.setShadowMode(ShadowMode.Receive);
            scene.attachChild(floor);

            Geometry fence = new Geometry("Fence", new Box(1, 0.8f, 0.05f));
            fence.setMaterial(createMaterial(definition, true));
            fence.setLocalTranslation(-1.5f, 0.8f, 0.2f);
            scene.attachChild(fence);

            Geometry skinned = new Geometry("Skinned", MaterialFeatures.createMesh());
            skinned.setMaterial(createMaterial(definition, false));
            MaterialFeatures.skin(skinned);
            skinned.setLocalTranslation(1.2f, 0.7f, 1.2f);
            skinned.rotate(0, 0.3f, 0);
            scene.attachChild(skinned);

            Geometry morphed = new Geometry("Morphed", MaterialFeatures.createMesh());
            morphed.setMaterial(createMaterial(definition, false));
            MaterialFeatures.morph(morphed, 1, 2);
            morphed.setLocalTranslation(-1.2f, 0.8f, 2);
            // The normals must not be stretched like the positions.
            morphed.setLocalScale(0.6f, 1.2f, 0.9f);
            morphed.rotate(0, 0.4f, 0);
            scene.attachChild(morphed);

            InstancedNode instances = MaterialFeatures.createInstances(
                    MaterialFeatures.createSphere(), createMaterial(definition, false));
            instances.setLocalTranslation(1, 1.2f, -1);
            scene.attachChild(instances);
            return scene;
        }

        private Material createMaterial(String definition, boolean hasHoles) {
            Material material = new Material(assetManager, definition);
            if (definition.contains("Unshaded")) {
                material.setColor("Color", new ColorRGBA(0.6f, 0.7f, 0.6f, 1));
            }
            if (hasHoles) {
                String name = definition.contains("Unshaded") ? "ColorMap"
                        : definition.contains("PBR") ? "BaseColorMap" : "DiffuseMap";
                material.setTexture(name, holes);
                material.setFloat("AlphaDiscardThreshold", 0.5f);
            }
            if (definition.contains("PBR")) {
                material.setFloat("Metallic", 0);
            }
            return material;
        }

        private static Texture2D createHoles() {
            int size = 64;
            ByteBuffer data = BufferUtils.createByteBuffer(size * size * 4);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    float distance = FastMath.sqrt(FastMath.sqr(x % 16 - 7.5f)
                            + FastMath.sqr(y % 16 - 7.5f));
                    data.put((byte) 255).put((byte) (x * 4)).put((byte) (y * 4));
                    data.put((byte) (FastMath.saturate((distance - 3) / 4) * 255));
                }
            }
            data.flip();
            Texture2D texture = new Texture2D(new Image(Image.Format.RGBA8, size, size, data,
                    ColorSpace.sRGB));
            texture.setMagFilter(Texture.MagFilter.Bilinear);
            texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
            return texture;
        }

        @Override
        public void update(float tpf) {
            for (Node scene : scenes) {
                scene.updateLogicalState(tpf);
            }
        }

        @Override
        public void render(RenderManager rm) {
            for (Node scene : scenes) {
                scene.updateGeometricState();
            }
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
