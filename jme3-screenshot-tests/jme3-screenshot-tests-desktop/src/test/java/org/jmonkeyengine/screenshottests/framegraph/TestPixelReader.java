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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.PixelReader;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.system.AppSettings;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pixels that arrive some frames later have to be those of the frame in which the read was
 * started. Nothing here waits for the graphics card, so that several frames are in progress.
 */
@Tag("integration")
public class TestPixelReader {

    private static final int FRAMES = 60;
    private static final int RESTART = 40;

    /** Renders frames, and compares what arrives with the colors that were drawn. */
    private static final class ReadingApp extends SimpleApplication {
        private final Format format;
        final CompletableFuture<Void> done = new CompletableFuture<>();
        final ArrayDeque<int[]> expected = new ArrayDeque<>();
        final ByteBuffer pixels = BufferUtils.createByteBuffer(64 * 64 * 16);
        final FrameBuffer other = new FrameBuffer(8, 8, 1);
        FrameBuffer target;
        PixelReader reader;
        int frame;
        int received;
        int mostPending;

        ReadingApp(Format format) {
            super(new AppState[0]);
            this.format = format;
        }

        @Override
        public void simpleInitApp() {
            other.addColorTarget(FrameBufferTarget.newTarget(format));
            reader = renderer.createPixelReader();
        }

        @Override
        public void simpleRender(RenderManager rm) {
            if (done.isDone()) {
                return;
            }
            if (reader == null || frame == FRAMES) {
                if (reader != null) {
                    reader.dispose();
                    assertEquals(0, reader.getPendingReads());
                }
                done.complete(null);
                return;
            }
            if (frame == RESTART) {
                // After a restart of the display, all reads that have not arrived are lost.
                renderer.resetGLObjects();
                expected.clear();
                assertEquals(0, reader.getPendingReads());
                assertFalse(reader.poll(pixels));
            }
            if (frame % 15 == 0) {
                // The size changes while reads are in progress.
                target = new FrameBuffer(37 + frame % 2 * 20, 21 + frame / 15, 1);
                target.addColorTarget(FrameBufferTarget.newTarget(format));
            }
            draw(renderer, frame);
            renderer.setFrameBuffer(other);
            if (reader.start(target, format)) {
                // Still the current frame buffer.
                renderer.setBackgroundColor(ColorRGBA.Black);
                renderer.clearBuffers(true, false, false);
                expected.add(new int[]{frame, target.getWidth(), target.getHeight()});
            }
            // What is drawn later must not change the result.
            draw(renderer, frame + 100);
            renderer.setFrameBuffer(null);
            // Let the reads pile up now and then.
            while (frame % 10 > 5 && reader.poll(pixels)) {
                check(expected.remove());
                received++;
            }
            mostPending = Math.max(mostPending, reader.getPendingReads());
            assertEquals(expected.size(), reader.getPendingReads());
            frame++;
        }

        /** Clears everything, and then a part, with colors that are different in each frame. */
        private void draw(Renderer renderer, int number) {
            renderer.setFrameBuffer(target);
            renderer.setBackgroundColor(new ColorRGBA(number / 255f, 0.2f, 0.4f, 1f));
            renderer.clearBuffers(true, false, false);
            renderer.setClipRect(5, 3, 8, 9);
            renderer.setBackgroundColor(new ColorRGBA(0.8f, number / 255f, 0f, 0.6f));
            renderer.clearBuffers(true, false, false);
            renderer.clearClipRect();
        }

        private void check(int[] read) {
            int width = read[1];
            for (int y = 0; y < read[2]; y++) {
                for (int x = 0; x < width; x++) {
                    boolean part = x >= 5 && x < 13 && y >= 3 && y < 12;
                    int index = (y * width + x) * 4;
                    assertEquals(part ? 204 : read[0], get(index), "red of frame " + read[0]);
                    assertEquals(part ? read[0] : 51, get(index + 1));
                    assertEquals(part ? 0 : 102, get(index + 2));
                    assertEquals(part ? 153 : 255, get(index + 3));
                }
            }
        }

        private int get(int index) {
            return format == Format.RGBA8 ? pixels.get(index) & 0xff
                    : Math.round(pixels.getFloat(index * 4) * 255f);
        }

        @Override
        public void handleError(String message, Throwable failure) {
            done.completeExceptionally(failure == null ? new AssertionError(message) : failure);
        }
    }

    private void check(Format format) throws Exception {
        ReadingApp app = new ReadingApp(format);
        AppSettings settings = new AppSettings(true);
        settings.setResolution(64, 64);
        settings.setAudioRenderer(null);
        settings.setUseInput(false);
        settings.setRenderer(System.getProperty("jme.screenshot.renderer", AppSettings.LWJGL_OPENGL32));
        // Reports wrong calls, if the validation layer of Vulkan is installed.
        settings.setGraphicsDebug(true);
        app.setSettings(settings);
        app.setShowSettings(false);
        app.setPauseOnLostFocus(false);
        app.start(false);
        try {
            app.done.get(60, TimeUnit.SECONDS);
        } finally {
            app.stop(true);
        }
        assumeTrue(app.reader != null, "this renderer has no pixel reader");
        System.out.printf("pixel reader %s: %d of %d frames arrived, up to %d on the way%n", format, app.received,
                FRAMES, app.mostPending);
        assertTrue(app.received >= 20, "only " + app.received);
        assertEquals(4, app.mostPending);
    }

    @Test
    void bytesArriveLater() throws Exception {
        check(Format.RGBA8);
    }

    @Test
    void floatsArriveLater() throws Exception {
        check(Format.RGBA32F);
    }
}
