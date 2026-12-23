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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.LegacyApplication;
import com.jme3.app.SimpleApplication;
import com.jme3.profile.AppStep;
import com.jme3.profile.SpStep;
import com.jme3.profile.VpStep;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Checks the numbers behind the charts.
 */
public class ChartTest {

    private TestPanel panel;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 800, 600);
    }

    private Chart show(Chart chart) {
        chart.css("size: 600px 400px");
        panel.getRoot().add(chart);
        panel.update(3);
        return chart;
    }

    private String tip() {
        StringBuilder sb = new StringBuilder();
        panel.find("chart-tip", 0).depthFirstTraversal(s -> {
            if (s instanceof Label) {
                sb.append(((Label) s).getText()).append("|");
            }
        });
        return sb.toString();
    }

    @Test
    public void logarithmicAxis() {
        Chart chart = new Chart().add(new Series("a", Series.Kind.LINE).setPoints(new float[]{1, 2, 3, 4},
                new float[]{0, 3, 40, 20000}));
        chart.getYAxis().setLogarithmic(true);
        show(chart);
        Axis y = chart.getYAxis();
        assertEquals(1, y.getMin(), 1e-4f);
        assertEquals(100000, y.getMax(), 1);
        assertEquals(0.2f, y.toPart(10), 1e-4f);
        assertEquals(1000, y.fromPart(0.6f), 0.1f);
        float[] ticks = y.ticks();
        assertEquals(1, ticks[0], 1e-4f);
        for (int i = 1; i < ticks.length; i++) {
            assertEquals(10, ticks[i] / ticks[i - 1], 0.01f);
        }
        // There is no place for 0, so it is below everything.
        assertTrue(y.toPart(0) < 0);
    }

    private static Series line(String name, float... values) {
        return new Series(name, Series.Kind.LINE).setValues(values);
    }

    private static void assertSameLines(Chart chart) {
        float[] left = chart.getYAxis().ticks();
        float[] right = chart.getRightAxis().ticks();
        assertEquals(left.length, right.length);
        for (int i = 0; i < left.length; i++) {
            assertEquals(chart.getYAxis().toPart(left[i]), chart.getRightAxis().toPart(right[i]), 1e-3f);
        }
    }

    @Test
    public void rightAxisSharesTheLines() {
        Series speed = line("Speed", 13, 40, 87);
        Series heat = line("Heat", 910, 1450, 1203);
        Chart chart = show(new Chart().add(speed).addRight(heat));
        chart.getRightAxis().setUnit(" °C");
        panel.update(2);
        assertSameLines(chart);
        assertTrue(chart.getRightAxis().getMin() <= 910 && chart.getRightAxis().getMax() >= 1450);
        assertTrue(chart.getRightAxis().getMax() < 2200, "" + chart.getRightAxis().getMax());
        assertTrue(chart.getYAxis().getMax() < 200);
        UiElement plot = panel.find("chart-plot", 0);
        float right = plot.getX() + plot.getWidth();
        assertTrue(right < 570, "there is room for the numbers");
        panel.getInput().pointerMoved(panel.left(plot) + plot.getWidth() / 2, 600 - panel.top(plot) - 50);
        panel.update();
        assertTrue(tip().contains("Heat|1,450 °C"), tip());
        // Without its series, the axis and its room go.
        heat.setShown(false);
        panel.update(2);
        assertEquals(600, plot.getX() + plot.getWidth(), 0.5f);
        heat.setShown(true);
        speed.setShown(false);
        panel.update(2);
        assertEquals(0, plot.getX(), 0.5f);
        chart.remove(heat);
        panel.update(2);
        assertTrue(plot.getX() > 0);
        assertEquals(1, chart.getSeries().size());
    }

    @Test
    public void zeroIsAtTheSameHeight() {
        Chart chart = show(new Chart().add(new Series("Profit", Series.Kind.BAR).setValues(-30, 50, 20))
                .addRight(new Series("Staff", Series.Kind.AREA).setValues(3, 4, 9)));
        assertSameLines(chart);
        assertEquals(chart.getYAxis().toPart(0), chart.getRightAxis().toPart(0), 1e-4f);
        assertTrue(chart.getYAxis().getMin() <= -30 && chart.getRightAxis().getMax() >= 9);
    }

    @Test
    public void linesFitAnyValues() {
        Random random = new Random(11);
        for (int round = 0; round < 3000; round++) {
            Axis[] axes = {new Axis(), new Axis()};
            float[][] ranges = new float[2][];
            for (int i = 0; i < 2; i++) {
                float size = (float) Math.pow(10, random.nextInt(9) - 3);
                float low = (random.nextInt(4) == 0 ? 0 : random.nextFloat() * 4 - 2) * size;
                ranges[i] = new float[]{low, low + random.nextFloat() * size};
                axes[i].fit(ranges[i][0], ranges[i][1], 2 + random.nextInt(8), true);
            }
            Axis.align(axes[0], ranges[0], axes[1], ranges[1], 6);
            float[] a = axes[0].ticks();
            float[] b = axes[1].ticks();
            String text = Arrays.toString(ranges[0]) + Arrays.toString(ranges[1]);
            assertEquals(a.length, b.length, text);
            assertTrue(a.length >= 2 && a.length < 25, text + a.length);
            for (int i = 0; i < 2; i++) {
                float slack = (axes[i].getMax() - axes[i].getMin()) * 1e-3f;
                assertTrue(axes[i].getMin() <= ranges[i][0] + slack && axes[i].getMax() >= ranges[i][1] - slack, text);
            }
            for (int i = 0; i < a.length; i++) {
                assertEquals(axes[0].toPart(a[i]), axes[1].toPart(b[i]), 1e-2f, text);
            }
        }
    }

    @Test
    public void rightAxisCanBeOfAnotherKind() {
        Chart chart = new Chart().add(line("Cost", 1, 2, 3)).addRight(line("Triangles", 10, 0, 1e6f))
                .addRightReference(5e6f, "Limit");
        chart.getRightAxis().setLogarithmic(true);
        show(chart);
        assertEquals(10, chart.getRightAxis().getMin(), 0.01f);
        assertEquals(1e7f, chart.getRightAxis().getMax(), 10);
        assertEquals(3, chart.getYAxis().getMax(), 0.5f);
        chart.getRightAxis().setLogarithmic(false).setRange(0, 7);
        panel.update(2);
        assertEquals(7, chart.getRightAxis().getMax());
    }

    @Test
    public void shortLogarithmicAxisHasLinesBetween() {
        Axis axis = new Axis().setLogarithmic(true);
        axis.fit(3, 60, 5, true);
        assertArrayEquals(new float[]{1, 2, 5, 10, 20, 50, 100}, axis.ticks(), 1e-3f);
        axis.fit(-5, -1, 5, true);
        assertTrue(axis.getMin() > 0 && axis.getMax() > axis.getMin());
    }

    @Test
    public void numbersOfAnySize() {
        assertEquals("0", Axis.single(0, 3));
        assertEquals("0.00123", Axis.single(0.00123f, 3));
        assertEquals("12.3", Axis.single(12.34f, 3));
        assertEquals("1,234", Axis.single(1234, 3));
        assertEquals("25K", Axis.single(25000, 2));
        assertEquals("1.50M", Axis.single(1.5e6f, 3));
        assertEquals("1K", Axis.single(1000, 1).replace(",000", "K"));
    }

    @Test
    public void zoomingALogarithmicAxis() {
        Chart chart = new Chart().add(new Series("a", Series.Kind.LINE).setPoints(new float[]{1, 100, 10000},
                new float[]{1, 2, 3})).setZoomable(true);
        chart.getXAxis().setLogarithmic(true);
        show(chart);
        assertEquals(1, chart.getXAxis().getMin(), 1e-3f);
        panel.getInput().pointerMoved(panel.left(chart) + 300, 600 - panel.top(chart) - 150);
        panel.getInput().scrolled(0, 3);
        panel.update(2);
        assertTrue(chart.getXAxis().getMin() > 1.5f, "min " + chart.getXAxis().getMin());
        assertTrue(chart.getXAxis().getMax() < 8000, "max " + chart.getXAxis().getMax());
    }

    @Test
    public void histogram() {
        Series s = Series.histogram("h", new float[]{0, 0.5f, 1, 2, 3.9f, 4, Float.NaN}, 4);
        assertEquals(4, s.size());
        float[] counts = new float[4];
        float[] middles = new float[4];
        for (int i = 0; i < 4; i++) {
            counts[i] = s.getY(i);
            middles[i] = s.getX(i);
        }
        assertArrayEquals(new float[]{2, 1, 1, 2}, counts);
        assertArrayEquals(new float[]{0.5f, 1.5f, 2.5f, 3.5f}, middles);
        assertEquals(0, Series.histogram("h", new float[0], 4).size());
        assertEquals(3, Series.histogram("h", new float[]{5, 5, 5}, 4).getY(0));
        Chart chart = show(new Chart().add(s));
        assertEquals(0, chart.getXAxis().getMin(), 0.01f);
        assertEquals(4, chart.getXAxis().getMax(), 0.01f);
    }

    @Test
    public void tableOfValues() {
        Chart chart = new Chart()
                .add(new Series("Plain", Series.Kind.LINE).setPoints(new float[]{1, 2}, new float[]{10, 20}))
                .add(new Series("With \"quotes\", and more", Series.Kind.LINE).setPoints(new float[]{2, 3},
                        new float[]{5, 6}));
        assertEquals("x,\"Plain\",\"With \"\"quotes\"\", and more\"\n1.0,10.0,\n2.0,20.0,5.0\n3.0,,6.0\n",
                chart.toCsv());
    }

    @Test
    public void removedSeriesLeavesTheColorsAlone() {
        Series a = new Series("a", Series.Kind.LINE).setValues(1, 2);
        Series b = new Series("b", Series.Kind.LINE).setValues(3, 4);
        Chart chart = show(new Chart().add(a).add(b));
        chart.remove(a);
        panel.update(2);
        assertEquals(List.of(b), chart.getSeries());
        assertEquals(chart.getStyle(com.jme3.ui.style.Styles.SERIES_COLORS).get(1), chart.colorOf(b));
        chart.remove(a);
        assertEquals(1, chart.getSeries().size());
    }

    @Test
    public void heatMapTellsItsNumbers() {
        HeatMap map = new HeatMap(List.of("x", "y"), List.of("", "")).setValues(new float[][]{{1, 2}, {3, Float.NaN}});
        map.css("size: 400px 220px");
        map.setUnit(" ms");
        panel.getRoot().add(map);
        panel.update(3);
        panel.getInput().pointerMoved(panel.left(map) + 300, 600 - panel.top(map) - 40);
        panel.update(2);
        assertEquals("y|2.000 ms|", tip());
        panel.getInput().pointerMoved(panel.left(map) + 300, 600 - panel.top(map) - 150);
        panel.update(2);
        assertTrue(!panel.find("heat-map", 0).getElements().get(0).isShown());
    }

    @Test
    public void doubleClickShowsOnePartOfAFrame() {
        FlameGraph.Span inner = new FlameGraph.Span("Inner", 6, 2);
        FlameGraph.Span outer = new FlameGraph.Span("Outer", 5, 5).add(inner);
        FlameGraph graph = new FlameGraph().setRoot(new FlameGraph.Span("Frame", 0, 10).add(outer));
        graph.css("size: 500px 200px");
        panel.getRoot().add(graph);
        panel.update(3);
        float x = panel.left(graph) + 350;
        float y = 600 - panel.top(graph) - 55;
        panel.getInput().pointerMoved(x, y);
        panel.update();
        assertEquals("Inner|2.00 ms, 20%|", tip());
        for (int i = 0; i < 2; i++) {
            panel.getInput().pointerButton(0, true, x, y);
            panel.getInput().pointerButton(0, false, x, y);
        }
        // Now it fills the whole width.
        panel.getInput().pointerMoved(panel.left(graph) + 5, y);
        panel.update();
        assertEquals("Inner|2.00 ms, 20%|", tip());
        graph.showAll();
        panel.getInput().pointerMoved(panel.left(graph) + 6, y);
        panel.update();
        UiElement tip = panel.find("chart-tip", 0);
        assertTrue(tip == null || !tip.isShown());
    }

    @Test
    public void recordedFrame() {
        LegacyApplication app = new SimpleApplication() {
            @Override
            public void simpleInitApp() {
            }
        };
        List<FlameGraph.Span> frames = new ArrayList<>();
        java.util.function.Consumer<FlameGraph.Span> listener = frames::add;
        FrameTimes times = FrameTimes.startSpans(app, listener);
        ViewPort main = new ViewPort("Main", new Camera(1, 1));
        ViewPort shadow = new ViewPort("Shadow", new Camera(1, 1));
        times.appStep(AppStep.BeginFrame);
        times.appStep(AppStep.RenderMainViewPorts);
        times.vpStep(VpStep.PreFrame, main, null);
        times.spStep(SpStep.ProcPreFrame, "ShadowRenderer");
        times.vpStep(VpStep.RenderScene, shadow, null);
        times.vpStep(VpStep.EndRender, shadow, null);
        times.vpStep(VpStep.RenderScene, main, null);
        times.vpStep(VpStep.EndRender, main, null);
        times.appStep(AppStep.EndFrame);
        times.appStep(AppStep.BeginFrame);
        assertEquals(1, frames.size());
        assertEquals("Frame(Render main view ports(Main(Pre frame(ShadowRenderer(Shadow(Render scene())))"
                + "Render scene()))Show and wait())", text(frames.get(0)));
        times.stop(listener);
        assertNull(app.getAppProfiler());
        times.appStep(AppStep.BeginFrame);
        assertEquals(1, frames.size());
    }

    private static String text(FlameGraph.Span span) {
        StringBuilder sb = new StringBuilder(span.getName()).append('(');
        span.getChildren().forEach(child -> sb.append(text(child)));
        return sb.append(')').toString();
    }
}
