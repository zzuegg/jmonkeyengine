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

import static org.junit.jupiter.api.Assertions.*;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.input.KeyInput;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Spatial;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.*;

import org.junit.jupiter.api.*;

import java.util.*;
import java.util.stream.*;

/**
 * Tests how widgets behave in unusual moments, such as when a screen changes while a menu is open.
 */
public class WidgetBehaviorTest {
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

    void move(float x, float y) {
        p.getInput().pointerMoved(x, H - y);
    }

    void button(int b, boolean down, float x, float y) {
        p.getInput().pointerButton(b, down, x, H - y);
    }

    @Test
    public void tooltipSurvivesScreenChange() {
        Button b = new Button("x");
        Tooltip.attach(b, "tip");
        p.getRoot().add(b);
        p.update();
        move(cx(b), cy(b));
        p.update(40);
        assertNotNull(p.find("tooltip", 0));
        p.getRoot().detachAllChildren();
        p.update(2);
    }

    @Test
    public void openMenuSurvivesScreenChange() {
        Button b = new Button("x");
        Menu m = new Menu().add("a", () -> {});
        p.getRoot().add(b);
        p.update();
        m.open(b, Popup.Side.BELOW);
        p.update();
        p.getRoot().detachAllChildren();
        p.update();
        p.clickAt(400, 300, 0);
    }

    @Test
    public void modalRemovedWithScreenGivesInputBack() {
        Window w = new Window("w");
        w.openModal(p.getRoot());
        p.update();
        p.getRoot().detachAllChildren();
        p.update();
        Button b = new Button("x");
        int[] n = new int[1];
        b.onClick(e -> n[0]++);
        p.getRoot().add(b);
        p.update();
        p.click(b);
        assertEquals(1, n[0]);
    }

    @Test
    public void modalsClosedOutOfOrder() {
        Button b = new Button("x");
        int[] n = new int[1];
        b.onClick(e -> n[0]++);
        p.getRoot().add(b);
        p.update();
        Window a = new Window("a");
        Window c = new Window("c");
        a.openModal(p.getRoot());
        c.openModal(p.getRoot());
        p.update();
        a.close();
        c.close();
        p.update();
        p.click(b);
        assertEquals(1, n[0]);
    }

    @Test
    public void numberFieldKeepsValueWhenNothingTyped() {
        double[] v = {0.123456};
        int[] n = new int[1];
        NumberField f = new NumberField(0);
        f.bind(
                () -> v[0],
                x -> {
                    v[0] = x;
                    n[0]++;
                });
        p.getRoot().add(f, new TextField(""));
        p.update();
        p.click(f);
        p.clickAt(700, 500, 0);
        p.update();
        assertEquals(0.123456, v[0], 0);
        assertEquals(0, n[0]);
    }

    @Test
    public void escapeInNumberFieldGivesFocusBack() {
        NumberField f = new NumberField(1);
        p.getRoot().add(new Button("first"), f, new Button("last"));
        p.update();
        p.click(f);
        p.key(KeyInput.KEY_ESCAPE);
        p.update();
        Spatial focus = p.getInput().getFocus();
        assertTrue(focus == null || ((UiElement) focus).isShown(), "focus is on hidden " + focus);
    }

    @Test
    public void progressBarRecoversFromNaN() {
        ProgressBar b = new ProgressBar(0f / 0f);
        b.css("width: 100px");
        p.getRoot().add(b);
        p.update();
        b.setValue(0.5f);
        p.update(100);
        UiElement bar = b.getElements().get(0);
        assertEquals(50, bar.getWidth(), 1);
    }

    ListView<String> list(int n) {
        List<String> items =
                IntStream.range(0, n)
                        .mapToObj(i -> "i" + i)
                        .collect(Collectors.toCollection(ArrayList::new));
        ListView<String> l = ListView.ofText((String s) -> s);
        l.setItems(items);
        l.css("width: 200px; height: 200px");
        p.getRoot().add(l);
        p.update(3);
        return l;
    }

    UiElement rowOf(ListView<String> l, String item) {
        for (UiElement e : l.getContent().getElements())
            if (e.isShown() && item.equals(l.getItemAt(e))) return e;
        return null;
    }

    @Test
    public void selectionIsAnyCollection() {
        ListView<String> l = list(5);
        l.setSelection(List.of("i3"));
        assertEquals(List.of("i3"), l.getSelection());
    }

    @Test
    public void revealRightAfterAddingItems() {
        ListView<String> l = list(20);
        l.setItems(IntStream.range(0, 60).mapToObj(i -> "i" + i).collect(Collectors.toList()));
        l.reveal("i59");
        p.update(100);
        assertNotNull(rowOf(l, "i59"), "scrolled to " + l.getScrollTop());
    }

    @Test
    public void rowsKeepTheirItemsOnRefresh() {
        ListView<String> l = list(100);
        l.jumpTo(0, 26 * 3 + 5);
        p.update();
        UiElement before = rowOf(l, "i6");
        l.refresh();
        p.update();
        assertSame(before, rowOf(l, "i6"));
    }

    @Test
    public void doubleClickOpensAlthoughSelectingRefreshes() {
        ListView<String> l = list(100);
        l.jumpTo(0, 26 * 3 + 5);
        p.update();
        List<String> opened = new ArrayList<>();
        l.onOpen(opened::add);
        l.onSelect(s -> l.refresh());
        UiElement r = rowOf(l, "i6");
        float x = cx(r), y = cy(r);
        p.update(30);
        for (int i = 0; i < 2; i++) {
            move(x, y);
            button(0, true, x, y);
            p.update();
            button(0, false, x, y);
            p.update();
        }
        assertEquals(List.of("i6"), opened);
    }

    @Test
    public void enterOpensSelectedAfterReorder() {
        ListView<String> l = list(5);
        List<String> opened = new ArrayList<>();
        l.onOpen(opened::add);
        p.click(rowOf(l, "i1"));
        assertEquals(List.of("i1"), l.getSelection());
        List<String> r = new ArrayList<>(l.getItems());
        Collections.reverse(r);
        l.setItems(r);
        p.update();
        assertEquals(List.of("i1"), l.getSelection());
        p.key(KeyInput.KEY_RETURN);
        assertEquals(List.of("i1"), opened);
    }

    @Test
    public void arrowsStartAtSelectionSetByCode() {
        ListView<String> l = list(20);
        p.click(rowOf(l, "i0"));
        l.setSelection(List.of("i4"));
        p.key(KeyInput.KEY_DOWN);
        assertEquals(List.of("i5"), l.getSelection());
    }

    @Test
    public void rightClickKeepsMultiSelection() {
        ListView<String> l = list(20);
        l.setMultiple(true);
        p.click(rowOf(l, "i1"));
        UiElement r = rowOf(l, "i3");
        p.clickAt(cx(r), cy(r), KeyEvent.SHIFT);
        assertEquals(3, l.getSelection().size());
        r = rowOf(l, "i2");
        float x = cx(r), y = cy(r);
        move(x, y);
        button(1, true, x, y);
        button(1, false, x, y);
        p.update();
        assertEquals(3, l.getSelection().size());
    }

    @Test
    public void typedTextStaysInItsRow() {
        List<String[]> data = new ArrayList<>();
        for (int i = 0; i < 3; i++) data.add(new String[] {"v" + i});
        // the simplest correct cell: write to the item that the row shows
        Map<UiElement, String[]> shown = new HashMap<>();
        ListView<String[]> l2 =
                new ListView<>(
                        () -> {
                            TextField f = new TextField("");
                            f.onChange(s -> shown.get(f)[0] = s);
                            return f;
                        },
                        (e, d) -> {
                            shown.put(e, d);
                            ((TextField) e).setValue(d[0]);
                        });
        l2.setItems(data).setRowHeight(30);
        l2.css("width: 200px; height: 300px");
        p.getRoot().add(l2);
        p.update(3);
        UiElement f = p.find("text-field", 0);
        for (Map.Entry<UiElement, String[]> e : shown.entrySet())
            if (e.getValue() == data.get(1)) f = e.getKey();
        p.click(f);
        p.key(KeyInput.KEY_END);
        p.type("a");
        assertEquals("v1a", data.get(1)[0]);
        data.add(new String[] {"new"});
        l2.refresh();
        p.update(2);
        p.type("b");
        assertEquals("v1", data.get(1)[0].substring(0, 2));
        assertTrue(
                data.get(1)[0].contains("b"),
                "typed b went to " + data.stream().map(d -> d[0]).collect(Collectors.toList()));
    }

    static class Dir {
        String path;

        Dir(String s) {
            path = s;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Dir && ((Dir) o).path.equals(path);
        }

        @Override
        public int hashCode() {
            return path.hashCode();
        }
    }

    @Test
    public void folderCannotGoIntoItself() {
        TreeView<Dir> t =
                new TreeView<>(
                        d -> d.path.length() < 6 ? List.of(new Dir(d.path + "/b")) : List.<Dir>of(),
                        d -> d.path);
        List<String> moves = new ArrayList<>();
        t.setMover(
                new TreeView.Mover<Dir>() {
                    public boolean canMove(Dir a, Dir b) {
                        return true;
                    }

                    public void move(Dir a, Dir b) {
                        moves.add(a.path + "->" + b.path);
                    }
                });
        Dir a = new Dir("/a");
        t.setRoots(List.of(a));
        t.css("width: 300px; height: 300px");
        p.getRoot().add(t);
        t.setExpanded(a, true);
        p.update(3);
        UiElement from = null, to = null;
        for (UiElement e : t.getList().getContent().getElements()) {
            Dir d = e.isShown() ? t.getList().getItemAt(e) : null;
            if (d != null && d.path.equals("/a")) from = e;
            if (d != null && d.path.equals("/a/b")) to = e;
        }
        p.drag(from, 0, cy(to) - cy(from));
        assertEquals(List.of(), moves);
    }

    @Test
    public void treeDragsTheItemThatWasPressed() {
        Map<String, List<String>> kids = new HashMap<>();
        List<String> roots =
                IntStream.range(0, 60).mapToObj(i -> "n" + i).collect(Collectors.toList());
        TreeView<String> t = new TreeView<>(s -> List.<String>of(), s -> s);
        List<String> moves = new ArrayList<>();
        t.setMover(
                new TreeView.Mover<String>() {
                    public boolean canMove(String a, String b) {
                        return true;
                    }

                    public void move(String a, String b) {
                        moves.add(a + "->" + b);
                    }
                });
        t.setRoots(roots);
        t.css("width: 300px; height: 300px");
        p.getRoot().add(t);
        p.update(3);
        t.onSelect(
                s -> {
                    t.reveal(s.get(0));
                }); // as TestUiEditor does
        t.getList().jumpTo(0, 109);
        p.update(2);
        UiElement from = null, to = null;
        for (UiElement e : t.getList().getContent().getElements()) {
            String d = e.isShown() ? t.getList().getItemAt(e) : null;
            if ("n6".equals(d)) from = e;
            if ("n9".equals(d)) to = e;
        }
        p.drag(from, 0, cy(to) - cy(from));
        assertEquals(List.of("n6->n9"), moves);
    }

    @Test
    public void plainKeyShortcutWaitsWhileTyping() {
        int[] n = new int[1];
        TextField f = new TextField("");
        p.getRoot().add(f);
        p.update();
        p.click(f);
        p.getInput().addAction(new UiAction("Move", () -> n[0]++).shortcut("w"));
        assertFalse(
                p.getInput().key(KeyInput.KEY_W, true, false),
                "UiState drops the character if this is true");
        assertEquals(0, n[0]);
    }

    @Test
    public void shortcutsWaitBehindModal() {
        int[] n = new int[1];
        p.getInput().addAction(new UiAction("Undo", () -> n[0]++).shortcut("ctrl+z"));
        new Window("Sure?").openModal(p.getRoot());
        p.update();
        p.key(KeyInput.KEY_Z, KeyEvent.CTRL);
        assertEquals(0, n[0]);
    }

    @Test
    public void escapeClosesModal() {
        Window w = new Window("Sure?");
        w.openModal(p.getRoot());
        p.update();
        p.key(KeyInput.KEY_ESCAPE);
        assertNull(w.getRoot());
    }

    @Test
    public void menuFollowsActionText() {
        UiAction a = new UiAction("Undo", () -> {});
        Menu m = new Menu().add(a);
        Button b = new Button("b");
        p.getRoot().add(b);
        p.update();
        a.setText("Undo move");
        m.open(b, Popup.Side.BELOW);
        p.update();
        assertEquals("Undo move", ((Label) m.getElements().get(0).getElements().get(1)).getText());
    }

    static int listeners(UiAction a) throws Exception {
        java.lang.reflect.Field f = UiAction.class.getDeclaredField("listeners");
        f.setAccessible(true);
        return ((List<?>) f.get(a)).size();
    }

    @Test
    public void menusAndButtonsLeaveNoListeners() throws Exception {
        UiAction a = new UiAction("x", () -> {});
        for (int i = 0; i < 100; i++) {
            Button b = new Button(a);
            p.getRoot().add(b);
            p.update();
            Menu m = new Menu().add(a);
            m.open(b, Popup.Side.BELOW);
            p.update();
            m.close();
            b.removeFromParent();
        }
        assertEquals(0, listeners(a));
    }

    @Test
    public void sliderFollowsBindingAfterLostRelease() {
        float[] v = {0.2f};
        Slider s = new Slider(0, 1, 0);
        s.bind(() -> v[0], x -> v[0] = x);
        p.getRoot().add(s);
        p.update();
        float x = cx(s), y = cy(s);
        move(x, y);
        button(0, true, x, y);
        p.update();
        s.removeFromParent();
        p.update();
        button(0, false, x, y);
        p.getRoot().add(s);
        p.update();
        v[0] = 0.9f;
        p.update(3);
        assertEquals(0.9f, s.getValue(), 1e-4f);
    }

    @Test
    public void sliderDisabledWhileHeld() {
        float[] v = {0.2f};
        Slider s = new Slider(0, 1, 0);
        s.bind(() -> v[0], x -> v[0] = x);
        p.getRoot().add(s);
        p.update();
        float x = cx(s), y = cy(s);
        move(x, y);
        button(0, true, x, y);
        s.setEnabled(false);
        button(0, false, x, y);
        s.setEnabled(true);
        p.update();
        v[0] = 0.9f;
        p.update(3);
        assertEquals(0.9f, s.getValue(), 1e-4f);
    }

    @Test
    public void grabbingThumbDoesNotChangeValue() {
        Slider s = new Slider(0, 1, 0.5f);
        s.css("width: 200px");
        p.getRoot().add(s);
        p.update();
        UiElement th = s.getElements().get(2);
        p.clickAt(cx(th) + 6, cy(th), 0);
        assertEquals(0.5f, s.getValue(), 1e-4f);
    }

    @Test
    public void hexFieldKeepsBrightColors() {
        ColorPicker c = new ColorPicker(new ColorRGBA(2f, 1.5f, 1.2f, 1));
        p.getRoot().add(c);
        p.update();
        p.click(p.find("text-field", 0));
        p.clickAt(700, 500, 0);
        p.update();
        assertEquals(2f, c.getValue().r, 1e-4f);
    }

    @Test
    public void windowStaysReachableAfterResize() {
        Window w = new Window("w");
        w.open(p.getRoot());
        p.update();
        w.moveTo(700, 500);
        p.update();
        p.getRoot().setSize(400, 300);
        p.update(3);
        assertTrue(w.getX() < 400 && w.getY() < 300, w.getX() + "," + w.getY());
    }

    @Test
    public void tooltipDoesNotOpenDropdown() {
        Dropdown<String> d = new Dropdown<>(List.of("a", "b"), "a", s -> s);
        Tooltip.attach(d, "tip");
        p.getRoot().add(d);
        p.update();
        move(cx(d), cy(d));
        p.update(2);
        assertFalse(d.hasState("open"));
    }

    @Test
    public void pageKeysMoveTextArea() {
        TextArea a =
                new TextArea(
                        IntStream.range(0, 100)
                                .mapToObj(i -> "line " + i)
                                .collect(Collectors.joining("\n")));
        a.css("width: 300px; height: 150px");
        p.getRoot().add(a);
        p.update();
        p.click(a);
        p.key(KeyInput.KEY_HOME, KeyEvent.CTRL);
        p.update(50);
        a.select(0, 0);
        p.update(50);
        UiElement sp = p.find("scroll-pane", 0);
        p.key(KeyInput.KEY_PGDN);
        p.update(50);
        assertTrue(((ScrollPane) sp).getScrollTop() > 0);
    }

    @Test
    public void failedOpenLeavesPopupClosed() {
        Popup q = new Popup();
        assertThrows(IllegalStateException.class, () -> q.open(new Button("x"), Popup.Side.BELOW));
        assertFalse(q.isOpen());
    }

    @Test
    public void listOfOddRowHeightIsExactFarDown() {
        ListView<Integer> l = ListView.ofText((Integer i) -> "" + i);
        l.setItems(IntStream.range(0, 1_000_000).boxed().collect(Collectors.toList()));
        l.setRowHeight(25);
        l.css("width: 200px; height: 200px");
        p.getRoot().add(l);
        p.update(3);
        l.jumpTo(0, 16_000_000);
        p.update(2);
        float[] ys = new float[30];
        List<Float> hs = new ArrayList<>();
        List<Integer> it = new ArrayList<>();
        for (UiElement e : l.getContent().getElements())
            if (e.isShown()) {
                hs.add(e.getHeight());
                it.add(l.getItemAt(e));
            }
        for (float h : hs) assertEquals(25, h, 0.01f, hs.toString());
    }

    @Test
    public void wheelScrollsDropdownByNotch() {
        Dropdown<Integer> d =
                new Dropdown<>(
                        IntStream.range(0, 60).boxed().collect(Collectors.toList()),
                        0,
                        i -> "o" + i);
        p.getRoot().add(d);
        p.update();
        p.click(d);
        p.update(5);
        ScrollPane sp = (ScrollPane) p.find("scroll-pane", 0);
        move(cx(sp), p.top(sp) + 5);
        p.update();
        p.getInput().scrolled(0, -1);
        p.update(60);
        assertEquals(64, sp.getScrollTop(), 1);
    }
}
