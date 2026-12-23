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
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Texture;
import com.jme3.util.SkyFactory;
import com.jme3.util.SkyFactory.EnvMapType;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * Renders the small materials with their GLSL shaders and with their Slang
 * shaders. Both must look the same.
 */
public class ScenarioSmallMaterials {

    private ScenarioSmallMaterials() {
    }

    public static ScreenshotTest testSmallMaterials() {
        return MaterialFeatures.compareLanguages(SmallMaterials::new);
    }

    /**
     * Shows DashedLine in the whole window. In other viewports, the GLSL shader
     * moves the dashes.
     */
    public static ScreenshotTest testDashedLines() {
        return MaterialFeatures.compareLanguages(DashedLines::new);
    }

    /**
     * Shows each kind of sky.
     */
    public static ScreenshotTest testSky() {
        return MaterialFeatures.compareLanguages(Skies::new);
    }

    private static class SmallMaterials extends MaterialFeatures {

        SmallMaterials(boolean useSlang) {
            super("Common/MatDefs/Gui/Gui.j3md", useSlang);
        }

        @Override
        protected void initialize(Application app) {
            super.initialize(app);
            // Billboards depend on the size of the viewport, and this one does
            // not begin at an edge of the window.
            app.getCamera().setViewPort(0.1f, 1, 0.2f, 1);
        }

        @Override
        protected void addFeatures() {
            Texture monkey = assetManager.loadTexture("Interface/Logo/Monkey.png");

            add().setColor("Color", ColorRGBA.Orange);
            Material picture = add();
            picture.setTexture("Texture", monkey);
            picture.setColor("Color", ColorRGBA.White);
            Material gui = add();
            gui.setTexture("Texture", monkey);
            gui.setBoolean("VertexColor", true);
            gui.setColor("Color", new ColorRGBA(1, 1, 0.5f, 1));

            setDefinition("Common/MatDefs/Misc/ShowNormals.j3md");
            add();
            addInstanced();

            setDefinition("Common/MatDefs/Misc/Billboard.j3md");
            Material billboard = add();
            billboard.setTexture("Texture", monkey);
            billboard.setFloat("SpriteHeight", 40);
            Mesh sprite = new Quad(1, 1);
            sprite.setBuffer(VertexBuffer.Type.Color, 4,
                    new float[] {1, 1, 1, 1, 1, 1, 0, 1, 0, 1, 1, 1, 1, 0, 1, 1});
            getLast().setMesh(sprite);

            setDefinition("Common/MatDefs/Misc/fakeLighting.j3md");
            add().setVector4("Color", new Vector4f(0.4f, 0.2f, 0.1f, 1));
            getLast().setMesh(new Sphere(16, 24, 0.7f));

            setDefinition("Common/MatDefs/Misc/reflect.j3md");
            add().setTexture("CubeMap", loadCubeMap());
            getLast().setMesh(new Sphere(16, 24, 0.7f));

            setDefinition("Common/MatDefs/Misc/Dashed.j3md");
            Material dashed = add();
            dashed.setVector4("Color", new Vector4f(0.2f, 1, 0.5f, 1));
            dashed.setFloat("DashSize", 0.3f);
            dashed.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
            getLast().setQueueBucket(Bucket.Transparent);

        }

        private Texture loadCubeMap() {
            TextureKey key = new TextureKey("Textures/Sky/Bright/BrightSky.dds", true);
            key.setTextureTypeHint(Texture.Type.CubeMap);
            return assetManager.loadTexture(key);
        }

    }

    private static class DashedLines extends MaterialFeatures {

        DashedLines(boolean useSlang) {
            super("Common/MatDefs/Misc/DashedLine.j3md", useSlang);
        }

        @Override
        protected void addFeatures() {
            for (int i = 0; i < 3; i++) {
                add();
                getLast().setMesh(createLines());
                getLast().setLocalScale(1 + i);
            }
        }

        /**
         * Creates lines whose normals are the points where they start.
         */
        private static Mesh createLines() {
            int lineCount = 7;
            float[] positions = new float[lineCount * 6];
            float[] starts = new float[lineCount * 6];
            float[] colors = new float[lineCount * 8];
            for (int line = 0; line < lineCount; line++) {
                float x = line * 0.2f - 0.6f;
                float[] ends = {x, -0.6f, 0, x + 0.3f, 0.6f, 0};
                System.arraycopy(ends, 0, positions, line * 6, 6);
                System.arraycopy(ends, 0, starts, line * 6, 3);
                System.arraycopy(ends, 0, starts, line * 6 + 3, 3);
                float[] color = {1, 0.3f, 0.2f, 1, 0.2f, 0.5f, 1, 1};
                System.arraycopy(color, 0, colors, line * 8, 8);
            }
            Mesh mesh = new Mesh();
            mesh.setMode(Mesh.Mode.Lines);
            mesh.setBuffer(VertexBuffer.Type.Position, 3, positions);
            mesh.setBuffer(VertexBuffer.Type.Normal, 3, starts);
            mesh.setBuffer(VertexBuffer.Type.Color, 4, colors);
            mesh.setBuffer(VertexBuffer.Type.TexCoord, 2, new float[lineCount * 4]);
            mesh.updateBound();
            return mesh;
        }
    }

    private static class Skies extends MaterialFeatures {

        private final Spatial[] skies = new Spatial[3];
        private Application app;

        Skies(boolean useSlang) {
            super(null, useSlang);
        }

        @Override
        protected void initialize(Application app) {
            this.app = app;
            super.initialize(app);
        }

        @Override
        protected void addFeatures() {
            addSky(0, "Textures/Sky/Bright/BrightSky.dds", EnvMapType.CubeMap);
            addSky(1, "Textures/Sky/St Peters/StPeters.jpg", EnvMapType.SphereMap);
            // Any wide picture will do.
            addSky(2, "Textures/Terrain/BrickWall/BrickWall.jpg", EnvMapType.EquirectMap);
        }

        private void addSky(int index, String texture, EnvMapType type) {
            skies[index] = SkyFactory.createSky(assetManager, texture, type);
            Camera camera = app.getCamera().clone();
            camera.setViewPort(index / 3f, (index + 1) / 3f, 0, 1);
            camera.setFrustumPerspective(70, 0.45f, 1, 100);
            camera.lookAtDirection(new Vector3f(-1, 0.4f, 0.3f), Vector3f.UNIT_Y);
            ViewPort view = app.getRenderManager().createMainView("Sky " + index, camera);
            view.attachScene(skies[index]);
        }

        @Override
        public void render(RenderManager renderManager) {
            for (Spatial sky : skies) {
                sky.updateGeometricState();
            }
        }
    }
}
