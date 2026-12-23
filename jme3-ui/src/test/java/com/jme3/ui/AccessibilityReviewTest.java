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
package com.jme3.ui;

import static org.junit.jupiter.api.Assertions.*;

import com.jme3.input.KeyInput;
import com.jme3.math.ColorRGBA;
import com.jme3.ui.editor.PropertyPanel;
import com.jme3.ui.game.*;
import com.jme3.ui.style.*;
import com.jme3.ui.widget.*;

import org.junit.jupiter.api.*;

import java.time.LocalTime;
import java.util.*;

/** Tests from the review of the narrator and the settings for everybody. */
public class AccessibilityReviewTest {
    private final List<String> spoken = new ArrayList<>();

    /** What a voice that needs 1.5 seconds for each text could finish, or is still to say. */
    private final List<String> heard = new ArrayList<>();

    private final Deque<String> queue = new ArrayDeque<>();
    private float left;
    private TestPanel panel;
    private UiContext context;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 800, 600);
        context = panel.getRoot().getContext();
        context.setNarrator(
                new Narrator(
                        new Speech() {
                            @Override
                            public void speak(String text, boolean interrupt) {
                                spoken.add((interrupt ? "" : "+") + text);
                                if (interrupt) {
                                    queue.clear();
                                }
                                if (queue.isEmpty()) left = 1.5f;
                                queue.add(text);
                            }

                            @Override
                            public void stop() {
                                queue.clear();
                            }
                        }));
    }

    private void run(int frames) {
        for (int i = 0; i < frames; i++) {
            panel.update();
            left -= 0.02f;
            if (left <= 0 && !queue.isEmpty()) {
                heard.add(queue.poll());
                left = 1.5f;
            }
        }
    }

    private <T extends UiElement> T show(T e) {
        panel.getRoot().add(e);
        panel.update(3);
        return e;
    }

    private String focus(UiElement s) {
        spoken.clear();
        panel.getInput().setFocus(s, true);
        panel.update(3);
        return String.join(" | ", spoken);
    }

    private void point(UiElement e) {
        panel.getInput().pointerMoved(panel.left(e) + 5, 600 - panel.top(e) - 5);
    }

    // ---- what cuts off what
    @Test
    public void problemIsHeard() {
        TextField f = show(new TextField(""));
        f.setCheck(t -> t.contains("x") ? "No x here" : null);
        focus(f);
        run(200);
        heard.clear();
        spoken.clear();
        panel.type("x");
        run(300);
        assertTrue(heard.contains("No x here"), spoken + " heard " + heard);
    }

    @Test
    public void messageIsHeardWhenADialogCloses() {
        Button b = show(new Button("Delete"));
        Notifications n = show(new Notifications());
        focus(b);
        MessageBox box = new MessageBox(MessageKind.QUESTION, "Delete", "Sure?");
        box.option("Yes", () -> n.show(MessageKind.SUCCESS, null, "Deleted 3 files")).cancel("No");
        box.openModal(panel.getRoot());
        run(200);
        spoken.clear();
        panel.click(panel.find("dialog-buttons", 0).getElements().get(0));
        if (!spoken.toString().contains("Deleted"))
            panel.click(panel.find("dialog-buttons", 0).getElements().get(1));
        run(300);
        assertTrue(heard.contains("Deleted 3 files"), spoken + " heard " + heard);
    }

    @Test
    public void restingPointerDoesNotCutOffADialog() {
        UiElement whole = show(new UiElement().css("size: 800px 600px"));
        Button b = new Button("Open");
        whole.add(b);
        panel.update(3);
        // The pointer lies in the middle, and the user works with the keyboard.
        String text =
                "This can't be undone. The pointer rests on this long text, which has many words,"
                    + " so it has two lines.";
        MessageBox first = new MessageBox(MessageKind.WARNING, "Delete", text);
        first.option("Delete it", () -> {}).cancel("Keep it");
        first.openModal(panel.getRoot());
        panel.update(3);
        UiElement message = panel.find("message-content", 0);
        float x = panel.left(message) + 20, y = 600 - panel.top(message) - 15;
        first.close();
        panel.update(3);
        panel.getInput().pointerMoved(x, y);
        focus(b);
        run(200);
        spoken.clear();
        heard.clear();
        MessageBox box = new MessageBox(MessageKind.WARNING, "Delete", text);
        box.option("Delete it", () -> {}).cancel("Keep it");
        box.openModal(panel.getRoot());
        run(300);
        assertTrue(
                heard.stream().anyMatch(s -> s.startsWith("Delete, This")),
                spoken + " heard " + heard);
    }

    @Test
    public void restingPointerDoesNotCutOffTheListItem() {
        ListView<String> list = ListView.ofText((String s) -> s);
        List<String> items = new ArrayList<>();
        for (int i = 1; i <= 100; i++) items.add("Item " + i);
        list.setItems(items).css("width: 200px; height: 100px");
        show(list);
        panel.getInput().pointerMoved(100, 600 - 40);
        list.setSelection(List.of("Item 1"));
        focus(list);
        run(200);
        heard.clear();
        spoken.clear();
        panel.key(KeyInput.KEY_PGDN);
        run(300);
        assertTrue(heard.stream().anyMatch(s -> s.contains("of 100")), spoken + " heard " + heard);
    }

    @Test
    public void optionsOfASearchAreNotQueued() {
        List<String> o = new ArrayList<>();
        for (int i = 1; i <= 20; i++) o.add("Option " + i);
        Dropdown<String> d = show(new Dropdown<>(o, "Option 1", s -> s));
        panel.click(d);
        run(100);
        spoken.clear();
        for (int i = 0; i < 8; i++) {
            panel.key(KeyInput.KEY_DOWN);
            panel.update();
        }
        assertTrue(queue.size() <= 2, queue.toString());
    }

    // ---- typing
    @Test
    public void wordsOfAnInputMethodDoNotReadEverything() {
        TextArea t = show(new TextArea("A long text that the user has written before. "));
        focus(t);
        t.select(t.getValue().length(), t.getValue().length());
        run(20);
        spoken.clear();
        panel.type("\u4f60\u597d");
        run(20);
        assertEquals(List.of("\u4f60\u597d"), spoken);
    }

    private String down(String code) {
        CodeEditor c = show(new CodeEditor(code));
        c.css("size: 300px 200px");
        focus(c);
        spoken.clear();
        panel.key(KeyInput.KEY_DOWN);
        run(30);
        return String.join(" | ", spoken);
    }

    @Test
    public void codeLineThatDiffersByALetter() {
        assertEquals("in", down("i\nin"));
    }

    @Test
    public void codeEmptyLineAfterABracket() {
        assertEquals("empty", down("}\n\nint b;"));
    }

    @Test
    public void codeLineWithTheSameText() {
        assertEquals("}", down("}\n}\n"));
    }

    @Test
    public void numberFieldNamedWhenClicked() {
        NumberField n = new NumberField(4);
        show(new UiElement().css("width: 200px").add(new Label("Volume"), n));
        spoken.clear();
        panel.click(n);
        run(40);
        assertTrue(spoken.stream().anyMatch(s -> s.contains("Volume")), spoken.toString());
    }

    @Test
    public void dateTimeFieldHasItsLabel() {
        DateTimeField f = new DateTimeField(java.time.LocalDateTime.of(2026, 1, 2, 3, 4));
        show(new UiElement().add(new Label("Start"), f));
        String s = focus(f.getDateField());
        assertTrue(s.contains("Start"), s);
    }

    // ---- names and values
    @Test
    public void textOfAPropertyIsTold() {
        PropertyPanel p = new PropertyPanel();
        p.row("Vertices", new Label("1,234"));
        show(new UiElement().addClass("card").add(p.css("width: 400px")));
        spoken.clear();
        point(p.getElements().get(0).getElements().get(1));
        run(30);
        assertTrue(spoken.toString().contains("1,234"), spoken.toString());
    }

    @Test
    public void buttonOfAPropertyIsTold() {
        PropertyPanel p = new PropertyPanel();
        Button b = new Button("Bake");
        p.row("Light map", b);
        show(p.css("width: 400px"));
        String s = focus(b);
        assertTrue(s.contains("Bake"), s);
    }

    @Test
    public void mixedSwitch() {
        Switch s = show(new Switch("Sound", false));
        s.setMixed(true);
        assertFalse(focus(s).contains("off"), String.join("|", spoken));
    }

    @Test
    public void hiddenSecondsAreNotTold() {
        TimeField t = show(new TimeField(LocalTime.of(8, 30, 17)).setLocale(Locale.UK));
        assertFalse(focus(t).contains("17"), String.join("|", spoken));
    }

    // ---- larger texts
    private ListView<String> tiles() {
        ListView<String> list = ListView.ofText((String s) -> s);
        List<String> items = new ArrayList<>();
        for (int i = 1; i <= 100; i++) items.add("Item " + i);
        list.setItems(items).setTiles(100, 50).css("width: 420px; height: 200px");
        return show(list);
    }

    private int across() {
        float top = panel.top(panel.find("list-row", 0));
        int n = 0;
        for (int i = 0; panel.find("list-row", i) != null; i++)
            n += panel.top(panel.find("list-row", i)) == top ? 1 : 0;
        return n;
    }

    @Test
    public void tilesAreCountedAgain() {
        tiles();
        int before = across();
        context.setTextScale(2);
        panel.update(3);
        assertEquals(2, across());
    }

    @Test
    public void tilesAreCountedAgainWhenOnlyTheWidthChanges() {
        ListView<String> l = tiles();
        l.setTiles(100, 4);
        panel.update(3);
        context.setTextScale(1.1f);
        panel.update(3);
        assertEquals(3, across());
    }

    @Test
    public void selectionStaysInView() {
        ListView<String> list = ListView.ofText((String s) -> s);
        List<String> items = new ArrayList<>();
        for (int i = 1; i <= 100; i++) items.add("Item " + i);
        list.setItems(items).css("width: 200px; height: 100px");
        show(list);
        list.setSelection(List.of("Item 1"));
        focus(list);
        for (int i = 0; i < 49; i++) panel.key(KeyInput.KEY_DOWN);
        run(100);
        context.setTextScale(1.5f);
        run(100);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; panel.find("list-row", i) != null; i++)
            sb.append(Narrator.textIn(panel.find("list-row", i))).append("; ");
        assertTrue(sb.toString().contains("Item 50"), sb.toString());
    }

    @Test
    public void narrowColumnKeepsItsWidth() {
        Table<String> t = new Table<>();
        t.column("A", 40, s -> s, null).column("B", 100, s -> s, null);
        t.setRows(List.of("x")).css("size: 500px 200px");
        show(t);
        context.setTextScale(1.5f);
        panel.update(3);
        panel.drag(panel.find("table-grip", 0), -15, 0);
        panel.update(3);
        float w = panel.find("table-title", 0).getWidth();
        t.restoreColumns(t.saveColumns());
        panel.update(3);
        assertEquals(w, panel.find("table-title", 0).getWidth(), 1.5f);
    }

    @Test
    public void largeDialogFits() {
        context.setTextScale(2);
        MessageBox box = new MessageBox(MessageKind.WARNING, "Delete", "This can't be undone.");
        box.option("Delete it", () -> {}).cancel("Keep it");
        box.openModal(panel.getRoot());
        panel.update(3);
        assertTrue(
                panel.left(box) >= 0 && panel.left(box) + box.getWidth() <= 800,
                panel.left(box) + " " + box.getWidth());
    }

    @Test
    public void richTextStaysInOneLine() {
        StringBuilder bad = new StringBuilder();
        for (int i = 10; i <= 40; i++) {
            context.setTextScale(i / 20f + 0.5f);
            for (String text : List.of("Medium", "Low quality", "Very <b>high</b> detail")) {
                RichText r = new RichText(text);
                UiElement row =
                        show(
                                new UiElement()
                                        .css("flex-direction: row; align-items: start")
                                        .add(
                                                new UiElement()
                                                        .css("align-items: start; padding: 0.37px")
                                                        .add(r)));
                if (r.getHeight() > size(r) * 1.7f)
                    bad.append(context.getTextScale()).append(' ').append(text).append("; ");
                row.removeFromParent();
            }
        }
        assertEquals("", bad.toString());
    }

    // ---- the caret
    @Test
    public void lettersAreToldWhenTheCaretMoves() {
        TextArea t = show(new TextArea("ab\nnext"));
        t.css("size: 300px 100px");
        focus(t);
        t.select(0, 0);
        panel.update();
        spoken.clear();
        for (int key :
                new int[] {
                    KeyInput.KEY_RIGHT,
                    KeyInput.KEY_RIGHT,
                    KeyInput.KEY_LEFT,
                    KeyInput.KEY_DOWN,
                    KeyInput.KEY_END
                }) {
            panel.key(key);
            panel.update(20);
        }
        assertEquals(List.of("b", "new line", "b", "next"), spoken);
    }

    @Test
    public void lettersOfAPasswordAreNotToldWhenTheCaretMoves() {
        TextField t = show(new TextField("secret").setPassword(true));
        focus(t);
        spoken.clear();
        panel.key(KeyInput.KEY_LEFT);
        panel.update(20);
        assertEquals(List.of(), spoken);
    }

    private static float size(UiElement e) {
        return e.getStyle(Styles.FONT_SIZE).getValue();
    }

    // ---- less motion
    @Test
    public void typedOutTextIsShownAtOnce() {
        context.setReducedMotion(true);
        RichText t = show(new RichText("A sentence of a character."));
        t.typeOut(10, null);
        panel.update(3);
        assertFalse(t.isTypingOut());
    }

    // ---- high contrast
    private static float luminance(ColorRGBA c) {
        ColorRGBA l = new ColorRGBA();
        l.setAsSrgb(c.r, c.g, c.b, 1);
        return 0.2126f * l.r + 0.7152f * l.g + 0.0722f * l.b;
    }

    private static ColorRGBA over(ColorRGBA below, ColorRGBA c, float a) {
        return new ColorRGBA(
                below.r + (c.r - below.r) * a,
                below.g + (c.g - below.g) * a,
                below.b + (c.b - below.b) * a,
                1);
    }

    private void contrasts(
            UiElement e, ColorRGBA below, float opacity, String state, Map<String, String> bad) {
        if (!e.isShown()) return;
        opacity *= e.getStyle(Styles.OPACITY);
        Paint p = e.getStyle(Styles.BACKGROUND);
        if (p.isVisible()) below = over(below, p.getStart(), p.getStart().a * opacity);
        if (e instanceof Label && !((Label) e).getText().isEmpty()) {
            ColorRGBA c = e.getStyle(Styles.COLOR);
            ColorRGBA ink = over(below, c, c.a * opacity);
            float x = luminance(ink), y = luminance(below);
            float ratio = (Math.max(x, y) + 0.05f) / (Math.min(x, y) + 0.05f);
            if (ratio < 4.5f) {
                String path = "";
                for (UiElement q = e;
                        q != null && q.getParentElement() != null;
                        q = q.getParentElement()) path = q.getTypes() + path;
                bad.putIfAbsent(path + " " + ((Label) e).getText(), state + " " + ratio);
            }
        }
        for (UiElement c : e.getElements()) contrasts(c, below, opacity, state, bad);
    }

    private static void all(UiElement e, List<UiElement> out) {
        out.add(e);
        for (UiElement c : e.getElements()) all(c, out);
    }

    @Test
    public void highContrastIsHighEverywhere() {
        context.setHighContrast(true);
        context.setReducedMotion(true);
        List<UiElement> widgets = new ArrayList<>();
        widgets.add(new Button("b"));
        for (String c : List.of("primary", "danger", "quiet"))
            widgets.add(new Button("b " + c).addClass(c));
        widgets.add(new CheckBox("c", true));
        widgets.add(new Switch("s", true));
        widgets.add(new RadioGroup<>(1).option(1, "one").option(2, "two"));
        widgets.add(new RadioGroup<>(1).option(1, "one").option(2, "two").addClass("segmented"));
        widgets.add(new NumberField(1).setPrefix("X").addClass("x"));
        widgets.add(new Dropdown<>(List.of("p"), "p", s -> s));
        widgets.add(new DateField(java.time.LocalDate.of(2026, 1, 2)));
        widgets.add(
                new CalendarView(java.time.LocalDate.of(2026, 1, 2))
                        .setRange(
                                java.time.LocalDate.of(2026, 1, 1),
                                java.time.LocalDate.of(2026, 1, 20)));
        widgets.add(new TabPane().tab("A", new Label("a")).tab("B", new Label("b")));
        widgets.add(new Window("w"));
        ListView<String> l = ListView.ofText((String s) -> s);
        l.setItems(List.of("l1", "l2")).css("size: 100px 80px");
        l.setSelection(List.of("l1"));
        widgets.add(l);
        Table<String> t = new Table<>();
        t.column("T", 60, s -> s, Comparator.naturalOrder()).column("U", 60, s -> s, null);
        t.setRows(List.of("t1", "t2", "t3")).css("size: 200px 120px");
        widgets.add(t);
        widgets.add(
                new UiElement("popup")
                        .add(
                                new UiElement("menu-item")
                                        .add(
                                                new Label("m"),
                                                new Label("Ctrl").addClass("shortcut"))));
        widgets.add(new UiElement("popup").add(new UiElement("option").add(new Label("o"))));
        widgets.add(
                new UiElement("menu-bar").add(new UiElement("menu-title").add(new Label("mt"))));
        widgets.add(new UiElement("table-group").add(new Label("tg")));
        widgets.add(
                new UiElement("tag")
                        .add(new Label("tag"), new UiElement("tag-close").add(new Label("x"))));
        widgets.add(new UiElement("tool-bar").add(new Button("tb")));
        widgets.add(new UiElement("timeline").add(new UiElement("track").add(new Label("tr"))));
        widgets.add(
                new UiElement("graph-node").add(new UiElement("node-title").add(new Label("nt"))));
        widgets.add(new RichText("a <code>k</code>"));
        widgets.add(new UiElement("legend-item").add(new Label("li")));
        widgets.add(new UiElement("section-title").add(new Label("st")));
        widgets.add(new UiElement("status-bar").add(new Label("sb")));
        for (UiElement w : widgets) panel.getRoot().add(w);
        panel.update(5);
        Map<String, String> bad = new TreeMap<>();
        String[] states = {
            "",
            "hover",
            "pressed",
            "checked",
            "selected",
            "focus",
            "focus-visible",
            "lit",
            "open",
            "disabled",
            "invalid",
            "mixed",
            "checked hover",
            "selected hover",
            "checked pressed",
            "selected focus",
            "selected disabled",
            "checked disabled",
            "hover focus",
            "lit checked",
            "today",
            "outside",
            "off",
            "listening",
            "drop",
            "odd",
            "dragging",
            "empty",
            "current"
        };
        for (UiElement w : widgets) {
            List<UiElement> parts = new ArrayList<>();
            all(w, parts);
            for (UiElement part : parts) {
                for (String s : states) {
                    if (part.getTypes().contains("menu-item") && s.contains("lit")) continue;
                    List<String> set = new ArrayList<>();
                    for (String one : s.split(" "))
                        if (!one.isEmpty() && !part.hasState(one)) {
                            part.setState(one, true);
                            set.add(one);
                        }
                    panel.getRoot().update(0);
                    contrasts(w, ColorRGBA.Black, 1, part.getTypes() + ":" + s, bad);
                    for (String one : set) part.setState(one, false);
                }
            }
        }
        assertEquals(Map.of(), bad);
    }
}
