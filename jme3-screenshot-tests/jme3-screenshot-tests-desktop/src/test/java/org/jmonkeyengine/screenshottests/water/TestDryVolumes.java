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
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.util.BufferUtils;
import com.jme3.water.ocean.Ocean;
import com.jme3.water.ocean.OceanFilter;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The scene must look inside of a dry volume as if there was no ocean, and
 * outside as if there was no volume.
 */
@Tag("integration")
class TestDryVolumes {

    private static final int SIZE = 256;
    private static final int FRAMES = 3;

    private static class App extends SimpleApplication {
        private final CompletableFuture<Void> result = new CompletableFuture<>();
        /**
         * No ocean, no volumes, and both. Then the first and last of them from
         * inside a volume, below the surface.
         */
        private final byte[][] images = new byte[5][];
        private final Geometry[] volumes = new Geometry[4];
        private final Ocean ocean = new Ocean();
        private OceanFilter filter;
        private FrameBuffer output;
        private Thread renderThread;
        private int frame;

        App() {
            super(new AppState[0]);
        }

        @Override
        public void simpleInitApp() {
            renderThread = Thread.currentThread();
            output = new FrameBuffer(SIZE, SIZE, 1);
            output.addColorTarget(FrameBufferTarget.newTarget(Format.RGBA8));
            output.setDepthTarget(FrameBufferTarget.newTarget(Format.Depth));
            viewPort.setOutputFrameBuffer(output);
            rootNode.addLight(new DirectionalLight(new Vector3f(1f, -1f, -0.5f).normalizeLocal()));
            Material material = new Material(assetManager, "Common/MatDefs/Misc/ShowNormals.j3md");
            Geometry ground = new Geometry("ground", new Sphere(32, 32, 30f, false, true));
            ground.setMaterial(material);
            rootNode.attachChild(ground);

            // The first two overlap, the third is far below the surface.
            volumes[0] = new Geometry("box", new Box(2f, 3f, 2f));
            volumes[1] = new Geometry("overlapping box", new Box(2f, 3f, 2f));
            volumes[1].setLocalTranslation(3f, 0f, 0f);
            volumes[2] = new Geometry("sunk", new Sphere(16, 16, 2f));
            volumes[2].setLocalTranslation(-6f, -8f, 0f);
            volumes[3] = new Geometry("not in the scene", new Box(2f, 3f, 2f));
            volumes[3].setLocalTranslation(0f, 0f, -8f);
            volumes[3].updateGeometricState();
            for (Geometry volume : volumes) {
                volume.setCullHint(Spatial.CullHint.Always);
                ocean.addDryVolume(volume);
            }

            ocean.setSpeed(0f);
            ocean.setCausticsStrength(0f);
            ocean.setReflectObjects(false);
            ocean.getWaves().getSpectrum().setWindSpeed(3f);
            FilterPostProcessor fpp = new FilterPostProcessor(assetManager);
            fpp.setFrameBufferFormat(Format.RGBA16F);
            filter = new OceanFilter(ocean);
            fpp.addFilter(filter);
            viewPort.addProcessor(fpp);
        }

        @Override
        public void simpleUpdate(float tpf) {
            int image = frame / FRAMES;
            filter.setEnabled(image != 0 && image != 3);
            for (int i = 0; i < 3; i++) {
                if (image == 1) {
                    volumes[i].removeFromParent();
                } else {
                    rootNode.attachChild(volumes[i]);
                }
            }
            if (image < 3) {
                cam.setLocation(new Vector3f(0f, 12f, 10f));
                cam.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
            } else {
                cam.setLocation(new Vector3f(3.5f, -1.5f, 0f));
                cam.lookAtDirection(new Vector3f(0f, -1f, 0f), Vector3f.UNIT_Z);
            }
        }

        @Override
        public void simpleRender(RenderManager rm) {
            if (frame % FRAMES == FRAMES - 1 && frame / FRAMES < images.length) {
                ByteBuffer pixels = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
                renderer.readFrameBuffer(output, pixels);
                images[frame / FRAMES] = new byte[pixels.remaining()];
                pixels.get(images[frame / FRAMES]);
                if (frame / FRAMES == images.length - 1) {
                    result.complete(null);
                }
            }
            frame++;
        }

        /**
         * Returns the largest difference of two images around a place in the world.
         */
        private int difference(int a, int b, Vector3f place) {
            cam.setLocation(new Vector3f(0f, 12f, 10f));
            cam.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
            Vector3f pixel = cam.getScreenCoordinates(place);
            return difference(a, b, (int) (pixel.x * SIZE / cam.getWidth()),
                    (int) (pixel.y * SIZE / cam.getHeight()));
        }

        private int difference(int a, int b, int x, int y) {
            int largest = 0;
            for (int i = -2; i <= 2; i++) {
                for (int k = -2; k <= 2; k++) {
                    for (int c = 0; c < 3; c++) {
                        int index = 4 * ((y + i) * SIZE + x + k) + c;
                        largest = Math.max(largest, Math.abs((images[a][index] & 255) - (images[b][index] & 255)));
                    }
                }
            }
            return largest;
        }

        @Override
        public void handleError(String message, Throwable failure) {
            result.completeExceptionally(failure == null ? new AssertionError(message) : failure);
        }
    }

    @Test
    void waterStaysOut() throws Exception {
        AppSettings settings = new AppSettings(true);
        settings.setResolution(SIZE, SIZE);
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
                app.renderThread.join(TimeUnit.SECONDS.toMillis(10));
            }
        }

        // In the first box, in both, and in the second one
        for (float x : new float[]{-1f, 1.5f, 4f}) {
            Vector3f place = new Vector3f(x, 0f, 0f);
            assertEquals(0, app.difference(0, 2, place), 1, "water at " + place);
            assertTrue(app.difference(0, 1, place) > 10, "there should be water at " + place);
        }
        // Next to them, above the sunken one, and in the one outside the scene
        for (Vector3f place : new Vector3f[]{new Vector3f(-3f, 0f, 0f), new Vector3f(6f, 0f, 0f),
            new Vector3f(1f, 0f, 3f), new Vector3f(-6f, 0f, 0f), new Vector3f(0f, 0f, -8f)}) {
            assertEquals(0, app.difference(1, 2, place), 1, "different water at " + place);
        }
        assertEquals(0, app.difference(3, 4, SIZE / 2, SIZE / 2), 1, "seen from inside a volume");
    }
}
