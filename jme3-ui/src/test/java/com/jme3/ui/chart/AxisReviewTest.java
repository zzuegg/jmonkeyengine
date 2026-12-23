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

import static org.junit.jupiter.api.Assertions.*;

import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

/** Every test asserts the right behavior. */
public class AxisReviewTest {
    private TestPanel panel;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 800, 600);
    }

    private <T extends UiElement> T show(T chart, int height) {
        chart.css("size: 600px " + height + "px");
        panel.getRoot().add(chart);
        panel.update(3);
        return chart;
    }

    private static Series line(String name, float... values) {
        return new Series(name, Series.Kind.LINE).setValues(values);
    }

    private static String about(Axis a) {
        return a.getMin() + ".." + a.getMax() + " " + Arrays.toString(a.ticks());
    }

    private static String mismatch(Axis a, Axis b) {
        float[] x = a.ticks(), y = b.ticks();
        if (x.length != y.length) return "count " + about(a) + " / " + about(b);
        for (int i = 0; i < x.length; i++) {
            if (Math.abs(a.toPart(x[i]) - b.toPart(y[i])) > 0.02f)
                return "place " + about(a) + " / " + about(b);
        }
        return null;
    }

    private void sweep(double relative) {
        Random r = new Random(5);
        int bad = 0;
        String first = null;
        for (int k = 0; k < 4000; k++) {
            Axis[] axes = {new Axis(), new Axis()};
            float[][] ranges = new float[2][];
            for (int i = 0; i < 2; i++) {
                float size = (float) Math.pow(10, r.nextInt(9) - 3);
                float low = (1 + r.nextFloat() * 8) * size * (r.nextBoolean() ? 1 : -1);
                ranges[i] =
                        new float[] {
                            low, low + (float) (Math.abs(low) * relative * (1 + 4 * r.nextFloat()))
                        };
                axes[i].fit(ranges[i][0], ranges[i][1], 2 + r.nextInt(8), true);
            }
            Axis.align(axes[0], ranges[0], axes[1], ranges[1], 9);
            String m = mismatch(axes[0], axes[1]);
            for (int i = 0; i < 2 && m == null; i++) {
                float slack = (axes[i].getMax() - axes[i].getMin()) * 0.01f;
                if (axes[i].getMin() > ranges[i][0] + slack
                        || axes[i].getMax() < ranges[i][1] - slack) m = "cut";
            }
            if (m != null) {
                bad++;
                first =
                        first == null
                                ? Arrays.toString(ranges[0]) + Arrays.toString(ranges[1]) + " " + m
                                : first;
            }
        }
        assertEquals(0, bad, first);
    }

    @Test
    public void controlrange1e1() {
        sweep(1e-1);
    }

    @Test
    public void controlrange1e2() {
        sweep(1e-2);
    }

    @Test
    public void controlrange1e3() {
        sweep(1e-3);
    }

    @Test
    public void range1e4() {
        sweep(1e-4);
    }

    @Test
    public void range1e5() {
        sweep(1e-5);
    }

    @Test
    public void controlhugeAndTinyEnd() {
        assertTimeoutPreemptively(
                java.time.Duration.ofSeconds(5),
                () -> {
                    float[] v = {0, 1e-30f, 1e-20f, 1e-5f, 1, 7e9f, 1e20f, 1e37f};
                    StringBuilder sb = new StringBuilder();
                    for (float a : v)
                        for (float b : v)
                            for (float c : v)
                                for (float d : v) {
                                    for (int s = 0; s < 4; s++) {
                                        float x = (s & 1) == 0 ? a : -a, z = (s & 2) == 0 ? c : -c;
                                        float[] p = {Math.min(x, b), Math.max(x, b)},
                                                q = {Math.min(z, d), Math.max(z, d)};
                                        Axis m = new Axis(), n = new Axis();
                                        m.fit(p[0], p[1], 5, true);
                                        n.fit(q[0], q[1], 5, true);
                                        boolean ok = ok(m) && ok(n);
                                        Axis.align(m, p, n, q, 5);
                                        if (ok && !(ok(m) && ok(n)) && sb.length() < 600) {
                                            sb.append(
                                                    Arrays.toString(p)
                                                            + Arrays.toString(q)
                                                            + about(m)
                                                            + "/"
                                                            + about(n)
                                                            + "\n");
                                        }
                                    }
                                }
                    assertEquals("", sb.toString());
                });
    }

    private static boolean ok(Axis a) {
        return Float.isFinite(a.getMin()) && Float.isFinite(a.getMax()) && a.getMax() > a.getMin();
    }

    @Test
    public void emptyLeftSeriesKeepsTheLinesRight() {
        Chart c = show(new Chart().add(line("Live")).addRight(line("Heat", 910, 1450, 1203)), 400);
        assertNull(mismatch(c.getYAxis(), c.getRightAxis()));
    }

    @Test
    public void controlemptyRight() {
        Chart c = show(new Chart().add(line("Heat", 0, 87)).addRight(line("Live")), 400);
        assertNull(mismatch(c.getYAxis(), c.getRightAxis()));
    }

    @Test
    public void addedTwiceThenRemoved() {
        Series a = line("a", 1, 2), b = line("b", 2, 3);
        Chart c = show(new Chart().add(a).add(b).add(a), 400);
        c.remove(a);
        panel.update(2);
        assertEquals(List.of(b), c.getSeries());
    }

    @Test
    public void movedToTheRight() {
        Series a = line("a", 1, 2), b = line("b", 2000, 3000);
        Chart c = show(new Chart().add(a).add(b), 400);
        c.addRight(b);
        panel.update(2);
        c.remove(b);
        panel.update(2);
    }

    private String clickWhileAdding(UiElement chart, Runnable change, Series s) {
        UiElement item = panel.find("legend-item", 0);
        float x = panel.left(item) + 5, y = 600 - panel.top(item) - 5;
        panel.getInput().pointerMoved(x, y);
        panel.update();
        panel.getInput().pointerButton(0, true, x, y);
        panel.update();
        change.run();
        panel.update(2);
        panel.getInput().pointerButton(0, false, x, y);
        panel.update(2);
        return "" + s.isShown();
    }

    @Test
    public void controlclickOnLegendWhileSeriesIsAdded() {
        Series a = line("a", 1, 2);
        Chart c = show(new Chart().add(a).add(line("b", 2, 3)), 400);
        assertEquals("false", clickWhileAdding(c, () -> c.add(line("c", 1)), a));
    }

    @Test
    public void numbersDoNotOverlap() {
        Chart c =
                show(new Chart().add(line("a", -1635, -521)).addRight(line("b", 3548, 22756)), 80);
        float space = panel.find("chart-plot", 0).getHeight() / (c.getYAxis().ticks().length - 1);
        c.getRightAxis().setRange(0, 1);
        panel.update(2);
        float alone = panel.find("chart-plot", 0).getHeight() / (c.getYAxis().ticks().length - 1);
        assertTrue(
                space >= 13,
                "pixels between two numbers: " + space + ", without aligning: " + alone);
    }

    @Test
    public void dataWithoutZeroUsesThePlot() {
        Chart c =
                show(new Chart().add(line("Signal", -95, -5)).addRight(line("Speed", 5, 95)), 400);
        assertTrue(
                c.getYAxis().getMax() < 50 && c.getRightAxis().getMin() > -50, about(c.getYAxis()));
    }

    @Test
    public void controllegendWithOneRowHasRightSeriesAtTheRight() {
        show(new Chart().add(line("a", 1)).addRight(line("b", 1)), 300);
        UiElement i = panel.find("legend-item", 1);
        assertEquals(600, panel.left(i) + i.getWidth(), 1);
    }

    @Test
    public void controlwrappedLegendKeepsTheSide() {
        Chart c = new Chart();
        for (int i = 0; i < 5; i++) c.add(line("A rather long name " + i, 1));
        c.addRight(line("Temperature", 1));
        show(c, 300);
        UiElement i = panel.find("legend-item", 5);
        assertEquals(600, panel.left(i) + i.getWidth(), 1);
    }

    @Test
    public void onlyRightSeriesHiddenKeepsItsSide() {
        Series b = line("b", 910, 1450);
        Chart c = show(new Chart().addRight(b), 300);
        UiElement plot = panel.find("chart-plot", 0);
        float x = plot.getX();
        b.setShown(false);
        panel.update(2);
        assertEquals(x, plot.getX(), 0.5f);
    }

    private void off(UiElement chart, Series b, Runnable again) {
        panel.click(panel.find("legend-item", 1));
        panel.update(2);
        assertFalse(b.isShown());
        assertTrue(panel.find("legend-item", 1).hasState("off"));
        again.run();
        panel.update(2);
        assertTrue(
                panel.find("legend-item", 1).hasState("off"),
                "hidden, but the legend shows it as visible");
    }

    @Test
    public void hiddenSeriesAddedAgain() {
        Series b = line("b", 2, 3);
        Chart c = show(new Chart().add(line("a", 1, 2)).addRight(b), 300);
        off(
                c,
                b,
                () -> {
                    c.remove(b);
                    c.addRight(b);
                });
    }

    @Test
    public void controlplainAxisKeepsItsLines() {
        Random r = new Random(5);
        int bad = 0;
        String first = "";
        for (int k = 0; k < 4000; k++) {
            float low = 1 + r.nextFloat() * 5000;
            Axis a = new Axis();
            a.fit(low, low * (1 + 2e-4f), 6, true);
            float[] t = a.ticks();
            float slack = (a.getMax() - a.getMin()) * 0.05f;
            if (t[0] > a.getMin() + slack || t[t.length - 1] < a.getMax() - slack) {
                first = bad++ == 0 ? low + " " + about(a) : first;
            }
        }
        assertEquals(0, bad, first);
    }
}
