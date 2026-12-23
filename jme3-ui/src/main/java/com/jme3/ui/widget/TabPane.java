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

import com.jme3.scene.Spatial;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.event.UiAction;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Shows one of several pages, chosen by tabs. Style sheets call it "tab-pane",
 * and what is in it "tab-bar", "tab" and "tab-page". Tabs that do not fit are
 * reached with the wheel or a menu.
 */
public class TabPane extends UiElement {

    /**
     * A page and its tab.
     */
    public static final class Tab {
        private final String title;
        private final UiElement content;
        private final UiElement button = new UiElement("tab");
        private boolean closable;
        private UiElement close;
        private TabPane pane;

        /**
         * Creates a page.
         *
         * @param title the text of the tab
         * @param content what the page shows
         */
        public Tab(String title, UiElement content) {
            this.title = title;
            this.content = content;
            button.getInteraction().setFocusable(true);
            button.add(new Label(title));
            button.on(EventType.POINTER_DOWN, e -> {
                if (e.getButton() == PointerEvent.PRIMARY && !isInClose(e.getTarget())) {
                    pane.choose(this);
                }
            });
            button.onClick(e -> {
                e.consume();
                pane.choose(this);
            });
        }

        private boolean isInClose(Spatial target) {
            Spatial s = target;
            while (s != null && s != close) {
                s = s.getParent();
            }
            return s != null;
        }

        /**
         * Gives the tab a button that closes the page.
         *
         * @return this page
         */
        public Tab closable() {
            if (!closable) {
                closable = true;
                close = new UiElement("tab-close").add(new Icon("close"));
                close.onClick(e -> {
                    e.consume();
                    pane.close(this);
                });
                button.add(close);
            }
            return this;
        }

        /**
         * Tells whether the user can close the page.
         *
         * @return true if the tab has a button for it
         */
        public boolean isClosable() {
            return closable;
        }

        /**
         * Returns the text of the tab.
         *
         * @return the title
         */
        public String getTitle() {
            return title;
        }

        /**
         * Returns what the page shows.
         *
         * @return the content
         */
        public UiElement getContent() {
            return content;
        }

        /**
         * Returns the element that the user clicks.
         *
         * @return the tab element
         */
        public UiElement getButton() {
            return button;
        }

        /**
         * Returns the pane that the page is in.
         *
         * @return the pane, or null
         */
        public TabPane getPane() {
            return pane;
        }
    }

    private final UiElement header = new UiElement("tab-header");
    private final UiElement bar = new Bar();
    private final Button more = new Button();
    private final UiElement page = new UiElement("tab-page");
    private final List<Tab> tabs = new ArrayList<>();
    private final List<Consumer<? super Tab>> closeListeners = new ArrayList<>();
    private final List<Consumer<? super Tab>> selectListeners = new ArrayList<>();
    private Tab selected;
    /** The tab that must come into view once its place is known. */
    private Tab wanted;

    /** Holds the tabs, and scrolls if there are too many. */
    private final class Bar extends UiElement {
        Bar() {
            super("tab-bar");
            on(EventType.SCROLL, e -> {
                if (more.isShown()) {
                    e.consume();
                    show(getScrollX() - (e.getDeltaY() - e.getDeltaX()) * 60);
                }
            });
        }

        private float length() {
            if (tabs.isEmpty()) {
                return 0;
            }
            UiElement last = tabs.get(tabs.size() - 1).button;
            return last.getX() + last.getWidth();
        }

        private void show(float x) {
            setScroll(Math.max(0, Math.min(x, length() - getWidth())), 0);
        }

        @Override
        protected void onResized() {
            super.onResized();
            boolean tooMany = length() > header.getWidth() + 0.5f;
            if (more.isShown() != tooMany) {
                more.setShown(tooMany);
            }
            show(getScrollX());
            if (wanted != null && wanted.pane == TabPane.this) {
                UiElement button = wanted.button;
                show(Math.min(button.getX(), Math.max(getScrollX(), button.getX() + button.getWidth() - getWidth())));
            }
            if (!tooMany || more.getWidth() > 0) {
                wanted = null;
            }
        }
    }

    /**
     * Creates a pane without pages.
     */
    public TabPane() {
        super("tab-pane");
        more.addClass("quiet").add(new Icon("chevron-down"));
        more.setShown(false);
        more.onClick(e -> {
            e.consume();
            Menu menu = new Menu();
            for (Tab tab : tabs) {
                menu.add(new UiAction(tab.title, () -> choose(tab)).checkable(tab == selected));
            }
            menu.open(more, Popup.Side.BELOW);
        });
        header.add(bar, more);
        add(header, page);
    }

    /**
     * Adds a page at the end.
     *
     * @param title the text of its tab
     * @param content what it shows
     * @return this pane
     */
    public TabPane tab(String title, UiElement content) {
        addTab(new Tab(title, content), tabs.size());
        return this;
    }

    /**
     * Adds a page, and takes it out of the pane that it was in.
     *
     * @param tab the page
     * @param index its place among the pages
     */
    public void addTab(Tab tab, int index) {
        if (tab.pane != null) {
            tab.pane.removeTab(tab);
        }
        int at = Math.max(0, Math.min(tabs.size(), index));
        tab.pane = this;
        tabs.add(at, tab);
        bar.attachChildAt(tab.button, at);
        if (selected == null) {
            choose(tab);
        }
    }

    /**
     * Takes a page out. The page beside it is shown instead.
     *
     * @param tab the page
     */
    public void removeTab(Tab tab) {
        int index = tabs.indexOf(tab);
        if (index < 0) {
            return;
        }
        tabs.remove(tab);
        tab.pane = null;
        tab.button.removeFromParent();
        tab.button.setState("selected", false);
        if (selected == tab) {
            selected = null;
            tab.content.removeFromParent();
            if (!tabs.isEmpty()) {
                choose(tabs.get(Math.min(index, tabs.size() - 1)));
            }
        }
    }

    private void close(Tab tab) {
        removeTab(tab);
        for (Consumer<? super Tab> listener : new ArrayList<>(closeListeners)) {
            listener.accept(tab);
        }
    }

    /**
     * Calls back when the user closes a page.
     *
     * @param listener gets the page, which is out of the pane already
     * @return this pane
     */
    public TabPane onCloseTab(Consumer<? super Tab> listener) {
        closeListeners.add(listener);
        return this;
    }

    /**
     * Calls back when another page is shown.
     *
     * @param listener gets the page
     * @return this pane
     */
    public TabPane onSelect(Consumer<? super Tab> listener) {
        selectListeners.add(listener);
        return this;
    }

    /**
     * Shows a page.
     *
     * @param tab a page of this pane
     */
    public void choose(Tab tab) {
        if (tab == selected) {
            return;
        }
        if (selected != null) {
            selected.content.removeFromParent();
            selected.button.setState("selected", false);
        }
        selected = tab;
        tab.button.setState("selected", true);
        page.add(tab.content);
        wanted = tab;
        bar.requestLayout();
        for (Consumer<? super Tab> listener : new ArrayList<>(selectListeners)) {
            listener.accept(tab);
        }
    }

    /**
     * Returns the page that is shown.
     *
     * @return the page, or null if there are none
     */
    public Tab getSelected() {
        return selected;
    }

    /**
     * Returns the pages.
     *
     * @return an unmodifiable list, in order
     */
    public List<Tab> getTabs() {
        return Collections.unmodifiableList(tabs);
    }
}
