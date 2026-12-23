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
package org.jmonkeyengine.screenshottests.post;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.atmosphere.AerialPerspectiveFilter;
import com.jme3.atmosphere.AerialPerspectiveTechnique;
import com.jme3.atmosphere.AirShadowFilter;
import com.jme3.atmosphere.AirShadowTechnique;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.AtmosphereState;
import com.jme3.atmosphere.CloudParameters;
import com.jme3.atmosphere.CloudsFilter;
import com.jme3.atmosphere.CloudsTechnique;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Sphere;
import com.jme3.system.AppSettings;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.jmonkeyengine.screenshottests.testframework.TestContainingApp;
import org.jmonkeyengine.screenshottests.testframework.desktop.DesktopRunner;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The sky, the air and the clouds must look the same with a frame graph as with filters.
 */
@Tag("integration")
public class TestAtmosphereFrameGraph {

    private static final int WIDTH = 320;
    private static final int HEIGHT = 180;
    private static final int FRAMES = 8;

    private static class App extends TestContainingApp {

        private final CompletableFuture<byte[][]> result = new CompletableFuture<>();
        private final CountDownLatch finished = new CountDownLatch(1);
        private final byte[][] images = new byte[4][];
        private final CloudParameters parameters = new CloudParameters();
        private AtmosphereState sky;
        private FilterPostProcessor filters;
        private AirShadowTechnique airShadow;
        private FrameGraph graph;
        private FrameBuffer output;
        private boolean reversedDepth;
        private int frame;

        @Override
        public void simpleInitApp() {
            output = new FrameBuffer(WIDTH, HEIGHT, 1);
            output.addColorTarget(FrameBufferTarget.newTarget(Image.Format.RGBA8));
            output.setDepthTarget(FrameBufferTarget.newTarget(Image.Format.Depth));
            viewPort.setOutputFrameBuffer(output);
            cam.setFrustumPerspective(60f, WIDTH / (float) HEIGHT, 1f, 100000f);
            cam.setLocation(new Vector3f(0f, 5000f, 0f));
            cam.lookAtDirection(new Vector3f(0.5f, -0.2f, -1f), Vector3f.UNIT_Y);

            sky = new AtmosphereState(assetManager, null);
            // Behind the hills, which then cast shadows into the air
            sky.setSunAngles(20f * FastMath.DEG_TO_RAD, 5f * FastMath.DEG_TO_RAD);
            sky.getAtmosphere().getParameters().setHaze(20f);
            // Without tone mapping, so that nothing is clipped
            sky.getAtmosphere().setSunIlluminance(new ColorRGBA(8f, 8f, 8f, 1f));
            stateManager.attach(sky);
            parameters.setCoverage(0.5f);
            parameters.setWind(new Vector2f());

            Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
            material.setColor("Color", new ColorRGBA(0.05f, 0.2f, 0.05f, 1f));
            for (int i = 0; i < 3; i++) {
                Geometry hill = new Geometry("Hill " + i, new Sphere(24, 32, 2500f));
                hill.setMaterial(material);
                hill.setShadowMode(RenderQueue.ShadowMode.Cast);
                hill.setLocalTranslation(3000f * i, 3500f, -7000f - 6000f * i);
                rootNode.attachChild(hill);
            }
        }

        @Override
        public void simpleUpdate(float tpf) {
            Atmosphere atmosphere = sky.getAtmosphere();
            if (frame == 0) {
                filters = new FilterPostProcessor(assetManager);
                filters.setFrameBufferFormat(Image.Format.RGBA16F);
                filters.addFilter(new AerialPerspectiveFilter(atmosphere));
                filters.addFilter(new CloudsFilter(atmosphere, parameters));
                filters.addFilter(new AirShadowFilter(atmosphere));
                viewPort.addProcessor(filters);
            } else if (frame == FRAMES) {
                viewPort.removeProcessor(filters);
                graph = new FrameGraph(assetManager);
                graph.setReversedDepth(reversedDepth);
                airShadow = new AirShadowTechnique(atmosphere);
                graph.setTechnique(RenderSlots.ATMOSPHERE, new AerialPerspectiveTechnique(atmosphere));
                graph.setTechnique(RenderSlots.CLOUDS, new CloudsTechnique(atmosphere, parameters));
                graph.setTechnique(RenderSlots.WATER, airShadow);
                viewPort.setPipeline(graph);
            } else if (frame == 2 * FRAMES) {
                graph.removeTechnique(airShadow);
            } else if (frame == 3 * FRAMES) {
                viewPort.setPipeline(new FrameGraph(assetManager));
            }
        }

        @Override
        public void simpleRender(RenderManager rm) {
            if (++frame % FRAMES == 0 && frame <= images.length * FRAMES) {
                ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
                renderer.readFrameBuffer(output, pixels);
                byte[] data = new byte[pixels.remaining()];
                pixels.get(data);
                BufferUtils.destroyDirectBuffer(pixels);
                images[frame / FRAMES - 1] = data;
                if (frame == images.length * FRAMES) {
                    result.complete(images);
                    finished.countDown();
                }
            }
        }

        @Override
        public void handleError(String message, Throwable failure) {
            result.completeExceptionally(failure == null ? new AssertionError(message) : failure);
            stop();
            finished.countDown();
        }
    }

    @Test
    public void testSamePictureAsFilters() throws Exception {
        compareWithFilters(false);
    }

    @Test
    public void testSamePictureWithReversedDepth() throws Exception {
        compareWithFilters(true);
    }

    private static void compareWithFilters(boolean reversedDepth) throws Exception {
        App app = new App();
        app.reversedDepth = reversedDepth;
        AppSettings settings = new AppSettings(true);
        settings.setResolution(WIDTH, HEIGHT);
        settings.setAudioRenderer(null);
        settings.setUseInput(false);
        settings.setGammaCorrection(false);
        settings.setRenderer(System.getProperty("jme.screenshot.renderer", AppSettings.LWJGL_OPENGL45));
        app.setSettings(settings);
        app.setShowSettings(false);
        new DesktopRunner().runApplicationUntilScenarioCompletes(app, app.finished);
        byte[][] images = app.result.get(1, TimeUnit.SECONDS);

        float same = difference(images[0], images[1]);
        float without = difference(images[0], images[3]);
        float shadows = mean(images[2]) - mean(images[1]);
        assertTrue(without > 3f, "The effects are hardly visible: " + without);
        assertTrue(shadows > 1f, "Air behind the hills is too bright by " + shadows + " of 255 only");
        assertTrue(same < 0.2f, "The frame graph differs by " + same + " of 255");
    }

    private static float mean(byte[] image) {
        return difference(image, new byte[image.length]);
    }

    private static float difference(byte[] a, byte[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) {
            if (i % 4 != 3) {
                sum += Math.abs((a[i] & 0xff) - (b[i] & 0xff));
            }
        }
        return (float) (sum / (a.length * 0.75));
    }
}
