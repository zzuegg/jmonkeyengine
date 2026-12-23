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

import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.UiAction;
import java.util.ArrayList;
import java.util.List;

/**
 * A row of buttons for actions. Those that have an icon show only that, and
 * explain themselves with a tooltip. If the row is too narrow, the last actions
 * move into a menu. Style sheets call it "tool-bar".
 */
public class Toolbar extends UiElement {

    /** An element of the row, and the action if it is a button for one. */
    private static final class Entry {
        private final UiElement element;
        private final UiAction action;
        private float width;
        /** It is hidden because there is no room, and not by the application. */
        private boolean folded;

        Entry(UiElement element, UiAction action) {
            this.element = element;
            this.action = action;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final Button more = new Button();

    /**
     * Creates an empty row.
     */
    public Toolbar() {
        super("tool-bar");
        more.add(new Icon("more"));
        more.addClass("quiet").addClass("more");
        more.setShown(false);
        more.onClick(e -> {
            e.consume();
            openMenu();
        });
        super.add(more);
    }

    /**
     * Adds a button.
     *
     * @param action what it does
     * @return this row
     */
    public Toolbar add(UiAction action) {
        Button button;
        if (action.getIcon() == null) {
            button = new Button(action);
        } else {
            button = new Button();
            button.add(new Icon(action.getIcon()));
            button.getInteraction().setAction(action);
            Tooltip.attach(button, new Menu.ActionText(action, a -> a.getShortcut() == null ? a.getText()
                    : a.getText() + " (" + a.getShortcut() + ")"));
        }
        button.addClass("quiet");
        add(button, action);
        return this;
    }

    /**
     * Adds any element, such as a dropdown.
     *
     * @param elements the elements
     * @return this row
     */
    @Override
    public Toolbar add(UiElement... elements) {
        for (UiElement element : elements) {
            add(element, null);
        }
        return this;
    }

    /**
     * Adds a line between groups of buttons.
     *
     * @return this row
     */
    public Toolbar addSeparator() {
        return add(new UiElement("separator"));
    }

    /**
     * Moves everything that is added later to the other end.
     *
     * @return this row
     */
    public Toolbar addSpace() {
        return add(new UiElement("space"));
    }

    private void add(UiElement element, UiAction action) {
        entries.add(new Entry(element, action));
        attachChildAt(element, getElements().size() - 1);
    }

    private void openMenu() {
        Menu menu = new Menu();
        for (Entry entry : entries) {
            if (entry.folded && entry.action != null) {
                menu.add(entry.action);
            }
        }
        menu.open(more, Popup.Side.BELOW);
    }

    @Override
    protected void onResized() {
        super.onResized();
        // Hidden elements have no size, so what they had before counts.
        float needed = 0;
        float gap = 0;
        Entry before = null;
        int count = 0;
        for (Entry entry : entries) {
            UiElement e = entry.element;
            entry.folded &= !e.isShown();
            if (!e.isShown() && !entry.folded) {
                continue;
            }
            count++;
            if (e.isShown()) {
                entry.width = e.isStyleType("space") ? 0 : e.getWidth() + e.getHorizontalMargin(getWidth());
                if (before != null && before.element.isShown()) {
                    gap = Math.max(gap, e.getX() - before.element.getX() - before.element.getWidth());
                }
            }
            needed += entry.width;
            before = entry;
        }
        gap = Math.min(gap, 16);
        needed += gap * Math.max(0, count - 1);
        float room = getContentWidth();
        boolean tooMany = needed > room + 0.5f;
        float moreWidth = 34;
        float used = 0;
        for (Entry entry : entries) {
            if (!entry.element.isShown() && !entry.folded) {
                continue;
            }
            used += entry.width + gap;
            // Only actions can go into the menu.
            boolean shown = !tooMany || used + moreWidth <= room || entry.action == null && entry.width > 12;
            entry.folded = !shown;
            if (entry.element.isShown() != shown) {
                entry.element.setShown(shown);
            }
        }
        if (more.isShown() != tooMany) {
            more.setShown(tooMany);
        }
    }
}
