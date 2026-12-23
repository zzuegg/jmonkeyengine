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
import com.jme3.ui.event.EventType;
import java.util.ArrayList;
import java.util.List;

/**
 * The menus of an application, side by side. Style sheets call it "menu-bar"
 * and each title "menu-title".
 */
public class MenuBar extends UiElement {

    private final List<UiElement> titles = new ArrayList<>();
    private final List<Menu> menus = new ArrayList<>();

    /**
     * Creates an empty menu bar.
     */
    public MenuBar() {
        super("menu-bar");
    }

    /**
     * Adds a menu.
     *
     * @param text the title
     * @param menu the menu
     * @return this menu bar
     */
    public MenuBar addMenu(String text, Menu menu) {
        UiElement title = new UiElement("menu-title").add(new Label(text));
        int index = menus.size();
        titles.add(title);
        menus.add(menu);
        title.getInteraction().setFocusable(true);
        title.onClick(e -> {
            e.consume();
            if (menu.isOpen()) {
                menu.close();
            } else {
                open(index, title.hasState("focus-visible"));
            }
        });
        title.on(EventType.POINTER_ENTER, e -> {
            if (isAnyOpen() && !menu.isOpen()) {
                open(index, false);
            }
        });
        title.on(EventType.KEY_DOWN, e -> {
            if (e.getKeyCode() == KeyInput.KEY_DOWN) {
                e.consume();
                open(index, true);
            }
        });
        menu.on(EventType.KEY_DOWN, e -> {
            boolean left = e.getKeyCode() == KeyInput.KEY_LEFT;
            if (left || e.getKeyCode() == KeyInput.KEY_RIGHT) {
                e.consume();
                open((index + (left ? menus.size() - 1 : 1)) % menus.size(), true);
            }
        });
        add(title);
        return this;
    }

    private boolean isAnyOpen() {
        for (Menu menu : menus) {
            if (menu.isOpen()) {
                return true;
            }
        }
        return false;
    }

    private void open(int index, boolean takeFocus) {
        for (Menu menu : menus) {
            menu.close();
        }
        menus.get(index).open(titles.get(index), Popup.Side.BELOW);
        if (takeFocus) {
            menus.get(index).focusFirst();
        }
    }
}
