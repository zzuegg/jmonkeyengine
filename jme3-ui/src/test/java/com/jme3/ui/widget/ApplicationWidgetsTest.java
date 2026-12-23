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

import com.jme3.asset.DesktopAssetManager;
import com.jme3.input.KeyInput;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.editor.DockPane;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.UiAction;
import com.jme3.ui.widget.TabPane.Tab;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests what surrounds the panels of an application: dialogs, tool bars,
 * messages, and windows with docked panels.
 */
public class ApplicationWidgetsTest {

    private final List<String> log = new ArrayList<>();
    private TestPanel panel;

    @TempDir
    Path folder;

    /** Makes a panel. */
    @BeforeEach
    public void setUp() {
        panel = new TestPanel(new DesktopAssetManager(true), 1000, 700);
    }

    private Button button(String text) {
        for (int i = 0; panel.find("button", i) != null; i++) {
            Button button = (Button) panel.find("button", i);
            if (button.getText().equals(text)) {
                return button;
            }
        }
        return null;
    }

    private MessageBox question() {
        MessageBox box = new MessageBox(MessageKind.QUESTION, "Save?", "It has changes.")
                .option("Save", () -> log.add("save")).option("Discard", () -> log.add("discard")).dangerous()
                .cancel("Cancel").onDismiss(() -> log.add("dismiss"));
        box.openModal(panel.getRoot());
        panel.update(2);
        return box;
    }

    @Test
    public void asksQuestions() {
        question();
        panel.click(button("Discard"));
        question();
        panel.key(KeyInput.KEY_RETURN);
        question();
        panel.key(KeyInput.KEY_ESCAPE);
        question();
        panel.click(button("Cancel"));
        assertEquals(List.of("discard", "save", "dismiss", "dismiss"), log);
        assertNull(panel.getInput().getModal());
    }

    @Test
    public void toolbarMovesActionsIntoMenu() {
        Toolbar bar = new Toolbar();
        List<UiAction> actions = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            int n = i;
            actions.add(new UiAction("Action " + i, () -> log.add("" + n)).icon("star"));
            bar.add(actions.get(i));
        }
        UiElement around = new UiElement().css("width: 600px").add(bar);
        panel.getRoot().add(around);
        panel.update(4);
        assertNotNull(panel.find("button", 9));
        assertFalse(bar.getElements().get(10).isShown());
        around.css("width: 200px");
        panel.update(6);
        assertTrue(bar.getElements().get(10).isShown());
        assertFalse(bar.getElements().get(9).isShown());
        assertTrue(bar.getElements().get(0).isShown());
        panel.click(bar.getElements().get(10));
        panel.update(2);
        UiElement last = null;
        for (int i = 0; panel.find("menu-item", i) != null; i++) {
            last = panel.find("menu-item", i);
        }
        panel.click(last);
        assertEquals(List.of("9"), log);
        around.css("width: 600px");
        panel.update(6);
        assertTrue(bar.getElements().get(9).isShown());
        assertFalse(bar.getElements().get(10).isShown());
    }

    @Test
    public void messagesGoAway() {
        Notifications area = new Notifications().setMost(2);
        panel.getRoot().add(area);
        area.show(MessageKind.INFO, null, "One").setDuration(-1);
        Notifications.Notice two = area.show(MessageKind.ERROR, "Two", "").setDuration(0.5f);
        panel.update(5);
        assertEquals(2, area.getElements().size());
        assertTrue(two.hasState("shown"));
        area.show(MessageKind.SUCCESS, null, "Three").option("Undo", () -> log.add("undo")).setDuration(-1);
        panel.update(30);
        // The first had to go for the third.
        assertEquals(2, area.getElements().size());
        panel.update(60);
        assertEquals(1, area.getElements().size());
        panel.click(button("Undo"));
        panel.update(30);
        assertEquals(0, area.getElements().size());
        assertEquals(List.of("undo"), log);

        StatusBar status = new StatusBar();
        panel.getRoot().add(status);
        status.setText("Ready");
        status.show("Saved", 0.2f);
        assertEquals("Saved", status.getText());
        panel.update(30);
        assertEquals("Ready", status.getText());
    }

    private FileDialog dialog(FileDialog.Mode mode) {
        FileDialog dialog = new FileDialog(mode, folder).onChoose(files -> files.forEach(
                file -> log.add(folder.toAbsolutePath().normalize().relativize(file).toString())));
        dialog.filter("Models", "j3o", "glb").filter("All files");
        dialog.openModal(panel.getRoot());
        panel.update(3);
        return dialog;
    }

    private List<String> rows() {
        ListView<?> list = (ListView<?>) panel.find("list-view", 0);
        return list.getContent().getElements().stream()
                .filter(UiElement::isShown).sorted(Comparator.comparing(UiElement::getY)).map(row -> ((Label) row.getElements().get(0).getElements()
                .get(0).getElements().get(0).getElements().get(1)).getText()).collect(Collectors.toList());
    }

    @Test
    public void choosesFiles() throws IOException {
        Files.createDirectory(folder.resolve("sub"));
        Files.createFile(folder.resolve("sub/inner.j3o"));
        for (String name : new String[]{"b.j3o", "A.glb", "readme.txt", ".hidden.j3o"}) {
            Files.createFile(folder.resolve(name));
        }
        FileDialog dialog = dialog(FileDialog.Mode.OPEN);
        assertEquals(List.of("sub", "A.glb", "b.j3o"), rows());
        panel.key(KeyInput.KEY_HOME);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("sub", dialog.getFolder().getFileName().toString());
        panel.update(2);
        assertEquals(List.of("inner.j3o"), rows());
        panel.key(KeyInput.KEY_BACK);
        panel.update(2);
        panel.key(KeyInput.KEY_DOWN);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(List.of("A.glb"), log);
        assertNull(dialog.getRoot());

        log.clear();
        dialog = dialog(FileDialog.Mode.OPEN_SEVERAL);
        panel.key(KeyInput.KEY_END);
        panel.key(KeyInput.KEY_UP, KeyEvent.SHIFT);
        panel.click(button("Open"));
        assertEquals(List.of("A.glb", "b.j3o"), log);
    }

    @Test
    public void savesFiles() throws IOException {
        Files.createFile(folder.resolve("old.j3o"));
        FileDialog dialog = dialog(FileDialog.Mode.SAVE);
        panel.type("new");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(List.of("new.j3o"), log);

        log.clear();
        dialog = dialog(FileDialog.Mode.SAVE);
        panel.type("old.j3o");
        panel.key(KeyInput.KEY_RETURN);
        panel.update(2);
        assertEquals(List.of(), log);
        panel.key(KeyInput.KEY_ESCAPE);
        panel.update(1);
        assertNotNull(dialog.getRoot());
        panel.click(button("Save"));
        panel.update(2);
        panel.click(button("Replace"));
        assertEquals(List.of("old.j3o"), log);
        assertNull(dialog.getRoot());
    }

    @Test
    public void manyTabsScroll() {
        TabPane pane = new TabPane();
        for (int i = 0; i < 20; i++) {
            pane.tab("Number " + i, new UiElement());
        }
        panel.getRoot().add(pane.css("size: 400px 300px"));
        panel.update(5);
        Tab last = pane.getTabs().get(19);
        assertTrue(panel.left(last.getButton()) > 400);
        pane.onSelect(tab -> log.add(tab.getTitle()));
        pane.choose(last);
        panel.update(5);
        assertTrue(panel.left(last.getButton()) + last.getButton().getWidth() <= 400);
        pane.choose(pane.getTabs().get(0));
        panel.update(5);
        assertEquals(0, panel.left(pane.getTabs().get(0).getButton()), 1);
        assertEquals(List.of("Number 19", "Number 0"), log);
    }

    @Test
    public void panelsFloat() {
        DockPane dock = new DockPane();
        dock.css("size: 1000px 700px");
        panel.getRoot().add(dock);
        dock.dock("Scene", new UiElement(), DockPane.Side.CENTER, 1);
        Tab tree = dock.dock("Tree", new UiElement(), DockPane.Side.LEFT, 0.25f);
        Tab assets = dock.dock("Assets", new UiElement(), DockPane.Side.BOTTOM, 0.3f);
        panel.update(4);
        String before = dock.save();
        dock.undock(tree, 300, 200, 320, 240);
        panel.update(3);
        assertEquals(3, dock.groups().size());
        assertSame(tree, dock.groups().get(2).getSelected());
        // Into the window, which then holds two.
        UiElement from = assets.getButton();
        UiElement to = tree.getContent();
        panel.dragFrom(panel.left(from) + 5, panel.top(from) + 10,
                panel.left(to) + to.getWidth() / 2 - panel.left(from) - 5,
                panel.top(to) + to.getHeight() / 2 - panel.top(from) - 10);
        panel.update(3);
        assertEquals(List.of(tree, assets), dock.groups().get(1).getTabs());
        String floating = dock.save();
        assertTrue(floating.endsWith("window 300 200 320 240 tabs 1 (\"Tree\"\"Assets\")"), floating);

        dock.restore(before, title -> new UiElement());
        panel.update(3);
        assertEquals(before, dock.save());
        dock.restore(floating, title -> new UiElement());
        panel.update(3);
        assertEquals(floating, dock.save());
        // Closing the window puts the panels back.
        panel.click(panel.find("window-title", 0).getElements().get(1));
        panel.update(3);
        assertEquals(1, dock.groups().size());
        assertEquals(3, dock.groups().get(0).getTabs().size());
    }

    @Test
    public void panelsGoToTheOuterEdge() {
        DockPane dock = new DockPane();
        dock.css("size: 1000px 700px");
        panel.getRoot().add(dock);
        dock.dock("One", new UiElement(), DockPane.Side.CENTER, 1);
        Tab two = dock.dock("Two", new UiElement(), DockPane.Side.CENTER, 1);
        dock.dock("Three", new UiElement(), DockPane.Side.BOTTOM, 0.5f);
        panel.update(4);
        UiElement from = two.getButton();
        panel.dragFrom(panel.left(from) + 5, panel.top(from) + 10, 995 - panel.left(from) - 5, 200);
        panel.update(4);
        assertEquals("columns 0.7500 (rows 0.5000 (tabs 0 (\"One\") tabs 0 (\"Three\")) tabs 0 (\"Two\"))", dock.save());
        assertEquals(700, two.getPane().getHeight(), 1);
        assertEquals(250, two.getPane().getWidth(), 5);
    }
}
