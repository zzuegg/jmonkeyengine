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

import com.jme3.input.KeyInput;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Lets the user choose one of several options from a list that opens on demand.
 * Style sheets call it "dropdown", the list "dropdown-list", and each option
 * "option".
 *
 * @param <T> the type of the options
 */
public class Dropdown<T> extends ValueElement<T> {

    private final Label shown = new Label("");
    private final Popup popup = new Popup();
    private final ScrollPane pane = new ScrollPane();
    private final Function<? super T, String> text;
    private List<T> options = List.of();
    private boolean pointed;

    /**
     * Creates a dropdown.
     *
     * @param options the options
     * @param value the option that is chosen at first, or null for none
     * @param text finds the text to show for an option
     */
    public Dropdown(List<T> options, T value, Function<? super T, String> text) {
        super("dropdown", value);
        this.text = text;
        this.options = new ArrayList<>(options);
        popup.addClass("dropdown-list");
        popup.add(pane);
        add(shown.css("flex: 1"), new Icon("chevron-down"));
        getInteraction().setFocusable(true);
        onClick(e -> {
            e.consume();
            if (popup.isOpen()) {
                popup.close();
            } else {
                open();
            }
        });
        on(EventType.KEY_DOWN, this::key);
        setValue(value);
    }

    /**
     * Creates a dropdown for the constants of an enum.
     *
     * @param <E> the enum
     * @param value the constant that is chosen at first (not null)
     * @return a new dropdown
     */
    public static <E extends Enum<E>> Dropdown<E> of(E value) {
        return new Dropdown<>(Arrays.asList(value.getDeclaringClass().getEnumConstants()), value, E::toString);
    }

    /**
     * Replaces the options. The value stays, even if it is not one of them.
     *
     * @param options the options
     */
    public void setOptions(List<T> options) {
        popup.close();
        this.options = new ArrayList<>(options);
    }

    private void key(KeyEvent e) {
        boolean up = e.getKeyCode() == KeyInput.KEY_UP;
        if ((up || e.getKeyCode() == KeyInput.KEY_DOWN) && !options.isEmpty()) {
            e.consume();
            int index = options.indexOf(getValue()) + (up ? -1 : 1);
            edit(options.get(Math.max(0, Math.min(options.size() - 1, index))));
        }
    }

    private void open() {
        UiElement list = pane.getContent();
        list.detachAllChildren();
        UiInput input = getRoot().getContext().getInput();
        UiElement chosen = null;
        for (T option : options) {
            UiElement e = new UiElement("option").add(new Label(text.apply(option)));
            e.getInteraction().setFocusable(true);
            e.on(EventType.POINTER_ENTER, x -> {
                // What is below the pointer can be seen, and scrolling would fight the wheel.
                pointed = true;
                input.setFocus(e, false);
                pointed = false;
            });
            e.on(EventType.FOCUS, x -> {
                if (!pointed) {
                    pane.reveal(0, e.getY(), 1, e.getHeight());
                }
            });
            e.onClick(x -> {
                x.consume();
                popup.close();
                edit(option);
            });
            if (Objects.equals(option, getValue())) {
                e.setState("checked", true);
                chosen = e;
            }
            list.add(e);
        }
        popup.set(Styles.MIN_WIDTH, Length.px(getWidth()));
        popup.open(this, Popup.Side.BELOW);
        getRoot().update(0);
        if (chosen == null && !list.getElements().isEmpty()) {
            chosen = list.getElements().get(0);
        }
        if (chosen != null) {
            input.setFocus(chosen, false);
        }
    }

    @Override
    protected void onValueChanged() {
        shown.setText(isMixed() ? MIXED : getValue() == null ? "" : text.apply(getValue()));
    }

    @Override
    protected void onDetached() {
        popup.close();
        super.onDetached();
    }
}
