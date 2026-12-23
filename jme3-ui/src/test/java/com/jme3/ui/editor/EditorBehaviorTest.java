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

import static org.junit.jupiter.api.Assertions.*;

import com.jme3.app.*;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.input.KeyInput;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.*;
import com.jme3.profile.*;
import com.jme3.renderer.*;
import com.jme3.scene.*;
import com.jme3.scene.shape.*;
import com.jme3.system.*;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.chart.*;
import com.jme3.ui.event.*;
import com.jme3.ui.widget.*;

import org.junit.jupiter.api.*;

import java.util.*;
import java.util.stream.*;

/**
 * Tests how charts and the parts of editors behave in unusual moments.
 */
public class EditorBehaviorTest {
    static final DesktopAssetManager ASSETS = new DesktopAssetManager(true);
    TestPanel p;
    static final int H = 600;

    @BeforeEach
    public void setUp() {
        p = new TestPanel(ASSETS, 800, H);
    }

    float cx(UiElement e) {
        return p.left(e) + e.getWidth() / 2;
    }

    float cy(UiElement e) {
        return p.top(e) + e.getHeight() / 2;
    }

    @Test
    public void nodeAddedAgainMovesOnce() {
        NodeGraph g = new NodeGraph();
        g.css("width: 700px; height: 500px");
        p.getRoot().add(g);
        NodeGraph.GraphNode n = new NodeGraph.GraphNode("n", 50, 50);
        g.add(n);
        p.update(2);
        g.remove(n);
        g.add(n);
        p.update(2);
        p.dragFrom(cx(n), p.top(n) + 8, 100, 0);
        assertEquals(150, n.getPlace().x, 3);
    }

    @Test
    public void closableTabsStayClosable() {
        DockPane d = new DockPane();
        d.css("width: 700px; height: 500px");
        p.getRoot().add(d);
        UiElement c = new UiElement();
        d.dock("A", c, DockPane.Side.CENTER, 1).closable();
        p.update();
        assertNotNull(p.find("tab-close", 0));
        d.restore(d.save(), t -> c);
        p.update();
        assertNotNull(p.find("tab-close", 0));
    }

    SceneView view() {
        SceneView v = new SceneView(new RenderManager(new NullRenderer()), new Node("s"), 1);
        v.css("width: 400px; height: 300px");
        return v;
    }

    @Test
    public void viewPortKeepsSettingsWhenTabChanges() {
        TabPane t = new TabPane();
        SceneView v = view();
        t.tab("3D", v).tab("Other", new UiElement());
        t.css("width: 500px; height: 400px");
        p.getRoot().add(t);
        p.update(2);
        v.getViewPort().setBackgroundColor(ColorRGBA.Red);
        t.choose(t.getTabs().get(1));
        p.update();
        t.choose(t.getTabs().get(0));
        p.update();
        assertEquals(ColorRGBA.Red, v.getViewPort().getBackgroundColor());
    }

    @Test
    public void cameraKeepsProjectionOnResize() {
        SceneView v = view();
        p.getRoot().add(v);
        p.update(2);
        v.getCamera().setParallelProjection(true);
        v.getCamera().setFrustumFar(50000);
        v.css("width: 420px");
        p.update(2);
        assertTrue(v.getCamera().isParallelProjection(), "parallel");
        assertEquals(50000, v.getCamera().getFrustumFar(), 1);
    }

    @Test
    public void focusOnFlatFloorShowsIt() {
        SceneView v = view();
        Geometry g = new Geometry("floor", new Quad(100, 100));
        g.rotate(-FastMath.HALF_PI, 0, 0);
        g.updateGeometricState();
        v.focusOn(g);
        float d = v.getCamera().getLocation().distance(g.getWorldBound().getCenter());
        assertTrue(d > 50, "distance " + d);
    }

    @Test
    public void hiddenViewIsNotRendered() {
        SceneView v = view();
        p.getRoot().add(v);
        p.update(2);
        v.setShown(false);
        p.update(2);
        assertTrue(v.getViewPort() == null || !v.getViewPort().isEnabled());
    }

    @Test
    public void lightPanelShowsOnlySettings() {
        PropertyPanel q = new PropertyPanel();
        q.bean(new SpotLight());
        p.getRoot().add(q);
        p.update();
        List<String> names = new ArrayList<>();
        names(q, names);
        q = new PropertyPanel();
        q.bean(new PointLight());
        names.clear();
        p.getRoot().add(q);
        names(q, names);
        assertFalse(names.contains("Last distance"));
    }

    void names(UiElement e, List<String> out) {
        if (e instanceof Label && e.hasStyleClass("name")) out.add(((Label) e).getText());
        for (UiElement c : e.getElements()) names(c, out);
    }

    @Test
    public void clearedMaterialParameterDoesNotCrash() {
        Material m = new Material(ASSETS, "Common/MatDefs/Light/Lighting.j3md");
        m.setFloat("Shininess", 4);
        p.getRoot().add(new PropertyPanel().material(m));
        p.update();
        m.clearParam("Shininess");
        p.update();
    }

    @Test
    public void keyboardTogglesAreSeparateSteps() {
        boolean[] v = {false};
        History h = new History();
        PropertyPanel q = new PropertyPanel().setHistory(h);
        q.flag("On", () -> v[0], x -> v[0] = x);
        p.getRoot().add(q);
        p.update();
        p.getInput().setFocus(p.find("checkbox", 0), true);
        p.key(KeyInput.KEY_SPACE);
        p.key(KeyInput.KEY_SPACE);
        assertFalse(v[0]);
        h.undo();
        assertTrue(v[0]);
    }

    @Test
    public void undoStepsDropOldPanels() throws Exception {
        float[] v = {1};
        History h = new History();
        PropertyPanel q = new PropertyPanel().setHistory(h);
        p.getRoot().add(q);
        java.lang.ref.WeakReference<Object> w = null;
        {
            NumberField f = q.number("x", () -> v[0], x -> v[0] = (float) x);
            p.update();
            p.getInput().setFocus(f, true);
            p.key(KeyInput.KEY_UP);
            w = new java.lang.ref.WeakReference<>(f);
            f = null;
        }
        q.clear();
        p.update(3);
        h.finish();
        for (int i = 0; i < 10 && w.get() != null; i++) {
            System.gc();
            Thread.sleep(20);
        }
        assertNull(w.get());
    }

    @Test
    public void performancePanelsCanOverlap() {
        LegacyApplication app =
                new LegacyApplication() {
                    Object x;
                    AppProfiler pr;

                    @Override
                    public void setAppProfiler(AppProfiler q) {
                        pr = q;
                    }

                    @Override
                    public AppProfiler getAppProfiler() {
                        return pr;
                    }
                };
        PerformancePanel a = new PerformancePanel(app), b = new PerformancePanel(app);
        p.getRoot().add(a);
        p.getRoot().add(b);
        a.removeFromParent();
        b.removeFromParent();
        assertNull(app.getAppProfiler(), "a removed panel still measures");
    }

    @Test
    public void performancePanelShownAgain() {
        LegacyApplication app =
                new LegacyApplication() {
                    AppProfiler pr;

                    @Override
                    public void setAppProfiler(AppProfiler q) {
                        pr = q;
                    }

                    @Override
                    public AppProfiler getAppProfiler() {
                        return pr;
                    }
                };
        PerformancePanel a = new PerformancePanel(app), b = new PerformancePanel(app);
        p.getRoot().add(a);
        p.getRoot().add(b);
        a.removeFromParent();
        b.removeFromParent();
        p.getRoot().add(a);
        app.getAppProfiler().appStep(AppStep.BeginFrame);
    }

    @Test
    public void chartZoomHasLimits() {
        Series s = new Series("a", Series.Kind.LINE).setValues(1, 2, 3, 4, 5, 6, 7, 8);
        Chart c = new Chart().add(s).setZoomable(true);
        c.css("width: 400px; height: 200px");
        p.getRoot().add(c);
        p.update(2);
        p.getInput().pointerMoved(cx(c) + 30, H - cy(c));
        p.update();
        float last = Float.POSITIVE_INFINITY;
        for (int i = 0; i < 200; i++) {
            p.getInput().scrolled(0, 1);
            p.update();
            float r = c.getXAxis().getMax() - c.getXAxis().getMin();
            assertTrue(
                    r <= last * 1.01f && r > 0,
                    "step " + i + ": range went from " + last + " to " + r);
            last = r;
        }
    }

    @Test
    public void chartZoomOutHasLimits() {
        Series s = new Series("a", Series.Kind.LINE).setValues(1, 2, 3, 4, 5, 6, 7, 8);
        Chart c = new Chart().add(s).setZoomable(true);
        c.css("width: 400px; height: 200px");
        p.getRoot().add(c);
        p.update(2);
        p.getInput().pointerMoved(cx(c) + 30, H - cy(c));
        p.update();
        for (int i = 0; i < 700; i++) {
            p.getInput().scrolled(0, -1);
            p.update();
        }
        assertTrue(c.getXAxis().getMax() - c.getXAxis().getMin() < 1e6, "" + c.getXAxis().getMax());
    }

    @Test
    public void infiniteValueLeavesChartUsable() {
        Series s = new Series("a", Series.Kind.LINE).setValues(1, 2, Float.POSITIVE_INFINITY, 4);
        Chart c = new Chart().add(s);
        c.css("width: 400px; height: 200px");
        p.getRoot().add(c);
        p.update(2);
        assertTrue(
                Float.isFinite(c.getYAxis().getMin()) && Float.isFinite(c.getYAxis().getMax()),
                c.getYAxis().getMin() + ".." + c.getYAxis().getMax());
    }
}
