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
package org.jmonkeyengine.screenshottests.scenarios.asset;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetRequest;
import com.jme3.bounding.BoundingBox;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.screenshottests.testframework.Scenario;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * Loads the same models with loadModel() and with loadModelAsync(). Both must
 * look the same.
 */
public class ScenarioBackgroundLoading {

    private static final String[] MODELS = {
        "Models/Buggy/Buggy.j3o",
        "Models/Tree/Tree.mesh.j3o",
        "Models/Teapot/Teapot.obj",
        "Models/Sign Post/Sign Post.j3o",
        // Loaded once and shown twice
        "Models/Buggy/Buggy.j3o"
    };
    private static final float[] SIZES = {3f, 5f, 2f, 3f, 2f};

    private ScenarioBackgroundLoading() {
    }

    public static ScreenshotTest testBackgroundLoading() {
        return new ScreenshotTest(
                new Scenario("Immediate", new LoadingState(false)),
                new Scenario("Background", new LoadingState(true))
        ).setFramesToTakeScreenshotsOn(120);
    }

    private static class LoadingState extends BaseAppState {

        private final boolean background;
        private final List<AssetRequest<?>> requests = new ArrayList<>();

        LoadingState(boolean background) {
            this.background = background;
        }

        @Override
        protected void initialize(Application app) {
            Node rootNode = ((SimpleApplication) app).getRootNode();
            app.getCamera().setLocation(new Vector3f(0f, 5f, 16f));
            app.getCamera().lookAt(new Vector3f(0f, 1f, 0f), Vector3f.UNIT_Y);
            app.getViewPort().setBackgroundColor(ColorRGBA.DarkGray);
            rootNode.addLight(new DirectionalLight(new Vector3f(-1f, -1f, -2f).normalizeLocal()));
            rootNode.addLight(new AmbientLight(ColorRGBA.Gray));

            AssetManager assetManager = app.getAssetManager();
            for (int i = 0; i < MODELS.length; i++) {
                int index = i;
                if (background) {
                    requests.add(assetManager.loadModelAsync(MODELS[i])
                            .onReady(model -> show(rootNode, model, index)));
                } else {
                    show(rootNode, assetManager.loadModel(MODELS[i]), index);
                }
            }
        }

        private static void show(Node rootNode, Spatial model, int index) {
            Node place = new Node("place " + index);
            place.attachChild(model);
            place.updateGeometricState();
            BoundingBox box = (BoundingBox) place.getWorldBound();
            float size = 2f * Math.max(box.getXExtent(), Math.max(box.getYExtent(), box.getZExtent()));
            place.scale(SIZES[index] / size);
            place.setLocalTranslation((index - 2) * 3f, 0f, 0f);
            rootNode.attachChild(place);
        }

        @Override
        public void update(float tpf) {
            // The number of frames until the screenshot is fixed, but the time
            // needed for loading is not.
            for (AssetRequest<?> request : requests) {
                try {
                    request.get();
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            }
        }

        @Override
        protected void cleanup(Application app) {
            for (AssetRequest<?> request : requests) {
                if (!request.isReady()) {
                    throw new IllegalStateException("Not ready in time: " + request);
                }
            }
        }

        @Override
        protected void onEnable() {
        }

        @Override
        protected void onDisable() {
        }
    }
}
