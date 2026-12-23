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
 * text of a shortcut has the class "shortcut". A menu inside of this one stays
 * open while the pointer crosses other items on the way to it.
 */
public class Menu extends Popup {

    /** How long the pointer can stop on the way to the open child, in seconds. */
    private static final float PATIENCE = 0.3f;
    /** How far the pointer can stray from the way, because hands and pixels are not exact. */
    private static final float SLACK = 4;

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
    /** Where the pointer was last on the item of the open child, or null. */
    private Vector2f wayStart;
    /** What the item under the pointer does if the pointer is not on its way to the open child, or null. */
    private Runnable waiting;
    private float waited;
    /** The smallest distance to the open child so far. */
    private float closest;

    /**
     * Creates an empty menu.
     */
    public Menu() {
        addType("menu");
        on(EventType.KEY_DOWN, this::key);
        on(EventType.POINTER_MOVE, this::moved);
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
        onEnter(item, this::closeChild);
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
        onEnter(item, () -> openChild(child, item, false));
        item.on(EventType.POINTER_MOVE, e -> {
            if (openChild == child) {
                wayStart = e.getPoint(this);
            }
        });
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
        add(item);
        return item;
    }

    private void onEnter(UiElement item, Runnable action) {
        item.on(EventType.POINTER_ENTER, e -> {
            arrived();
            Runnable enter = () -> {
                waiting = null;
                if (item.getRoot() == null) {
                    // The program has taken it out while it was waiting.
                    return;
                }
                input().setFocus(item, false);
                action.run();
            };
            boolean another = openChild != null && openChild.getAnchor() != item;
            if (another && isOnTheWay(e.getPoint(this))) {
                if (waiting == null) {
                    waited = 0;
                    closest = Float.POSITIVE_INFINITY;
                }
                waiting = enter;
            } else {
                enter.run();
            }
        });
    }

    /** The pointer is in this menu, so those around it have nothing to wait for. */
    private void arrived() {
        for (Menu around = parentMenu; around != null; around = around.parentMenu) {
            around.waiting = null;
        }
    }

    private void moved(PointerEvent e) {
        arrived();
        if (waiting != null && !isOnTheWay(e.getPoint(this))) {
            waiting.run();
        }
    }

    /** Tells whether a point is between where the pointer left the item of the open child, and that child. */
    private boolean isOnTheWay(Vector2f point) {
        if (point == null || wayStart == null || openChild == null || !openChild.isOpen()
                || openChild.getWidth() <= 0) {
            return false;
        }
        Vector2f start = openChild.convertPoint(0, 0, this);
        Vector2f end = openChild.convertPoint(openChild.getWidth(), openChild.getHeight(), this);
        float edge = start.x + end.x > getWidth() ? start.x : end.x;
        float done = (point.x - wayStart.x) / (edge - wayStart.x);
        if (!(done > 0 && done <= 1)) {
            return false;
        }
        float distance = Math.abs(edge - point.x);
        if (distance <= closest - 1) {
            closest = distance;
            waited = 0;
        }
        return point.y >= wayStart.y + (start.y - wayStart.y) * done - SLACK
                && point.y <= wayStart.y + (end.y - wayStart.y) * done + SLACK;
    }

    @Override
    public void update(float tpf) {
        super.update(tpf);
        if (waiting != null) {
            waited += tpf;
            if (waited > PATIENCE) {
                waiting.run();
            }
        }
    }

    private UiInput input() {
        return getRoot().getContext().getInput();
    }

    private void openChild(Menu child, UiElement item, boolean takeFocus) {
        if (openChild != child || !child.isOpen()) {
            closeChild();
            waiting = null;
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
        wayStart = null;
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

    private static boolean isForMenus(int keyCode) {
        switch (keyCode) {
            case KeyInput.KEY_UP:
            case KeyInput.KEY_DOWN:
            case KeyInput.KEY_LEFT:
            case KeyInput.KEY_RIGHT:
            case KeyInput.KEY_TAB:
            case KeyInput.KEY_RETURN:
            case KeyInput.KEY_NUMPADENTER:
            case KeyInput.KEY_SPACE:
            case KeyInput.KEY_ESCAPE:
                return true;
            default:
                return false;
        }
    }

    private void key(KeyEvent e) {
        if (isForMenus(e.getKeyCode())) {
            // The keyboard decides now, and not where the pointer was going.
            waiting = null;
            arrived();
        }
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
        waiting = null;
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
