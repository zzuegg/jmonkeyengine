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
package com.jme3.ui.widget;

import com.jme3.math.Vector2f;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;

/**
 * Shows how much of something is done or left, such as loading or health.
 * Style sheets call it "progress" and the filled part "bar".
 */
public class ProgressBar extends UiElement implements UiRoot.Updating {

    private static final float BUSY_WIDTH = 0.3f;

    private final UiElement bar = new UiElement("bar");
    private float value;
    private float shown;
    private boolean busy;
    private float time;

    /**
     * Creates a progress bar.
     *
     * @param value how much of it is filled, from 0 to 1
     */
    public ProgressBar(float value) {
        super("progress");
        add(bar);
        this.value = clamp(value);
        shown = this.value;
    }

    private static float clamp(float v) {
        // Something like "health 0 of 0" is not a number.
        return Float.isNaN(v) ? 0 : Math.max(0, Math.min(1, v));
    }

    /**
     * Returns how much of the bar is filled.
     *
     * @return a number from 0 to 1
     */
    public float getValue() {
        return value;
    }

    /**
     * Changes how much of the bar is filled. The bar glides there.
     *
     * @param value a number from 0 to 1
     */
    public void setValue(float value) {
        this.value = clamp(value);
        startUpdating();
    }

    /**
     * Shows that something is going on without telling how far it is.
     *
     * @param busy true to let a short bar run through
     */
    public void setBusy(boolean busy) {
        this.busy = busy;
        time = 0;
        setState("busy", busy);
        startUpdating();
        requestLayout();
    }

    private void startUpdating() {
        if (getRoot() != null && (busy || shown != value)) {
            getRoot().addUpdating(this);
        }
    }

    @Override
    protected void onAttached() {
        startUpdating();
    }

    @Override
    public void update(float tpf) {
        if (busy) {
            time += tpf;
        } else {
            shown +=
                    (value - shown)
                            * (getRoot().getContext().isReducedMotion()
                                    ? 1
                                    : 1 - (float) Math.exp(-14 * tpf));
            if (Math.abs(value - shown) < 0.001f) {
                shown = value;
                getRoot().removeUpdating(this);
            }
        }
        requestLayout();
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        store.set(120, 8);
    }

    @Override
    protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
        if (busy) {
            float t = time * 0.7f % 1;
            float start = Math.max(0, t * (1 + BUSY_WIDTH) - BUSY_WIDTH);
            float end = Math.min(1, t * (1 + BUSY_WIDTH));
            bar.arrange(left + start * contentWidth, top, (end - start) * contentWidth, contentHeight);
        } else {
            bar.arrange(left, top, shown * contentWidth, contentHeight);
        }
    }
}
