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
package org.jmonkeyengine.screenshottests.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.ui.UiContext;
import com.jme3.ui.UiRoot;
import com.jme3.ui.widget.Label;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Outlines and shadows that are wider than the distance field of a font must
 * not tint the box around each letter.
 */
@Tag("integration")
class TestTextOutlines {

    private static final int CELL = 80;
    private static final String[] STYLES = {
        "font-size: 10px; text-outline-width: 6px; text-outline-color: #f00",
        "font-size: 20px; text-outline-width: 6px; text-outline-color: #f00",
        "font-size: 40px; text-outline-width: 1px; text-outline-color: #f00",
        "font-size: 10px; text-shadow: 0 0 0 6px #f00",
        "font-size: 20px; text-shadow: 0 0 0 6px #f00",
        "font-size: 40px; text-shadow: 0 0 3px 6px #f00",
        "font-size: 8px; text-outline-width: 6px; text-outline-color: #f00",
    };

    private static class App extends SimpleApplication {
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private FrameBuffer output;
        private int frame;

        App() {
            super(new AppState[0]);
        }

        @Override
        public void simpleInitApp() {
            int width = CELL * STYLES.length;
            output = new FrameBuffer(width, CELL, 1);
            output.addColorTarget(FrameBufferTarget.newTarget(Format.RGBA8));
            output.setDepthTarget(FrameBufferTarget.newTarget(Format.Depth));
            viewPort.setBackgroundColor(ColorRGBA.White);
            viewPort.setOutputFrameBuffer(output);
            guiViewPort.setOutputFrameBuffer(output);
            UiRoot root = new UiRoot(new UiContext(assetManager), width, CELL);
            root.setQueueBucket(RenderQueue.Bucket.Inherit);
            root.setLocalTranslation(0, CELL, 0);
            for (int i = 0; i < STYLES.length; i++) {
                root.add(new Label("L").css("position: absolute; top: 12px; left: " + (i * CELL + 25) + "px; color: #000; " + STYLES[i]));
            }
            guiNode.attachChild(root);
        }

        @Override
        public void simpleRender(RenderManager rm) {
            if (frame++ == 5) {
                ByteBuffer pixels = BufferUtils.createByteBuffer(output.getWidth() * CELL * 4);
                renderer.readFrameBuffer(output, pixels);
                byte[] image = new byte[pixels.remaining()];
                pixels.get(image);
                result.complete(image);
            }
        }

        @Override
        public void handleError(String message, Throwable failure) {
            result.completeExceptionally(failure == null ? new AssertionError(message) : failure);
        }
    }

    /** Returns what a red outline takes away from a white background. */
    private static int green(byte[] image, int cell, int x, int y) {
        return image[4 * (y * CELL * STYLES.length + cell * CELL + x) + 1] & 255;
    }

    private static int red(byte[] image, int cell, int x, int y) {
        return image[4 * (y * CELL * STYLES.length + cell * CELL + x)] & 255;
    }

    @Test
    void lettersHaveNoBoxes() throws Exception {
        AppSettings settings = new AppSettings(true);
        settings.setResolution(CELL * STYLES.length, CELL);
        settings.setAudioRenderer(null);
        settings.setUseInput(false);
        settings.setGammaCorrection(false);
        settings.setRenderer(System.getProperty(ScreenshotTest.RENDERER_SYSTEM_PROPERTY,
                AppSettings.LWJGL_OPENGL45));
        App app = new App();
        app.setSettings(settings);
        app.setShowSettings(false);
        app.start(JmeContext.Type.OffscreenSurface);
        byte[] image;
        try {
            image = app.result.get(60, TimeUnit.SECONDS);
        } finally {
            app.stop(true);
        }
        for (int cell = 0; cell < STYLES.length; cell++) {
            // the black letter, without what is around it
            int left = CELL;
            int right = 0;
            int bottom = CELL;
            int top = 0;
            for (int y = 0; y < CELL; y++) {
                for (int x = 0; x < CELL; x++) {
                    if (red(image, cell, x, y) < 150) {
                        left = Math.min(left, x);
                        right = Math.max(right, x);
                        bottom = Math.min(bottom, y);
                        top = Math.max(top, y);
                    }
                }
            }
            assertTrue(right > left && top > bottom, "nothing to read with " + STYLES[cell]);
            // the empty corner of the L is inside its box, but far away from both of its lines
            int darkest = green(image, cell, right, top);
            assertTrue(darkest >= 254, "a box with " + STYLES[cell] + ": " + darkest);
            if (cell == 2) {
                int y = (top + bottom) / 2;
                int reddest = Math.min(green(image, cell, left - 1, y) + 255 - red(image, cell, left - 1, y),
                        green(image, cell, left - 2, y) + 255 - red(image, cell, left - 2, y));
                assertTrue(reddest < 160, "no outline with " + STYLES[cell]);
            }
        }
    }
}
