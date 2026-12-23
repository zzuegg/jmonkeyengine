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

import com.jme3.app.SimpleApplication;
import com.jme3.math.FastMath;
import com.jme3.renderer.Renderer;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.texture.TextureArray;
import com.jme3.util.BufferUtils;
import com.jme3.water.ocean.OceanWaveTextures;
import com.jme3.water.ocean.OceanWaves;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares the waves simulated on the graphics card with the heights that
 * {@link OceanWaves} calculates for floating objects. This reads numbers back
 * instead of comparing pictures.
 */
@Tag("integration")
public class TestOceanWaveTextures {

    private static final float LENGTH = 200f;

    @Test
    public void surfaceMatchesHeightQueries() throws Exception {
        run(app -> {
            compare(app, 64);
            compare(app, 128);
        });
    }

    @Test
    public void foamFormsAndFades() throws Exception {
        run(app -> {
            OceanWaves waves = createWaves(64);
            waves.getSpectrum().setWindSpeed(18f);
            OceanWaveTextures textures = new OceanWaveTextures(app.getAssetManager(), waves);

            waves.setTime(5.0);
            textures.update(app.getRenderManager());
            float fresh = averageFoam(app, textures);
            Assertions.assertTrue(fresh > 0.001f && fresh < 0.1f, "fresh foam: " + fresh);

            textures.setFoamAmount(0f);
            waves.setTime(5.0 + textures.getFoamLifetime());
            textures.update(app.getRenderManager());
            float faded = averageFoam(app, textures);
            Assertions.assertEquals(FastMath.exp(-1f) * fresh, faded, 0.02f * fresh);
            textures.cleanup();
        });
    }

    private static OceanWaves createWaves(int resolution) {
        OceanWaves waves = new OceanWaves();
        waves.setCascadeLengths(LENGTH);
        waves.setResolution(resolution);
        waves.setQueryPrecision(1, resolution);
        // Keeps the shortest waves well above the grid spacing.
        waves.getSpectrum().setShortestWave(20f);
        return waves;
    }

    private static void compare(SimpleApplication app, int resolution) {
        OceanWaves waves = createWaves(resolution);
        OceanWaveTextures textures = new OceanWaveTextures(app.getAssetManager(), waves);
        for (double time : new double[]{0.0, 33.3, 12345.6}) {
            waves.setTime(time);
            textures.update(app.getRenderManager());
            float[] surface = readLayer(app, textures.getDisplacement(), resolution);
            float[] derivatives = readLayer(app, textures.getDerivatives(), resolution);
            float[] moments = readLayer(app, textures.getMoments(), resolution);
            float spacing = LENGTH / resolution;
            float tolerance = 0.01f * waves.getSignificantWaveHeight();
            float highest = 0f;
            for (int row = 0; row < resolution; row += 3) {
                for (int column = 0; column < resolution; column += 3) {
                    int i = 4 * (row * resolution + column);
                    float height = waves.getHeight(column * spacing + surface[i], row * spacing + surface[i + 2]);
                    Assertions.assertEquals(height, surface[i + 1], tolerance);
                    highest = Math.max(highest, height);

                    int left = 4 * (row * resolution + (column + resolution - 1) % resolution);
                    int right = 4 * (row * resolution + (column + 1) % resolution);
                    int above = 4 * (((row + resolution - 1) % resolution) * resolution + column);
                    int below = 4 * (((row + 1) % resolution) * resolution + column);
                    float scale = 0.5f / spacing;
                    Assertions.assertEquals((surface[right + 1] - surface[left + 1]) * scale, derivatives[i], 0.03f);
                    Assertions.assertEquals((surface[below + 1] - surface[above + 1]) * scale,
                            derivatives[i + 1], 0.03f);
                    Assertions.assertEquals((surface[right] - surface[left]) * scale, derivatives[i + 2], 0.03f);
                    Assertions.assertEquals((surface[below + 2] - surface[above + 2]) * scale,
                            derivatives[i + 3], 0.03f);
                    Assertions.assertEquals((surface[below] - surface[above]) * scale, surface[i + 3], 0.03f);
                    Assertions.assertEquals(derivatives[i] * derivatives[i], moments[i + 1], 1e-3f);
                }
            }
            Assertions.assertTrue(highest > 0.2f * waves.getSignificantWaveHeight(), "The sea is flat.");
        }
        textures.cleanup();
    }

    private static float averageFoam(SimpleApplication app, OceanWaveTextures textures) {
        int resolution = textures.getWaves().getResolution();
        float[] moments = readLayer(app, textures.getMoments(), resolution);
        float sum = 0f;
        for (int i = 0; i < moments.length; i += 4) {
            sum += moments[i];
        }
        return sum / (resolution * resolution);
    }

    private static float[] readLayer(SimpleApplication app, TextureArray texture, int resolution) {
        FrameBuffer buffer = new FrameBuffer(resolution, resolution, 1);
        buffer.addColorTarget(FrameBufferTarget.newTarget(texture).layer(0));
        buffer.setMipMapsGenerationHint(false);
        ByteBuffer data = BufferUtils.createByteBuffer(resolution * resolution * 16);
        Renderer renderer = app.getRenderer();
        renderer.setFrameBuffer(buffer);
        renderer.readFrameBufferWithFormat(buffer, data, Format.RGBA32F);
        renderer.setFrameBuffer(null);
        buffer.dispose();
        float[] result = new float[resolution * resolution * 4];
        data.rewind();
        data.asFloatBuffer().get(result);
        return result;
    }

    /**
     * Runs a check on the render thread of a short-lived application, and
     * waits until that thread has shut SDL down. A second window opened before
     * then can fail or crash.
     */
    private static void run(Consumer<SimpleApplication> check) throws Exception {
        CompletableFuture<Void> result = new CompletableFuture<>();
        AtomicReference<Thread> renderThread = new AtomicReference<>();
        SimpleApplication app = new SimpleApplication() {
            @Override
            public void simpleInitApp() {
                renderThread.set(Thread.currentThread());
                try {
                    Assertions.assertTrue(OceanWaveTextures.isSupported(renderer));
                    check.accept(this);
                    result.complete(null);
                } catch (Throwable t) {
                    result.completeExceptionally(t);
                }
                stop();
            }

            @Override
            public void handleError(String message, Throwable t) {
                result.completeExceptionally(t);
                stop();
            }
        };
        AppSettings settings = new AppSettings(true);
        settings.setResolution(64, 64);
        settings.setAudioRenderer(null);
        settings.setUseInput(false);
        settings.setRenderer(System.getProperty(ScreenshotTest.RENDERER_SYSTEM_PROPERTY, AppSettings.LWJGL_OPENGL45));
        app.setSettings(settings);
        app.setShowSettings(false);
        app.start(JmeContext.Type.OffscreenSurface);
        try {
            result.get(60, TimeUnit.SECONDS);
        } finally {
            Thread thread = renderThread.get();
            if (thread != null && thread != Thread.currentThread()) {
                thread.join(TimeUnit.SECONDS.toMillis(10));
            }
        }
    }
}
