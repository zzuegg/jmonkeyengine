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

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.renderer.RenderManager;
import com.jme3.system.AppSettings;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import org.jmonkeyengine.screenshottests.testframework.ContextLoss;
import org.opentest4j.TestAbortedException;

/**
 * Renders frames into a floating point buffer and returns the exact values, for tests
 * that measure an effect instead of comparing it with a reference image.
 */
final class HdrRenderer {

    /** A captured frame. Row 0 is the bottom. */
    static final class Frame {
        final int width;
        final int height;
        final float[] rgba;

        Frame(int width, int height) {
            this.width = width;
            this.height = height;
            this.rgba = new float[width * height * 4];
        }

        float get(int x, int y, int channel) {
            return rgba[(y * width + x) * 4 + channel];
        }

        /** Returns the sum of a channel, and the center of its light in pixels. */
        double[] measure(int channel) {
            double sum = 0;
            double sumX = 0;
            double sumY = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    double v = get(x, y, channel);
                    sum += v;
                    sumX += v * (x + 0.5);
                    sumY += v * (y + 0.5);
                }
            }
            return new double[]{sum, sumX / sum, sumY / sum};
        }

        /** Like {@link #save(String, float)}, for use in a lambda. */
        void saveUnchecked(String name, float scale) {
            try {
                save(name, scale);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /** Saves the frame for a visual review, with gamma correction. */
        void save(String name, float scale) throws IOException {
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int rgb = 0;
                    for (int c = 0; c < 3; c++) {
                        double v = Math.pow(Math.max(0, Math.min(1, get(x, y, c) * scale)), 1 / 2.2);
                        rgb = rgb << 8 | (int) Math.round(v * 255);
                    }
                    image.setRGB(x, height - 1 - y, rgb);
                }
            }
            File file = new File("build/frame-graph", name + ".png");
            file.getParentFile().mkdirs();
            ImageIO.write(image, "png", file);
        }
    }

    private HdrRenderer() {
    }

    /**
     * Runs an application and captures one frame after each step.
     *
     * @param setup called once, when the application has started
     * @param steps change the scene before each frame that is captured
     */
    static List<Frame> render(int width, int height, Consumer<SimpleApplication> setup,
            List<Consumer<SimpleApplication>> steps) throws Exception {
        List<Frame> captured = new ArrayList<>();
        render(width, height, setup, steps, captured::add);
        List<Frame> frames = new ArrayList<>(captured);
        // The application may live on for a while, and its frames would fill the memory.
        captured.clear();
        return frames;
    }

    /**
     * Runs an application and hands over one frame after each step, for tests with more
     * frames than fit into memory.
     *
     * @param setup called once, when the application has started
     * @param steps change the scene before each frame that is captured
     * @param consumer gets the frames, in the order of the steps
     */
    static void render(int width, int height, Consumer<SimpleApplication> setup,
            List<Consumer<SimpleApplication>> steps, Consumer<Frame> consumer) throws Exception {
        CompletableFuture<Void> result = new CompletableFuture<>();
        AtomicInteger progress = new AtomicInteger();
        SimpleApplication app = new SimpleApplication(new AppState[0]) {
            private FrameBuffer output;
            private int next;

            @Override
            public void simpleInitApp() {
                output = new FrameBuffer(width, height, 1);
                output.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.RGBA32F));
                output.setDepthTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.Depth));
                viewPort.setOutputFrameBuffer(output);
                setup.accept(this);
            }

            @Override
            public void simpleUpdate(float tpf) {
                if (next < steps.size()) {
                    ContextLoss.update(this, next, steps.size() - 1);
                    steps.get(next).accept(this);
                }
            }

            @Override
            public void simpleRender(RenderManager rm) {
                if (next++ >= steps.size()) {
                    return;
                }
                ByteBuffer pixels = BufferUtils.createByteBuffer(width * height * 16);
                renderer.readFrameBufferWithFormat(output, pixels, Image.Format.RGBA32F);
                Frame frame = new Frame(width, height);
                pixels.order(ByteOrder.nativeOrder()).asFloatBuffer().get(frame.rgba);
                BufferUtils.destroyDirectBuffer(pixels);
                consumer.accept(frame);
                progress.incrementAndGet();
                if (next == steps.size()) {
                    result.complete(null);
                }
            }

            @Override
            public void handleError(String message, Throwable failure) {
                result.completeExceptionally(failure == null ? new AssertionError(message) : failure);
            }
        };
        AppSettings settings = new AppSettings(true);
        settings.setResolution(width, height);
        settings.setAudioRenderer(null);
        settings.setUseInput(false);
        settings.setRenderer(System.getProperty("jme.screenshot.renderer", AppSettings.LWJGL_OPENGL32));
        app.setSettings(settings);
        app.setShowSettings(false);
        app.setPauseOnLostFocus(false);
        app.setDisplayStatView(false);
        app.setDisplayFps(false);
        try {
            app.start();
            waitFor(result, progress);
        } catch (ExecutionException exception) {
            // So that a test can skip itself from inside the application.
            if (exception.getCause() instanceof TestAbortedException) {
                throw (TestAbortedException) exception.getCause();
            }
            throw exception;
        } finally {
            // Waiting for the context could block forever if a frame has failed.
            app.stop(false);
        }
    }

    /** Only gives up when no frame was drawn for a long time, because many frames take long on a slow computer. */
    private static void waitFor(CompletableFuture<Void> result, AtomicInteger progress) throws Exception {
        while (true) {
            int before = progress.get();
            try {
                result.get(200, TimeUnit.SECONDS);
                return;
            } catch (TimeoutException exception) {
                if (progress.get() == before) {
                    throw exception;
                }
            }
        }
    }
}
