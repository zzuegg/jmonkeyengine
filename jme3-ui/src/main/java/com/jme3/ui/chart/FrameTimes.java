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
package com.jme3.ui.chart;

import com.jme3.app.Application;
import com.jme3.profile.AppProfiler;
import com.jme3.profile.AppStep;
import com.jme3.profile.SpStep;
import com.jme3.profile.VpStep;
import com.jme3.renderer.Statistics;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Adds up the time of each part of a frame. An application has one of these at
 * most, however many panels show it. It passes everything on to the profiler
 * that was there before.
 */
final class FrameTimes implements AppProfiler {

    static final int GAME = 0;
    static final int SCENE = 1;
    static final int RENDERING = 2;
    static final int REST = 3;

    private final Application app;
    private final AppProfiler before;
    private final List<Consumer<long[]>> listeners = new CopyOnWriteArrayList<>();
    private final boolean countedBefore;
    private final long[] nanos = new long[4];
    private int part = REST;
    private long last;
    private final List<Consumer<FlameGraph.Span>> spanListeners = new CopyOnWriteArrayList<>();
    /** The frame that is measured, and its step. */
    private FlameGraph.Span root;
    private FlameGraph.Span step;
    /** The view ports that are drawn now. A shadow map can be drawn in the middle of another one. */
    private final Deque<View> views = new ArrayDeque<>();
    private long frameStart;

    /** A view port with the innermost spans that are open. */
    private static final class View {
        private final ViewPort viewPort;
        private final FlameGraph.Span span;
        private FlameGraph.Span step;
        private FlameGraph.Span detail;

        View(ViewPort viewPort, float now) {
            this.viewPort = viewPort;
            span = new FlameGraph.Span(viewPort == null ? "View" : viewPort.getName(), now, 0);
        }

        FlameGraph.Span innermost() {
            return detail != null ? detail : step != null ? step : span;
        }

        void close(float now) {
            end(detail, now);
            end(step, now);
            end(span, now);
        }
    }

    private FrameTimes(Application app) {
        this.app = app;
        before = app.getAppProfiler();
        countedBefore = statistics() != null && statistics().isEnabled();
    }

    private Statistics statistics() {
        return app.getRenderer() == null ? null : app.getRenderer().getStatistics();
    }

    /**
     * Starts to measure an application, or joins those who do already.
     *
     * @param app the application
     * @param listener gets the nanoseconds of each part after every frame
     * @return what to give to {@link #stop}
     */
    static FrameTimes start(Application app, Consumer<long[]> listener) {
        FrameTimes times = of(app);
        times.listeners.add(listener);
        return times;
    }

    /** Like start(), but the listener gets each step of a frame. */
    static FrameTimes startSpans(Application app, Consumer<FlameGraph.Span> listener) {
        FrameTimes times = of(app);
        times.spanListeners.add(listener);
        return times;
    }

    private static FrameTimes of(Application app) {
        FrameTimes times;
        if (app.getAppProfiler() instanceof FrameTimes) {
            times = (FrameTimes) app.getAppProfiler();
        } else {
            times = new FrameTimes(app);
            app.setAppProfiler(times);
        }
        if (times.statistics() != null) {
            times.statistics().setEnabled(true);
        }
        return times;
    }

    /**
     * Stops calling a listener, and stops to measure after the last one.
     *
     * @param listener the listener
     */
    void stop(Consumer<?> listener) {
        listeners.remove(listener);
        spanListeners.remove(listener);
        if (spanListeners.isEmpty()) {
            root = null;
            step = null;
            views.clear();
        }
        if (listeners.isEmpty()) {
            // Nothing is measured until the next one starts.
            last = 0;
        }
        if (!listeners.isEmpty() || !spanListeners.isEmpty()) {
            return;
        }
        // Another profiler that was set since then stays, and can still call this one.
        if (app.getAppProfiler() == this) {
            app.setAppProfiler(before);
        }
        if (statistics() != null) {
            statistics().setEnabled(countedBefore);
        }
    }

    @Override
    public void appStep(AppStep step) {
        if (before != null) {
            before.appStep(step);
        }
        if (!spanListeners.isEmpty()) {
            recordStep(step);
        }
        if (listeners.isEmpty()) {
            return;
        }
        long now = System.nanoTime();
        if (last == 0) {
            // The first frame is only measured if it is a whole one.
            if (step == AppStep.BeginFrame) {
                Arrays.fill(nanos, 0);
                part = REST;
                last = now;
            }
            return;
        }
        nanos[part] += now - last;
        last = now;
        switch (step) {
            case BeginFrame:
                for (Consumer<long[]> listener : listeners) {
                    listener.accept(nanos);
                }
                Arrays.fill(nanos, 0);
                part = REST;
                break;
            case QueuedTasks:
            case ProcessInput:
            case ProcessAudio:
            case StateManagerUpdate:
                part = GAME;
                break;
            case SpatialUpdate:
                part = SCENE;
                break;
            case StateManagerRender:
            case RenderFrame:
            case RenderPreviewViewPorts:
            case RenderMainViewPorts:
            case RenderPostViewPorts:
                part = RENDERING;
                break;
            default:
                part = REST;
                break;
        }
    }

    private float now() {
        return (System.nanoTime() - frameStart) / 1e6f;
    }

    private static void end(FlameGraph.Span span, float now) {
        if (span != null) {
            span.setDuration(now - span.getStart());
        }
    }

    private void recordStep(AppStep next) {
        float now = root == null ? 0 : now();
        while (!views.isEmpty()) {
            views.pop().close(now);
        }
        end(step, now);
        step = null;
        if (next == AppStep.BeginFrame) {
            if (root != null) {
                end(root, now);
                for (Consumer<FlameGraph.Span> listener : spanListeners) {
                    listener.accept(root);
                }
            }
            frameStart = System.nanoTime();
            root = new FlameGraph.Span("Frame", 0, 0);
        } else if (root != null) {
            step = new FlameGraph.Span(next == AppStep.EndFrame ? "Show and wait" : words(next.name()), now, 0);
            root.add(step);
        }
    }

    private void recordView(VpStep next, ViewPort vp, Bucket bucket) {
        float now = now();
        if (views.stream().anyMatch(view -> view.viewPort == vp)) {
            while (views.peek().viewPort != vp) {
                views.pop().close(now);
            }
        } else if (next != VpStep.EndRender) {
            View view = new View(vp, now);
            (views.isEmpty() ? step : views.peek().innermost()).add(view.span);
            views.push(view);
        } else {
            return;
        }
        View view = views.peek();
        if (next == VpStep.EndRender) {
            views.pop().close(now);
        } else if (next != VpStep.BeginRender) {
            end(view.detail, now);
            end(view.step, now);
            view.detail = null;
            view.step = new FlameGraph.Span(next == VpStep.RenderBucket ? bucket + " bucket" : words(next.name()),
                    now, 0);
            view.span.add(view.step);
        }
    }

    private void recordDetail(String... names) {
        View view = views.peek();
        if (view != null && view.step != null && names.length > 0) {
            float now = now();
            end(view.detail, now);
            if (names[names.length - 1].isEmpty()) {
                // Classes without a name.
                return;
            }
            // A filter comes with the name of its processor in front.
            view.detail = new FlameGraph.Span(String.join(", ", names.length > 1
                    ? Arrays.copyOfRange(names, 1, names.length) : names), now, 0);
            view.step.add(view.detail);
        }
    }

    /** Turns "RenderFrame" into "Render frame". */
    private static String words(String name) {
        return name.charAt(0) + name.substring(1).replaceAll("([A-Z])", " $1").toLowerCase(Locale.ROOT);
    }

    @Override
    public void appSubStep(String... additionalInfo) {
        if (before != null) {
            before.appSubStep(additionalInfo);
        }
    }

    @Override
    public void vpStep(VpStep step, ViewPort vp, Bucket bucket) {
        if (before != null) {
            before.vpStep(step, vp, bucket);
        }
        if (root != null && this.step != null) {
            recordView(step, vp, bucket);
        }
    }

    @Override
    public void spStep(SpStep step, String... additionalInfo) {
        if (before != null) {
            before.spStep(step, additionalInfo);
        }
        if (root != null) {
            recordDetail(additionalInfo);
        }
    }
}
