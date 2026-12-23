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
package org.jmonkeyengine.screenshottests.framegraph;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.FogFilter;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.ProcessorTechnique;
import com.jme3.renderer.pipeline.ForwardPipeline;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.system.AppSettings;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import com.jme3.util.SkyFactory;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A frame graph without effects must render what the default pipeline renders. Both are
 * rendered here and compared with each other, so there are no reference images.
 */
@Tag("integration")
class TestFrameGraphMatchesForwardPipeline {

    private static final int WIDTH = 320;
    private static final int HEIGHT = 240;
    private static final int FRAMES_PER_SETUP = 3;

    /** Forces the graph to render offscreen and copy the result to the output. */
    private static class PassThrough extends RenderTechnique {
        private Material material;

        @Override
        protected void initialize(AssetManager assetManager, RenderManager renderManager) {
            material = new Material(assetManager, "Common/MatDefs/Blit/Blit.j3md");
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            FrameTexture out = builder.createTexture("Copy", TextureDesc.screen(builder.getColorFormat()));
            builder.addPass("Copy").write(out).fullscreen(material)
                    .texture("Texture", builder.get(FrameKeys.SCENE_COLOR));
            builder.publish(FrameKeys.SCENE_COLOR, out);
        }
    }

    private static class App extends SimpleApplication {
        private final CompletableFuture<Map<String, byte[]>> result = new CompletableFuture<>();
        private final Map<String, Runnable> setups = new LinkedHashMap<>();
        private final Map<String, byte[]> images = new LinkedHashMap<>();
        private FrameBuffer output;
        private DirectionalLight sun;
        private int frame;

        App() {
            super(new AppState[0]);
        }

        @Override
        public void simpleInitApp() {
            output = new FrameBuffer(WIDTH, HEIGHT, 1);
            output.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.RGBA8));
            output.setDepthTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.Depth));
            viewPort.setOutputFrameBuffer(output);
            viewPort.setBackgroundColor(new ColorRGBA(0.1f, 0.2f, 0.4f, 1f));
            cam.setLocation(new Vector3f(4f, 4f, 8f));
            cam.lookAt(new Vector3f(0f, 0.5f, 0f), Vector3f.UNIT_Y);

            sun = new DirectionalLight(new Vector3f(-1f, -2f, -1f).normalizeLocal(), ColorRGBA.White.mult(0.7f));
            rootNode.addLight(sun);
            rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.2f)));
            rootNode.setShadowMode(ShadowMode.CastAndReceive);

            add(new Geometry("Floor", new Box(5f, 0.1f, 5f)), ColorRGBA.Gray, 0f, -0.1f, 0f);
            add(new Geometry("Ball", new Sphere(24, 32, 1f)), ColorRGBA.Orange, -1f, 1f, 0f);
            add(new Geometry("Box", new Box(0.6f, 0.6f, 0.6f)), ColorRGBA.Green, 1.5f, 0.6f, -1f);
            glass(new Geometry("Glass", new Box(0.7f, 0.7f, 0.05f)), Bucket.Transparent, 0.3f, 1f, 2f);
            glass(new Geometry("Particles", new Box(0.3f, 0.3f, 0.3f)), Bucket.Translucent, 2.5f, 1f, 1.5f);
            rootNode.attachChild(SkyFactory.createSky(assetManager, "Textures/Sky/Path.hdr",
                    SkyFactory.EnvMapType.EquirectMap));

            setups.put("plain", () -> { });
            setups.put("half", () -> cam.setViewPort(0.5f, 1f, 0.25f, 1f));
            setups.put("shadows", () -> {
                cam.setViewPort(0f, 1f, 0f, 1f);
                viewPort.addProcessor(shadows());
            });
            setups.put("filters", () -> {
                viewPort.clearProcessors();
                FilterPostProcessor fpp = new FilterPostProcessor(assetManager);
                fpp.addFilter(new FogFilter(ColorRGBA.White, 1.5f, 30f));
                viewPort.addProcessor(fpp);
            });
        }

        private DirectionalLightShadowRenderer shadows() {
            DirectionalLightShadowRenderer shadows = new DirectionalLightShadowRenderer(assetManager, 512, 2);
            shadows.setLight(sun);
            return shadows;
        }

        private void add(Geometry geometry, ColorRGBA color, float x, float y, float z) {
            Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
            material.setBoolean("UseMaterialColors", true);
            material.setColor("Diffuse", color);
            material.setColor("Ambient", color);
            geometry.setMaterial(material);
            geometry.setLocalTranslation(x, y, z);
            rootNode.attachChild(geometry);
        }

        private void glass(Geometry geometry, Bucket bucket, float x, float y, float z) {
            Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
            material.setColor("Color", new ColorRGBA(0.3f, 0.5f, 1f, 0.5f));
            material.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
            geometry.setMaterial(material);
            geometry.setQueueBucket(bucket);
            geometry.setShadowMode(ShadowMode.Off);
            geometry.setLocalTranslation(x, y, z);
            rootNode.attachChild(geometry);
        }

        @Override
        public void simpleUpdate(float tpf) {
            // For each setup: the default pipeline, the graph, and the graph rendering offscreen.
            int step = frame / FRAMES_PER_SETUP;
            if (frame % FRAMES_PER_SETUP == 0 && step < setups.size() * 3) {
                String name = (String) setups.keySet().toArray()[step / 3];
                FrameGraph graph = new FrameGraph(assetManager);
                switch (step % 3) {
                    case 0:
                        setups.get(name).run();
                        viewPort.setPipeline(new ForwardPipeline());
                        break;
                    case 1:
                        viewPort.setPipeline(graph);
                        break;
                    default:
                        if (name.equals("shadows")) {
                            // Shadows as part of the graph, instead of after it. They usually go
                            // before transparency, but the default pipeline has them after it.
                            viewPort.clearProcessors();
                            graph.addTechnique(RenderSlots.EFFECTS, new ProcessorTechnique(shadows()));
                        }
                        graph.addTechnique(RenderSlots.EFFECTS, new PassThrough());
                        viewPort.setPipeline(graph);
                        break;
                }
            }
        }

        @Override
        public void simpleRender(RenderManager rm) {
            int step = frame / FRAMES_PER_SETUP;
            if (frame % FRAMES_PER_SETUP == FRAMES_PER_SETUP - 1 && step < setups.size() * 3) {
                ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
                renderer.readFrameBuffer(output, pixels);
                byte[] data = new byte[pixels.remaining()];
                pixels.get(data);
                BufferUtils.destroyDirectBuffer(pixels);
                images.put(setups.keySet().toArray()[step / 3] + "-" + step % 3, data);
                if (images.size() == setups.size() * 3) {
                    result.complete(images);
                }
            }
            frame++;
        }

        @Override
        public void handleError(String message, Throwable failure) {
            result.completeExceptionally(failure == null ? new AssertionError(message) : failure);
        }
    }

    @Test
    void sameImageAsTheDefaultPipeline() throws Exception {
        AppSettings settings = new AppSettings(true);
        settings.setResolution(WIDTH, HEIGHT);
        settings.setAudioRenderer(null);
        settings.setUseInput(false);
        settings.setGammaCorrection(false);
        settings.setRenderer(System.getProperty("jme.screenshot.renderer", AppSettings.LWJGL_OPENGL32));
        App app = new App();
        app.setSettings(settings);
        app.setShowSettings(false);
        app.setPauseOnLostFocus(false);
        app.setDisplayStatView(false);
        app.setDisplayFps(false);
        Map<String, byte[]> images;
        try {
            app.start();
            images = app.result.get(60, TimeUnit.SECONDS);
        } finally {
            // Waiting for the context could block forever if a frame has failed.
            app.stop(false);
        }

        File directory = new File("build/frame-graph");
        directory.mkdirs();
        for (Map.Entry<String, byte[]> e : images.entrySet()) {
            ImageIO.write(toImage(e.getValue()), "png", new File(directory, e.getKey() + ".png"));
        }
        StringBuilder problems = new StringBuilder();
        for (String name : app.setups.keySet()) {
            for (int variant = 1; variant <= 2; variant++) {
                byte[] expected = images.get(name + "-0");
                byte[] actual = images.get(name + "-" + variant);
                int different = 0;
                int largest = 0;
                for (int i = 0; i < expected.length; i++) {
                    int d = i % 4 == 3 ? 0 : Math.abs((expected[i] & 255) - (actual[i] & 255));
                    largest = Math.max(largest, d);
                    different += d > 2 ? 1 : 0;
                }
                if (different > 0) {
                    problems.append(name).append('-').append(variant).append(": ").append(different)
                            .append(" values differ, by up to ").append(largest).append('\n');
                }
            }
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    private static BufferedImage toImage(byte[] rgba) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < WIDTH * HEIGHT; i++) {
            image.setRGB(i % WIDTH, HEIGHT - 1 - i / WIDTH, (rgba[i * 4] & 255) << 16
                    | (rgba[i * 4 + 1] & 255) << 8 | rgba[i * 4 + 2] & 255);
        }
        return image;
    }
}
