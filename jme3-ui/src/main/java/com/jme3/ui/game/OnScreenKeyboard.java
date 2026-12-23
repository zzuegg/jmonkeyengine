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
package com.jme3.ui.game;

import com.jme3.input.KeyInput;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.UiRoot;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.TextInput;
import java.util.ArrayList;
import java.util.List;

/**
 * Keys on the screen to enter text with a gamepad or by touch. Style sheets call
 * it "screen-keyboard" and each row "key-row".
 */
public class OnScreenKeyboard extends UiElement {

    private static final String[] LETTERS = {"1234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm"};
    private static final String[] CAPITALS = {"1234567890", "QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"};
    private static final String[] SYMBOLS = {"1234567890", "!?.,:;'\"()", "@#$%&*+-=", "/_<>[]~"};

    private final TextInput target;
    private final List<Runnable> doneListeners = new ArrayList<>();
    private String[] layout = LETTERS;

    /**
     * Creates a keyboard.
     *
     * @param target gets the text; it must be in the same panel or another one
     *     with the same input
     */
    public OnScreenKeyboard(TextInput target) {
        super("screen-keyboard");
        this.target = target;
        fill();
    }

    /**
     * Calls back when the user presses the last key.
     *
     * @param listener called without closing the keyboard
     * @return this keyboard
     */
    public OnScreenKeyboard onDone(Runnable listener) {
        doneListeners.add(listener);
        return this;
    }

    private void fill() {
        detachAllChildren();
        for (int i = 0; i < layout.length; i++) {
            UiElement row = new UiElement("key-row");
            if (i == layout.length - 1) {
                Button shift = key(new Button("").addClass("wide"), () -> show(layout == CAPITALS ? LETTERS : CAPITALS));
                shift.add(new Icon("arrow-up"));
                shift.setState("checked", layout == CAPITALS);
                row.add(shift);
            }
            for (char c : layout[i].toCharArray()) {
                row.add(key(new Button(String.valueOf(c)), () -> type(String.valueOf(c))));
            }
            if (i == layout.length - 1) {
                Button back = key(new Button("").addClass("wide"), this::back);
                back.add(new Icon("arrow-left"));
                row.add(back);
            }
            add(row);
        }
        add(new UiElement("key-row").add(
                key(new Button(layout == SYMBOLS ? "abc" : "?!&").addClass("wide"),
                        () -> show(layout == SYMBOLS ? LETTERS : SYMBOLS)),
                key(new Button("Space").addClass("space"), () -> type(" ")),
                key(new Button("Done").addClass("wide").addClass("primary"), () -> {
                    for (Runnable listener : new ArrayList<>(doneListeners)) {
                        listener.run();
                    }
                })));
    }

    private static Button key(UiElement button, Runnable command) {
        button.onClick(e -> {
            e.consume();
            command.run();
        });
        return (Button) button;
    }

    /** Shows other keys, and keeps the focus where it was. */
    private void show(String[] next) {
        int[] place = placeOfFocus();
        layout = next;
        fill();
        UiRoot root = getRoot();
        if (place != null && root != null) {
            root.update(0);
            List<UiElement> row = getElements().get(place[0]).getElements();
            root.getContext().getInput().setFocus(row.get(Math.min(place[1], row.size() - 1)), true);
        }
    }

    private int[] placeOfFocus() {
        if (getRoot() == null) {
            return null;
        }
        Object focus = getRoot().getContext().getInput().getFocus();
        for (int i = 0; i < getElements().size(); i++) {
            int index = getElements().get(i).getElements().indexOf(focus);
            if (index >= 0) {
                return new int[]{i, index};
            }
        }
        return null;
    }

    private void type(String text) {
        send(input -> input.text(text));
        if (layout == CAPITALS) {
            show(LETTERS);
        }
    }

    private void back() {
        send(input -> {
            input.key(KeyInput.KEY_BACK, true, false);
            input.key(KeyInput.KEY_BACK, false, false);
        });
    }

    /** The text field only takes text while it has the focus. */
    private void send(java.util.function.Consumer<UiInput> command) {
        UiInput input = getRoot().getContext().getInput();
        com.jme3.scene.Spatial key = input.getFocus();
        input.setFocus(target, false);
        command.accept(input);
        input.setFocus(key, true);
    }
}
