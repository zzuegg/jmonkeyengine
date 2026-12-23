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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.jme3.math.Vector2f;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Searching in a dropdown, choosing a range, words in a field, and texts that are
 * wrong.
 */
public class InputWidgetsTest {

    private final List<String> events = new ArrayList<>();
    private TestPanel panel;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 600, 400);
    }

    private <T extends UiElement> T show(T element) {
        panel.getRoot().add(element);
        panel.update(3);
        return element;
    }

    private Dropdown<String> manyOptions() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            names.add("Item " + i);
        }
        names.add("Box of items");
        Dropdown<String> d = new Dropdown<>(names, "Item 20", s -> s);
        d.onChange(events::add);
        d.css("width: 200px");
        return show(d);
    }

    @Test
    public void dropdownFindsWhatIsTyped() {
        Dropdown<String> d = manyOptions();
        panel.click(d);
        panel.update(3);
        panel.type("item 2");
        panel.update(2);
        assertEquals(11, options());
        panel.key(KeyInput.KEY_DOWN);
        panel.key(KeyInput.KEY_DOWN);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(List.of("Item 21"), events);
        panel.update(2);
        panel.click(d);
        panel.update(3);
        assertEquals(31, options(), "the last search is forgotten");
        panel.type("ox");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("Box of items", d.getValue());
        assertEquals(d, panel.getInput().getFocus());
    }

    private int options() {
        int count = 0;
        while (panel.find("option", count) != null) {
            count++;
        }
        return count;
    }

    @Test
    public void dropdownWithoutAMatch() {
        Dropdown<String> d = manyOptions();
        panel.click(d);
        panel.update(3);
        panel.type("nothing like this");
        panel.key(KeyInput.KEY_DOWN);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("Item 20", d.getValue());
        panel.key(KeyInput.KEY_ESCAPE);
        panel.update(2);
        assertEquals(0, options());
        assertTrue(events.isEmpty());
    }

    @Test
    public void searchedOptionCanBeClicked() {
        Dropdown<String> d = manyOptions();
        panel.click(d);
        panel.update(3);
        panel.type("7");
        panel.update(2);
        panel.click(panel.find("option", 1));
        assertEquals("Item 17", d.getValue());
        assertEquals(List.of("Item 17"), events);
    }

    @Test
    public void rangeSliderMovesEndsAndBoth() {
        RangeSlider r = new RangeSlider(0, 100, 1, 20, 60);
        r.css("width: 216px");
        show(r);
        float left = panel.left(r) + 8;
        float y = panel.top(r) + r.getHeight() / 2;
        panel.dragFrom(left + 40, y, 20, 0);
        assertEquals(new Vector2f(30, 60), r.getValue());
        panel.dragFrom(left + 90, y, 300, 0);
        assertEquals(new Vector2f(70, 100), r.getValue());
        panel.dragFrom(left + 140, y, 100, 0);
        assertEquals(new Vector2f(100, 100), r.getValue());
        // Both thumbs are at the right edge, and one has to come back.
        panel.dragFrom(left + 195, y, -95, 0);
        assertEquals(50, r.getValue().x, 3);
        panel.getInput().setFocus(panel.find("thumb", 0), true);
        panel.key(KeyInput.KEY_HOME);
        panel.key(KeyInput.KEY_RIGHT);
        assertEquals(new Vector2f(1, 100), r.getValue());
    }

    @Test
    public void rangeSliderEscapeGivesUp() {
        RangeSlider r = new RangeSlider(0, 1, 0, 0.2f, 0.6f);
        show(r);
        panel.getInput().pointerButton(0, true, panel.left(r) + 50, 400 - panel.top(r) - 8);
        panel.getInput().pointerMoved(panel.left(r) + 80, 400 - panel.top(r) - 8);
        panel.update();
        assertTrue(r.getValue().x > 0.3f);
        panel.getInput().key(KeyInput.KEY_ESCAPE, true, false);
        assertEquals(new Vector2f(0.2f, 0.6f), r.getValue());
    }

    @Test
    public void tagsAreTypedAndTakenOut() {
        TagField t = new TagField(List.of("stone"));
        t.css("width: 300px");
        t.onChange(tags -> events.add(String.join("+", tags)));
        show(t);
        panel.click(panel.find("text-field", 0));
        panel.type("moss");
        panel.key(KeyInput.KEY_RETURN);
        panel.type("wet,");
        panel.type("stone,");
        assertEquals(List.of("stone+moss", "stone+moss+wet"), events);
        panel.type("a");
        panel.key(KeyInput.KEY_BACK);
        assertEquals(3, t.getValue().size(), "this only deletes the letter");
        panel.key(KeyInput.KEY_BACK);
        assertEquals(List.of("stone", "moss"), t.getValue());
        panel.type("b");
        panel.update();
        assertEquals("b", ((TextField) panel.find("text-field", 0)).getValue(), "the field keeps the keyboard");
        panel.update(2);
        panel.click(panel.find("tag-close", 0));
        assertEquals("moss+b", events.get(events.size() - 1), "stone is out, and leaving the field takes b");
    }

    @Test
    public void wrongTextIsExplainedAndNotUsed() {
        TextField f = new TextField("name");
        f.setCheck(s -> s.isEmpty() ? "A name is needed" : null);
        f.onChange(events::add);
        f.onSubmit(s -> events.add("submit " + s));
        show(f);
        panel.click(f);
        panel.key(KeyInput.KEY_A, KeyEvent.CTRL);
        panel.key(KeyInput.KEY_BACK);
        panel.update(2);
        assertTrue(f.hasState("invalid"));
        assertEquals("A name is needed", ((Label) panel.find("popup", 0).getElements().get(0)).getText());
        panel.key(KeyInput.KEY_RETURN);
        assertTrue(events.isEmpty());
        panel.getInput().setFocus(null, false);
        panel.update(2);
        assertFalse(f.hasState("invalid"));
        assertNull(panel.find("popup", 0));
        assertEquals("name", f.getEditor().getText());
        panel.click(f);
        panel.type("x");
        assertEquals(1, events.size());
    }

    @Test
    public void numberFieldWorksThingsOut() {
        NumberField n = show(new NumberField(2));
        n.onChange(v -> events.add("" + v));
        panel.click(n);
        panel.type("3 * (0,25 + 1)");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(3.75, n.getValue());
        panel.click(n);
        panel.type("4x");
        assertNotNull(panel.find("popup", 0));
        panel.getInput().setFocus(null, false);
        panel.update(2);
        assertEquals(3.75, n.getValue(), "wrong text leaves the number alone");
        assertEquals(List.of("3.75"), events);
    }

    @Test
    public void arithmetic() {
        assertEquals(7, Arithmetic.evaluate("1+2*3"));
        assertEquals(-2, Arithmetic.evaluate("-(4 - 2)"));
        assertEquals(2, Arithmetic.evaluate("8/2/2"));
        assertEquals(1.5e-3, Arithmetic.evaluate("1.5e-3"));
        assertEquals(-5, Arithmetic.evaluate("1e1*-.5"));
        for (String wrong : new String[]{"", "1+", "(1", "1)", "2 3", "1/0", "a", "1..2", "e5", "NaN"}) {
            assertTrue(Double.isNaN(Arithmetic.evaluate(wrong)), wrong);
        }
    }
}
