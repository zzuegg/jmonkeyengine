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

import com.jme3.bounding.BoundingBox;
import com.jme3.input.KeyInput;
import com.jme3.math.*;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.*;
import com.jme3.scene.shape.Box;
import com.jme3.system.NullRenderer;
import com.jme3.ui.*;
import com.jme3.ui.editor.SceneView;
import com.jme3.ui.event.*;

import org.junit.jupiter.api.*;

import java.lang.reflect.Field;
import java.util.*;

/**
 * What a review of the code editor, the scene view and some inputs has found.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class CodeReviewTest {
    TestPanel panel;
    CodeEditor editor;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 800, 600);
    }

    static Object get(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ex) {
                // It is in the class above.
            }
        }
        throw new NoSuchFieldException(name);
    }

    void move(float x, float y) {
        panel.getInput().pointerMoved(x, 600 - y);
        panel.update();
    }

    void button(int button, boolean down, float x, float y) {
        panel.getInput().pointerButton(button, down, x, 600 - y);
        panel.update();
    }

    /** A click as people do it: some frames pass between the parts. */
    void slowClick(UiElement e) {
        float x = panel.left(e) + e.getWidth() / 2, y = panel.top(e) + e.getHeight() / 2;
        panel.update(30);
        move(x, y);
        button(0, true, x, y);
        panel.update(2);
        button(0, false, x, y);
    }

    void show(String text) {
        editor = new CodeEditor(text).setSyntax(Syntax.java());
        editor.css("size: 500px 300px");
        panel.getRoot().add(editor);
        panel.update(3);
        panel.getInput().setFocus(editor, false);
        panel.update();
    }

    String place() {
        return editor.getCaretLine() + ":" + editor.getCaretColumn();
    }

    void ctrl(int key) {
        panel.key(key, KeyEvent.CTRL);
    }

    String marked() {
        StringBuilder sb = new StringBuilder();
        String[] l = editor.getValue().split("\n", -1);
        for (int i : editor.getMarks().keySet()) sb.append(l[i]).append(';');
        return sb.toString();
    }

    // ------------------------------------------------------------ find bar
    @Test
    public void spaceOnAFindBarButton() {
        show("one two one");
        ctrl(KeyInput.KEY_F);
        panel.type("one");
        UiElement aa = panel.find("find-bar", 0).getElements().get(0).getElements().get(2);
        panel.getInput().setFocus(aa, true);
        panel.key(KeyInput.KEY_SPACE);
        panel.type(" ");
        assertEquals("one two one", editor.getValue());
    }

    @Test
    public void typingAfterAClickInTheFindBar() {
        show("one two one");
        ctrl(KeyInput.KEY_F);
        panel.type("one");
        UiElement aa = panel.find("find-bar", 0).getElements().get(0).getElements().get(2);
        panel.click(aa);
        panel.type("x");
        assertEquals("one two one", editor.getValue());
    }

    @Test
    public void caretAfterReplaceAll() {
        show("a a a;");
        ctrl(KeyInput.KEY_H);
        panel.type("a");
        editor.replaceAll("bbb");
        assertEquals("bbb bbb bbb;", editor.getValue());
        assertEquals("1:12", place());
    }

    // ------------------------------------------------------------ undo
    @Test
    public void redoOfEnterBetweenBrackets() {
        show("a() {}");
        editor.goTo(1, 6);
        panel.key(KeyInput.KEY_RETURN);
        String text = editor.getValue(), at = place();
        assertEquals("2:5", at);
        ctrl(KeyInput.KEY_Z);
        ctrl(KeyInput.KEY_Y);
        assertEquals(text, editor.getValue());
        assertEquals(at, place());
    }

    @Test
    public void redoOfDoubledLine() {
        show("ab\ncd");
        editor.goTo(1, 2);
        ctrl(KeyInput.KEY_D);
        String at = place();
        ctrl(KeyInput.KEY_Z);
        ctrl(KeyInput.KEY_Y);
        assertEquals(at, place());
    }

    @Test
    public void keysWithoutEffectKeepTheRedo() {
        show("ab");
        editor.goTo(1, 3);
        panel.type("c");
        ctrl(KeyInput.KEY_Z);
        panel.key(KeyInput.KEY_TAB, KeyEvent.SHIFT);
        ctrl(KeyInput.KEY_Y);
        assertEquals("abc", editor.getValue());
    }

    @Test
    public void pasteOfNothing() {
        show("keep me");
        editor.selectAll();
        panel.getInput().getClipboard().setText("");
        ctrl(KeyInput.KEY_V);
        assertEquals("keep me", editor.getValue());
    }

    @Test
    public void pasteOfNothingInATextField() {
        TextField f = new TextField("keep me");
        panel.getRoot().add(f);
        panel.update(2);
        f.requestFocus();
        f.select(0, 7);
        ctrl(KeyInput.KEY_V);
    }

    @Test
    public void backspaceAfterAWideSpace() {
        show("\u3000");
        editor.goTo(1, 2);
        panel.key(KeyInput.KEY_BACK);
        assertEquals("", editor.getValue());
    }

    // ------------------------------------------------------------ marks
    @Test
    public void markWhenItsLineIsPushedDown() {
        show("a\nb\nc");
        editor.mark(2, "x");
        editor.goTo(2, 1);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("b;", marked());
    }

    @Test
    public void markWhenLinesMove() {
        show("a\nb\nc");
        editor.mark(2, "x");
        editor.goTo(2, 1);
        panel.key(KeyInput.KEY_DOWN, KeyEvent.ALT);
        assertEquals("a\nc\nb", editor.getValue());
        assertEquals("b;", marked());
    }

    @Test
    public void markAfterCutAndUndo() {
        show("a\nb\nc");
        editor.mark(3, "x");
        editor.goTo(2, 1);
        ctrl(KeyInput.KEY_X);
        assertEquals("c;", marked());
        ctrl(KeyInput.KEY_Z);
        assertEquals("a\nb\nc", editor.getValue());
        assertEquals("c;", marked());
    }

    @Test
    public void markOfLineZero() {
        show("a\nb");
        assertDoesNotThrow(
                () -> {
                    editor.mark(0, "no line known");
                    panel.update(2);
                });
    }

    // ------------------------------------------------------------ pointer and view
    @Test
    public void doubleClickSelectsTheWordAtTheCaret() {
        show("int alpha = 1;");
        UiElement code = panel.find("code", 0);
        float x = panel.left(code) + 7.8f * 6 + 1, y = panel.top(code) + 8;
        panel.update(30);
        move(x, y);
        button(0, true, x, y);
        button(0, false, x, y);
        panel.update(2);
        button(0, true, x, y);
        button(0, false, x, y);
        assertEquals("alpha", editor.getSelectedText());
    }

    @Test
    public void doubleClickBesideTheCaret() {
        show("int alpha = 1;");
        UiElement code = panel.find("code", 0);
        float x = panel.left(code) + 7.8f * 6 - 2, y = panel.top(code) + 8;
        panel.update(30);
        move(x, y);
        button(0, true, x, y);
        button(0, false, x, y);
        panel.update(2);
        button(0, true, x, y);
        button(0, false, x, y);
        assertEquals("alpha", editor.getSelectedText());
    }

    @Test
    public void doubleClickAtTheCaretOfATextField() {
        TextField f = new TextField("int alpha = 1;");
        panel.getRoot().add(f);
        panel.update(3);
        panel.click(f);
        panel.key(KeyInput.KEY_HOME);
        for (int i = 0; i < 6; i++) panel.key(KeyInput.KEY_RIGHT);
        UiElement c = panel.find("caret", 0);
        float x = panel.left(c) + 1, y = panel.top(c) + 5;
        panel.update(30);
        move(x, y);
        button(0, true, x, y);
        button(0, false, x, y);
        panel.update(2);
        button(0, true, x, y);
        button(0, false, x, y);
        assertEquals("alpha", f.getSelectedText());
    }

    @Test
    public void clickBelowTheLastLine() {
        show("ab\ncd");
        editor.goTo(1, 1);
        panel.clickAt(panel.left(editor) + 200, panel.top(editor) + 250, 0);
        assertEquals("2:3", place());
    }

    @Test
    public void goToInANewEditor() throws Exception {
        editor = new CodeEditor("x\n".repeat(500));
        editor.css("size: 500px 300px");
        editor.goTo(300, 1);
        panel.getRoot().add(editor);
        panel.update(60);
        float scroll = ((ScrollPane) get(editor, "pane")).getScroll(true);
        assertTrue(scroll > 1000);
    }

    @Test
    public void selectionOfNumbersKeepsItsStart() {
        show("a\nb\nc\nd\ne");
        UiElement n = panel.find("line-numbers", 0);
        float x = panel.left(n) + 5,
                y = panel.top(panel.find("code", 0)),
                h =
                        (panel.find("code", 0).getHeight() < 200
                                ? panel.find("code", 0).getHeight() / 5
                                : 16);
        try {
            h = (float) get(editor, "lineHeight");
        } catch (Exception ex) {
            fail(ex);
        }
        panel.clickAt(x, y + h * 2.5f, 0);
        panel.clickAt(x, y + h * 0.5f, KeyEvent.SHIFT);
        assertEquals("a\nb\nc\n", editor.getSelectedText());
        panel.clickAt(x, y + h * 3.5f, KeyEvent.SHIFT);
        assertEquals("c\nd\n", editor.getSelectedText());
    }

    @Test
    public void boundEditorFollows() {
        show("a");
        String[] v = {"a"};
        editor.bind(() -> v[0], t -> v[0] = t);
        panel.getInput().setFocus(null, false);
        v[0] = "a\nb\nc";
        panel.update(3);
        assertEquals("a\nb\nc", editor.getValue());
    }

    // ------------------------------------------------------------ speed
    static float ms(Runnable r) {
        long t = System.nanoTime();
        r.run();
        return (System.nanoTime() - t) / 1e6f;
    }

    @Test
    public void clickInALongLine() {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < 5000; i++) sb.append("{\"a\":").append(i).append("},");
        show("x");
        float
                set =
                        ms(
                                () -> {
                                    editor.setValue(sb.toString());
                                    panel.update();
                                }),
                click =
                        ms(
                                () ->
                                        panel.clickAt(
                                                panel.left(panel.find("code", 0)) + 100,
                                                panel.top(panel.find("code", 0)) + 8,
                                                0)),
                type = ms(() -> panel.type("x")),
                idle = ms(() -> panel.update());
        assertTrue(click < 500, "a click takes " + click + " ms");
    }

    @Test
    public void replaceAllInALongFile() {
        show("int a = b;\n".repeat(50_000));
        editor.setSearch("a", true);
        float t = ms(() -> editor.replaceAll("cc")), z = ms(() -> ctrl(KeyInput.KEY_Z));
        assertTrue(t < 1000 && z < 1000, t + " " + z);
    }

    @Test
    public void commentingAllLines() {
        show("int a = b;\n".repeat(50_000));
        editor.selectAll();
        float t = ms(() -> ctrl(KeyInput.KEY_SLASH));
        assertTrue(t < 1000, "" + t);
    }

    // ------------------------------------------------------------ fields
    @Test
    public void closingATagWhileTextIsTyped() {
        TagField f = new TagField(List.of("red", "blue"));
        f.css("width: 400px");
        panel.getRoot().add(f);
        panel.update(3);
        panel.click(panel.find("text-field", 0));
        panel.type("new");
        slowClick(panel.find("tag-close", 0));
        assertFalse(f.getValue().contains("red"), f.getValue().toString());
    }

    @Test
    public void caretBlinksAfterATag() {
        TagField f = new TagField(List.of());
        f.css("width: 400px");
        panel.getRoot().add(f);
        panel.update(3);
        panel.click(panel.find("text-field", 0));
        assertTrue(blinks(), "before");
        panel.type("a");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(List.of("a"), f.getValue());
        assertTrue(blinks(), "the caret stands still");
    }

    boolean blinks() {
        Set<Boolean> seen = new HashSet<>();
        for (int i = 0; i < 80; i++) {
            panel.update();
            seen.add(panel.find("caret", 0).hasState("off"));
        }
        return seen.size() == 2;
    }

    @Test
    public void sliderFollowsAnObjectThatIsChanged() {
        Vector2f[] range = {new Vector2f(2, 8)};
        RangeSlider s = new RangeSlider(0, 10, 1, 2, 8);
        s.bind(() -> range[0], v -> range[0] = v);
        panel.getRoot().add(s);
        panel.update(3);
        UiElement low = panel.find("thumb", 0);
        panel.getInput().setFocus(low, false);
        panel.key(KeyInput.KEY_RIGHT);
        assertEquals(3, range[0].x);
        float x = panel.left(low);
        range[0].x = 0;
        panel.update(3);
        assertTrue(panel.left(low) < x - 5, "the thumb stays at " + x);
    }

    @Test
    public void bothThumbsAtTheEnd() {
        RangeSlider s = new RangeSlider(0, 10, 1, 10, 10);
        panel.getRoot().add(s);
        panel.update(3);
        UiElement t = panel.find("thumb", 1);
        panel.dragFrom(panel.left(t) + 11, panel.top(t) + 8, -60, 0);
        assertTrue(s.getValue().x < 10, "neither thumb moves");
    }

    @Test
    public void bothEndsKeepTheirDistance() {
        RangeSlider s = new RangeSlider(0, 10, 4, 0, 4);
        panel.getRoot().add(s);
        panel.update(3);
        UiElement a = panel.find("thumb", 0), b = panel.find("thumb", 1);
        panel.dragFrom((panel.left(a) + panel.left(b)) / 2 + 8, panel.top(a) + 8, 200, 0);
        assertEquals(4, s.getValue().y - s.getValue().x);
    }

    @Test
    public void enterTakesTheFirstMatch() {
        List<String> o = new ArrayList<>();
        for (int i = 0; i < 20; i++) o.add("item " + (char) ('a' + i));
        o.add("xa");
        o.add("xb");
        o.add("xc");
        o.add("xd");
        Dropdown<String> d = new Dropdown<>(o, "item a", s -> s);
        d.css("width: 200px");
        panel.getRoot().add(d);
        panel.update(3);
        panel.click(d);
        panel.update(2);
        UiElement third = panel.find("option", 2);
        move(panel.left(third) + 20, panel.top(third) + 10);
        panel.type("x");
        panel.update(2);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("xa", d.getValue());
    }

    @Test
    public void deepBrackets() {
        NumberField f = new NumberField(1);
        panel.getRoot().add(f);
        panel.update(3);
        panel.click(f);
        assertDoesNotThrow(() -> panel.type("(".repeat(20_000)));
    }

    // ------------------------------------------------------------ scene
    final Node scene = new Node("scene");
    final Geometry box = new Geometry("box", new Box(1, 1, 1));
    final List<String> events = new ArrayList<>();
    SceneView view;

    void scene() {
        box.setModelBound(new BoundingBox());
        box.updateModelBound();
        scene.attachChild(box);
        scene.updateGeometricState();
        view = new SceneView(new RenderManager(new NullRenderer()), scene, 1);
        view.css("size: 400px 300px");
        view.getCamera().setLocation(new Vector3f(0, 0, 10));
        view.lookAt(Vector3f.ZERO);
        Interaction.of(box).on(EventType.CLICK, e -> events.add("click"));
        panel.getRoot().add(view);
        panel.update(3);
    }

    @Test
    public void sameInputTwice() {
        scene();
        UiInput in = new UiInput();
        view.setInput(in);
        view.setInput(in);
        panel.update();
        panel.clickAt(200, 150, 0);
        assertEquals(List.of("click"), events);
    }

    @Test
    public void hoverUnderACoverAfterAClick() {
        scene();
        view.setInput(new UiInput());
        Button cover = new Button("X");
        cover.css("position: absolute; left: 200px; top: 130px; size: 40px 40px");
        view.add(cover);
        panel.update(2);
        move(210, 150);
        assertNull(view.getInput().getHovered(), "before");
        panel.clickAt(180, 150, 0);
        assertEquals(1, events.size());
        move(210, 150);
        move(212, 150);
        assertNull(view.getInput().getHovered());
    }

    @Test
    public void refusedInputIsLeftAlone() throws Exception {
        scene();
        int before = ((List<?>) get(panel.getInput(), "layers")).size();
        assertThrows(IllegalArgumentException.class, () -> view.setInput(panel.getInput()));
        assertEquals(before, ((List<?>) get(panel.getInput(), "layers")).size());
    }

    @Test
    public void flightEndsWhenTheViewIsTakenOut() {
        scene();
        move(200, 40);
        button(1, true, 200, 40);
        panel.getInput().key(KeyInput.KEY_W, true, false);
        panel.update(30);
        view.removeFromParent();
        float z = view.getCamera().getLocation().z;
        button(1, false, 200, 40);
        panel.update(100);
        panel.getRoot().add(view);
        panel.update(30);
        assertEquals(z, view.getCamera().getLocation().z, 0.01f);
    }

    @Test
    public void blurReachesTheScene() {
        scene();
        UiContext c = new UiContext(TestPanel.ASSETS);
        UiRoot screen = new UiRoot(c, 400, 200);
        screen.setLocalScale(0.01f);
        screen.setLocalTranslation(-2, 1, 3);
        NumberField f = new NumberField(1);
        f.css("size: 400px 200px");
        screen.add(f);
        scene.attachChild(screen);
        view.setInput(c.getInput());
        TextField outside = new TextField("");
        panel.getRoot().add(outside);
        for (int i = 0; i < 3; i++) {
            scene.updateLogicalState(0.02f);
            scene.updateGeometricState();
            panel.update();
        }
        panel.clickAt(200, 150, 0);
        panel.getInput().text("7");
        panel.click(outside);
        panel.update(3);
        assertEquals(7.0, f.getValue());
    }

    @Test
    public void marksComeBackWithUndo() {
        show("a\nb\nc");
        editor.mark(2, "x");
        editor.goTo(2, 1);
        ctrl(KeyInput.KEY_X);
        assertEquals("", marked());
        ctrl(KeyInput.KEY_Z);
        assertEquals("b;", marked());
        panel.key(KeyInput.KEY_DOWN, KeyEvent.ALT);
        assertEquals("b;", marked());
        ctrl(KeyInput.KEY_Z);
        assertEquals("a\nb\nc", editor.getValue());
        assertEquals("b;", marked());
        ctrl(KeyInput.KEY_Y);
        assertEquals("b;", marked());
    }

    @Test
    public void newMarksStayWithUndo() {
        show("a\nb\nc");
        editor.mark(2, "x");
        editor.goTo(1, 2);
        panel.type("x");
        editor.clearMarks();
        editor.mark(3, "y");
        ctrl(KeyInput.KEY_Z);
        assertEquals("c;", marked());
    }
}
