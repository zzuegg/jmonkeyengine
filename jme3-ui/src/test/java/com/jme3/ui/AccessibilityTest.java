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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.ColorRGBA;
import com.jme3.ui.style.StyleSheet;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.ListView;
import com.jme3.ui.widget.NumberField;
import com.jme3.ui.widget.RadioGroup;
import com.jme3.ui.widget.Table;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

/** Tests larger texts, high contrast and less motion. */
public class AccessibilityTest {

    private TestPanel panel;
    private UiContext context;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 600, 500);
        context = panel.getRoot().getContext();
    }

    private <T extends UiElement> T show(T e) {
        panel.getRoot().add(e);
        panel.update(3);
        return e;
    }

    private static float size(UiElement e) {
        return e.getStyle().get(Styles.FONT_SIZE).getValue();
    }

    @Test
    public void testEveryTextGrowsOnce() {
        Label same = new Label("a");
        UiElement box =
                show(
                        new UiElement()
                                .css("font-size: 20px")
                                .add(
                                        same,
                                        new Label("b").css("font-size: 0.5em"),
                                        new Label("c").css("font-size: 10px"),
                                        new Label("d").css("font-size: 2rem"),
                                        new Label("e").css("font-size: 11sp"),
                                        new Label("f").css("font-size: inherit"),
                                        new Label("g").css("font-size: 150%")));
        context.setTextScale(2);
        panel.update(3);
        float[] expected = {40, 20, 20, 56, 22, 40, 60};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], size(box.getElements().get(i)), 1e-3f, "Text " + i);
        }
        context.setTextScale(1);
        panel.update(3);
        assertEquals(20, size(same), 1e-3f);
    }

    @Test
    public void testPanelWithoutStyles() {
        UiRoot root = new UiRoot(new UiContext(TestPanel.ASSETS, false), 100, 100);
        root.getContext().setTextScale(2);
        Label label = new Label("a");
        root.add(label.css("font-size: 1em"));
        root.updateLogicalState(0);
        assertEquals(Styles.FONT_SIZE.getInitial().getValue() * 2, size(label), 1e-3f);
    }

    @Test
    public void testFieldsGrowWithTheirText() {
        NumberField field = show(new NumberField(1));
        assertEquals(30, field.getHeight(), 0.01f);
        context.setTextScale(1.5f);
        panel.update(3);
        assertEquals(45, field.getHeight(), 0.01f);
    }

    @Test
    public void testRowsGrowWithTheirText() {
        ListView<String> list = ListView.ofText((String s) -> s);
        show(list.setItems(List.of("a", "b", "c")).css("width: 100px; height: 300px"));
        float before = panel.find("list-row", 1).getHeight();
        context.setTextScale(2);
        panel.update(3);
        assertEquals(before * 2, panel.find("list-row", 1).getHeight(), 0.01f);
        assertEquals(26, list.getRowHeight(), 0.01f);
        list.setRowHeight(30);
        panel.update(3);
        assertEquals(60, panel.find("list-row", 1).getHeight(), 0.01f);
    }

    @Test
    public void testColumnsGrowAndAreSavedWithoutIt() {
        Table<String> table = new Table<>();
        table.column("A", 100, s -> s, null).column("B", 100, s -> s, null);
        table.setRows(List.of("x")).css("width: 500px; height: 200px");
        show(table);
        String layout = table.saveColumns();
        context.setTextScale(1.5f);
        panel.update(3);
        assertEquals(150, panel.find("table-title", 0).getWidth(), 0.5f);
        assertEquals(layout, table.saveColumns());
        table.restoreColumns(layout);
        panel.update(3);
        assertEquals(150, panel.find("table-title", 0).getWidth(), 0.5f);
    }

    @Test
    public void testPartOfAPixelDoesNotBreakALine() {
        for (int i = 10; i <= 20; i++) {
            context.setTextScale(i / 10f);
            RadioGroup<Integer> group = show(new RadioGroup<>(1).option(1, "Low").option(2, "Medium").option(3, "High"));
            float size = size(group);
            for (UiElement radio : group.getElements()) {
                assertTrue(radio.getElements().get(1).getHeight() < size * 1.5f, "Two lines at " + context.getTextScale());
            }
            group.removeFromParent();
        }
    }

    @Test
    public void testWrongScale() {
        assertThrows(IllegalArgumentException.class, () -> context.setTextScale(0));
        assertThrows(IllegalArgumentException.class, () -> context.setTextScale(Float.NaN));
    }

    private static float luminance(ColorRGBA c) {
        ColorRGBA linear = new ColorRGBA();
        linear.setAsSrgb(c.r, c.g, c.b, c.a);
        return 0.2126f * linear.r + 0.7152f * linear.g + 0.0722f * linear.b;
    }

    @Test
    public void testHighContrastWinsOverTheSheetOfTheGame() {
        context.setHighContrast(true);
        context.addStyleSheet(
                StyleSheet.parse("root { --text: #333333; --surface-raised: #222222; }"));
        Button button = show(new Button("Play"));
        float text = luminance(button.getStyle().get(Styles.COLOR));
        assertEquals(1, text, 1e-3f);
        assertTrue(context.isHighContrast());
        context.setHighContrast(false);
        panel.update(3);
        assertTrue(luminance(button.getStyle().get(Styles.COLOR)) < 0.1f);
    }

    @Test
    public void testLessMotion() {
        UiElement box = show(new UiElement().css("size: 10px; opacity: 1; transition: opacity 1s"));
        box.css("size: 10px; opacity: 0; transition: opacity 1s");
        panel.update(2);
        assertTrue(box.getStyle().get(Styles.OPACITY) > 0.5f);
        panel.update(60);
        context.setReducedMotion(true);
        box.css("size: 10px; opacity: 1; transition: opacity 1s");
        panel.update(1);
        assertEquals(1, box.getStyle().get(Styles.OPACITY), 1e-6f);
    }
}
