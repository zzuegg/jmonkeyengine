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

import com.jme3.app.Application;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.RawInputListener;
import com.jme3.input.controls.*;
import com.jme3.input.dummy.*;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.math.*;
import com.jme3.profile.*;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.ui.*;
import com.jme3.ui.editor.*;
import com.jme3.ui.editor.NodeGraph.*;
import com.jme3.ui.event.*;
import com.jme3.ui.game.*;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.*;

import org.junit.jupiter.api.*;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;

/**
 * What a review of the parts for games, the node graph, charts and tables has found. It is in this
 * package because of FrameTimes.
 */
public class GameReviewTest {
    TestPanel panel;
    final History history = new History();

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(new DesktopAssetManager(true), 800, 600);
    }

    static Object get(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ex) {
                /* above */
            }
        }
        throw new NoSuchFieldException(name);
    }

    void press(float x, float y) {
        panel.getInput().pointerMoved(x, 600 - y);
        panel.getInput().pointerButton(0, true, x, 600 - y);
        panel.update();
    }

    void moveTo(float x, float y) {
        panel.getInput().pointerMoved(x, 600 - y);
        panel.update();
    }

    void release(float x, float y) {
        panel.getInput().pointerButton(0, false, x, 600 - y);
        panel.update();
    }

    void doubleClick(float x, float y) {
        panel.update(30);
        press(x, y);
        release(x, y);
        press(x, y);
        release(x, y);
        panel.update(2);
    }

    Table<String[]> table(String... names) {
        List<String[]> rows = new ArrayList<>();
        for (String n : names) rows.add(new String[] {n, "kind", "1"});
        Table<String[]> t = new Table<>();
        t.column("Name", 100, r -> r[0], (a, b) -> a[0].compareTo(b[0]))
                .editable((r, s) -> r[0] = s)
                .column("Kind", 300, r -> r[1], null)
                .column("Price", 100, r -> r[2], null)
                .editable((r, s) -> r[2] = s)
                .setRows(rows);
        t.css("width: 260px; height: 200px");
        panel.getRoot().add(t);
        panel.update(3);
        return t;
    }

    @Test
    public void doubleClickInTheFieldSelectsAWord() {
        Table<String[]> t = table("Axe", "Bow");
        String[] axe = t.getList().getItems().get(0);
        t.edit(axe, 0);
        panel.update(2);
        panel.type("Hammer");
        UiElement f = panel.find("text-field", 0);
        doubleClick(panel.left(f) + 20, panel.top(f) + f.getHeight() / 2);
        panel.key(KeyInput.KEY_ESCAPE);
        assertEquals("Axe", axe[0], "the double click has stored what was typed so far");
    }

    @Test
    public void tabShowsTheCellThatIsTypedIn() {
        Table<String[]> t = table("Axe", "Bow");
        t.edit(t.getList().getItems().get(0), 0);
        panel.update(2);
        panel.key(KeyInput.KEY_TAB);
        panel.update(60);
        UiElement f = panel.find("text-field", 0);
        assertNotNull(f);
        assertTrue(panel.left(f) < panel.left(t) + 260, "typing out of sight at " + panel.left(f));
    }

    @Test
    public void rowsChangeWhileTyping() {
        String[] names = new String[40];
        for (int i = 0; i < 40; i++) names[i] = "a" + (10 + i);
        Table<String[]> t = table(names);
        t.search("a");
        panel.update(2);
        List<? extends String[]> items = t.getList().getItems();
        int[] at = {items.size() - 1};
        t.edit(items.get(at[0]), 0);
        panel.update(2);
        panel.type("zzz");
        // New objects for the same rows, as after loading again.
        List<String[]> next = new ArrayList<>();
        for (String[] r : items) next.add(r.clone());
        assertDoesNotThrow(
                () -> {
                    t.setRows(next);
                    panel.update(3);
                });
    }

    /** Scrolls away from the first row while typing, and gives the first row that is wrong. */
    String scrolledAway(boolean search, boolean sort) {
        String[] names = new String[40];
        for (int i = 0; i < 40; i++) names[i] = "a" + (10 + i);
        Table<String[]> t = table(names);
        if (search) t.search("a");
        if (sort) t.sortBy(0, false);
        panel.update(2);
        String[] first = t.getList().getItems().get(0);
        t.edit(first, 0);
        panel.update(2);
        panel.type("zzz");
        t.getList().jumpTo(0, 1e6f);
        panel.update(1);
        assertEquals("zzz", first[0]);
        for (UiElement row : t.getList().getContent().getElements()) {
            String[] item = t.getList().getItemAt(row);
            if (!row.isShown() || item == null) continue;
            String text =
                    ((Label) row.getElements().get(0).getElements().get(0).getElements().get(0))
                            .getText();
            if (!text.equals(item[0])) return "shows " + text + " for " + item[0];
        }
        return "";
    }

    @Test
    public void scrollingAwayWhileTypingWithASearch() {
        assertEquals("", scrolledAway(true, false));
    }

    @Test
    public void scrollingAwayWhileTypingWithAnOrder() {
        assertEquals("", scrolledAway(false, true));
    }

    @Test
    public void editingAHiddenColumn() {
        Table<String[]> t = table("Axe", "Bow");
        t.setColumnShown(2, false);
        t.edit(t.getList().getItems().get(0), 2);
        panel.update(3);
        UiElement f = panel.find("text-field", 0);
        assertTrue(
                f == null || f.getParentElement().isShown(), "a field that nobody can see is open");
    }

    @Test
    public void keyHeldWhileTheFieldListens() {
        KeyInputEvent[] next = new KeyInputEvent[1];
        RawInputListener[] to = new RawInputListener[1];
        DummyKeyInput keys =
                new DummyKeyInput() {
                    @Override
                    public void setInputListener(RawInputListener l) {
                        super.setInputListener(l);
                        to[0] = l;
                    }

                    @Override
                    public void update() {
                        super.update();
                        if (next[0] != null) {
                            to[0].onKeyEvent(next[0]);
                            next[0] = null;
                        }
                    }
                };
        DummyMouseInput mouse = new DummyMouseInput();
        mouse.initialize();
        keys.initialize();
        InputManager m = new InputManager(mouse, keys, null, null);
        m.addMapping("Walk", new KeyTrigger(KeyInput.KEY_W));
        boolean[] walks = new boolean[1];
        m.addListener((ActionListener) (n, p, tpf) -> walks[0] = p, "Walk");
        KeyField f = new KeyField(m, new KeyTrigger(KeyInput.KEY_J));
        panel.getRoot().add(f);
        panel.update();
        next[0] = new KeyInputEvent(KeyInput.KEY_W, 'w', true, false);
        next[0].setTime(1);
        m.update(0.1f);
        assertTrue(walks[0], "walks before");
        f.listen();
        next[0] = new KeyInputEvent(KeyInput.KEY_W, 'w', false, false);
        next[0].setTime(2);
        m.update(0.1f);
        next[0] = new KeyInputEvent(KeyInput.KEY_K, 'k', true, false);
        next[0].setTime(3);
        m.update(0.1f);
        assertEquals("K", KeyField.nameOf(f.getValue()));
        assertFalse(walks[0], "still walks after W was let go");
    }

    @Test
    public void restoredTableIsNotSorted() {
        Table<String[]> t = table("Bow", "Axe");
        String first = t.saveColumns();
        t.sortBy(0, false);
        t.restoreColumns(first);
        assertEquals(first, t.saveColumns());
    }

    @Test
    public void columnAddedLater() {
        Table<String[]> t = table("Bow", "Axe");
        assertDoesNotThrow(
                () -> {
                    t.column("More", 80, r -> "x", null);
                    panel.update(3);
                });
    }

    final GraphNode a = new GraphNode("A", 50, 60), b = new GraphNode("B", 350, 60);
    NodeGraph graph;

    NodeGraph graph() {
        Port out = a.output("Out", "n", ColorRGBA.Red), in = b.input("In", "n", ColorRGBA.Red);
        graph = new NodeGraph().add(a).add(b).setHistory(history);
        graph.css("size: 800px 600px");
        graph.connect(out, in);
        panel.getRoot().add(graph);
        panel.update(3);
        panel.getInput().setFocus(graph, false);
        return graph;
    }

    @Test
    public void undoKeepsBoxesOfTheApplication() {
        graph();
        panel.dragFrom(panel.left(a) + 20, panel.top(a) + 10, 30, 40);
        GraphNode c = new GraphNode("C", 200, 300);
        graph.add(c);
        panel.update(2);
        history.undo();
        int after = graph.getNodes().size();
        history.redo();
        assertTrue(graph.getNodes().contains(c), "the new box is gone");
    }

    @Test
    public void deleteDuringADrag() {
        graph();
        int[] told = new int[1];
        graph.onChange(g -> told[0]++);
        float x = panel.left(a) + 20, y = panel.top(a) + 10;
        press(x, y);
        moveTo(x + 20, y + 20);
        panel.key(KeyInput.KEY_DELETE);
        release(x + 20, y + 20);
        int before = told[0];
        float bx = panel.left(b) + 20, by = panel.top(b) + 10;
        panel.dragFrom(bx, by, 30, 40);
        graph.setSelection(Set.of(b));
        graph.deleteSelected();
        assertAll(
                () -> assertTrue(told[0] > before, "no change is told any more"),
                () ->
                        assertTrue(
                                history.getUndoAction().isEnabled(),
                                "nothing can be undone any more"));
    }

    @Test
    public void escapeRestoresTheWire() {
        graph();
        UiElement s = panel.find("socket", 1);
        float x = panel.left(s) + s.getWidth() / 2, y = panel.top(s) + s.getHeight() / 2;
        press(x, y);
        moveTo(x, y + 60);
        moveTo(x, y + 100);
        panel.getInput().key(KeyInput.KEY_ESCAPE, true, false);
        release(x, y + 100);
        assertEquals(1, graph.getWires().size());
    }

    @Test
    public void escapeRestoresTheFrameSize() {
        graph();
        Frame f = new Frame("F", 100, 200, 200, 150);
        graph.add(f);
        panel.update(2);
        float x = panel.left(f) + 195, y = panel.top(f) + 145;
        press(x, y);
        moveTo(x + 30, y + 30);
        moveTo(x + 50, y + 50);
        assertTrue(f.getPlace().z > 220, "the corner was dragged");
        panel.getInput().key(KeyInput.KEY_ESCAPE, true, false);
        release(x + 50, y + 50);
        assertEquals(200, f.getPlace().z);
    }

    @Test
    public void doubleClickWhileRenamingAFrame() {
        graph();
        Frame f = new Frame("Old", 100, 200, 300, 150);
        graph.add(f);
        panel.update(2);
        UiElement title = panel.find("frame-title", 0);
        doubleClick(panel.left(title) + 10, panel.top(title) + 8);
        panel.type("New");
        UiElement field = panel.find("text-field", 0);
        doubleClick(panel.left(field) + 10, panel.top(field) + field.getHeight() / 2);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("New", f.getTitle());
    }

    @Test
    public void duplicateWithoutSelection() {
        graph();
        graph.setSelection(Set.of(a));
        panel.key(KeyInput.KEY_C, KeyEvent.CTRL);
        graph.setSelection(Set.of());
        panel.key(KeyInput.KEY_D, KeyEvent.CTRL);
        assertEquals(2, graph.getNodes().size(), "the old copy was pasted");
    }

    @Test
    public void undoTellsTheSelection() {
        graph();
        List<Integer> told = new ArrayList<>();
        graph.setSelection(Set.of(a));
        panel.key(KeyInput.KEY_C, KeyEvent.CTRL);
        panel.key(KeyInput.KEY_V, KeyEvent.CTRL);
        graph.onSelect(s -> told.add(s.size()));
        history.undo();
        assertEquals(0, graph.getSelection().size());
        assertEquals(List.of(0), told);
    }

    @Test
    public void deleteOnAFrameTitle() {
        graph();
        graph.setSelection(Set.of(a));
        graph.frameSelected("G");
        panel.update(2);
        UiElement title = panel.find("frame-title", 0);
        panel.clickAt(panel.left(title) + 10, panel.top(title) + 8, 0);
        panel.getInput().setFocus(graph, false);
        panel.key(KeyInput.KEY_DELETE);
        assertEquals(0, graph.getFrames().size(), "the frame stays");
    }

    @Test
    public void heldItemThatWasReplaced() {
        ItemGrid<String> g = new ItemGrid<>(String.class, 4, 4, Label::new);
        panel.getRoot().add(g);
        g.setItem(0, "sword");
        panel.update(2);
        panel.getInput().setFocus(g.getElements().get(0), false);
        panel.key(KeyInput.KEY_RETURN);
        g.setItem(0, "apple");
        panel.key(KeyInput.KEY_RIGHT);
        panel.key(KeyInput.KEY_RETURN);
        assertNull(g.getItem(1), "another item than the one that was taken");
    }

    WorldMarkers.Marker marker(WorldMarkers layer, Node target) {
        WorldMarkers.Marker m = layer.follow(target, 0, new UiElement().css("size: 40px 20px"));
        panel.update(3);
        return m;
    }

    WorldMarkers layer() {
        Camera c = new Camera(800, 600);
        c.setFrustumPerspective(60, 4 / 3f, 0.1f, 1000);
        c.setLocation(new Vector3f(0, 0, 10));
        c.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        WorldMarkers l = new WorldMarkers(c);
        panel.getRoot().add(l);
        return l;
    }

    @Test
    public void markerOfARemovedGroup() {
        Node world = new Node("world"), group = new Node("enemies"), enemy = new Node("enemy");
        world.attachChild(group);
        group.attachChild(enemy);
        WorldMarkers.Marker m = marker(layer(), enemy);
        assertTrue(m.isShown());
        group.removeFromParent();
        panel.update(3);
        assertFalse(m.isShown());
    }

    @Test
    public void markerBesideTheCamera() {
        Node world = new Node("world"), thing = new Node("thing");
        world.attachChild(thing);
        thing.setLocalTranslation(5, 0, 10);
        world.updateGeometricState();
        WorldMarkers l = layer();
        WorldMarkers.Marker m = marker(l, thing);
        m.keepOnScreen(10);
        assertDoesNotThrow(() -> panel.update(4));
        float x = m.getStyle(Styles.TRANSLATE_X);
        assertTrue(x > 400, "x " + x);
    }

    @Test
    public void typingKeepsAnOpenEditor() {
        Table<String[]> t = table("Axe", "Bow");
        String[] axe = t.getList().getItems().get(0);
        t.edit(axe, 0);
        panel.update(2);
        OnScreenKeyboard k = new OnScreenKeyboard((TextField) panel.find("text-field", 0));
        panel.getRoot().add(k);
        panel.update(3);
        Button q = (Button) k.getElements().get(1).getElements().get(0);
        assertDoesNotThrow(
                () -> {
                    panel.click(q);
                    panel.click(q);
                });
        panel.update(2);
    }

    static Application app() {
        Object[] p = new Object[1];
        return (Application)
                Proxy.newProxyInstance(
                        GameReviewTest.class.getClassLoader(),
                        new Class<?>[] {Application.class},
                        (o, m, args) -> {
                            if (m.getName().equals("setAppProfiler")) p[0] = args[0];
                            return m.getName().equals("getAppProfiler") ? p[0] : null;
                        });
    }

    static void frame(Application app) {
        for (AppStep s :
                new AppStep[] {AppStep.BeginFrame, AppStep.StateManagerUpdate, AppStep.EndFrame})
            if (app.getAppProfiler() != null) app.getAppProfiler().appStep(s);
    }

    @Test
    public void reopenedPanelHasNoSpike() throws Exception {
        Application app = app();
        Consumer<FlameGraph.Span> other = s -> {};
        FrameTimes.startSpans(app, other);
        Consumer<long[]> first = n -> {};
        FrameTimes times = FrameTimes.start(app, first);
        frame(app);
        frame(app);
        times.stop(first);
        for (int i = 0; i < 10; i++) {
            Thread.sleep(20);
            frame(app);
        }
        long[] most = new long[1];
        FrameTimes.start(
                app,
                n -> {
                    long sum = 0;
                    for (long v : n) sum += v;
                    most[0] = Math.max(most[0], sum);
                });
        frame(app);
        frame(app);
        assertTrue(most[0] < 100e6, "ms " + most[0] / 1e6);
    }

    Chart chart(Series... s) {
        Chart c = new Chart();
        for (Series x : s) c.add(x);
        c.css("size: 600px 300px");
        panel.getRoot().add(c);
        panel.update(3);
        return c;
    }

    @Test
    public void csvKeepsAllPoints() {
        String csv =
                new Chart()
                        .add(
                                new Series("s", Series.Kind.POINT)
                                        .setPoints(new float[] {1, 1, 2}, new float[] {5, 6, 7}))
                        .toCsv();
        assertTrue(csv.contains("5.0") && csv.contains("6.0"), csv);
    }

    @Test
    public void newSeriesHasItsOwnColor() throws Exception {
        Series r = new Series("r", Series.Kind.LINE),
                s = new Series("s", Series.Kind.LINE),
                t = new Series("t", Series.Kind.LINE),
                n = new Series("n", Series.Kind.LINE);
        for (Series x : new Series[] {r, s, t, n}) x.setValues(1, 2);
        Chart c = chart(r, s, t);
        c.remove(r);
        c.add(n);
        Method m = Chart.class.getDeclaredMethod("colorOf", Series.class);
        m.setAccessible(true);
        assertNotEquals(m.invoke(c, t), m.invoke(c, n));
    }

    @Test
    public void tipOnALogarithmicAxis() throws Exception {
        Chart c =
                chart(
                        new Series("s", Series.Kind.LINE)
                                .setPoints(new float[] {1, 100}, new float[] {1, 2}));
        c.getXAxis().setLogarithmic(true);
        panel.update(3);
        UiElement plot = panel.find("chart-plot", 0);
        panel.getInput()
                .pointerMoved(
                        panel.left(plot) + plot.getWidth() * 0.75f, 600 - panel.top(plot) - 50);
        panel.update(2);
        String text = ((Label) get(c, "tipTitle")).getText();
        assertTrue(text.startsWith("100"), text);
    }

    @Test
    public void shortLogarithmicAxisHasNumbers() {
        Axis x = new Axis().setLogarithmic(true);
        x.fit(5.5f, 9, 5, false);
        assertTrue(x.ticks().length > 0);
    }

    @Test
    public void logarithmicAxisFromZeroCanBeZoomed() throws Exception {
        Chart c =
                chart(
                                new Series("s", Series.Kind.LINE)
                                        .setPoints(new float[] {1, 10, 100}, new float[] {1, 2, 3}))
                        .setZoomable(true);
        c.getXAxis().setLogarithmic(true).setRange(0, 100);
        panel.update(3);
        UiElement plot = panel.find("chart-plot", 0);
        panel.getInput()
                .pointerMoved(panel.left(plot) + plot.getWidth() / 2, 600 - panel.top(plot) - 50);
        float before = c.getXAxis().getMax() / c.getXAxis().getMin();
        panel.getInput().scrolled(0, 3);
        panel.update(3);
        assertTrue(
                c.getXAxis().getMax() / c.getXAxis().getMin() < before * 0.9f, "nothing happens");
    }

    @Test
    public void heatMapTipFollowsNewValues() throws Exception {
        HeatMap h = new HeatMap(List.of("a", "b"), List.of("x")).setValues(new float[][] {{1, 2}});
        h.css("size: 400px 200px");
        panel.getRoot().add(h);
        panel.update(3);
        panel.getInput().pointerMoved(panel.left(h) + 100, 600 - panel.top(h) - 50);
        panel.update(2);
        String one = ((Label) get(h, "tipValue")).getText();
        h.setValues(new float[][] {{7, 2}});
        panel.update(3);
        assertTrue(one.startsWith("1"), one);
        assertTrue(((Label) get(h, "tipValue")).getText().startsWith("7"));
    }

    @Test
    public void undoAndDrag() {
        graph();
        panel.dragFrom(panel.left(a) + 20, panel.top(a) + 10, 30, 40);
        assertEquals(new Vector2f(80, 100), a.getPlace());
        history.undo();
        assertEquals(new Vector2f(50, 60), a.getPlace());
    }

    @Test
    public void applicationChangesCanBeUndone() {
        graph();
        GraphNode c = new GraphNode("C", 200, 300);
        graph.change("add box", () -> graph.add(c));
        history.undo();
        assertFalse(graph.getNodes().contains(c));
        history.redo();
        assertTrue(graph.getNodes().contains(c));
        assertEquals(1, graph.getWires().size());
    }

    @Test
    public void undoDuringADrag() {
        graph();
        graph.change("move", () -> b.moveTo(400, 60));
        float x = panel.left(a) + 20, y = panel.top(a) + 10;
        press(x, y);
        moveTo(x + 20, y + 20);
        history.undo();
        moveTo(x + 40, y + 40);
        release(x + 40, y + 40);
        assertEquals(new Vector2f(50, 60), a.getPlace());
        assertEquals(new Vector2f(350, 60), b.getPlace());
        history.redo();
        assertEquals(new Vector2f(400, 60), b.getPlace());
    }

    @Test
    public void framesAreCopiedAndUngrouped() {
        graph();
        graph.setSelection(Set.of(a));
        graph.frameSelected("G");
        panel.update(2);
        UiElement title = panel.find("frame-title", 0);
        panel.clickAt(panel.left(title) + 10, panel.top(title) + 8, 0);
        panel.getInput().setFocus(graph, false);
        panel.key(KeyInput.KEY_D, KeyEvent.CTRL);
        assertEquals(2, graph.getFrames().size());
        assertEquals(3, graph.getNodes().size());
        panel.key(KeyInput.KEY_G, KeyEvent.CTRL | KeyEvent.SHIFT);
        assertEquals(1, graph.getFrames().size());
        assertEquals(3, graph.getNodes().size());
        history.undo();
        assertEquals(2, graph.getFrames().size());
    }

    @Test
    public void closeLookAtALogarithmicAxis() {
        Axis x = new Axis().setLogarithmic(true);
        x.fit(5.51f, 5.58f, 5, false);
        assertEquals(
                List.of("5.52", "5.54", "5.56", "5.58"),
                java.util.stream.IntStream.range(0, x.ticks().length)
                        .mapToObj(i -> x.tickText(x.ticks()[i]))
                        .collect(java.util.stream.Collectors.toList()));
        x.fit(1, 1000, 5, false);
        assertEquals(4, x.ticks().length);
    }
}
