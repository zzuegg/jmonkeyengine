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
package com.jme3.ui.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.input.KeyInput;
import com.jme3.math.ColorRGBA;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests curves, gradients, and the editors for them and for time.
 */
public class TimeTest {

    private final History history = new History();
    private TestPanel panel;

    /** Makes a panel. */
    @BeforeEach
    public void setUp() {
        panel = new TestPanel(new DesktopAssetManager(true), 800, 400);
    }

    @Test
    public void evaluatesCurves() {
        Curve curve = new Curve(0, 0, 1, 10, 2, 10);
        assertEquals(0, curve.evaluate(-5));
        assertEquals(10, curve.evaluate(9));
        assertEquals(10, curve.evaluate(1));
        for (float t = 0; t <= 2; t += 0.05f) {
            // Smooth keys do not overshoot.
            assertTrue(curve.evaluate(t) >= 0 && curve.evaluate(t) <= 10.0001f, "at " + t);
        }
        curve.getKeys().get(0).setShape(Curve.Shape.LINEAR);
        curve.getKeys().get(1).setShape(Curve.Shape.CONSTANT);
        List<Float> saved = curve.save();
        curve.move(curve.getKeys().get(0), 5, 1);
        assertEquals(5, curve.getKeys().get(2).time);
        assertEquals(10, curve.evaluate(1.9f));
        curve.load(saved);
        assertEquals(saved, curve.save());
    }

    @Test
    public void evaluatesGradients() {
        ColorRGBA half = new ColorRGBA(0.5f, 0.5f, 0.5f, 1);
        Gradient gradient = new Gradient(ColorRGBA.Black, ColorRGBA.White);
        assertEquals(half, gradient.evaluate(0.5f));
        assertEquals(ColorRGBA.White, gradient.evaluate(1));
        assertEquals(gradient, new Gradient(List.of(new Gradient.Stop(1, ColorRGBA.White),
                new Gradient.Stop(0, ColorRGBA.Black))));
        Gradient sharp = new Gradient(List.of(new Gradient.Stop(0.5f, ColorRGBA.Red),
                new Gradient.Stop(0.5f, ColorRGBA.Blue)));
        assertEquals(ColorRGBA.Red, sharp.evaluate(0.49f));
        assertEquals(ColorRGBA.Blue, sharp.evaluate(0.5f));
    }

    @Test
    public void editsGradients() {
        GradientEditor editor = new GradientEditor(new Gradient(ColorRGBA.Black, ColorRGBA.White));
        panel.getRoot().add(editor);
        panel.update(3);
        UiElement bar = panel.find("gradient-bar", 0);
        float left = panel.left(bar) + 7;
        float width = bar.getWidth() - 14;
        float y = panel.top(bar) + 35;
        panel.clickAt(left + width / 2, y, 0);
        assertEquals(3, editor.getValue().getStops().size());
        assertEquals(0.5f, editor.getValue().getStops().get(1).getPosition(), 0.01f);
        // Over another stop, and back.
        panel.dragFrom(left + width / 2, y, width / 4, 0);
        assertEquals(0.75f, editor.getValue().getStops().get(1).getPosition(), 0.01f);
        panel.dragFrom(left, y, width * 0.9f, 0);
        assertEquals(ColorRGBA.Black, editor.getValue().getStops().get(1).getColor());
        // Away from the bar.
        panel.dragFrom(left + width * 0.9f, y, 0, 100);
        assertEquals(2, editor.getValue().getStops().size());
        panel.key(KeyInput.KEY_DELETE);
        panel.key(KeyInput.KEY_DELETE);
        assertEquals(1, editor.getValue().getStops().size());
    }

    @Test
    public void editsCurves() {
        Curve curve = new Curve(0, 0, 1, 1, 2, 0);
        CurveEditor editor = new CurveEditor().add(curve, ColorRGBA.Red).setHistory(history).setSnap(0.1f, 0.1f);
        editor.css("size: 600px 300px");
        panel.getRoot().add(editor);
        panel.update(3);
        editor.show(0, 2, -1, 2);
        panel.update(1);
        float left = panel.left(editor);
        float top = panel.top(editor);
        // The middle key is at the center of time and at a third of the height.
        panel.dragFrom(left + 300, top + 100, 150, 100);
        assertEquals(1.5f, curve.getKeys().get(1).time, 1e-4f);
        assertEquals(0, curve.getKeys().get(1).value, 1e-4f);
        history.undo();
        assertEquals(List.of(1f, 1f), List.of(curve.getKeys().get(1).time, curve.getKeys().get(1).value));
        panel.dragFrom(left + 20, top + 20, 560, 250);
        assertEquals(1, editor.getSelection().size());
        panel.key(KeyInput.KEY_DELETE);
        assertEquals(2, curve.getKeys().size());
        history.undo();
        assertEquals(3, curve.getKeys().size());
    }

    private Timeline timeline(Timeline.Track... tracks) {
        Timeline line = new Timeline().setDuration(10).setFrameRate(10).setHistory(history);
        for (Timeline.Track track : tracks) {
            line.add(track);
        }
        line.css("size: 800px 300px");
        panel.getRoot().add(line);
        panel.update(3);
        return line;
    }

    /** Converts a time to a place on the screen: the view starts and ends a little outside of the time. */
    private float at(double time) {
        UiElement area = panel.find("track-area", 0);
        return (float) (panel.left(area) + (time + 0.2) / 10.4 * area.getWidth());
    }

    private float row(int index) {
        return panel.top(panel.find("track-area", 0)) + 26 + index * 28 + 14;
    }

    @Test
    public void changesClipsAndKeys() {
        Curve curve = new Curve(1, 0, 5, 1);
        Timeline.Clip clip = new Timeline.Clip("Walk", 2, 3);
        Timeline line = timeline(new Timeline.Track("Height", ColorRGBA.Red, curve),
                new Timeline.Track("Animation", ColorRGBA.Green, null).add(clip));
        List<String> calls = new ArrayList<>();
        line.onChange(() -> calls.add("changed"));

        panel.dragFrom(at(3.5), row(1), at(4.5) - at(3.5), 0);
        assertEquals(3, clip.getStart(), 1e-4f);
        assertFalse(calls.isEmpty());
        panel.dragFrom(at(6) - 2, row(1), at(8) - at(6), 0);
        assertEquals(5, clip.getLength(), 1e-4f);
        panel.dragFrom(at(3) + 2, row(1), at(1) - at(3), 0);
        assertEquals(List.of(1f, 7f), List.of(clip.getStart(), clip.getLength()));
        history.undo();
        history.undo();
        history.undo();
        assertEquals(List.of(2f, 3f), List.of(clip.getStart(), clip.getLength()));

        // A box around a key and the clip, which then move together.
        panel.dragFrom(at(0.5), row(0) - 13, at(3) - at(0.5), 40);
        assertEquals(2, line.getSelection().size());
        panel.dragFrom(at(1), row(0), at(2) - at(1), 0);
        assertEquals(2, curve.getKeys().get(0).time, 1e-4f);
        assertEquals(3, clip.getStart(), 1e-4f);
        panel.key(KeyInput.KEY_DELETE);
        assertEquals(1, curve.getKeys().size());
        assertEquals(0, line.getTracks().get(1).getClips().size());
        history.undo();
        assertEquals(1, line.getTracks().get(1).getClips().size());
        assertEquals(2, curve.getKeys().size());
    }

    @Test
    public void movesTime() {
        Curve curve = new Curve(0, 0, 10, 10);
        Timeline line = timeline(new Timeline.Track("Height", ColorRGBA.Red, curve));
        List<Float> times = new ArrayList<>();
        line.onTime(times::add);
        float top = panel.top(panel.find("track-area", 0)) + 8;
        panel.dragFrom(at(1), top, at(4.03) - at(1), 0);
        assertEquals(4, line.getTime(), 1e-4f);
        assertEquals(4, times.get(times.size() - 1), 1e-4f);
        float before = curve.evaluate(4);
        line.addKeys();
        assertEquals(3, curve.getKeys().size());
        assertEquals(before, curve.evaluate(4), 1e-4f);

        line.setTime(9.99f);
        line.setPlaying(true);
        line.setRepeating(true);
        panel.update(2);
        assertTrue(line.isPlaying() && line.getTime() < 1);
        line.setRepeating(false);
        line.setTime(9.99f);
        panel.update(2);
        assertFalse(line.isPlaying());
        assertEquals(10, line.getTime());
        panel.key(KeyInput.KEY_HOME);
        assertEquals(0, line.getTime());
    }
}
