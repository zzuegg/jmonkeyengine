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

import com.jme3.input.KeyInput;
import com.jme3.ui.*;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Styles;

import org.junit.jupiter.api.*;

import java.util.*;

/**
 * Every test asserts the right behavior, so a failure shows a bug. Tests named control... must
 * pass.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class TableGroupsReviewTest {
    static final float ROW = 26;

    enum Size {
        SMALL {},
        MEDIUM {},
        LARGE {}
    }

    TestPanel panel;
    Table<String[]> table;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 600, 400);
    }

    void show(String[]... rows) {
        table = new Table<>();
        table.column("Name", 100, r -> r[0], (a, b) -> a[0].compareTo(b[0]))
                .editable((r, s) -> r[0] = s)
                .column("Kind", 100, r -> r[1], (a, b) -> a[1].compareTo(b[1]))
                .editable((r, s) -> r[1] = s)
                .column("More", 300, r -> "more", null)
                .setRows(new ArrayList<>(Arrays.asList(rows)));
        table.css("width: 320px; height: 200px");
        panel.getRoot().add(table);
        table.groupBy(1);
        panel.update(3);
    }

    void some() {
        show(
                new String[] {"Rope", "tool"},
                new String[] {"Bow", "weapon"},
                new String[] {"Axe", "tool"},
                new String[] {"Gem", "loot"},
                new String[] {"Sword", "weapon"});
    }

    void many() {
        String[][] rows = new String[300][];
        for (int i = 0; i < 300; i++) rows[i] = new String[] {"Row " + i, "G" + i / 100};
        show(rows);
    }

    /** The headings that are shown, from top to bottom. */
    List<UiElement> headings() {
        List<UiElement> l = new ArrayList<>();
        for (int i = 0; panel.find("table-group", i) != null; i++)
            l.add(panel.find("table-group", i));
        l.sort((a, b) -> Float.compare(panel.top(a), panel.top(b)));
        return l;
    }

    static String name(UiElement heading) {
        return ((Label) heading.getElements().get(1)).getText();
    }

    UiElement heading(String name) {
        return headings().stream().filter(h -> name(h).equals(name)).findFirst().orElse(null);
    }

    static float turned(UiElement heading) {
        return heading.getElements().get(0).getStyle(Styles.ROTATE);
    }

    void focus(String name) {
        panel.getInput().setFocus(heading(name), true);
        panel.update();
    }

    String focused() {
        return panel.getInput().getFocus() instanceof UiElement
                        && ((UiElement) panel.getInput().getFocus()).isStyleType("table-group")
                ? name((UiElement) panel.getInput().getFocus())
                : "" + panel.getInput().getFocus();
    }

    void remove(String kind) {
        table.setFilter(r -> !r[1].equals(kind));
        panel.update(3);
    }

    @Test
    public void focusStaysWithItsGroup() {
        some();
        focus("tool");
        remove("loot");
        assertEquals("tool", focused());
    }

    @Test
    public void keyTurnsTheFocusedGroup() {
        some();
        focus("tool");
        remove("loot");
        panel.key(KeyInput.KEY_LEFT);
        assertTrue(table.isGroupOpen("weapon"), "weapon was closed, but tool had the focus");
    }

    @Test
    public void focusOfTheLastGroup() {
        some();
        focus("weapon");
        remove("loot");
        assertEquals("weapon", focused());
    }

    @Test
    public void keyAfterScrollingAway() {
        many();
        focus("G0");
        table.getList().jumpTo(0, 250 * ROW);
        panel.update(3);
        panel.key(KeyInput.KEY_LEFT);
        assertTrue(table.isGroupOpen("G2"), "G2 was closed, but G0 had the focus");
    }

    @Test
    public void enterAfterArrowsFromAHeading() {
        some();
        List<String> opened = new ArrayList<>();
        table.getList().onOpen(r -> opened.add(r[0]));
        panel.click(heading("tool"));
        panel.click(heading("tool"));
        assertTrue(table.isGroupOpen("tool"));
        table.getList().setSelection(Collections.singletonList(table.getList().getItems().get(0)));
        panel.key(KeyInput.KEY_DOWN);
        String chosen = table.getList().getSelection().get(0)[0];
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(List.of(chosen), opened);
    }

    @Test
    public void controlclickOnAHeadingEndsTyping() {
        some();
        table.edit(table.getList().getItems().get(1), 1);
        panel.update(2);
        panel.type("axes");
        UiElement h = heading("weapon");
        float x = panel.left(h) + 60, y = panel.top(h) + 13;
        panel.update(30);
        panel.getInput().pointerMoved(x, 400 - y);
        panel.update();
        panel.getInput().pointerButton(PointerEvent.PRIMARY, true, x, 400 - y);
        panel.update(3);
        panel.getInput().pointerButton(PointerEvent.PRIMARY, false, x, 400 - y);
        panel.update(3);
        StringBuilder closed = new StringBuilder();
        for (String g : List.of("axes", "loot", "tool", "weapon"))
            closed.append(table.isGroupOpen(g) ? "" : g);
        assertTrue(
                closed.length() == 0 || closed.toString().equals("weapon"),
                "clicked weapon, closed " + closed);
    }

    @Test
    public void arrowsDontTurnWhenGroupsGo() {
        some();
        table.setGroupOpen("loot", false);
        panel.update(60);
        assertEquals(0, turned(heading("loot")));
        assertEquals(90, turned(heading("tool")));
        table.setFilter(r -> !r[1].equals("loot"));
        panel.update(2);
        assertEquals(90, turned(heading("tool")), "tool was open all the time");
    }

    @Test
    public void runningTurnStopsForAnotherGroup() {
        many();
        table.getList().jumpTo(0, 101 * ROW - table.getList().getHeight() + 14);
        panel.update(3);
        assertEquals(2, headings().size());
        table.setGroupOpen("G1", false);
        panel.update(60);
        assertEquals(2, headings().size());
        table.setGroupOpen("G1", true);
        panel.update(2);
        float before = turned(heading("G1"));
        assertTrue(before > 0 && before < 90, "it turns: " + before);
        table.getList().jumpTo(0, 250 * ROW);
        panel.update(1);
        assertEquals(90, turned(heading("G2")), "G2 was open all the time");
    }

    @Test
    public void arrowsStartAtTheHeading() {
        some();
        focus("tool");
        panel.key(KeyInput.KEY_DOWN);
        assertEquals("Rope", table.getList().getSelection().get(0)[0]);
        focus("tool");
        panel.key(KeyInput.KEY_UP);
        assertEquals("Gem", table.getList().getSelection().get(0)[0]);
        assertEquals(table.getList(), panel.getInput().getFocus());
    }

    @Test
    public void constantsWithABodyKeepTheirOrder() {
        some();
        Table<Size> t = new Table<>();
        t.column("Size", 100, s -> s.name(), null)
                .setRows(List.of(Size.LARGE, Size.SMALL, Size.MEDIUM));
        t.css("width: 300px; height: 200px");
        panel.getRoot().detachAllChildren();
        panel.getRoot().add(t);
        t.groupBy((Size s) -> s);
        panel.update(3);
        List<String> names = new ArrayList<>();
        headings().forEach(h -> names.add(name(h)));
        assertEquals(List.of("SMALL", "MEDIUM", "LARGE"), names);
    }

    @Test
    public void controlmenuOverAPinnedColumn() {
        some();
        table.setPinned(1);
        table.getList().jumpTo(120, 0);
        panel.update(3);
        UiElement title = panel.find("table-title", 0);
        float x = panel.left(table) + 50, y = panel.top(title) + 5;
        panel.getInput().pointerMoved(x, 400 - y);
        panel.getInput().pointerButton(PointerEvent.SECONDARY, true, x, 400 - y);
        panel.getInput().pointerButton(PointerEvent.SECONDARY, false, x, 400 - y);
        panel.update(3);
        List<String> found = new ArrayList<>();
        panel.getRoot()
                .depthFirstTraversal(
                        s -> {
                            if (s instanceof Label && ((Label) s).getText().startsWith("Group by"))
                                found.add(((Label) s).getText());
                        });
        assertEquals(List.of("Group by Name"), found);
    }

    @Test
    public void typedRowGoesToItsGroupAfterScrolling() {
        many();
        String[] first = table.getList().getItems().get(0);
        table.edit(first, 1);
        panel.update(2);
        panel.type("G1");
        table.getList().jumpTo(0, 250 * ROW);
        panel.update(5);
        assertEquals("G1", first[1]);
        table.getList().jumpTo(0, 0);
        panel.update(5);
        assertNotSame(first, table.getList().getItems().get(0), "it still stands below G0");
    }

    /** Counts how often the rows are filled again while nothing changes but the scroll position. */
    @Test
    public void scrollingAfterTypingIsCheap() throws Exception {
        many();
        String[] first = table.getList().getItems().get(0);
        table.edit(first, 0);
        panel.update(2);
        panel.type("New");
        table.getList().jumpTo(0, 250 * ROW);
        panel.update(5);
        assertEquals("New", first[0]);
        java.lang.reflect.Field later = Table.class.getDeclaredField("refreshLater");
        later.setAccessible(true);
        assertFalse(later.getBoolean(table), "every scroll step fills all rows again");
    }

    @Test
    public void controltypedRowInAClosedGroup() {
        some();
        table.setGroupOpen("weapon", false);
        String[] rope = table.getList().getItems().get(1);
        table.edit(rope, 1);
        panel.update(2);
        panel.type("weapon");
        panel.key(KeyInput.KEY_RETURN);
        panel.update(3);
        assertEquals("weapon", rope[1]);
        assertFalse(table.getList().getItems().contains(rope));
        assertNull(panel.find("text-field", 0));
        assertEquals(table.getList(), panel.getInput().getFocus());
    }

    @Test
    public void controlgroupClosedWhileTyping() {
        some();
        String[] rope = table.getList().getItems().get(1);
        table.edit(rope, 0);
        panel.update(2);
        panel.type("Line");
        table.setGroupOpen("tool", false);
        panel.update(3);
        assertEquals("Line", rope[0]);
        assertNull(panel.find("text-field", 0));
    }

    /**
     * Compares the places of all rows and headings with a plain count, at every scroll position and
     * with some groups closed.
     */
    @Test
    public void controlplacesInAnyScroll() {
        Random r = new Random(3);
        String[][] rows = new String[60][];
        for (int i = 0; i < 60; i++)
            rows[i] = new String[] {"R" + i, "g" + (char) ('a' + r.nextInt(12))};
        show(rows);
        ListView<String[]> list = table.getList();
        for (int n = 0; n < 400; n++) {
            if (n % 5 == 0)
                table.setGroupOpen("g" + (char) ('a' + r.nextInt(12)), r.nextInt(3) > 0);
            panel.update(2);
            list.jumpTo(0, r.nextInt(2000));
            panel.update(1);
            float scroll = list.getScroll(true), top = panel.top(list) - scroll;
            Map<String, Float> want = new HashMap<>();
            int at = 0;
            TreeSet<String> kinds = new TreeSet<>();
            for (String[] x : rows) kinds.add(x[1]);
            for (String k : kinds) {
                want.put(k, at++ * ROW);
                if (table.isGroupOpen(k))
                    for (String[] x : rows) if (x[1].equals(k)) want.put(x[0], at++ * ROW);
            }
            Map<String, Float> got = new HashMap<>();
            for (UiElement e : list.getContent().getElements())
                if (e.isShown())
                    got.put(
                            e.isStyleType("list-heading")
                                    ? name(e.getElements().get(0))
                                    : list.getItemAt(e) == null ? "?" : list.getItemAt(e)[0],
                            panel.top(e) - top);
            for (Map.Entry<String, Float> w : want.entrySet()) {
                boolean visible =
                        w.getValue() + ROW > scroll + 1
                                && w.getValue() < scroll + list.getHeight() - 1;
                if (visible) {
                    assertTrue(
                            got.containsKey(w.getKey()), w.getKey() + " is missing at " + scroll);
                    if (!w.getKey().startsWith("g") || w.getValue() >= scroll)
                        assertEquals(
                                w.getValue(),
                                got.get(w.getKey()),
                                1.1f,
                                w.getKey() + " at " + scroll);
                }
            }
        }
    }

    @Test
    public void controlsavedWithNames() {
        some();
        String s = table.saveColumns();
        table.groupBy((String[] x) -> x[0].length());
        table.restoreColumns(s);
        assertEquals(s, table.saveColumns());
    }
}
