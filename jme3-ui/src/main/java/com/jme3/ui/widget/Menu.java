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
import com.jme3.math.Vector2f;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.event.UiAction;
import java.util.function.Function;

/**
 * A list of actions that opens on demand, with menus inside of menus. Style
 * sheets call it "menu", and what is in it "menu-item" and "separator". The
 * text of a shortcut has the class "shortcut".
 */
public class Menu extends Popup {

    /** Follows an action while it is shown. */
    static final class ActionText extends Label {
        private final UiAction action;
        private final Function<UiAction, String> text;
        private final Runnable follower = this::follow;

        ActionText(UiAction action, Function<UiAction, String> text) {
            super(text.apply(action));
            this.action = action;
            this.text = text;
        }

        private void follow() {
            setText(text.apply(action));
        }

        @Override
        protected void onAttached() {
            super.onAttached();
            action.addListener(follower);
            follow();
        }

        @Override
        protected void onDetached() {
            action.removeListener(follower);
            super.onDetached();
        }
    }

    private Menu parentMenu;
    private Menu openChild;

    /**
     * Creates an empty menu.
     */
    public Menu() {
        addType("menu");
        on(EventType.KEY_DOWN, this::key);
    }

    /**
     * Adds an action.
     *
     * @param action the action, whose text, shortcut and state are shown
     * @return this menu
     */
    public Menu add(UiAction action) {
        Label text = new ActionText(action, UiAction::getText);
        UiElement mark = new UiElement("mark");
        if (action.isCheckable()) {
            mark.add(new Icon("check"));
        } else if (action.getIcon() != null) {
            mark.add(new Icon(action.getIcon()).addClass("symbol"));
        }
        UiElement item = item(mark, text);
        if (action.getShortcut() != null) {
            item.add(new ActionText(action, a -> a.getShortcut() == null ? "" : a.getShortcut().toString())
                    .addClass("shortcut"));
        }
        item.on(EventType.POINTER_ENTER, e -> closeChild());
        item.onClick(e -> closeAll());
        item.getInteraction().setAction(action);
        return this;
    }

    /**
     * Adds an action.
     *
     * @param text the text to show
     * @param command what to do
     * @return this menu
     */
    public Menu add(String text, Runnable command) {
        return add(new UiAction(text, command));
    }

    /**
     * Adds a menu that opens beside this one.
     *
     * @param text the text to show
     * @param child the menu
     * @return this menu
     */
    public Menu addMenu(String text, Menu child) {
        UiElement item = item(new UiElement("mark"), new Label(text));
        item.add(new Icon("chevron-right"));
        item.on(EventType.POINTER_ENTER, e -> openChild(child, item, false));
        item.onClick(e -> {
            e.consume();
            openChild(child, item, true);
        });
        item.on(EventType.KEY_DOWN, e -> {
            if (e.getKeyCode() == KeyInput.KEY_RIGHT) {
                e.consume();
                openChild(child, item, true);
            }
        });
        return this;
    }

    /**
     * Adds a line between groups of actions.
     *
     * @return this menu
     */
    public Menu addSeparator() {
        add(new UiElement("separator"));
        return this;
    }

    private UiElement item(UiElement mark, Label text) {
        UiElement item = new UiElement("menu-item");
        item.add(mark, text.css("flex: 1"));
        item.getInteraction().setFocusable(true);
        item.on(EventType.POINTER_ENTER, e -> input().setFocus(item, false));
        add(item);
        return item;
    }

    private UiInput input() {
        return getRoot().getContext().getInput();
    }

    private void openChild(Menu child, UiElement item, boolean takeFocus) {
        if (openChild != child || !child.isOpen()) {
            closeChild();
            openChild = child;
            child.parentMenu = this;
            child.open(item, Side.BESIDE);
        }
        if (takeFocus) {
            child.focusFirst();
        }
    }

    private void closeChild() {
        if (openChild != null) {
            openChild.close();
            openChild = null;
        }
    }

    /** Gives the keyboard to the first item. */
    void focusFirst() {
        // The items can only get the focus once their style is known.
        getRoot().update(0);
        for (UiElement e : getElements()) {
            if (e.getInteraction().isFocusable()) {
                input().setFocus(e, true);
                return;
            }
        }
    }

    private void key(KeyEvent e) {
        if (e.getKeyCode() == KeyInput.KEY_LEFT && parentMenu != null) {
            e.consume();
            close();
        }
    }

    private void closeAll() {
        Menu top = this;
        while (top.parentMenu != null && top.parentMenu.isOpen()) {
            top = top.parentMenu;
        }
        top.close();
    }

    @Override
    public void close() {
        closeChild();
        super.close();
    }

    /**
     * Opens this menu when an element is clicked with the secondary button.
     *
     * @param element the element
     */
    public void attachTo(UiElement element) {
        element.on(EventType.CONTEXT_CLICK, (PointerEvent e) -> {
            Vector2f p = e.getPoint(element);
            if (p != null) {
                e.consume();
                openAt(element, p.x, p.y);
            }
        });
    }
}
