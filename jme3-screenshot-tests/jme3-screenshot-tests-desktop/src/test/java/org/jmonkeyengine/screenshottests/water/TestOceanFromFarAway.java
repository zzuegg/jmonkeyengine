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

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Quad;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.util.BufferUtils;
import com.jme3.util.SkyFactory;
import com.jme3.water.ocean.Ocean;
import com.jme3.water.ocean.OceanTechnique;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * From an aircraft, water bends the view of a shallow bottom by less than a
 * pixel. So the sea must look the same with and without refraction. Both are
 * rendered here and compared, so there are no reference images.
 */
@Tag("integration")
class TestOceanFromFarAway {

    private static final int WIDTH = 320;
    private static final int HEIGHT = 240;
    private static final int FRAMES = 4;

    private static class App extends SimpleApplication {
        private final CompletableFuture<Void> result = new CompletableFuture<>();
        private final byte[][] images = new byte[2][];
        private final Ocean ocean = new Ocean();
        private FrameBuffer output;
        private Thread renderThread;
        private int frame;

        App() {
            super(new AppState[0]);
        }

        @Override
        public void simpleInitApp() {
            renderThread = Thread.currentThread();
            output = new FrameBuffer(WIDTH, HEIGHT, 1);
            output.addColorTarget(FrameBufferTarget.newTarget(Format.RGBA8));
            output.setDepthTarget(FrameBufferTarget.newTarget(Format.Depth));
            viewPort.setOutputFrameBuffer(output);
            cam.setFrustumPerspective(60f, (float) WIDTH / HEIGHT, 4f, 60000f);
            cam.setLocation(new Vector3f(0f, 1100f, 0f));
            cam.lookAtDirection(new Vector3f(0f, -0.6f, -1f), Vector3f.UNIT_Y);

            rootNode.addLight(new DirectionalLight(new Vector3f(-0.5f, -1f, 0.6f).normalizeLocal()));
            rootNode.attachChild(SkyFactory.createSky(assetManager, "Scenes/Beach/FullskiesSunset0068.dds",
                    SkyFactory.EnvMapType.CubeMap));
            Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
            material.setColor("Color", new ColorRGBA(0.7f, 0.6f, 0.4f, 1f));
            Geometry bottom = new Geometry("bottom", new Quad(80000f, 80000f));
            bottom.setMaterial(material);
            bottom.rotate(-FastMath.HALF_PI, 0f, 0f);
            bottom.setLocalTranslation(-40000f, -8f, 40000f);
            rootNode.attachChild(bottom);

            ocean.setSpeed(0f);
            ocean.getWaves().setTime(30.0);
            FrameGraph graph = new FrameGraph(assetManager);
            graph.setTechnique(RenderSlots.WATER, new OceanTechnique(ocean));
            viewPort.setPipeline(graph);
        }

        @Override
        public void simpleUpdate(float tpf) {
            ocean.setRefractionStrength(frame < FRAMES ? 0f : 1f);
        }

        @Override
        public void simpleRender(RenderManager rm) {
            if (frame % FRAMES == FRAMES - 1 && frame / FRAMES < images.length) {
                ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
                renderer.readFrameBuffer(output, pixels);
                byte[] data = new byte[pixels.remaining()];
                pixels.get(data);
                images[frame / FRAMES] = data;
                if (frame / FRAMES == images.length - 1) {
                    result.complete(null);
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
    void refractionDoesNotShiftTheBottom() throws Exception {
        AppSettings settings = new AppSettings(true);
        settings.setResolution(WIDTH, HEIGHT);
        settings.setAudioRenderer(null);
        settings.setUseInput(false);
        settings.setRenderer(System.getProperty(ScreenshotTest.RENDERER_SYSTEM_PROPERTY,
                AppSettings.LWJGL_OPENGL45));
        App app = new App();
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

        int brightest = 0;
        int different = 0;
        for (int i = 0; i < app.images[0].length; i++) {
            if (i % 4 != 3) {
                int straight = app.images[0][i] & 255;
                brightest = Math.max(brightest, straight);
                different += Math.abs(straight - (app.images[1][i] & 255)) > 3 ? 1 : 0;
            }
        }
        assertTrue(brightest > 30, "brightest value: " + brightest);
        assertTrue(different < app.images[0].length / 200, different + " values differ");
    }
}
