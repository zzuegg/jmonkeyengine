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
package org.jmonkeyengine.quality;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Node;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.system.Timer;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;

/**
 * Runs scenes and records their frames or their frame times. It runs in a process of its own, because
 * the engine it runs on can be another version than the one these tools were built with. It must
 * therefore use only engine API that the latest release has too.
 */
final class SceneRecorder extends SimpleApplication {

    /** What is recorded of a scene. */
    enum Mode {
        /** Time passes, as in a game. */
        PLAY,
        /** The same moments as {@link #PLAY}, but each is held until the picture has settled. */
        SETTLED,
        /** Neither time nor camera moves. */
        STILL,
        /** Like {@link #PLAY}, but measures time and allocations and keeps no pictures. */
        TIME
    }

    private final RecordOptions options;
    private final CountDownLatch finished = new CountDownLatch(1);
    private final List<Runnable> frames = new ArrayList<>();
    private final StepTimer stepTimer = new StepTimer();
    private int frame;
    private Throwable failure;

    private FrameBuffer frameBuffer;
    private ByteBuffer pixels;
    private SceneContext context;
    private QualityScene scene;
    private FrameSequence sequence;
    private boolean capture;

    private boolean measuring;
    private int measuredFrames;
    private long blockStart;
    private long blockAllocated;
    private final List<double[]> blocks = new ArrayList<>();

    private SceneRecorder(RecordOptions options) {
        super(new AppState[0]);
        this.options = options;
    }

    static void record(RecordOptions options) throws Exception {
        SceneRecorder recorder = new SceneRecorder(options);
        AppSettings settings = new AppSettings(true);
        boolean draws = !options.renderer().equals(Engine.NO_RENDERER);
        settings.setRenderer(draws ? options.renderer() : "CUSTOM" + IdleContext.class.getName());
        settings.setResolution(options.width(), options.height());
        settings.setAudioRenderer(null);
        settings.setVSync(false);
        settings.setFrameRate(draws ? -1 : 1_000_000);
        settings.setUseInput(false);
        settings.setGammaCorrection(true);
        recorder.setSettings(settings);
        recorder.setShowSettings(false);
        recorder.setPauseOnLostFocus(false);
        recorder.start(JmeContext.Type.OffscreenSurface, false);
        recorder.finished.await();
        if (recorder.failure != null) {
            throw new IllegalStateException("Recording failed", recorder.failure);
        }
        recorder.stop(true);
    }

    @Override
    public void handleError(String message, Throwable error) {
        failure = error == null ? new IllegalStateException(message) : error;
        finished.countDown();
    }

    @Override
    public void simpleInitApp() {
        setTimer(stepTimer);
        viewPort.setEnabled(false);
        guiViewPort.setEnabled(false);

        Texture2D color = new Texture2D(options.width(), options.height(), Image.Format.RGBA8);
        color.getImage().setColorSpace(ColorSpace.sRGB);
        frameBuffer = new FrameBuffer(options.width(), options.height(), 1);
        frameBuffer.setDepthTarget(FrameBufferTarget.newTarget(Image.Format.Depth));
        frameBuffer.addColorTarget(FrameBufferTarget.newTarget(color));
        frameBuffer.setSrgb(true);
        pixels = BufferUtils.createByteBuffer(options.width() * options.height() * 4);

        for (String name : options.scenes()) {
            for (Mode mode : options.modes()) {
                plan(name, mode);
            }
        }
    }

    /** Appends the frames that record one scene in one mode. */
    private void plan(String name, Mode mode) {
        float step = 1f / options.framesPerSecond();
        frames.add(() -> begin(name));
        for (int i = 0; i < options.warmup(); i++) {
            frames.add(() -> show(0, 0, false));
        }
        switch (mode) {
            case PLAY:
                for (int i = 0; i < options.frames(); i++) {
                    float time = i * step;
                    float elapsed = i == 0 ? 0 : step;
                    frames.add(() -> show(time, elapsed, true));
                }
                break;
            case SETTLED:
                for (int i = 0; i < options.frames(); i++) {
                    float time = i * step;
                    float elapsed = i == 0 ? 0 : step;
                    frames.add(() -> show(time, elapsed, options.hold() == 0));
                    for (int h = 1; h <= options.hold(); h++) {
                        boolean last = h == options.hold();
                        frames.add(() -> show(time, 0, last));
                    }
                }
                break;
            case STILL:
                for (int i = 0; i < options.frames(); i++) {
                    frames.add(() -> show(0, 0, true));
                }
                break;
            case TIME:
                for (int i = 0; i < options.frames(); i++) {
                    float time = i * step;
                    frames.add(() -> {
                        measuring = true;
                        show(time, step, false);
                    });
                }
                break;
            default:
                throw new IllegalArgumentException(mode.toString());
        }
        frames.add(() -> end(name, mode));
    }

    private void begin(String name) {
        scene = Scenes.create(name);
        Node root = new Node("Scene root");
        Camera camera = new Camera(options.width(), options.height());
        camera.setFrustumPerspective(45, (float) options.width() / options.height(), 0.1f, 1000);
        ViewPort view = renderManager.createMainView("Scene", camera);
        view.setBackgroundColor(new ColorRGBA(0.05f, 0.07f, 0.1f, 1));
        view.setClearFlags(true, true, true);
        view.setOutputFrameBuffer(frameBuffer);
        view.attachScene(root);
        rootNode.attachChild(root);
        context = new SceneContext(this, camera, view, root);
        sequence = new FrameSequence(options.width(), options.height());
        blocks.clear();
        measuredFrames = 0;
        scene.init(context);
        show(0, 0, false);
    }

    private void show(float time, float elapsed, boolean keep) {
        stepTimer.step = elapsed;
        capture = keep;
        scene.update(context, time);
    }

    private void end(String name, Mode mode) {
        measuring = false;
        capture = false;
        scene.cleanup(context);
        context.getViewPort().clearProcessors();
        renderManager.removeMainView(context.getViewPort());
        context.getRootNode().removeFromParent();
        try {
            if (mode == Mode.TIME) {
                List<String> lines = new ArrayList<>();
                for (double[] block : blocks) {
                    lines.add(String.format(Locale.ROOT, "%s\t%.6f\t%.0f", name, block[0], block[1]));
                }
                Files.write(options.output().resolve("times.tsv"), lines, StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND);
            } else {
                sequence.save(sequenceFile(options.output(), name, mode));
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static Path sequenceFile(Path directory, String scene, Mode mode) {
        return directory.resolve(scene + "." + mode.name().toLowerCase(Locale.ROOT) + ".frames");
    }

    @Override
    public void update() {
        if (failure != null || finished.getCount() == 0) {
            return;
        }
        if (frame == frames.size()) {
            finished.countDown();
            return;
        }
        // The plan runs before the engine's own update, so its state is what this frame shows.
        frames.get(frame++).run();
        if (measuring && measuredFrames == 0) {
            startBlock();
        }
        super.update();
        if (capture) {
            sequence.add(readFrame());
        }
        if (measuring) {
            measuredFrames++;
            if (measuredFrames % options.block() == 0) {
                finishBlock();
                startBlock();
            }
        }
    }

    private void startBlock() {
        blockAllocated = allocatedBytes();
        blockStart = System.nanoTime();
    }

    private void finishBlock() {
        long allocated = allocatedBytes() - blockAllocated;
        // Drivers run behind the engine. Reading the picture back waits until they have caught up.
        renderer.readFrameBuffer(frameBuffer, pixels);
        double milliseconds = (System.nanoTime() - blockStart) / 1e6;
        blocks.add(new double[] {milliseconds / options.block(), (double) allocated / options.block()});
    }

    private static long allocatedBytes() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
                .getCurrentThreadAllocatedBytes();
    }

    private byte[] readFrame() {
        pixels.clear();
        renderer.readFrameBuffer(frameBuffer, pixels);
        int width = options.width();
        int height = options.height();
        byte[] rgb = new byte[width * height * 3];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int from = ((height - 1 - y) * width + x) * 4;
                int to = (y * width + x) * 3;
                rgb[to] = pixels.get(from);
                rgb[to + 1] = pixels.get(from + 1);
                rgb[to + 2] = pixels.get(from + 2);
            }
        }
        return rgb;
    }

    /** Advances only by what the plan says. */
    private static final class StepTimer extends Timer {

        private float step;
        private double time;

        @Override
        public long getTime() {
            return (long) (time * getResolution());
        }

        @Override
        public long getResolution() {
            return 1_000_000_000L;
        }

        @Override
        public float getFrameRate() {
            return step == 0 ? 0 : 1 / step;
        }

        @Override
        public float getTimePerFrame() {
            return step;
        }

        @Override
        public void update() {
            time += step;
        }

        @Override
        public void reset() {
            time = 0;
        }
    }
}
