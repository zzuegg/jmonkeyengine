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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.UiAction;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests the widgets by using them as a person would, without a window.
 */
public class WidgetTest {

    private TestPanel panel;
    private final List<Object> log = new ArrayList<>();

    /**
     * Creates an empty panel.
     */
    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 600, 400);
    }

    private <E extends UiElement> E show(E e) {
        panel.getRoot().add(e);
        panel.update();
        return e;
    }

    private static List<Integer> numbers(int count) {
        return IntStream.range(0, count).boxed().collect(Collectors.toList());
    }

    // ---------------------------------------------------------------- text

    @Test
    public void testTypingSelectionAndUndo() {
        TextField field = show(new TextField("Hello world"));
        field.onChange(log::add);
        panel.click(field);
        panel.key(KeyInput.KEY_END);
        panel.key(KeyInput.KEY_LEFT, KeyEvent.CTRL | KeyEvent.SHIFT);
        assertEquals("world", field.getSelectedText());
        panel.type("jME");
        panel.type("!");
        assertEquals("Hello jME!", field.getValue());
        assertEquals(List.of("Hello jME", "Hello jME!"), log);
        panel.key(KeyInput.KEY_Z, KeyEvent.CTRL);
        assertEquals("Hello world", field.getValue(), "Typing is undone in one step");
        assertEquals("world", field.getSelectedText());
        panel.key(KeyInput.KEY_Y, KeyEvent.CTRL);
        assertEquals("Hello jME!", field.getValue());
        panel.key(KeyInput.KEY_BACK);
        panel.key(KeyInput.KEY_HOME);
        panel.key(KeyInput.KEY_DELETE);
        assertEquals("ello jME", field.getValue());
    }

    @Test
    public void testClipboardAndPassword() {
        TextField field = show(new TextField("one two"));
        field.requestFocus();
        field.select(0, 4);
        panel.key(KeyInput.KEY_X, KeyEvent.CTRL);
        assertEquals("two", field.getValue());
        panel.key(KeyInput.KEY_END);
        panel.key(KeyInput.KEY_V, KeyEvent.CTRL);
        assertEquals("twoone ", field.getValue());
        panel.getInput().getClipboard().setText("a\r\nb");
        panel.key(KeyInput.KEY_A, KeyEvent.CTRL);
        panel.key(KeyInput.KEY_V, KeyEvent.CTRL);
        assertEquals("a b", field.getValue(), "Fields have a single line");
    }

    @Test
    public void testCaretMovesOverWholeCharacters() {
        TextField field = show(new TextField("a\ud83d\udc4dx\u0308"));
        field.requestFocus();
        panel.key(KeyInput.KEY_END);
        panel.key(KeyInput.KEY_BACK);
        assertEquals("a\ud83d\udc4d", field.getValue());
        panel.key(KeyInput.KEY_LEFT);
        panel.key(KeyInput.KEY_DELETE);
        assertEquals("a", field.getValue());
    }

    @Test
    public void testFilterRefusesText() {
        TextField field = show(new TextField("12"));
        field.setFilter(s -> s.matches("\\d*"));
        field.requestFocus();
        panel.key(KeyInput.KEY_END);
        panel.type("x");
        panel.type("3");
        assertEquals("123", field.getValue());
    }

    @Test
    public void testAreaMovesBetweenLines() {
        TextArea area = show(new TextArea("first\nsecond\nthird"));
        area.css("width: 300px; height: 200px");
        panel.update();
        area.requestFocus();
        panel.key(KeyInput.KEY_HOME, KeyEvent.CTRL);
        panel.key(KeyInput.KEY_END);
        panel.key(KeyInput.KEY_DOWN);
        panel.key(KeyInput.KEY_DOWN);
        panel.key(KeyInput.KEY_END, KeyEvent.SHIFT);
        panel.key(KeyInput.KEY_HOME, KeyEvent.SHIFT);
        panel.type("a");
        panel.key(KeyInput.KEY_RETURN);
        assertTrue(area.getValue().startsWith("first\nsecond\n"), area.getValue());
        assertEquals(4, area.getValue().split("\n", -1).length);
    }

    @Test
    public void testNumberField() {
        NumberField field = show(new NumberField(5));
        field.setRange(0, 10).setStep(0.5).setDecimals(1).css("width: 100px");
        field.onChange(log::add);
        panel.update();
        panel.click(field);
        panel.key(KeyInput.KEY_A, KeyEvent.CTRL);
        panel.type("7,25");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(7.25, field.getValue());
        panel.key(KeyInput.KEY_UP);
        assertEquals(7.75, field.getValue());
        panel.drag(field, 100, 0);
        assertEquals(10, field.getValue());
        panel.click(field);
        panel.type("abc");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(10, field.getValue(), "Text that is no number changes nothing");
        panel.click(field);
        panel.type("3");
        panel.key(KeyInput.KEY_ESCAPE);
        assertEquals(10, field.getValue());
        assertEquals(List.of(7.25, 7.75), log.subList(0, 2));
    }

    // -------------------------------------------------------------- values

    @Test
    public void testCheckBoxAndBinding() {
        boolean[] model = {true};
        CheckBox box = new CheckBox("Shadows", false);
        box.bind(() -> model[0], v -> model[0] = v);
        show(box);
        assertTrue(box.getValue());
        panel.click(box);
        assertFalse(model[0]);
        model[0] = true;
        panel.update();
        assertTrue(box.getValue());
    }

    @Test
    public void testSliderSnapsAndTakesKeys() {
        Slider slider = show(new Slider(0, 10, 2, 0));
        slider.css("width: 200px");
        slider.onChange(log::add);
        panel.update();
        panel.click(slider);
        assertEquals(List.of(slider.getValue()), log);
        assertEquals(0, slider.getValue() % 2);
        slider.setValue(4f);
        assertEquals(1, log.size(), "Only the user calls listeners");
        panel.key(KeyInput.KEY_RIGHT);
        assertEquals(6, slider.getValue());
    }

    // --------------------------------------------------------------- lists

    @Test
    public void testListOnlyMakesVisibleRows() {
        int[] made = {0};
        ListView<Integer> list = new ListView<>(() -> {
            made[0]++;
            return new Label("");
        }, (UiElement e, Integer i) -> ((Label) e).setText("Item " + i));
        list.setRowHeight(20).setItems(numbers(100_000)).css("width: 200px; height: 200px");
        show(list);
        assertTrue(made[0] >= 9 && made[0] <= 12, made[0] + " rows");
        list.reveal(50_000);
        panel.update(60);
        assertTrue(made[0] <= 14, made[0] + " rows");
        List<Object> texts = new ArrayList<>();
        list.depthFirstTraversal(s -> {
            if (s instanceof Label && list.getItemAt(s) != null) {
                texts.add(((Label) s).getText());
            }
        });
        assertTrue(texts.contains("Item 50000"), texts.toString());
    }

    @Test
    public void testListSelection() {
        ListView<Integer> list = ListView.ofText(String::valueOf);
        list.setRowHeight(20).setMultiple(true).setItems(numbers(100)).css("width: 200px; height: 200px");
        list.onSelect(s -> log.add(new ArrayList<>(s)));
        list.onOpen(i -> log.add("open " + i));
        show(list);
        float x = panel.left(list) + 40;
        float y = panel.top(list) + 12;
        panel.clickAt(x, y + 20, 0);
        panel.clickAt(x, y + 60, KeyEvent.SHIFT);
        assertEquals(List.of(1, 2, 3), list.getSelection());
        panel.clickAt(x, y + 40, KeyEvent.CTRL);
        assertEquals(List.of(1, 3), list.getSelection());
        panel.key(KeyInput.KEY_END);
        assertEquals(List.of(99), list.getSelection());
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("open 99", log.get(log.size() - 1));
        list.setItems(numbers(10));
        panel.update();
        assertEquals(List.of(), list.getSelection(), "Items that are gone are not selected");
    }

    @Test
    public void testTableSorts() {
        Table<String> table = new Table<>();
        table.column("Name", 100, s -> s, String::compareTo)
                .column("Length", 100, s -> String.valueOf(s.length()), (a, b) -> a.length() - b.length())
                .setRows(List.of("pear", "fig", "banana"));
        table.css("width: 300px; height: 200px");
        show(table);
        assertEquals(List.of("pear", "fig", "banana"), table.getList().getItems());
        table.sortBy(0, false);
        assertEquals(List.of("banana", "fig", "pear"), table.getList().getItems());
        table.sortBy(1, true);
        assertEquals(List.of("banana", "pear", "fig"), table.getList().getItems());
    }

    private Table<String[]> inventory(String[]... rows) {
        Table<String[]> table = new Table<>();
        table.column("Name", 100, row -> row[0], (a, b) -> a[0].compareTo(b[0])).editable((row, text) -> row[0] = text)
                .column("Kind", 100, row -> row[1], null)
                .column("Price", 100, row -> row[2], null).editable((row, text) -> {
                    if (text.matches("[0-9]+")) {
                        row[2] = text;
                    }
                }).setRows(List.of(rows));
        table.css("width: 260px; height: 200px");
        return show(table);
    }

    private float titleX(int column) {
        return panel.left(panel.find("table-title", column)) + 50;
    }

    @Test
    public void testTableCellsCanBeChanged() {
        String[] a = {"Axe", "Tool", "10"};
        String[] b = {"Bow", "Weapon", "20"};
        Table<String[]> table = inventory(a, b);
        List<Object> opened = new ArrayList<>();
        table.getList().onOpen(opened::add);
        float x = panel.left(panel.find("table-cell", 0)) + 20;
        float y = panel.top(table.getList()) + 8;
        panel.clickAt(x, y, 0);
        panel.getInput().pointerButton(0, true, x, 400 - y);
        panel.getInput().pointerButton(0, false, x, 400 - y);
        panel.update();
        assertEquals(List.of(), opened);
        assertNotNull(panel.find("text-field", 0));
        panel.type("Hammer");
        panel.key(KeyInput.KEY_TAB);
        assertEquals("Hammer", a[0]);
        panel.type("many");
        panel.key(KeyInput.KEY_TAB);
        assertEquals("10", a[2], "it was refused");
        panel.type("Sword");
        panel.key(KeyInput.KEY_ESCAPE);
        assertEquals("Bow", b[0]);
        assertEquals(Collections.singletonList(b), table.getList().getSelection());
        panel.key(KeyInput.KEY_F2);
        panel.type("Sword");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("Sword", b[0]);
        panel.key(KeyInput.KEY_UP);
        assertEquals(Collections.singletonList(a), table.getList().getSelection(), "the list has the focus again");
        assertNull(panel.find("text-field", 0));
    }

    @Test
    public void testTableColumnsMoveAndHide() {
        Table<String[]> table = inventory(new String[]{"Axe", "Tool", "10"});
        String first = table.saveColumns();
        assertEquals("100 shown - Name\n100 shown - Kind\n100 shown - Price\n", first);
        float y = panel.top(panel.find("table-title", 0)) + 8;
        panel.dragFrom(titleX(0), y, 110, 0);
        panel.update(2);
        assertTrue(table.saveColumns().startsWith("100 shown - Kind\n100 shown - Name"), table.saveColumns());
        assertTrue(titleX(1) < titleX(0));
        assertEquals(panel.left(panel.find("table-title", 0)), panel.left(panel.find("table-cell", 0)), 0.5f);
        table.setColumnShown(1, false);
        table.sortBy(0, true);
        panel.update(2);
        String changed = table.saveColumns();
        assertEquals("100 hidden - Kind\n100 shown down Name\n100 shown - Price\n", changed);
        table.restoreColumns(first + "nonsense\n");
        assertTrue(table.isColumnShown(1));
        table.restoreColumns(changed);
        assertEquals(changed, table.saveColumns());
    }

    @Test
    public void testPinnedColumnStaysInPlace() {
        Table<String[]> table = inventory(new String[]{"Axe", "Tool", "10"}).setPinned(1);
        panel.update(2);
        float name = panel.left(panel.find("table-cell", 0));
        float kind = panel.left(panel.find("table-cell", 1));
        table.getList().scrollTo(30, 0);
        panel.update(60);
        assertEquals(name, panel.left(panel.find("table-cell", 0)), 0.5f);
        assertEquals(name, panel.left(panel.find("table-title", 0)), 0.5f);
        assertEquals(kind - 30, panel.left(panel.find("table-cell", 1)), 0.5f);
    }

    @Test
    public void testTableSearch() {
        String[] a = {"Axe", "Tool", "10"};
        String[] b = {"Bow", "Weapon", "20"};
        Table<String[]> table = inventory(a, b);
        table.search("WEA");
        assertEquals(Collections.singletonList(b), table.getList().getItems());
        table.search("");
        assertEquals(List.of(a, b), table.getList().getItems());
        table.setFilter(row -> row[2].equals("10"));
        assertEquals(Collections.singletonList(a), table.getList().getItems());
    }

    @Test
    public void testAnotherTreeForgetsExpandedItems() {
        TreeView<String> tree = new TreeView<>(s -> s.length() < 3 ? List.of(s + "a", s + "b") : List.of(), s -> s);
        List<String> roots = new ArrayList<>(List.of("x"));
        tree.setRoots(roots);
        tree.setExpanded("x", true);
        tree.setExpanded("xa", true);
        tree.setExpanded("x", false);
        roots.add("y");
        tree.setRoots(roots);
        assertTrue(tree.isExpanded("xa"), "It is the same tree with one more item");
        // Items of the next tree can be expanded before it is shown.
        tree.setExpanded("z", true);
        tree.setRoots(List.of("z"));
        assertEquals(List.of("z", "za", "zb"), tree.getList().getItems());
        assertFalse(tree.isExpanded("x"));
        assertFalse(tree.isExpanded("xa"));
        // A part of the same tree keeps what is open in it.
        tree.setExpanded("za", true);
        tree.setRoots(List.of("za"));
        assertEquals(List.of("za", "zaa", "zab"), tree.getList().getItems());
    }

    @Test
    public void testItemsExpandedBeforeTheFirstTreeStay() {
        TreeView<String> tree = new TreeView<>(s -> s.length() < 3 ? List.of(s + "a", s + "b") : List.of(), s -> s);
        tree.setExpanded("xa", true);
        tree.setRoots(List.of("x"));
        tree.setExpanded("x", true);
        assertEquals(List.of("x", "xa", "xaa", "xab", "xb"), tree.getList().getItems());
    }

    private WeakReference<Node> openAndClose(TreeView<Spatial> tree, boolean click) {
        Node scene = new Node("old");
        Node in = new Node("in");
        in.attachChild(new Node("leaf"));
        scene.attachChild(in);
        tree.setRoots(List.of(scene));
        // One that is not visible, and then all.
        tree.setExpanded(in, true);
        tree.setExpanded(scene, true);
        panel.update(2);
        if (click) {
            panel.clickAt(panel.left(tree) + 80, panel.top(tree) + 13, 0);
            assertEquals(List.of(scene), tree.getList().getSelection());
        } else {
            tree.setSelection(List.of(in));
        }
        tree.setRoots(List.of(new Node("new")));
        // The mouse has to leave the row, as its target is remembered too.
        panel.getInput().pointerMoved(790, 10);
        panel.update(3);
        return new WeakReference<>(scene);
    }

    @Test
    public void testAClosedTreeIsFreed() throws InterruptedException {
        for (boolean click : new boolean[]{false, true}) {
            TreeView<Spatial> tree = new TreeView<>(
                    s -> s instanceof Node ? ((Node) s).getChildren() : List.of(), Spatial::getName);
            tree.css("width: 200px; height: 200px");
            show(tree);
            WeakReference<Node> scene = openAndClose(tree, click);
            for (int i = 0; i < 50 && scene.get() != null; i++) {
                System.gc();
                Thread.sleep(20);
            }
            assertNull(scene.get(), click ? "after a click" : "after a selection");
            tree.removeFromParent();
        }
    }

    @Test
    public void testTreeExpands() {
        TreeView<String> tree = new TreeView<>(s -> s.length() < 3 ? List.of(s + "a", s + "b") : List.of(), s -> s);
        tree.setRoots(List.of("x")).css("width: 200px; height: 200px");
        show(tree);
        assertEquals(List.of("x"), tree.getList().getItems());
        tree.reveal("xab");
        assertEquals(List.of("x", "xa", "xaa", "xab", "xb"), tree.getList().getItems());
        tree.setExpanded("xa", false);
        assertEquals(List.of("x", "xa", "xb"), tree.getList().getItems());
    }

    // ------------------------------------------------------------ overlays

    @Test
    public void testDropdownPicksWithMouseAndKeys() {
        Dropdown<String> drop = show(new Dropdown<>(List.of("Low", "Medium", "High"), "Low", s -> s));
        drop.onChange(log::add);
        panel.click(drop);
        panel.key(KeyInput.KEY_DOWN);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("Medium", drop.getValue());
        panel.click(drop);
        panel.click(panel.find("option", 2));
        assertEquals(List.of("Medium", "High"), log);
        panel.update();
        assertNull(panel.find("option", 0));
        panel.click(drop);
        assertNotNull(panel.find("option", 0));
        panel.clickAt(590, 390, 0);
        panel.update();
        assertNull(panel.find("option", 0), "A click beside it closes it");
        assertEquals("High", drop.getValue());
    }

    @Test
    public void testMenuRunsActionsAndNests() {
        UiAction save = new UiAction("Save", () -> log.add("save"));
        Menu more = new Menu().add("Export", () -> log.add("export"));
        Menu menu = new Menu().add(save).addSeparator().addMenu("More", more);
        Button button = show(new Button("Open"));
        menu.openAt(button, 5, 5);
        panel.update();
        panel.key(KeyInput.KEY_DOWN);
        panel.click(panel.find("menu-item", 0));
        assertEquals(List.of("save"), log);
        assertFalse(menu.isOpen());
        menu.openAt(button, 5, 5);
        panel.update();
        panel.click(panel.find("menu-item", 1));
        panel.update();
        assertTrue(more.isOpen());
        panel.key(KeyInput.KEY_ESCAPE);
        assertFalse(more.isOpen());
        assertTrue(menu.isOpen());
    }

    @Test
    public void testModalWindow() {
        Button behind = show(new Button("Behind"));
        behind.onClick(e -> log.add("behind"));
        behind.getRoot().getContext().getInput().setFocus(behind, false);
        Button ok = new Button("OK");
        Window window = new Window("Question");
        window.getContent().add(ok);
        window.onClose(() -> log.add("closed"));
        window.openModal(panel.getRoot());
        panel.update();
        panel.click(behind);
        assertEquals(List.of(), log);
        ok.onClick(e -> window.close());
        panel.click(ok);
        assertEquals(List.of("closed"), log);
        assertSame(behind, panel.getInput().getFocus());
        panel.click(behind);
        assertEquals(List.of("closed", "behind"), log);
    }

    @Test
    public void testTabs() {
        AtomicReference<TabPane.Tab> closed = new AtomicReference<>();
        TabPane tabs = new TabPane().tab("One", new Label("1")).tab("Two", new Label("2"));
        tabs.onCloseTab(closed::set);
        show(tabs);
        TabPane.Tab two = tabs.getTabs().get(1);
        panel.click(panel.find("tab", 1));
        assertSame(two, tabs.getSelected());
        assertTrue(two.getContent().getWidth() > 0);
        tabs.removeTab(two);
        assertEquals("One", tabs.getSelected().getTitle());
    }
}
