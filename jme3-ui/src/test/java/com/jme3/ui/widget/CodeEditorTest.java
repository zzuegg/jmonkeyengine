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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.font.ShapedText;
import com.jme3.ui.font.UiFont;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Typing, moving, undoing, finding and coloring in the code editor.
 */
public class CodeEditorTest {

    private final List<String> events = new ArrayList<>();
    private TestPanel panel;
    private CodeEditor editor;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 600, 400);
    }

    private void show(String text) {
        editor = new CodeEditor(text).setSyntax(Syntax.java());
        editor.css("size: 500px 300px");
        editor.onChange(events::add);
        panel.getRoot().add(editor);
        panel.update(3);
        panel.getInput().setFocus(editor, false);
        panel.update();
    }

    private String place() {
        return editor.getCaretLine() + ":" + editor.getCaretColumn();
    }

    private void ctrl(int key) {
        panel.key(key, KeyEvent.CTRL);
    }

    @Test
    public void enterKeepsTheIndent() {
        show("");
        panel.type("void a() {");
        panel.key(KeyInput.KEY_RETURN);
        panel.type("b();");
        panel.key(KeyInput.KEY_RETURN);
        panel.type("}");
        assertEquals("void a() {\n    b();\n}", editor.getValue());
        assertEquals("3:2", place());
        assertEquals(editor.getValue(), events.get(events.size() - 1));
        editor.goTo(1, 11);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("void a() {\n    \n    b();\n}", editor.getValue());
        panel.key(KeyInput.KEY_BACK);
        assertEquals("2:1", place(), "the whole indent goes at once");
    }

    @Test
    public void enterBetweenBracketsOpensABlock() {
        show("f({})");
        editor.goTo(1, 4);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("f({\n    \n})", editor.getValue());
        assertEquals("2:5", place());
    }

    @Test
    public void undoAndRedo() {
        show("one\ntwo");
        editor.goTo(2, 4);
        panel.type("a");
        panel.type("b");
        panel.key(KeyInput.KEY_RETURN);
        panel.type("c");
        ctrl(KeyInput.KEY_Z);
        assertEquals("one\ntwoab\n", editor.getValue());
        ctrl(KeyInput.KEY_Z);
        assertEquals("one\ntwoab", editor.getValue());
        ctrl(KeyInput.KEY_Z);
        assertEquals("one\ntwo", editor.getValue());
        ctrl(KeyInput.KEY_Z);
        ctrl(KeyInput.KEY_Y);
        assertEquals("one\ntwoab", editor.getValue());
        assertEquals("2:6", place());
        panel.type("d");
        ctrl(KeyInput.KEY_Y);
        assertEquals("one\ntwoabd", editor.getValue());
    }

    @Test
    public void linesMoveDoubleAndBecomeComments() {
        show("a\n    b\nc");
        editor.goTo(2, 5);
        panel.key(KeyInput.KEY_UP, KeyEvent.ALT);
        assertEquals("    b\na\nc", editor.getValue());
        assertEquals("1:5", place());
        ctrl(KeyInput.KEY_D);
        assertEquals("    b\n    b\na\nc", editor.getValue());
        editor.selectAll();
        ctrl(KeyInput.KEY_SLASH);
        assertEquals("//     b\n//     b\n// a\n// c", editor.getValue());
        ctrl(KeyInput.KEY_SLASH);
        assertEquals("    b\n    b\na\nc", editor.getValue());
        panel.key(KeyInput.KEY_TAB);
        assertEquals("        b\n        b\n    a\n    c", editor.getValue());
        panel.key(KeyInput.KEY_TAB, KeyEvent.SHIFT);
        panel.key(KeyInput.KEY_TAB, KeyEvent.SHIFT);
        assertEquals("b\nb\na\nc", editor.getValue());
        ctrl(KeyInput.KEY_Z);
        assertEquals("    b\n    b\na\nc", editor.getValue(), "all lines are one step");
    }

    @Test
    public void copyWithoutSelectionTakesTheLine() {
        show("a\nb\nc");
        editor.goTo(2, 1);
        ctrl(KeyInput.KEY_X);
        assertEquals("a\nc", editor.getValue());
        assertEquals("b\n", panel.getInput().getClipboard().getText());
        ctrl(KeyInput.KEY_V);
        assertEquals("a\nb\nc", editor.getValue());
    }

    @Test
    public void findAndReplace() {
        show("Foo foo\nbar foo");
        ctrl(KeyInput.KEY_H);
        panel.update(2);
        panel.type("foo");
        assertEquals(3, editor.getMatchCount());
        assertEquals("Foo", editor.getSelectedText());
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("1:8", place());
        TextField next = (TextField) panel.find("text-field", 1);
        panel.click(next);
        panel.type("x");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("Foo x\nbar foo", editor.getValue());
        assertEquals("foo", editor.getSelectedText());
        assertEquals("2:8", place());
        for (int i = 0; panel.find("button", i) != null; i++) {
            UiElement b = panel.find("button", i);
            if (!b.getElements().isEmpty() && b.getElements().get(0) instanceof Label
                    && "All".equals(((Label) b.getElements().get(0)).getText())) {
                panel.click(b);
                break;
            }
        }
        assertEquals("x x\nbar x", editor.getValue());
        panel.key(KeyInput.KEY_ESCAPE);
        assertEquals(editor, panel.getInput().getFocus());
        ctrl(KeyInput.KEY_Z);
        assertEquals("Foo x\nbar foo", editor.getValue());
    }

    @Test
    public void readOnlyTextCanBeCopied() {
        show("a b");
        editor.setEditable(false);
        assertFalse(panel.getInput().isTextWanted());
        panel.type("x");
        panel.key(KeyInput.KEY_BACK);
        ctrl(KeyInput.KEY_V);
        assertEquals("a b", editor.getValue());
        editor.selectAll();
        ctrl(KeyInput.KEY_X);
        assertEquals("a b", panel.getInput().getClipboard().getText());
        assertEquals("a b", editor.getValue());
    }

    @Test
    public void marksMoveWithTheirLine() {
        show("a\nb\nc\nd");
        editor.mark(3, "wrong");
        editor.goTo(1, 1);
        panel.key(KeyInput.KEY_RETURN);
        CodeDocument.Place place = new CodeDocument.Place(3, 0);
        assertEquals("c", editor.getValue().split("\n", -1)[place.line]);
        assertEquals(List.of(3), new ArrayList<>(editor.getMarks().keySet()));
        ctrl(KeyInput.KEY_Z);
        assertEquals(List.of(2), new ArrayList<>(editor.getMarks().keySet()));
    }

    @Test
    public void pointerSelects() {
        show("int alpha = 1;\n\tbeta();\n");
        UiElement code = panel.find("code", 0);
        float x = panel.left(code);
        float y = panel.top(code);
        float letter = 7.8f;
        panel.clickAt(x + letter * 5, y + 8, 0);
        assertEquals("1:6", place());
        panel.dragFrom(x + letter * 4, y + 8, letter * 5, 0);
        assertEquals("alpha", editor.getSelectedText());
        // A tab is as wide as four letters.
        panel.clickAt(x + letter * 6, y + 25, 0);
        assertEquals("2:4", place());
        UiElement numbers = panel.find("line-numbers", 0);
        panel.clickAt(panel.left(numbers) + 5, y + 25, 0);
        assertEquals("\tbeta();\n", editor.getSelectedText());
    }

    @Test
    public void longFileIsFast() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 50_000; i++) {
            sb.append("    call(").append(i).append("); /* note */\n");
        }
        show(sb.toString());
        editor.goTo(49_990, 5);
        panel.update(30);
        assertTrue(panel.find("code", 0).getHeight() > 500_000);
        long start = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            panel.type("x");
            panel.update();
        }
        float ms = (System.nanoTime() - start) / 20 / 1e6f;
        assertTrue(ms < 100, "a letter takes " + ms + " ms");
        assertTrue(editor.getValue().contains("xxxxcall(49989)"));
    }

    private static String kinds(Syntax syntax, String... lines) {
        CodeDocument d = new CodeDocument();
        d.setSyntax(syntax);
        d.setText(String.join("\n", lines));
        StringBuilder sb = new StringBuilder();
        for (Syntax.Kind kind : d.getKinds(lines.length - 1)) {
            sb.append(".KTFSNCD".charAt(kind.ordinal()));
        }
        return sb.toString();
    }

    @Test
    public void colors() {
        assertEquals("KKK..NNNNN..CCCC", kinds(Syntax.java(), "int =1.5e3; // x"));
        assertEquals("CCCC.TTTTTT.FFF.SSSSSS.", kinds(Syntax.java(), "/* a", "b */ String abc(\"a\\\"b\")"));
        assertEquals("SSSS.", kinds(Syntax.java(), "\"\"\" a // b", "x\"\"\";"));
        assertEquals("DDDDDDDDD...", kinds(Syntax.java(), "@Override  a"));
        assertEquals("DDDDDDD.........", kinds(Syntax.shader(), "#define FOO bar."));
        assertEquals("TTTT.FFFFFF.KKK.TTTTTTTT..", kinds(Syntax.shader(), "vec4 sample(out float4x4 m"));
        assertEquals("SSS..KKKK", kinds(Syntax.json(), "\"a\": true"));
    }

    @Test
    public void signsStayApart() {
        show("");
        UiFont font = panel.getRoot().getContext().getFont("Interface/Fonts/JetBrainsMono/JetBrainsMono-Regular.ttf");
        ShapedText apart = font.shape("!=", 0, 2, false);
        ShapedText alone = font.shape("!", 0, 1, false);
        assertEquals(alone.getGlyph(0), apart.getGlyph(0));
        ShapedText joined = font.shape("!=", 0, 2, true);
        assertNotEquals(alone.getGlyph(0), joined.getGlyph(0));
    }

    @Test
    public void bracketsBelongTogether() {
        CodeDocument d = new CodeDocument();
        d.setSyntax(Syntax.java());
        d.setText("a(b[1], \")\") {\n  // }\n}");
        CodeDocument.Place[] found = d.findBrackets(new CodeDocument.Place(0, 1), 100);
        assertNotNull(found);
        assertArrayEquals(new CodeDocument.Place[]{new CodeDocument.Place(0, 1), new CodeDocument.Place(0, 11)}, found);
        found = d.findBrackets(new CodeDocument.Place(2, 1), 100);
        assertEquals(new CodeDocument.Place(0, 13), found[1]);
    }
}
