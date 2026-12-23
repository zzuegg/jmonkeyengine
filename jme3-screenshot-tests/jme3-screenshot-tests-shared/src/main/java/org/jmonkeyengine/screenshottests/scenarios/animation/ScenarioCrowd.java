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
package org.jmonkeyengine.screenshottests.scenarios.animation;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.crowd.BakedClips;
import com.jme3.anim.crowd.CrowdLevel;
import com.jme3.anim.crowd.CrowdNode;
import com.jme3.anim.tween.action.BlendableAction;
import com.jme3.anim.util.AnimMigrationUtils;
import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.MatParamTexture;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.shadow.EdgeFilteringMode;

import java.util.Arrays;

import org.jmonkeyengine.screenshottests.testframework.Scenario;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.jmonkeyengine.screenshottests.testframework.ShaderLanguage;

/**
 * Animated characters drawn one by one and as a {@link CrowdNode} have to look
 * the same.
 */
public class ScenarioCrowd {

    private static final float SAMPLES_PER_SECOND = 30f;

    /**
     * Unshaded characters with the GLSL shaders and with the Slang shaders, one
     * by one and as a crowd.
     */
    public static ScreenshotTest testUnshadedCrowd() {
        return new ScreenshotTest(
                new Scenario("GLSL", new CrowdState(CrowdNode.PaletteAccess.Auto, false)),
                new Scenario("SlangOneByOne", new CrowdState(null, true)),
                new Scenario("Slang", new CrowdState(CrowdNode.PaletteAccess.Auto, true)),
                new Scenario("SlangWithTexture", new CrowdState(CrowdNode.PaletteAccess.Texture, true))
        ).setFramesToTakeScreenshotsOn(1, 2, 3, 40);
    }

    /**
     * Three models with different materials, sizes, animations and animation
     * times, some with a weapon in their hand, casting shadows on each other.
     */
    public static ScreenshotTest testCrowd() {
        return new ScreenshotTest(
                new Scenario("OneByOne", new CrowdState(null)),
                new Scenario("Crowd", new CrowdState(CrowdNode.PaletteAccess.Auto)),
                new Scenario("CrowdWithTexture", new CrowdState(CrowdNode.PaletteAccess.Texture))
        ).setFramesToTakeScreenshotsOn(1, 2, 3, 40);
    }

    /**
     * The same characters as in {@link #testCrowd()}, playing baked clips. While
     * clips blend, they look a little different from the joints, so this
     * compares the ways to read the samples with each other.
     */
    public static ScreenshotTest testBakedCrowd() {
        return new ScreenshotTest(
                new Scenario("Baked", new CrowdState(CrowdNode.PaletteAccess.Auto).setBaked()),
                new Scenario("BakedWithTexture", new CrowdState(CrowdNode.PaletteAccess.Texture).setBaked())
        ).setFramesToTakeScreenshotsOn(1, 3, 40);
    }

    /**
     * Unshaded characters that play baked clips, with the GLSL shaders and with
     * the Slang shaders.
     */
    public static ScreenshotTest testUnshadedBakedCrowd() {
        return new ScreenshotTest(
                new Scenario("GLSL", new CrowdState(CrowdNode.PaletteAccess.Auto, false).setBaked()),
                new Scenario("Slang", new CrowdState(CrowdNode.PaletteAccess.Auto, true).setBaked()),
                new Scenario("SlangWithTexture",
                        new CrowdState(CrowdNode.PaletteAccess.Texture, true).setBaked())
        ).setFramesToTakeScreenshotsOn(1, 3, 40);
    }

    /**
     * Unshaded characters whose joints are updated in every fourth frame, with
     * the GLSL shaders and with the Slang shaders.
     */
    public static ScreenshotTest testUnshadedCrowdLevels() {
        return new ScreenshotTest(
                new Scenario("GLSL", new CrowdState(CrowdNode.PaletteAccess.Auto, false).setInterval(4)),
                new Scenario("Slang", new CrowdState(CrowdNode.PaletteAccess.Auto, true).setInterval(4)),
                new Scenario("SlangWithTexture",
                        new CrowdState(CrowdNode.PaletteAccess.Texture, true).setInterval(4))
        ).setFramesToTakeScreenshotsOn(3, 41, 42);
    }

    /**
     * Characters with a physically based material and deferred lighting. They
     * hold a pose, so baked clips and blended poses have to look the same as joints.
     */
    public static ScreenshotTest testDeferredCrowd() {
        return new ScreenshotTest(
                new Scenario("OneByOne", new CrowdState(null).setDeferred()),
                new Scenario("Crowd", new CrowdState(CrowdNode.PaletteAccess.Auto).setDeferred()),
                new Scenario("Levels", new CrowdState(CrowdNode.PaletteAccess.Auto).setDeferred().setInterval(4)),
                new Scenario("Baked", new CrowdState(CrowdNode.PaletteAccess.Auto).setDeferred().setBaked()),
                new Scenario("BakedWithTexture",
                        new CrowdState(CrowdNode.PaletteAccess.Texture).setDeferred().setBaked())
        ).setFramesToTakeScreenshotsOn(10);
    }

    private static class CrowdState extends BaseAppState {

        private final CrowdNode.PaletteAccess access;
        private final Boolean useSlang;
        private boolean baked = false;
        private boolean deferred = false;
        private int interval = 0;

        /**
         * @param access how the crowd passes the pose to the shaders, or null
         * to draw the characters one by one
         */
        CrowdState(CrowdNode.PaletteAccess access) {
            this(access, null);
        }

        /**
         * @param access how the crowd passes the pose to the shaders, or null
         * to draw the characters one by one
         * @param useSlang whether to use Slang shaders, with unshaded materials
         * for the characters, or null to keep the materials of the models
         */
        CrowdState(CrowdNode.PaletteAccess access, Boolean useSlang) {
            this.access = access;
            this.useSlang = useSlang;
        }

        /**
         * Makes the characters play baked clips.
         */
        CrowdState setBaked() {
            baked = true;
            return this;
        }

        /**
         * Updates the joints only once in so many frames.
         */
        CrowdState setInterval(int interval) {
            this.interval = interval;
            return this;
        }

        /**
         * Uses deferred lighting without shadows, and stops the animations.
         */
        CrowdState setDeferred() {
            deferred = true;
            return this;
        }

        @Override
        protected void initialize(Application app) {
            Node rootNode = ((SimpleApplication) app).getRootNode();
            AssetManager assetManager = app.getAssetManager();

            if (useSlang != null) {
                if (!useSlang) {
                    ShaderLanguage.useGlsl(app);
                } else if (!ShaderLanguage.hasSlang(app)) {
                    throw new IllegalStateException("This renderer cannot use Slang.");
                }
            }

            app.getCamera().setLocation(new Vector3f(0f, 9f, 18f));
            app.getCamera().lookAt(new Vector3f(0f, 1f, 0f), Vector3f.UNIT_Y);
            app.getViewPort().setBackgroundColor(ColorRGBA.LightGray);

            AmbientLight ambient = new AmbientLight(new ColorRGBA(0.4f, 0.4f, 0.5f, 1f));
            rootNode.addLight(ambient);
            DirectionalLight sun = new DirectionalLight(new Vector3f(-1f, -1.5f, -0.7f).normalizeLocal());
            rootNode.addLight(sun);
            if (deferred) {
                FrameGraph graph = new FrameGraph(assetManager);
                graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
                graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
                app.getViewPort().setPipeline(graph);
            } else {
                DirectionalLightShadowRenderer shadows = new DirectionalLightShadowRenderer(assetManager, 1024, 2);
                shadows.setLight(sun);
                shadows.setEdgeFilteringMode(EdgeFilteringMode.Nearest);
                app.getViewPort().addProcessor(shadows);
            }

            Geometry floor = new Geometry("floor", new Box(20f, 0.1f, 20f));
            Material floorMaterial = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
            floorMaterial.setBoolean("UseMaterialColors", true);
            floorMaterial.setColor("Ambient", ColorRGBA.Gray);
            floorMaterial.setColor("Diffuse", ColorRGBA.Gray);
            floor.setMaterial(floorMaterial);
            floor.setLocalTranslation(0f, -0.1f, 0f);
            floor.setShadowMode(RenderQueue.ShadowMode.Receive);
            rootNode.attachChild(floor);

            Node jaime = (Node) assetManager.loadModel("Models/Jaime/Jaime.j3o");
            AnimMigrationUtils.migrate(jaime);
            jaime.setLocalScale(1.5f);

            Node sinbad = (Node) assetManager.loadModel("Models/Sinbad/Sinbad.j3o");
            sinbad.setLocalScale(0.3f);
            sinbad.setLocalTranslation(0f, 1.5f, 0f);
            Spatial sword = assetManager.loadModel("Models/Sinbad/Sword.j3o");
            sinbad.getControl(SkinningControl.class).getAttachmentsNode("Handle.R").attachChild(sword);

            Node oto = (Node) assetManager.loadModel("Models/Oto/Oto.j3o");
            // A physically based material, for the other shader.
            Material plastic = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
            plastic.setColor("BaseColor", new ColorRGBA(0.4f, 0.6f, 0.9f, 1f));
            plastic.setFloat("Metallic", 0f);
            plastic.setFloat("Roughness", 0.4f);
            oto.setMaterial(plastic);
            oto.setLocalScale(0.25f);
            oto.setLocalTranslation(0f, 1.25f, 0f);

            CrowdNode crowd = new CrowdNode("crowd");
            if (access != null) {
                crowd.setPaletteAccess(access);
            }
            if (interval > 0) {
                crowd.setLevels(app.getCamera(), new CrowdLevel(0f, interval, false));
            }
            crowd.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
            rootNode.attachChild(crowd);

            Node[] models = {jaime, sinbad, oto};
            if (useSlang != null) {
                for (Node model : models) {
                    makeUnshaded(assetManager, model);
                }
            }
            BakedClips[] clipsOfModels = new BakedClips[models.length];
            if (baked) {
                for (int i = 0; i < models.length; i++) {
                    clipsOfModels[i] = BakedClips.bake(models[i], SAMPLES_PER_SECOND);
                }
            }
            if (deferred) {
                jaime.setMaterial(plastic);
                sinbad.setMaterial(plastic);
            }
            int numCharacters = deferred ? 12 : 24;
            for (int i = 0; i < numCharacters; i++) {
                Node model = models[i % models.length];
                // The two ways to clone have to look the same too.
                Spatial character = i % 2 == 0 ? model.clone() : CrowdNode.cloneCharacter(model);
                character.move((i % 6 - 2.5f) * 2.6f, 0f, (i / 6 - 1.5f) * 3f);
                character.rotate(0f, i * 0.7f, 0f);
                AnimComposer composer = character.getControl(AnimComposer.class);
                String[] clips = composer.getAnimClipsNames().toArray(new String[0]);
                Arrays.sort(clips);
                composer.setCurrentAction(clips[i % clips.length]);
                double length = composer.getCurrentAction().getLength();
                if (deferred) {
                    // Exactly at a sample, and after the transition.
                    ((BlendableAction) composer.getCurrentAction()).setTransitionLength(0.01);
                    double numIntervals = Math.ceil(length * SAMPLES_PER_SECOND - 0.001);
                    composer.setTime(Math.ceil(0.75 * numIntervals) / numIntervals * length);
                    composer.setGlobalSpeed(0f);
                } else {
                    composer.setTime((i * 0.37 % 1.0) * length);
                }
                if (access == null) {
                    crowd.attachChild(character);
                } else if (!crowd.addCharacter(character)) {
                    throw new IllegalStateException(character + " is not instanced");
                } else if (baked && !crowd.setBakedClips(character, clipsOfModels[i % models.length])) {
                    throw new IllegalStateException(character + " cannot play baked clips");
                }
            }
        }

        private static void makeUnshaded(AssetManager assetManager, Node model) {
            model.depthFirstTraversal(new SceneGraphVisitorAdapter() {
                @Override
                public void visit(Geometry geometry) {
                    Material unshaded = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
                    MatParamTexture map = geometry.getMaterial().getTextureParam("DiffuseMap");
                    if (map != null) {
                        unshaded.setTexture("ColorMap", map.getTextureValue());
                    } else {
                        unshaded.setColor("Color", ColorRGBA.Orange);
                    }
                    geometry.setMaterial(unshaded);
                }
            });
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
