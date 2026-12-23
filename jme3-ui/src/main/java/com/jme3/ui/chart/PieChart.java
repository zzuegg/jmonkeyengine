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

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shows the parts of a whole as a ring, with their names and shares beside it.
 * Style sheets call it "pie-chart", and what is in it "pie" and
 * "legend-item". Two to six parts are easy to read; use bars for more.
 */
public class PieChart extends UiElement {

    private final List<Float> values = new ArrayList<>();
    private final List<UiElement> items = new ArrayList<>();
    private final List<Label> shares = new ArrayList<>();
    private final UiElement legend = new UiElement("pie-legend");
    private final Label middle = new Label("");
    private int hovered = -1;

    private final UiElement pie = new UiElement("pie") {
        @Override
        protected void paintContent(Painter painter) {
            paintPie(painter);
        }
    };

    /**
     * Creates a chart without parts.
     */
    public PieChart() {
        super("pie-chart");
        middle.addClass("title");
        pie.set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
        pie.add(middle);
        add(pie, legend);
        pie.on(EventType.POINTER_MOVE, e -> {
            Vector2f p = e.getPoint(pie);
            hover(p == null ? -1 : partAt(p.x - pie.getWidth() * 0.5f, p.y - pie.getHeight() * 0.5f));
        });
        pie.on(EventType.POINTER_LEAVE, e -> hover(-1));
    }

    /**
     * Adds a part.
     *
     * @param name its name
     * @param value its size, which must not be negative
     * @return this chart
     */
    public PieChart add(String name, float value) {
        int index = values.size();
        values.add(Math.max(0, value));
        UiElement swatch = new UiElement("swatch") {
            @Override
            protected void paintContent(Painter painter) {
                painter.roundRect(0, 0, getWidth(), getHeight(), 3, Paint.color(colorOf(index)));
            }
        };
        Label share = new Label("");
        share.addClass("value");
        UiElement item = new UiElement("legend-item").add(swatch, new Label(name).css("flex: 1"), share);
        item.on(EventType.POINTER_ENTER, e -> hover(index));
        item.on(EventType.POINTER_LEAVE, e -> hover(-1));
        items.add(item);
        shares.add(share);
        legend.add(item);
        updateShares();
        return this;
    }

    /**
     * Changes the size of a part.
     *
     * @param index the index of the part
     * @param value its size, which must not be negative
     */
    public void setValue(int index, float value) {
        values.set(index, Math.max(0, value));
        updateShares();
    }

    private float sum() {
        float sum = 0;
        for (float v : values) {
            sum += v;
        }
        return sum;
    }

    private String share(int index) {
        float sum = sum();
        return sum <= 0 ? "0%" : String.format(Locale.ROOT, "%.0f%%", values.get(index) / sum * 100);
    }

    private void updateShares() {
        for (int i = 0; i < values.size(); i++) {
            shares.get(i).setText(share(i));
        }
        middle.setText(hovered < 0 ? "" : share(hovered));
        pie.requestPaint();
    }

    private void hover(int index) {
        if (index != hovered) {
            hovered = index;
            for (int i = 0; i < items.size(); i++) {
                items.get(i).setState("hover", i == index);
            }
            updateShares();
        }
    }

    private ColorRGBA colorOf(int index) {
        List<ColorRGBA> colors = getStyle(Styles.SERIES_COLORS);
        return index < colors.size() ? colors.get(index) : new ColorRGBA(0.55f, 0.57f, 0.62f, 1);
    }

    private int partAt(float x, float y) {
        float radius = Math.min(pie.getWidth(), pie.getHeight()) * 0.5f;
        float distance = FastMath.sqrt(x * x + y * y);
        if (distance > radius || distance < radius * 0.55f) {
            return -1;
        }
        float angle = FastMath.atan2(x, -y) / FastMath.TWO_PI;
        float at = (angle < 0 ? angle + 1 : angle) * sum();
        for (int i = 0; i < values.size(); i++) {
            at -= values.get(i);
            if (at < 0) {
                return i;
            }
        }
        return -1;
    }

    private void paintPie(Painter p) {
        float sum = sum();
        float radius = Math.min(pie.getWidth(), pie.getHeight()) * 0.5f;
        float x = pie.getWidth() * 0.5f;
        float y = pie.getHeight() * 0.5f;
        float start = 0;
        // About two units at the middle of the ring.
        float gap = values.size() > 1 ? 2 / Math.max(1, radius * 0.81f) * FastMath.RAD_TO_DEG : 0;
        for (int i = 0; i < values.size() && sum > 0; i++) {
            float sweep = values.get(i) / sum * 360;
            ColorRGBA c = colorOf(i).clone();
            c.a *= hovered < 0 || hovered == i ? 1 : 0.4f;
            p.ring(x, y, radius * 0.62f, radius, start + gap * 0.5f, Math.max(0.3f, sweep - gap), false,
                    Paint.color(c));
            start += sweep;
        }
    }
}
