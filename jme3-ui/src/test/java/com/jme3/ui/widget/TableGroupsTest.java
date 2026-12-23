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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.jme3.scene.Spatial;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.style.Styles;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

/** Rows of a table below headings. */
public class TableGroupsTest {

    private static final float ROW = 26;
    private TestPanel panel;
    private Table<String[]> table;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 600, 400);
    }

    private void show(String[]... rows) {
        table = new Table<>();
        table.column("Name", 100, row -> row[0], (a, b) -> a[0].compareTo(b[0]))
                .editable((row, text) -> row[0] = text)
                .column("Kind", 100, row -> row[1], (a, b) -> a[1].compareTo(b[1]))
                .editable((row, text) -> row[1] = text)
                .column("Used", 100, () -> new CheckBox("", false), (box, row) -> {}, null)
                .setRows(Arrays.asList(rows));
        table.css("width: 320px; height: 200px");
        panel.getRoot().add(table);
        panel.update(3);
    }

    private void showSome() {
        show(
                new String[] {"Rope", "tool"},
                new String[] {"Bow", "Weapon"},
                new String[] {"Axe", "tool"},
                new String[] {"Thing", ""},
                new String[] {"Sword", "Weapon"});
        table.groupBy(1);
        panel.update(3);
    }

    /** Returns what can be seen in the list from top to bottom, with an x in front of headings. */
    private List<String> seen() {
        List<UiElement> rows = new ArrayList<>();
        table.getList().getContent().depthFirstTraversal(s -> collect(s, rows));
        float top = panel.top(table.getList());
        float bottom = top + table.getList().getHeight();
        // The row below the heading that stays in view can't be seen.
        UiElement first = find("table-group", 0);
        float covered = first == null ? top - 1 : panel.top(first) + ROW - 1;
        return rows.stream()
                .filter(UiElement::isShown)
                .filter(
                        e ->
                                e.isStyleType("list-heading")
                                        || panel.top(e) >= covered
                                        || first == null
                                        || panel.top(first) > top + 1)
                .filter(e -> panel.top(e) > top - 1 && panel.top(e) < bottom - 1)
                .sorted((a, b) -> Float.compare(panel.top(a), panel.top(b)))
                .map(e -> e.getElements().get(0))
                .map(
                        e ->
                                e.isStyleType("table-group")
                                        ? "x " + text(e, 1) + " " + text(e, 2)
                                        : text(e.getElements().get(0), 0))
                .collect(Collectors.toList());
    }

    private static void collect(Spatial s, List<UiElement> store) {
        if (s instanceof UiElement
                && (((UiElement) s).isStyleType("list-row")
                        || ((UiElement) s).isStyleType("list-heading"))) {
            store.add((UiElement) s);
        }
    }

    private static String text(UiElement parent, int index) {
        return ((Label) parent.getElements().get(index)).getText();
    }

    private void clickRow(int index) {
        panel.clickAt(
                panel.left(table.getList()) + 60,
                panel.top(table.getList()) + (index + 0.5f) * ROW,
                0);
        panel.update(3);
    }

    private String selected() {
        return table.getList().getSelection().stream()
                .map(row -> row[0])
                .collect(Collectors.joining(","));
    }

    @Test
    public void testRowsStandBelowHeadings() {
        showSome();
        assertEquals(
                List.of("x (none) 1", "Thing", "x tool 2", "Rope", "Axe", "x Weapon 2", "Bow"),
                seen());
        table.sortBy(0, false);
        panel.update(3);
        assertEquals(
                List.of("x (none) 1", "Thing", "x tool 2", "Axe", "Rope", "x Weapon 2", "Bow"),
                seen());
        table.sortBy(1, true);
        panel.update(3);
        assertEquals("x Weapon 2", seen().get(0), "the groups are sorted by the same column");
        table.setFilter(row -> !row[1].isEmpty());
        table.setSummary(rows -> rows.size() + " pieces");
        panel.update(3);
        assertEquals(
                List.of("x Weapon 2 pieces", "Bow", "Sword", "x tool 2 pieces", "Rope", "Axe"),
                seen());
        table.groupBy(null);
        panel.update(3);
        assertEquals(4, seen().size());
        assertThrows(IllegalArgumentException.class, () -> table.groupBy(2));
    }

    @Test
    public void testHeadingsHideRows() {
        showSome();
        clickRow(2);
        assertFalse(table.isGroupOpen("tool"));
        assertEquals(
                List.of("x (none) 1", "Thing", "x tool 2", "x Weapon 2", "Bow", "Sword"), seen());
        clickRow(4);
        assertEquals("Bow", selected());
        panel.key(KeyInput.KEY_UP);
        panel.update(3);
        assertEquals("Thing", selected(), "headings and hidden rows are skipped");
        clickRow(2);
        assertTrue(table.isGroupOpen("tool"));
        assertEquals("Thing", selected());
        for (String group : List.of("tool", "Weapon", "")) {
            table.setGroupOpen(group, false);
        }
        panel.update(3);
        assertEquals(List.of("x (none) 1", "x tool 2", "x Weapon 2"), seen());
        table.groupBy(null);
        panel.update(3);
        assertEquals(5, seen().size());
    }

    @Test
    public void testKeysHideRows() {
        showSome();
        List<Object> opened = new ArrayList<>();
        table.getList().onOpen(opened::add);
        clickRow(1);
        panel.getInput().setFocus(find("table-group", 0), false);
        panel.key(KeyInput.KEY_LEFT);
        panel.update(3);
        assertFalse(table.isGroupOpen(""));
        panel.key(KeyInput.KEY_LEFT);
        assertFalse(table.isGroupOpen(""));
        panel.key(KeyInput.KEY_RETURN);
        assertTrue(table.isGroupOpen(""));
        panel.key(KeyInput.KEY_SPACE);
        panel.key(KeyInput.KEY_RIGHT);
        assertTrue(table.isGroupOpen(""));
        assertEquals(List.of(), opened);
    }

    private UiElement find(String type, int row) {
        List<UiElement> found = new ArrayList<>();
        table.depthFirstTraversal(
                s -> {
                    if (s instanceof UiElement
                            && ((UiElement) s).isStyleType(type)
                            && s.getParent() instanceof UiElement
                            && ((UiElement) s.getParent()).isShown()) {
                        found.add((UiElement) s);
                    }
                });
        found.sort((a, b) -> Float.compare(panel.top(a), panel.top(b)));
        return row < found.size() ? found.get(row) : null;
    }

    @Test
    public void testHeadingStaysInView() {
        String[][] rows = new String[1000][];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = new String[] {"Row " + i, "Group " + i / 100};
        }
        show(rows);
        table.groupBy(1);
        panel.update(3);
        table.getList().jumpTo(0, 50 * ROW);
        panel.update(3);
        assertEquals("x Group 0 100", seen().get(0));
        assertEquals("Row 50", seen().get(1));
        // The next heading pushes it out.
        table.getList().jumpTo(0, 100.5f * ROW);
        panel.update(3);
        assertEquals(panel.top(table.getList()) - ROW / 2, panel.top(find("table-group", 0)), 1.5f);
        assertEquals("x Group 1 100", seen().get(0));
        // A selected row must not end up below it.
        table.getList().jumpTo(0, 50 * ROW);
        panel.update(3);
        clickRow(2);
        assertEquals("Row 51", selected());
        for (int i = 0; i < 4; i++) {
            panel.key(KeyInput.KEY_UP);
        }
        panel.update(60);
        assertEquals("Row 47", selected());
        assertEquals("Row 47", seen().get(1));
        // Hiding the rows of the heading that stays goes to its place.
        clickRow(0);
        assertEquals(List.of("x Group 0 100", "x Group 1 100", "Row 100"), seen().subList(0, 3));
    }

    @Test
    public void testTypingGoesOnInGroups() {
        showSome();
        table.edit(table.getList().getItems().get(1), 1);
        panel.update(2);
        panel.key(KeyInput.KEY_A, com.jme3.ui.event.KeyEvent.CTRL);
        panel.type("Weapon");
        panel.key(KeyInput.KEY_RETURN);
        panel.update(3);
        assertNull(panel.find("text-field", 0));
        assertEquals(
                List.of("x (none) 1", "Thing", "x tool 1", "Axe", "x Weapon 3", "Rope", "Bow"),
                seen());
    }

    @Test
    public void testGroupsAreSaved() {
        showSome();
        String saved = table.saveColumns();
        assertTrue(saved.startsWith("grouped by Kind\n"), saved);
        table.groupBy(null);
        assertFalse(table.saveColumns().contains("grouped"));
        table.restoreColumns(saved);
        panel.update(3);
        assertEquals(saved, table.saveColumns());
        assertEquals("x (none) 1", seen().get(0));
        // Texts of the application's own groups are not a column.
        table.groupBy((String[] row) -> row[0].length());
        panel.update(3);
        assertEquals("x 3 2", seen().get(0));
        assertFalse(table.saveColumns().contains("grouped"));
    }

    @Test
    public void testArrowsTurnOnlyForClicks() {
        String[][] rows = new String[100][];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = new String[]{"Row " + i, "Group " + i / 50};
        }
        show(rows);
        table.groupBy(1);
        table.setGroupOpen("Group 1", false);
        panel.update(60);
        assertEquals(90, turned(0));
        table.getList().jumpTo(0, 50 * ROW);
        panel.update(60);
        table.setGroupOpen("Group 1", true);
        panel.update(2);
        table.getList().jumpTo(0, 60 * ROW);
        // The heading was used for the other group before.
        panel.update(60);
        assertEquals("x Group 1 50", seen().get(0));
        table.setGroupOpen("Group 1", false);
        panel.update(2);
        assertTrue(turned(find("table-group", 1) == null ? 0 : 1) > 0, "it turns slowly");
        panel.update(60);
        for (int i = 0; i < 10; i++) {
            // Each heading is shown again by an element that showed something else.
            table.getList().jumpTo(0, i % 2 == 0 ? 0 : 60 * ROW);
            panel.update(1);
            for (int j = 0; find("table-group", j) != null; j++) {
                String name = text(find("table-group", j), 1);
                assertEquals(table.isGroupOpen(name) ? 90 : 0, turned(j), name);
            }
        }
    }

    private float turned(int heading) {
        return find("table-group", heading).getElements().get(0).getStyle().get(Styles.ROTATE);
    }

    @Test
    public void testManyGroups() {
        Random random = new Random(5);
        String[][] rows = new String[400][];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = new String[] {"Row " + i, "G" + random.nextInt(60)};
        }
        show(rows);
        table.groupBy(1);
        for (int round = 0; round < 150; round++) {
            table.setGroupOpen("G" + random.nextInt(60), random.nextInt(3) == 0);
            table.getList().jumpTo(0, random.nextInt(200) * ROW);
            panel.update(2);
            List<String> seen = seen();
            String group = null;
            for (String text : seen) {
                if (text.startsWith("x ")) {
                    group = text.split(" ")[1];
                } else if (group != null) {
                    assertEquals(group, rows[Integer.parseInt(text.substring(4))][1]);
                    assertTrue(table.isGroupOpen(group));
                }
            }
            assertTrue(seen.size() >= 5, seen.toString());
        }
    }
}
