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
import com.jme3.ui.Narrator;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;

/**
 * Lets the user choose one of several options from a list that opens on demand.
 * Style sheets call it "dropdown", the list "dropdown-list", and each option
 * "option". A long list has a field to search in.
 *
 * @param <T> the type of the options
 */
public class Dropdown<T> extends ValueElement<T> {

    private final Label shown = new Label("");
    private final Popup popup = new Popup();
    private final ScrollPane pane = new ScrollPane();
    private final Function<? super T, String> text;
    private List<T> options = List.of();
    /** From this number of options on, the user can search. */
    private static final int MANY = 12;

    private boolean pointed;
    private Boolean searchable;
    private final TextField search = new TextField("");
    /** While searching, the keyboard stays in the field, and this option is lit. */
    private UiElement lit;
    private final List<T> found = new ArrayList<>();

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
        popup.add(search, pane);
        search.setPlaceholder("Search");
        search.onChange(typed -> find());
        search.on(EventType.KEY_DOWN, this::searchKey);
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

    /**
     * Shows or hides the field to search in. Without this call, it is shown if
     * there are more than 12 options.
     *
     * @param searchable true to show it
     * @return this dropdown
     */
    public Dropdown<T> setSearchable(boolean searchable) {
        this.searchable = searchable;
        return this;
    }

    private boolean isSearchable() {
        return searchable != null ? searchable : options.size() > MANY;
    }

    /** Shows the options that contain the typed text. Those that start with it come first. */
    private void find() {
        String wanted = search.getValue().trim().toLowerCase(Locale.ROOT);
        found.clear();
        for (T option : options) {
            if (text.apply(option).toLowerCase(Locale.ROOT).startsWith(wanted)) {
                found.add(option);
            }
        }
        for (T option : options) {
            if (text.apply(option).toLowerCase(Locale.ROOT).indexOf(wanted) > 0) {
                found.add(option);
            }
        }
        fill(found);
        pane.jumpTo(0, 0);
        List<UiElement> shownOptions = pane.getContent().getElements();
        light(shownOptions.isEmpty() ? null : shownOptions.get(0));
        if (found.isEmpty()) {
            pane.getContent().add(new Label("Nothing found").addClass("dim").css("padding: 6px 10px"));
        }
    }

    private void light(UiElement option) {
        if (lit != null) {
            lit.setState("lit", false);
        }
        lit = option;
        if (option != null) {
            option.setState("lit", true);
            if (isSearchable()) {
                announce(Narrator.textIn(option), true);
            }
        }
    }

    private void searchKey(KeyEvent e) {
        List<UiElement> all = pane.getContent().getElements();
        int index = lit == null ? -1 : all.indexOf(lit);
        if (e.getKeyCode() == KeyInput.KEY_UP || e.getKeyCode() == KeyInput.KEY_DOWN) {
            e.consume();
            index += e.getKeyCode() == KeyInput.KEY_UP ? -1 : 1;
            if (index >= 0 && index < all.size() && !found.isEmpty()) {
                light(all.get(index));
                pane.reveal(0, lit.getY(), 1, lit.getHeight());
            }
        } else if (e.getKeyCode() == KeyInput.KEY_RETURN || e.getKeyCode() == KeyInput.KEY_NUMPADENTER) {
            e.consume();
            if (index >= 0 && !found.isEmpty()) {
                choose(found.get(index));
            }
        }
    }

    private void choose(T option) {
        popup.close();
        edit(option);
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
        boolean searching = isSearchable();
        search.setShown(searching);
        search.setValue("");
        found.clear();
        found.addAll(options);
        UiElement chosen = fill(options);
        popup.set(Styles.MIN_WIDTH, Length.px(getWidth()));
        popup.open(this, Popup.Side.BELOW);
        getRoot().update(0);
        List<UiElement> list = pane.getContent().getElements();
        if (chosen == null && !list.isEmpty()) {
            chosen = list.get(0);
        }
        if (searching) {
            // Shorter lists must not make the popup jump to another width.
            popup.set(Styles.MIN_WIDTH, Length.px(popup.getWidth()));
            light(chosen);
            search.requestFocus();
        } else if (chosen != null) {
            getRoot().getContext().getInput().setFocus(chosen, false);
        }
        if (searching && chosen != null) {
            pane.reveal(0, chosen.getY(), 1, chosen.getHeight());
        }
    }

    /** Fills the list, and returns the option that is chosen now, or null. */
    private UiElement fill(List<T> shownOptions) {
        UiElement list = pane.getContent();
        list.detachAllChildren();
        lit = null;
        UiInput input = getRoot().getContext().getInput();
        boolean searching = isSearchable();
        UiElement chosen = null;
        for (T option : shownOptions) {
            UiElement e = new UiElement("option").add(new Label(text.apply(option)));
            // While searching, a press must not take the keyboard from the field.
            e.getInteraction().setFocusable(!searching);
            if (searching) {
                // An option that only came below a pointer at rest was not chosen.
                e.on(EventType.POINTER_MOVE, x -> light(e));
            }
            e.on(EventType.POINTER_ENTER, x -> {
                if (searching) {
                    return;
                }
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
                choose(option);
            });
            if (Objects.equals(option, getValue())) {
                e.setState("checked", true);
                chosen = e;
            }
            list.add(e);
        }
        return chosen;
    }

    @Override
    protected String getSpokenValue(Narrator narrator) {
        return getValue() == null ? "" : text.apply(getValue());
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
