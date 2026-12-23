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
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.Switch;
import java.util.function.Consumer;

/**
 * Shows the steps of a frame of an application with their times: the current
 * one, or the slowest one since the user pressed "Start again". The times are
 * those of the processor; those of the graphics card are not measured. Style
 * sheets call it "profile".
 */
public class ProfilePanel extends UiElement implements UiRoot.Updating {

    private static final float REFRESH = 0.25f;

    private final Application app;
    private final FlameGraph graph = new FlameGraph();
    private final Label time = new Label("");
    private final Switch slowest = new Switch("Keep the slowest", false);
    private final Consumer<FlameGraph.Span> recorder = this::record;
    private FrameTimes times;
    private FlameGraph.Span kept;
    private FlameGraph.Span shown;
    private float sinceRefresh;
    private int skip;

    /**
     * Creates a panel.
     *
     * @param app the application to watch
     */
    public ProfilePanel(Application app) {
        super("profile");
        this.app = app;
        Button again = new Button("Start again");
        again.addClass("small").onClick(e -> kept = null);
        add(new UiElement("profile-tools").add(time.css("flex: 1"), slowest, again), graph.css("flex: 1"));
    }

    private void record(FlameGraph.Span frame) {
        if (skip > 0) {
            // The first frame was not measured from its beginning.
            skip--;
        } else if (!slowest.getValue() || kept == null || frame.getDuration() > kept.getDuration()) {
            kept = frame;
        }
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        skip = 1;
        times = FrameTimes.startSpans(app, recorder);
        getRoot().addUpdating(this);
    }

    @Override
    protected void onDetached() {
        times.stop(recorder);
        times = null;
        super.onDetached();
    }

    @Override
    public void update(float tpf) {
        sinceRefresh += tpf;
        if (sinceRefresh >= REFRESH && kept != null && kept != shown) {
            sinceRefresh = 0;
            shown = kept;
            graph.setRoot(kept);
            time.setText(Axis.single(kept.getDuration(), 3) + " ms");
        }
    }
}
