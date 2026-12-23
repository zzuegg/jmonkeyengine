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
import com.jme3.bounding.BoundingBox;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.util.BufferUtils;
import com.jme3.water.ocean.Ocean;
import com.jme3.water.ocean.OceanFilter;
import com.jme3.water.ocean.WaterType;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Objects must cast their shadows on the right part of the sea, and nowhere else.
 */
@Tag("integration")
class TestOceanShadows {

    private static final int SIZE = 256;
    private static final int FRAMES = 3;
    private static final float SEA_LEVEL = 40f;
    /**
     * Where the objects are, relative to the place below the camera. The first
     * map covers about 8 units, the second one about 30.
     */
    private static final Vector3f[] OBJECTS = {
        new Vector3f(-5f, 4f, 0f), new Vector3f(-18f, 4f, 14f), new Vector3f(12f, 8f, -16f)
    };
    private static final Vector3f LIGHT = new Vector3f(1f, -1f, -0.5f);

    /**
     * The sun is 7 degrees above the horizon.
     */
    private static final Vector3f LOW_LIGHT = new Vector3f(0f, -0.125f, 1f);

    private static class App extends SimpleApplication {
        private final CompletableFuture<Void> result = new CompletableFuture<>();
        private final Vector3f place = new Vector3f(1234.5f, SEA_LEVEL, -987.6f);
        /**
         * Without shadows, with shadows, and with objects that cast none
         */
        private final int[][] images = new int[3][];
        private Ocean ocean;
        private FrameBuffer output;
        private Thread renderThread;
        private int frame;

        private final boolean mountain;

        /**
         * @param mountain true for a low sun behind a distant mountain, false for
         * a few boxes close to the water
         */
        App(boolean mountain) {
            super(new AppState[0]);
            this.mountain = mountain;
        }

        @Override
        public void simpleInitApp() {
            renderThread = Thread.currentThread();
            output = new FrameBuffer(SIZE, SIZE, 1);
            output.addColorTarget(FrameBufferTarget.newTarget(Format.RGBA8));
            output.setDepthTarget(FrameBufferTarget.newTarget(Format.Depth));
            viewPort.setOutputFrameBuffer(output);
            viewPort.setBackgroundColor(new ColorRGBA(0.01f, 0.01f, 0.01f, 1f));
            cam.setLocation(place.add(0f, 80f, 0f));
            cam.lookAtDirection(new Vector3f(0f, -1f, 0f), Vector3f.UNIT_Z);

            // Like the bounds of a sky
            Geometry endless = new Geometry("endless", new Box(1f, 1f, 1f));
            endless.setMesh(endless.getMesh().clone());
            endless.setModelBound(new BoundingBox(Vector3f.ZERO, Float.POSITIVE_INFINITY,
                    Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY));
            endless.setMaterial(new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md"));
            endless.setShadowMode(RenderQueue.ShadowMode.Off);
            endless.setLocalTranslation(place.add(0f, 200f, 0f));
            rootNode.attachChild(endless);

            Vector3f light = mountain ? LOW_LIGHT : LIGHT;
            rootNode.addLight(new DirectionalLight(light.normalize(), ColorRGBA.White.mult(4f)));
            Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
            if (mountain) {
                // Its shadow ends 800 units in front of it, at 0.
                Geometry box = new Geometry("mountain", new Box(1000f, 100f, 100f));
                box.setMaterial(material);
                box.setLocalTranslation(place.add(0f, 0f, -900f));
                box.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
                rootNode.attachChild(box);
            }
            for (Vector3f object : mountain ? new Vector3f[0] : OBJECTS) {
                Geometry box = new Geometry("box", new Box(1.5f, 0.5f, 1.5f));
                box.setMaterial(material);
                box.setLocalTranslation(place.add(object));
                box.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
                rootNode.attachChild(box);
            }

            ocean = new Ocean();
            ocean.setSpeed(0f);
            ocean.setReflectObjects(false);
            ocean.setWaterType(WaterType.Murky);
            ocean.getWaves().setSeaLevel(SEA_LEVEL);
            ocean.getWaves().getSpectrum().setWindSpeed(2f);
            FilterPostProcessor fpp = new FilterPostProcessor(assetManager);
            fpp.addFilter(new OceanFilter(ocean));
            viewPort.addProcessor(fpp);
        }

        @Override
        public void simpleUpdate(float tpf) {
            ocean.setShadowDistance(frame < FRAMES ? 0f : mountain ? 2000f : 120f);
            if (frame >= 2 * FRAMES) {
                rootNode.setShadowMode(RenderQueue.ShadowMode.Off);
                rootNode.getChildren().forEach(box -> box.setShadowMode(RenderQueue.ShadowMode.Receive));
            }
        }

        @Override
        public void simpleRender(RenderManager rm) {
            if (frame % FRAMES == FRAMES - 1 && frame / FRAMES < images.length) {
                images[frame / FRAMES] = read();
                if (frame / FRAMES == images.length - 1) {
                    result.complete(null);
                }
            }
            frame++;
        }

        /**
         * Returns the sum of the colors of each pixel.
         */
        private int[] read() {
            ByteBuffer pixels = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
            renderer.readFrameBuffer(output, pixels);
            int[] sums = new int[SIZE * SIZE];
            for (int i = 0; i < sums.length; i++) {
                sums[i] = (pixels.get(4 * i) & 255) + (pixels.get(4 * i + 1) & 255) + (pixels.get(4 * i + 2) & 255);
            }
            return sums;
        }

        /**
         * Returns the mean brightness around the middle of an object's shadow.
         */
        private float around(int[] image, Vector3f object, float shift) {
            return around(image, place.add(object).add(LIGHT.mult(object.y)).add(0f, 0f, shift));
        }

        private float around(int[] image, Vector3f middle) {
            Vector3f pixel = cam.getScreenCoordinates(middle);
            float sum = 0f;
            for (int y = -2; y <= 2; y++) {
                for (int x = -2; x <= 2; x++) {
                    sum += image[((int) pixel.y * SIZE / cam.getHeight() + y) * SIZE
                            + (int) pixel.x * SIZE / cam.getWidth() + x];
                }
            }
            return sum / 25f;
        }

        @Override
        public void handleError(String message, Throwable failure) {
            result.completeExceptionally(failure == null ? new AssertionError(message) : failure);
        }
    }

    @Test
    void shadowsAreWhereTheSunIsHidden() throws Exception {
        App app = run(false);
        for (Vector3f object : OBJECTS) {
            float sunny = app.around(app.images[0], object, 0f);
            float shaded = app.around(app.images[1], object, 0f);
            assertTrue(shaded < 0.7f * sunny, "shadow of " + object + ": " + shaded + " instead of " + sunny);
            // The shadow is 3 units wide.
            for (float shift : new float[]{-4f, 4f}) {
                assertEquals(app.around(app.images[0], object, shift),
                        app.around(app.images[1], object, shift), 6f, "next to the shadow of " + object);
            }
        }
        checkWithoutCasters(app);
    }

    @Test
    void distantMountainHidesTheLowSun() throws Exception {
        App app = run(true);
        for (float x : new float[]{-20f, 0f, 20f}) {
            Vector3f inShadow = app.place.add(x, 0f, -20f);
            float sunny = app.around(app.images[0], inShadow);
            float shaded = app.around(app.images[1], inShadow);
            assertTrue(shaded < 0.7f * sunny, "shadow at " + inShadow + ": " + shaded + " instead of " + sunny);
            Vector3f inSun = app.place.add(x, 0f, 20f);
            assertEquals(app.around(app.images[0], inSun), app.around(app.images[1], inSun), 6f,
                    "in front of the shadow at " + inSun);
        }
        checkWithoutCasters(app);
    }

    private static void checkWithoutCasters(App app) {
        for (int i = 0; i < app.images[0].length; i++) {
            assertEquals(app.images[0][i], app.images[2][i], 3, "without anything that casts a shadow");
        }
    }

    private static App run(boolean mountain) throws Exception {
        AppSettings settings = new AppSettings(true);
        settings.setResolution(SIZE, SIZE);
        settings.setAudioRenderer(null);
        settings.setUseInput(false);
        settings.setRenderer(System.getProperty(ScreenshotTest.RENDERER_SYSTEM_PROPERTY,
                AppSettings.LWJGL_OPENGL45));
        App app = new App(mountain);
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
        return app;
    }
}
