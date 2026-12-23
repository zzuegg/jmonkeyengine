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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.ui.editor.PropertyPanel;
import com.jme3.ui.event.Interaction;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.CheckBox;
import com.jme3.ui.widget.CodeEditor;
import com.jme3.ui.widget.ColorField;
import com.jme3.ui.widget.DateField;
import com.jme3.ui.widget.Dropdown;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.ListView;
import com.jme3.ui.widget.MessageBox;
import com.jme3.ui.widget.MessageKind;
import com.jme3.ui.widget.Notifications;
import com.jme3.ui.widget.RadioGroup;
import com.jme3.ui.widget.RangeSlider;
import com.jme3.ui.widget.RichText;
import com.jme3.ui.widget.Slider;
import com.jme3.ui.widget.Switch;
import com.jme3.ui.widget.TabPane;
import com.jme3.ui.widget.Table;
import com.jme3.ui.widget.TextField;
import com.jme3.ui.widget.Tooltip;
import com.jme3.ui.widget.TreeView;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Tests what is spoken. */
public class NarratorTest {

    private final List<String> spoken = new ArrayList<>();
    private TestPanel panel;
    private Narrator narrator;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 600, 500);
        narrator =
                new Narrator(
                        new Speech() {
                            @Override
                            public void speak(String text, boolean interrupt) {
                                spoken.add((interrupt ? "" : "+") + text);
                            }

                            @Override
                            public void stop() {
                                spoken.add("(stop)");
                            }
                        });
        panel.getRoot().getContext().setNarrator(narrator);
    }

    private <T extends UiElement> T show(T e) {
        panel.getRoot().add(e);
        panel.update(3);
        return e;
    }

    /** Gives something the focus and returns all that is spoken. */
    private String focus(Spatial s) {
        spoken.clear();
        panel.getInput().setFocus(s, true);
        panel.update(3);
        return String.join(" | ", spoken);
    }

    private String key(int key) {
        spoken.clear();
        panel.key(key, 0);
        panel.update(40);
        return String.join(" | ", spoken);
    }

    @Test
    public void testSimpleWidgets() {
        assertEquals("Save, button", focus(show(new Button("Save"))));
        assertEquals("Shadows, check box, checked", focus(show(new CheckBox("Shadows", true))));
        assertEquals("not checked", key(KeyInput.KEY_SPACE));
        assertEquals("Sound, switch, off", focus(show(new Switch("Sound", false))));
        assertEquals("on", key(KeyInput.KEY_SPACE));
        Button off = show(new Button("Upload"));
        off.setEnabled(false);
        assertEquals("Upload, button, not available", narrator.describe(off));
    }

    @Test
    public void testIconButtonsAreNamedByTheirTooltip() {
        Button play = show(new Button(""));
        play.add(new Icon("play"));
        Tooltip.attach(play, "Play");
        assertEquals("Play, button", focus(play));
        Button save = show(new Button("Save"));
        Tooltip.attach(save, "Writes the scene to a file");
        assertEquals("Save, button, Writes the scene to a file", focus(save));
    }

    @Test
    public void testLabelBeforeAValueIsItsName() {
        Slider slider = new Slider(0, 10, 1, 4);
        show(new UiElement().addClass("row").add(new Label("Volume"), slider));
        assertEquals("Volume, slider, 4", focus(slider));
        assertEquals("5", key(KeyInput.KEY_RIGHT));
    }

    @Test
    public void testFastChangesAreToldOnceTheyStop() {
        Slider slider = show(new Slider(0, 100, 1, 0));
        focus(slider);
        spoken.clear();
        for (int i = 1; i <= 30; i++) {
            slider.setValue((float) i);
            panel.update();
        }
        assertEquals(List.of(), spoken);
        panel.update(20);
        assertEquals(List.of("30"), spoken);
    }

    @Test
    public void testRangeSliderNamesItsEnds() {
        RangeSlider range = new RangeSlider(0, 10, 1, 2, 8);
        range.css("width: 200px");
        show(new UiElement().addClass("row").add(new Label("Size"), range));
        assertEquals("Size, smallest, slider, 2", focus(panel.find("thumb", 0)));
        assertEquals("Size, largest, slider, 8", focus(panel.find("thumb", 1)));
    }

    @Test
    public void testTypingIsSpokenByLetter() {
        TextField field = show(new TextField("cat"));
        field.setPlaceholder("Animal");
        assertEquals("Animal, text field, cat", focus(field));
        field.select(3, 3);
        spoken.clear();
        panel.type("s");
        panel.update();
        panel.type(" ");
        panel.update();
        panel.key(KeyInput.KEY_BACK, 0);
        panel.update();
        panel.type("\uD83D\uDC31");
        panel.update();
        assertEquals(List.of("s", "space", "space", "\uD83D\uDC31"), spoken);
        spoken.clear();
        field.setValue("");
        panel.update(20);
        assertEquals(List.of("empty"), spoken);
    }

    @Test
    public void testPasswordsStaySecret() {
        TextField field = show(new TextField("secret").setPassword(true));
        assertEquals("text field", focus(field));
        spoken.clear();
        panel.type("x");
        panel.update(20);
        assertEquals(List.of(), spoken);
    }

    @Test
    public void testCodeIsReadByLine() {
        CodeEditor code = show(new CodeEditor("int a;\nint b;\n"));
        code.css("width: 300px; height: 200px");
        assertEquals("code editor, int a;", focus(code));
        assertEquals("int b;", key(KeyInput.KEY_DOWN));
        assertEquals("empty", key(KeyInput.KEY_DOWN));
    }

    @Test
    public void testListTellsItemAndPlace() {
        ListView<String> list = ListView.ofText((String s) -> s);
        list.css("width: 200px; height: 100px");
        List<String> items = new ArrayList<>();
        for (int i = 1; i <= 100; i++) {
            items.add("Item " + i);
        }
        show(list.setItems(items));
        assertEquals("list", focus(list));
        list.setSelection(List.of("Item 3"));
        assertEquals("Item 4, 4 of 100", key(KeyInput.KEY_DOWN));
        assertEquals("Item 100, 100 of 100", key(KeyInput.KEY_END));
        assertEquals(
                "list, empty", focus(show(ListView.ofText((String s) -> s).css("height: 50px"))));
    }

    @Test
    public void testTreeTellsWhatIsOpen() {
        TreeView<String> tree =
                new TreeView<>(s -> s.equals("Scene") ? List.of("Lamp") : List.of(), s -> s);
        tree.setRoots(List.of("Scene")).css("width: 200px; height: 100px");
        show(tree);
        tree.setSelection(List.of("Scene"));
        assertEquals("list, Scene, collapsed, 1 of 1", focus(tree.getList()));
        assertEquals("Scene, expanded, 1 of 2", key(KeyInput.KEY_RIGHT));
    }

    @Test
    public void testTableTellsTheWholeRow() {
        Table<String> table = new Table<>();
        table.column("Name", 100, s -> s, null).column("Letters", 100, s -> "" + s.length(), null);
        table.setRows(List.of("Oak", "Birch")).css("width: 300px; height: 150px");
        show(table);
        table.getList().setSelection(List.of("Birch"));
        assertEquals("list, Birch, 5, 2 of 2", focus(table.getList()));
    }

    @Test
    public void testDropdownTellsItsOptions() {
        Dropdown<String> box = show(new Dropdown<>(List.of("Low", "High"), "Low", s -> s));
        assertEquals("drop-down list, Low", focus(box));
        spoken.clear();
        panel.click(box);
        panel.update(20);
        assertEquals("Low, option, chosen", spoken.get(0));
        assertEquals("High, option", key(KeyInput.KEY_DOWN));
        assertEquals("drop-down list, High", key(KeyInput.KEY_RETURN));
    }

    @Test
    public void testChoicesAndTabs() {
        RadioGroup<Integer> group = show(new RadioGroup<>(1).option(1, "Low").option(2, "High"));
        assertEquals("Low, radio button, chosen", focus(group.getElements().get(0)));
        show(new TabPane().tab("Scene", new Label("a")).tab("Game", new Label("b")));
        assertEquals("Scene, tab, chosen", focus(panel.find("tab", 0)));
        assertEquals("Game, tab", focus(panel.find("tab", 1)));
    }

    @Test
    public void testPropertiesAreNamedByTheirRow() {
        PropertyPanel properties = new PropertyPanel();
        Vector3f place = new Vector3f(1, 2, 3);
        properties
                .section("Object")
                .vector("Position", 0.1, () -> place, place::set)
                .row("Color", new ColorField(new ColorRGBA(1, 0.5f, 0, 1)));
        show(properties.css("width: 400px"));
        assertEquals("Object, section, expanded", focus(panel.find("section-title", 0)));
        assertEquals("collapsed", key(KeyInput.KEY_SPACE));
        key(KeyInput.KEY_SPACE);
        assertEquals("Position, X, number field, 1", focus(panel.find("number-field", 0)));
        assertEquals("Y, number field, 2", focus(panel.find("number-field", 1)));
        assertEquals("Color, color, #ff8000", focus(panel.find("color-button", 0)));
    }

    @Test
    public void testDatesAreWords() {
        DateField date = show(new DateField(LocalDate.of(2026, 12, 23)).setLocale(Locale.UK));
        String text = focus(date);
        assertTrue(text.startsWith("date, Wednesday") && text.contains("23 December 2026"), text);
    }

    @Test
    public void testDialogTellsItsTitleAndMessage() {
        MessageBox box = new MessageBox(MessageKind.WARNING, "Delete", "This can't be undone.");
        box.option("Delete it", () -> {}).cancel("Keep it");
        spoken.clear();
        box.openModal(panel.getRoot());
        panel.update(20);
        assertEquals(1, spoken.size(), spoken.toString());
        assertTrue(spoken.get(0).startsWith("Delete, This can't be undone., "), spoken.toString());
        assertTrue(spoken.get(0).endsWith("it, button"), spoken.toString());
    }

    @Test
    public void testMessagesDoNotInterrupt() {
        Notifications messages = show(new Notifications());
        spoken.clear();
        messages.show(MessageKind.SUCCESS, "Saved", "The scene is in the file.");
        assertEquals(List.of("+Saved, The scene is in the file."), spoken);
    }

    @Test
    public void testPointerTellsTextsAndWidgets() {
        Label label = new Label("Only a text");
        show(new UiElement().addClass("card").add(label));
        Button button = show(new Button("Play"));
        spoken.clear();
        panel.getInput().pointerMoved(panel.left(label) + 5, 500 - panel.top(label) - 5);
        panel.update(20);
        panel.getInput().pointerMoved(panel.left(button) + 15, 500 - panel.top(button) - 15);
        panel.update(20);
        assertEquals(List.of("Only a text", "Play, button"), spoken);
        // The click says nothing new.
        spoken.clear();
        narrator.setFollowsPointer(false);
        panel.getInput().pointerMoved(panel.left(label) + 5, 500 - panel.top(label) - 5);
        panel.update(20);
        assertEquals(List.of(), spoken);
    }

    @Test
    public void testDisabledWidgetBelowThePointer() {
        Button button = show(new Button("Play"));
        button.setEnabled(false);
        panel.update();
        spoken.clear();
        panel.getInput().pointerMoved(panel.left(button) + 15, 500 - panel.top(button) - 15);
        panel.update(20);
        assertEquals(List.of("Play, button, not available"), spoken);
    }

    @Test
    public void testObjectsOfTheGame() {
        Node chest = new Node("geom-17");
        Interaction.of(chest)
                .setFocusable(true)
                .setSpokenName("Chest")
                .setSpokenRole("container")
                .setSpokenHint("Opens with a key");
        Node scene = new Node("scene");
        scene.attachChild(chest);
        panel.getInput().addScene(scene, new ViewPort("scene", new Camera(600, 500)));
        assertEquals("Chest, container, Opens with a key", focus(chest));
    }

    @Test
    public void testTextsWithSeveralLooksHaveNoCommas() {
        assertEquals(
                "Press the big button",
                Narrator.textIn(new RichText("Press the <b>big</b> button")));
    }

    @Test
    public void testTranslation() {
        narrator.setTranslator(
                s ->
                        s.equals("button")
                                ? "Schaltfl\u00e4che"
                                : s.equals("{0} of {1}") ? "{0} von {1}" : s);
        assertEquals("Speichern, Schaltfl\u00e4che", focus(show(new Button("Speichern"))));
        assertEquals("2 von 5", narrator.translate("{0} of {1}", 2, 5));
    }

    @Test
    public void testSwitchedOff() {
        Button a = show(new Button("A"));
        focus(a);
        spoken.clear();
        narrator.setEnabled(false);
        panel.update(20);
        assertEquals(List.of("(stop)"), spoken);
        narrator.setEnabled(true);
        panel.update(20);
        assertEquals(List.of("(stop)", "A, button"), spoken);
        panel.getRoot().getContext().setNarrator(null);
        assertEquals("(stop)", spoken.get(2));
    }

    @Test
    public void testNumbers() {
        assertEquals("0.3", Narrator.textOf(0.1f + 0.2f));
        assertEquals("100", Narrator.textOf(100));
        assertEquals("0", Narrator.textOf(-0.0001));
    }

    @Test
    public void testCommandsNeverReachAShell() {
        String text = "--help; rm \"x\"";
        List<String> linux = new SystemSpeech("Linux").command("-" + text);
        assertEquals(List.of("--", text), linux.subList(linux.size() - 2, linux.size()));
        assertEquals(List.of("say", "-f", "-"), new SystemSpeech("Mac OS X").command("-" + text));
        assertTrue(
                !new SystemSpeech("Windows 11").command("-" + text).toString().contains("--help"));
    }
}
