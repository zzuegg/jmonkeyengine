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
package org.jmonkeyengine.screenshottests.water;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.asset.AssetManager;
import com.jme3.atmosphere.AerialPerspectiveFilter;
import com.jme3.atmosphere.AerialPerspectiveTechnique;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.AtmosphereState;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture2D;
import com.jme3.util.BufferUtils;
import com.jme3.util.SkyFactory;
import com.jme3.water.ocean.Ocean;
import com.jme3.water.ocean.OceanFilter;
import com.jme3.water.ocean.OceanTechnique;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The ocean must look the same in a frame graph as it does as a filter. Both
 * are rendered here and compared, so there are no reference images.
 */
@Tag("integration")
class TestOceanTechnique {

    private static final int WIDTH = 320;
    private static final int HEIGHT = 240;
    private static final int FRAMES = 4;

    /**
     * Keeps the depth that techniques after the water see.
     */
    private static class DepthReader extends RenderTechnique {
        private final Texture2D copy = new Texture2D(WIDTH, HEIGHT, Format.RGBA32F);
        private Material material;

        @Override
        protected void initialize(AssetManager assetManager, RenderManager renderManager) {
            material = new Material(assetManager, "Common/MatDefs/FrameGraph/Present.j3md");
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            if (builder.getViewPort().getCamera().isParallelProjection()) {
                // The GUI uses the default pipeline too, after the scene.
                return;
            }
            builder.addPass("Read depth")
                    .write(builder.importTexture("Depth copy", copy))
                    .fullscreen(material)
                    .texture("Texture", builder.get(FrameKeys.SCENE_DEPTH));
        }
    }

    private static class App extends SimpleApplication {
        private final CompletableFuture<Void> result = new CompletableFuture<>();
        private final byte[][] images = new byte[3][];
        private final Vector3f[] eyes = {new Vector3f(3f, 4f, 8f), new Vector3f(3f, -3f, 8f)};
        private final Vector3f[] directions = {new Vector3f(-0.3f, -0.6f, -1f), new Vector3f(-0.3f, 0.3f, -1f)};
        private final boolean below;
        private final boolean reversedDepth;
        private final boolean air;
        private AtmosphereState sky;
        private Geometry dryVolume;
        private Ocean ocean;
        private FilterPostProcessor processor;
        private FrameBuffer output;
        private DepthReader depthReader;
        private Thread renderThread;
        private float seaLevelError;
        private int waterPixels;
        private int dryPixels;
        private int frame;

        App(boolean below, boolean air, boolean reversedDepth) {
            super(new AppState[0]);
            this.below = below;
            this.air = air;
            this.reversedDepth = reversedDepth;
        }

        @Override
        public void simpleInitApp() {
            renderThread = Thread.currentThread();
            output = createOutput();
            viewPort.setOutputFrameBuffer(output);
            cam.setLocation(eyes[below ? 1 : 0]);
            cam.lookAtDirection(directions[below ? 1 : 0], Vector3f.UNIT_Y);

            DirectionalLight sun = new DirectionalLight(new Vector3f(-4.92f, -4f, 5.9f).normalizeLocal());
            rootNode.addLight(sun);
            rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.3f)));
            if (air) {
                cam.setLocation(new Vector3f(0f, 300f, 0f));
                cam.lookAtDirection(new Vector3f(-0.3f, -0.1f, -1f), Vector3f.UNIT_Y);
                cam.setFrustumFar(100000f);
                sky = new AtmosphereState(assetManager, sun);
                stateManager.attach(sky);
            } else {
                rootNode.attachChild(SkyFactory.createSky(assetManager, "Scenes/Beach/FullskiesSunset0068.dds",
                        SkyFactory.EnvMapType.CubeMap));
            }
            Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
            Geometry pole = new Geometry("pole", new Box(0.3f, 7f, 0.3f));
            pole.setMaterial(material);
            pole.setLocalTranslation(0f, 0f, -3f);
            pole.setShadowMode(RenderQueue.ShadowMode.Cast);
            rootNode.attachChild(pole);
            dryVolume = new Geometry("dry volume", new Box(0.8f, 4f, 0.8f));
            dryVolume.setCullHint(Spatial.CullHint.Always);
            dryVolume.setLocalTranslation(3f, 0f, 3f);
            rootNode.attachChild(dryVolume);
            Geometry ground = new Geometry("ground", new Box(100f, 1f, 100f));
            ground.setMaterial(material);
            ground.setLocalTranslation(0f, -8f, 0f);
            rootNode.attachChild(ground);
        }

        private static FrameBuffer createOutput() {
            FrameBuffer buffer = new FrameBuffer(WIDTH, HEIGHT, 1);
            buffer.addColorTarget(FrameBufferTarget.newTarget(Format.RGBA8));
            buffer.setDepthTarget(FrameBufferTarget.newTarget(Format.Depth));
            return buffer;
        }

        @Override
        public void simpleUpdate(float tpf) {
            if (frame % FRAMES != 0 || frame / FRAMES >= images.length) {
                return;
            }
            // The same moment each time
            ocean = new Ocean();
            ocean.setSpeed(0f);
            ocean.setShadowDistance(200f);
            ocean.addDryVolume(dryVolume);
            ocean.getWaves().setTime(30.0);
            ocean.getWaves().setQueryPrecision(4, ocean.getWaves().getResolution());
            if (processor != null) {
                viewPort.removeProcessor(processor);
                processor = null;
            }
            viewPort.setPipeline(null);
            Atmosphere atmosphere = air ? sky.getAtmosphere() : null;
            ocean.setAtmosphere(atmosphere);
            if (frame / FRAMES == 0) {
                FilterPostProcessor fpp = new FilterPostProcessor(assetManager);
                // What the graph uses
                fpp.setFrameBufferFormat(Format.RGBA16F);
                if (air) {
                    fpp.addFilter(new AerialPerspectiveFilter(atmosphere));
                }
                fpp.addFilter(new OceanFilter(ocean));
                viewPort.addProcessor(fpp);
                processor = fpp;
                return;
            }
            FrameGraph graph = new FrameGraph(assetManager);
            graph.setReversedDepth(reversedDepth);
            if (air) {
                graph.setTechnique(RenderSlots.ATMOSPHERE, new AerialPerspectiveTechnique(atmosphere));
            }
            graph.setTechnique(RenderSlots.WATER, new OceanTechnique(ocean));
            if (frame / FRAMES == 2) {
                depthReader = new DepthReader();
                graph.setTechnique(RenderSlots.EFFECTS, depthReader);
                // As the default of the engine, so that nested views would use it too.
                // A second view shows the same ocean from another place.
                renderManager.setPipeline(graph);
                Camera other = cam.clone();
                other.setLocation(eyes[below ? 0 : 1]);
                ViewPort second = renderManager.createPreView("second", other);
                second.setClearFlags(true, true, true);
                second.setOutputFrameBuffer(createOutput());
                second.attachScene(rootNode);
            } else {
                viewPort.setPipeline(graph);
            }
        }

        @Override
        public void simpleRender(RenderManager rm) {
            if (frame % FRAMES == FRAMES - 1 && frame / FRAMES < images.length) {
                images[frame / FRAMES] = read(output);
                if (frame / FRAMES == images.length - 1) {
                    try {
                        checkDepth();
                        result.complete(null);
                    } catch (Throwable t) {
                        result.completeExceptionally(t);
                    }
                }
            }
            frame++;
        }

        private byte[] read(FrameBuffer buffer) {
            ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
            renderer.readFrameBuffer(buffer, pixels);
            byte[] data = new byte[pixels.remaining()];
            pixels.get(data);
            return data;
        }

        /**
         * Finds the water in the depth that was published.
         */
        private void checkDepth() {
            FrameBuffer buffer = new FrameBuffer(WIDTH, HEIGHT, 1);
            buffer.addColorTarget(FrameBufferTarget.newTarget(depthReader.copy));
            ByteBuffer depth = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 16);
            renderer.setFrameBuffer(buffer);
            renderer.readFrameBufferWithFormat(buffer, depth, Format.RGBA32F);
            renderer.setFrameBuffer(null);
            for (int y = 0; y < HEIGHT; y += 5) {
                for (int x = 0; x < WIDTH; x += 5) {
                    float z = depth.getFloat(16 * (y * WIDTH + x));
                    if (reversedDepth && renderer.getCaps().contains(Caps.ReversedDepth)) {
                        z = 1f - z;
                    }
                    Vector3f point = cam.getWorldCoordinates(new Vector2f(x + 0.5f, y + 0.5f), z);
                    if (Math.abs(point.x) < 1f && Math.abs(point.z + 3f) < 1f
                            || point.distance(cam.getLocation()) > 30f) {
                        // The pole, or too far away to be exact
                        continue;
                    }
                    if (point.y < -6f) {
                        // The ground, seen through the dry volume
                        dryPixels++;
                        continue;
                    }
                    waterPixels++;
                    seaLevelError = Math.max(seaLevelError,
                            Math.abs(point.y - ocean.getWaves().getHeight(point.x, point.z)));
                }
            }
        }

        @Override
        public void handleError(String message, Throwable failure) {
            result.completeExceptionally(failure == null ? new AssertionError(message) : failure);
        }
    }

    @Test
    void aboveWater() throws Exception {
        checkAboveWater(false);
    }

    @Test
    void aboveWaterWithReversedDepth() throws Exception {
        checkAboveWater(true);
    }

    private static void checkAboveWater(boolean reversedDepth) throws Exception {
        App app = compare(reversedDepth ? "above-reversed" : "above", false, false, reversedDepth);
        assertTrue(app.waterPixels > 1000, "water in " + app.waterPixels + " places");
        assertTrue(app.dryPixels > 20, "no water in " + app.dryPixels + " places");
        assertEquals(0f, app.seaLevelError, 0.1f, "height of the surface in the depth");
    }

    @Test
    void belowWater() throws Exception {
        compare("below", true, false, false);
    }

    @Test
    void belowWaterWithReversedDepth() throws Exception {
        compare("below-reversed", true, false, true);
    }

    @Test
    void throughTheAir() throws Exception {
        App app = compare("air", false, true, false);
        Ocean copy = BinaryExporter.saveAndLoad(app.getAssetManager(), app.ocean);
        assertEquals(app.sky.getAtmosphere().getSunDirection(null), copy.getAtmosphere().getSunDirection(null));
    }

    @Test
    void throughTheAirWithReversedDepth() throws Exception {
        compare("air-reversed", false, true, true);
    }

    private static App compare(String view, boolean below, boolean air, boolean reversedDepth)
            throws Exception {
        AppSettings settings = new AppSettings(true);
        settings.setResolution(WIDTH, HEIGHT);
        settings.setAudioRenderer(null);
        settings.setUseInput(false);
        settings.setRenderer(System.getProperty(ScreenshotTest.RENDERER_SYSTEM_PROPERTY,
                AppSettings.LWJGL_OPENGL45));
        App app = new App(below, air, reversedDepth);
        app.setSettings(settings);
        app.setShowSettings(false);
        app.setDisplayStatView(false);
        app.setDisplayFps(false);
        try {
            app.start(JmeContext.Type.OffscreenSurface);
            app.result.get(60, TimeUnit.SECONDS);
        } finally {
            app.stop();
            if (app.renderThread != null) {
                // The next window must not open before this one is gone.
                app.renderThread.join(TimeUnit.SECONDS.toMillis(10));
            }
        }

        File directory = new File("build/ocean-technique");
        directory.mkdirs();
        String[] names = {"filter", "technique", "default-pipeline"};
        for (int i = 0; i < names.length; i++) {
            ImageIO.write(toImage(app.images[i]), "png",
                    new File(directory, view + "-" + names[i] + ".png"));
        }
        for (int i = 1; i < names.length; i++) {
            long sum = 0;
            int different = 0;
            for (int k = 0; k < app.images[0].length; k++) {
                int d = k % 4 == 3 ? 0 : Math.abs((app.images[0][k] & 255) - (app.images[i][k] & 255));
                sum += d;
                different += d > 3 ? 1 : 0;
            }
            String problem = names[i] + ": " + different + " values differ, sum " + sum;
            assertTrue(different < app.images[0].length / 1000, problem);
        }
        return app;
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
