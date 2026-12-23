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
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Shows live how long frames take and what takes the time. Attach it to any
 * panel, on the screen or in the world. While it is shown it is the profiler of
 * the application, and passes everything on to the one that was set before.
 * Style sheets call it "performance".
 */
public class PerformancePanel extends UiElement implements UiRoot.Updating {

    private static final int GAME = 0;
    private static final int SCENE = 1;
    private static final int RENDERING = 2;
    private static final int REST = 3;
    private static final float REFRESH = 0.25f;

    private final Application app;
    private final int frames;
    private final Series[] parts;
    private final Chart chart = new Chart();
    private final Label fps = new Label("");
    private final Label low = new Label("");
    private final Label time = new Label("");
    private final Label objects = new Label("");
    private final Label triangles = new Label("");
    private final Label memory = new Label("");
    private final Meter meter = new Meter();
    private int frame;
    private float sinceRefresh = REFRESH;
    private AppProfiler before;
    private boolean countedBefore;

    /** Adds up the time of each part of a frame. */
    private final class Meter implements AppProfiler {
        private final long[] nanos = new long[4];
        private int part = REST;
        private long last;

        @Override
        public void appStep(AppStep step) {
            if (before != null) {
                before.appStep(step);
            }
            long now = System.nanoTime();
            if (last != 0) {
                nanos[part] += now - last;
            }
            last = now;
            switch (step) {
                case BeginFrame:
                    record(nanos);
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
        }

        @Override
        public void spStep(SpStep step, String... additionalInfo) {
            if (before != null) {
                before.spStep(step, additionalInfo);
            }
        }
    }

    /**
     * Creates a panel that shows the last 240 frames.
     *
     * @param app the application to watch
     */
    public PerformancePanel(Application app) {
        this(app, 240);
    }

    /**
     * Creates a panel.
     *
     * @param app the application to watch
     * @param frames the number of frames in the graph
     */
    public PerformancePanel(Application app, int frames) {
        super("performance");
        this.app = app;
        this.frames = frames;
        parts = new Series[]{part("Game"), part("Scene"), part("Rendering"), part("Waiting")};
        UiElement tiles = new UiElement("stat-tiles");
        tiles.add(tile("Frames per second", fps), tile("Slowest 1%", low), tile("Frame time", time),
                tile("Objects", objects), tile("Triangles", triangles), tile("Memory", memory));
        for (Series part : parts) {
            chart.add(part);
        }
        chart.setStacked(true).addReference(1000 / 60f, "60 per second");
        chart.getXAxis().setShown(false).setFormat(x -> "Frame " + (int) x);
        chart.getYAxis().setUnit(" ms");
        add(tiles, chart);
    }

    private Series part(String name) {
        return new Series(name, Series.Kind.AREA, frames);
    }

    private static UiElement tile(String name, Label value) {
        value.addClass("value");
        return new UiElement("stat-tile").add(new Label(name).addClass("dim"), value);
    }

    /**
     * Returns the graph, to change its range or lines.
     *
     * @return the chart (not null)
     */
    public Chart getChart() {
        return chart;
    }

    private void record(long[] nanos) {
        // The first frame is not complete.
        if (frame++ > 0) {
            for (int i = 0; i < parts.length; i++) {
                parts[i].add(frame, nanos[i] / 1e6f);
            }
            chart.getXAxis().setRange(frame - frames + 1, frame);
        }
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        before = app.getAppProfiler();
        meter.last = 0;
        app.setAppProfiler(meter);
        if (app.getRenderer() != null) {
            countedBefore = app.getRenderer().getStatistics().isEnabled();
            app.getRenderer().getStatistics().setEnabled(true);
        }
        getRoot().addUpdating(this);
    }

    @Override
    protected void onDetached() {
        // Another profiler that was set since then stays.
        if (app.getAppProfiler() == meter) {
            app.setAppProfiler(before);
        }
        before = null;
        if (app.getRenderer() != null) {
            app.getRenderer().getStatistics().setEnabled(countedBefore);
        }
        super.onDetached();
    }

    @Override
    public void update(float tpf) {
        sinceRefresh += tpf;
        int count = parts[0].size();
        if (sinceRefresh < REFRESH || count == 0) {
            return;
        }
        // Numbers that change in every frame can't be read.
        sinceRefresh = 0;
        List<Float> times = new ArrayList<>();
        float sum = 0;
        for (int i = 0; i < count; i++) {
            float total = 0;
            for (Series part : parts) {
                total += part.getY(i);
            }
            times.add(total);
            sum += total;
        }
        times.sort(null);
        float average = sum / count;
        int slowest = Math.max(1, count / 100);
        float slow = 0;
        for (int i = 0; i < slowest; i++) {
            slow += times.get(count - 1 - i) / slowest;
        }
        fps.setText(String.format(Locale.ROOT, "%.0f", 1000 / Math.max(average, 1e-3f)));
        low.setText(String.format(Locale.ROOT, "%.0f", 1000 / Math.max(slow, 1e-3f)));
        time.setText(String.format(Locale.ROOT, "%.1f ms", average));
        Statistics statistics = app.getRenderer() == null ? null : app.getRenderer().getStatistics();
        if (statistics != null) {
            int[] data = new int[statistics.getLabels().length];
            statistics.getData(data);
            triangles.setText(compact(data[1]));
            objects.setText(compact(data[3]));
        }
        Runtime runtime = Runtime.getRuntime();
        memory.setText((runtime.totalMemory() - runtime.freeMemory() >> 20) + " MB");
    }

    private static String compact(int n) {
        return n < 10_000 ? String.format(Locale.ROOT, "%,d", n) : n < 1_000_000
                ? String.format(Locale.ROOT, "%.1fK", n / 1e3) : String.format(Locale.ROOT, "%.1fM", n / 1e6);
    }
}
