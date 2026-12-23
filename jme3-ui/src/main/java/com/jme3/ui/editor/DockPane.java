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
package com.jme3.ui.editor;

import com.jme3.math.Vector2f;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Menu;
import com.jme3.ui.widget.SplitPane;
import com.jme3.ui.widget.TabPane.Tab;
import com.jme3.ui.widget.TabPane;
import com.jme3.ui.widget.Window;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Holds the panels of an application. The user can drag their tabs to other
 * places: into another group of tabs, to an edge of a group to split it, or to an
 * edge of the dock. A tab that is dropped outside of the dock, or with the
 * control key held, floats above the others in a window of its own. The layout
 * can be saved as text. Style sheets call it "dock-pane", the area that shows
 * where a tab would go "dock-preview", and the windows "dock-window".
 */
public class DockPane extends UiElement {

    /**
     * Where a panel goes.
     */
    public enum Side {
        /** Into the group of tabs. */
        CENTER,
        /** To the left. */
        LEFT,
        /** To the right. */
        RIGHT,
        /** Above. */
        TOP,
        /** Below. */
        BOTTOM
    }

    private static final float EDGE = 0.25f;
    /** How close to the edge of the dock a tab goes beside all others. */
    private static final float OUTER = 18;
    private static final float OUTER_SHARE = 0.25f;

    /** Holds panels that float above the others. */
    private static final class Floating extends Window {
        private final TabPane group;
        /** What was asked for, which counts until the first layout. */
        private final float[] place;

        Floating(TabPane group, float x, float y, float width, float height) {
            super("");
            this.group = group;
            place = new float[]{x, y, width, height};
            addType("dock-window");
            getContent().add(group.css("flex: 1"));
            css(String.format(Locale.ROOT, "size: %.1fpx %.1fpx", width, height));
            moveTo(x, y);
            group.onSelect(tab -> setTitle(tab.getTitle()));
            setTitle(group.getSelected().getTitle());
        }
    }

    private final UiElement preview = new UiElement("dock-preview");
    private UiElement content;
    private final List<Floating> windows = new ArrayList<>();
    private boolean dropped;

    /**
     * Creates an empty dock.
     */
    public DockPane() {
        super("dock-pane");
        preview.set(Styles.POSITION, Styles.Position.ABSOLUTE);
        preview.set(Styles.POINTER_EVENTS, Styles.PointerEvents.NONE);
        preview.setShown(false);
        add(preview);
    }

    /**
     * Adds a panel beside everything that is there.
     *
     * @param title the title, which must be different from all others if the
     *     layout is saved
     * @param panel the panel
     * @param side where it goes
     * @param ratio its share of the space, from 0 to 1
     * @return the tab of the panel
     */
    public Tab dock(String title, UiElement panel, Side side, float ratio) {
        Tab tab = new Tab(title, panel);
        if (content == null || side == Side.CENTER) {
            dock(tab, content == null ? null : docked().get(0), Side.CENTER, ratio);
        } else {
            split(content, group(tab), side, ratio);
        }
        return tab;
    }

    /**
     * Moves a panel, or adds one.
     *
     * @param tab the tab of the panel
     * @param beside the group of tabs to put it into or beside, or null for the
     *     first one
     * @param side where it goes
     * @param ratio its share of the space if it goes to an edge, from 0 to 1
     */
    public void dock(Tab tab, TabPane beside, Side side, float ratio) {
        TabPane old = tab.getPane();
        if (old != null && old == beside && (side == Side.CENTER || old.getTabs().size() == 1)) {
            return;
        }
        if (old != null) {
            old.removeTab(tab);
        }
        if (beside == null && content == null) {
            show(group(tab));
        } else {
            TabPane target = beside == null ? docked().get(0) : beside;
            if (side == Side.CENTER || windowOf(target) != null) {
                target.addTab(tab, target.getTabs().size());
                prepare(tab);
                target.choose(tab);
            } else {
                split(target, group(tab), side, ratio);
            }
        }
        if (old != null) {
            removeIfEmpty(old);
        }
    }

    /**
     * Puts a panel into a window that floats above the others. The panel goes
     * back when the user closes the window.
     *
     * @param tab the tab of the panel, which can be new
     * @param x the left edge, in this dock
     * @param y the top edge, in this dock
     * @param width the width of the window
     * @param height the height of the window
     */
    public void undock(Tab tab, float x, float y, float width, float height) {
        TabPane old = tab.getPane();
        if (old != null) {
            old.removeTab(tab);
        }
        open(group(tab), x, y, width, height);
        if (old != null) {
            removeIfEmpty(old);
        }
    }

    private void open(TabPane group, float x, float y, float width, float height) {
        Floating window = new Floating(group, x, y, width, height);
        windows.add(window);
        window.onClose(() -> {
            // The whole dock can leave the screen too. Then it stays as it is.
            if (window.getParentElement() != this && windows.remove(window)) {
                for (Tab tab : new ArrayList<>(group.getTabs())) {
                    group.removeTab(tab);
                    dock(tab, null, Side.CENTER, 1);
                }
            }
        });
        add(window);
    }

    private void undock(Tab tab, PointerEvent e) {
        TabPane group = tab.getPane();
        Vector2f p = e == null ? group.convertPoint(40, 40, this) : e.getPoint(this);
        if (p != null) {
            float width = Math.max(260, group.getWidth() * 0.7f);
            float height = Math.max(180, group.getHeight() * 0.7f);
            undock(tab, Math.max(0, Math.min(p.x - 40, getWidth() - width)),
                    Math.max(0, Math.min(p.y - 12, getHeight() - height)), width, height);
        }
    }

    private Floating windowOf(TabPane group) {
        for (Floating window : windows) {
            if (window.group == group) {
                return window;
            }
        }
        return null;
    }

    private void show(UiElement next) {
        content = next;
        attachChildAt(next.css("flex: 1"), 0);
    }

    private void split(UiElement target, TabPane added, Side side, float ratio) {
        boolean first = side == Side.LEFT || side == Side.TOP;
        UiElement parent = target.getParentElement();
        SplitPane around = parent instanceof SplitPane ? (SplitPane) parent : null;
        UiElement place = new UiElement();
        if (around != null) {
            around.replace(target, place);
        } else {
            target.removeFromParent();
        }
        SplitPane split = new SplitPane(side == Side.TOP || side == Side.BOTTOM, first ? ratio : 1 - ratio,
                first ? added : target, first ? target : added);
        if (around != null) {
            around.replace(place, split);
        } else {
            show(split);
        }
    }

    private void removeIfEmpty(TabPane group) {
        if (!group.getTabs().isEmpty()) {
            return;
        }
        Floating window = windowOf(group);
        if (window != null) {
            windows.remove(window);
            window.close();
            return;
        }
        if (group == content) {
            group.removeFromParent();
            content = null;
            return;
        }
        SplitPane split = (SplitPane) group.getParentElement();
        UiElement other = split.getFirst() == group ? split.getSecond() : split.getFirst();
        other.removeFromParent();
        if (split == content) {
            split.removeFromParent();
            show(other);
        } else {
            ((SplitPane) split.getParentElement()).replace(split, other);
        }
    }

    private TabPane group(Tab... tabs) {
        TabPane group = new TabPane();
        for (Tab tab : tabs) {
            group.addTab(tab, group.getTabs().size());
            prepare(tab);
        }
        group.onCloseTab(tab -> removeIfEmpty(group));
        group.on(EventType.DRAG_OVER, e -> {
            if (dragged(e) != null) {
                e.consume();
                Side outer = outerSide(group, e);
                if (e.isHeld(KeyEvent.CTRL)) {
                    preview.setShown(false);
                } else if (outer != null) {
                    showPreview(0, 0, getWidth(), getHeight(), outer, OUTER_SHARE);
                } else {
                    showPreview(group, sideAt(group, e));
                }
            }
        });
        group.on(EventType.DRAG_LEAVE, e -> preview.setShown(false));
        group.on(EventType.DROP, e -> {
            Tab tab = dragged(e);
            preview.setShown(false);
            if (tab != null) {
                e.consume();
                dropped = true;
                Side outer = outerSide(group, e);
                Side side = sideAt(group, e);
                if (e.isHeld(KeyEvent.CTRL)) {
                    undock(tab, e);
                } else if (outer != null) {
                    TabPane old = tab.getPane();
                    old.removeTab(tab);
                    removeIfEmpty(old);
                    if (content == null) {
                        show(group(tab));
                    } else {
                        split(content, group(tab), outer, OUTER_SHARE);
                    }
                } else if (side == null) {
                    insert(tab, group, e);
                } else {
                    dock(tab, group, side, 0.5f);
                }
            }
        });
        return group;
    }

    private void prepare(Tab tab) {
        if (!tab.getButton().getInteraction().listensTo(EventType.DRAG_START)) {
            tab.getButton().on(EventType.DRAG_START, e -> {
                e.consume();
                e.setDragData(tab);
                dropped = false;
            });
            tab.getButton().on(EventType.DRAG_END, e -> {
                preview.setShown(false);
                Vector2f p = e.getPoint(this);
                boolean outside = p == null || p.x < 0 || p.y < 0 || p.x > getWidth() || p.y > getHeight();
                if (!dropped && outside && tab.getPane() != null && groups().contains(tab.getPane())) {
                    undock(tab, e);
                }
            });
            tab.getButton().on(EventType.CONTEXT_CLICK, e -> {
                e.consume();
                showMenu(tab, e);
            });
            tab.getButton().on(EventType.POINTER_CANCEL, e -> preview.setShown(false));
        }
    }

    private void showMenu(Tab tab, PointerEvent e) {
        Vector2f p = e.getPoint(tab.getButton());
        if (p == null || !groups().contains(tab.getPane())) {
            return;
        }
        Menu menu = new Menu();
        if (windowOf(tab.getPane()) == null) {
            menu.add("Open in a window", () -> undock(tab, (PointerEvent) null));
        } else {
            menu.add("Put back", () -> dock(tab, null, Side.CENTER, 1));
        }
        menu.openAt(tab.getButton(), p.x, p.y);
    }

    private Tab dragged(PointerEvent e) {
        Object data = e.getDragData();
        return data instanceof Tab && groups().contains(((Tab) data).getPane()) ? (Tab) data : null;
    }

    /** Finds the part of a group that the pointer is in. Returns null for the bar with the tabs. */
    private Side sideAt(TabPane group, PointerEvent e) {
        Vector2f p = e.getPoint(group);
        UiElement bar = group.getElements().get(0);
        if (p == null || p.y < bar.getHeight()) {
            return null;
        }
        if (windowOf(group) != null) {
            return Side.CENTER;
        }
        float x = p.x / group.getWidth();
        float y = (p.y - bar.getHeight()) / (group.getHeight() - bar.getHeight());
        float nearest = Math.min(Math.min(x, 1 - x), Math.min(y, 1 - y));
        if (nearest > EDGE) {
            return Side.CENTER;
        }
        return nearest == x ? Side.LEFT : nearest == 1 - x ? Side.RIGHT : nearest == y ? Side.TOP : Side.BOTTOM;
    }

    /** Finds the edge of the dock that the pointer is close to, if there is something to be beside of. */
    private Side outerSide(TabPane group, PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (p == null || windowOf(group) != null || content == group) {
            return null;
        }
        return p.x < OUTER ? Side.LEFT : p.x > getWidth() - OUTER ? Side.RIGHT
                : p.y > getHeight() - OUTER ? Side.BOTTOM : p.y < OUTER * 0.4f ? Side.TOP : null;
    }

    private static int indexAt(TabPane group, PointerEvent e) {
        List<Tab> tabs = group.getTabs();
        for (int i = 0; i < tabs.size(); i++) {
            Vector2f p = e.getPoint(tabs.get(i).getButton());
            if (p != null && p.x < tabs.get(i).getButton().getWidth() * 0.5f) {
                return i;
            }
        }
        return tabs.size();
    }

    private void insert(Tab tab, TabPane group, PointerEvent e) {
        int index = indexAt(group, e);
        TabPane old = tab.getPane();
        if (old == group && group.getTabs().indexOf(tab) < index) {
            index--;
        }
        old.removeTab(tab);
        group.addTab(tab, index);
        group.choose(tab);
        removeIfEmpty(old);
    }

    private void showPreview(TabPane group, Side side) {
        Vector2f p = group.convertPoint(0, 0, this);
        float bar = group.getElements().get(0).getHeight();
        float x = p.x;
        float y = side == null ? p.y : p.y + bar;
        float w = group.getWidth();
        float h = side == null ? bar : group.getHeight() - bar;
        showPreview(x, y, w, h, side, 0.5f);
    }

    private void showPreview(float left, float top, float width, float height, Side side, float share) {
        boolean beside = side == Side.LEFT || side == Side.RIGHT;
        boolean above = side == Side.TOP || side == Side.BOTTOM;
        float w = width * (beside ? share : 1);
        float h = height * (above ? share : 1);
        float x = side == Side.RIGHT ? left + width - w : left;
        float y = side == Side.BOTTOM ? top + height - h : top;
        preview.css(String.format(Locale.ROOT, "left: %.1fpx; top: %.1fpx; size: %.1fpx %.1fpx; z-index: 10", x, y, w,
                h));
        preview.setShown(true);
    }

    /**
     * Returns all groups of tabs.
     *
     * @return the groups, from the top left to the bottom right, and then those
     *     in windows
     */
    public List<TabPane> groups() {
        List<TabPane> result = docked();
        windows.forEach(window -> result.add(window.group));
        return result;
    }

    private List<TabPane> docked() {
        List<TabPane> result = new ArrayList<>();
        collect(content, result);
        return result;
    }

    private static void collect(UiElement e, List<TabPane> out) {
        if (e instanceof TabPane) {
            out.add((TabPane) e);
        } else if (e instanceof SplitPane) {
            collect(((SplitPane) e).getFirst(), out);
            collect(((SplitPane) e).getSecond(), out);
        }
    }

    // --------------------------------------------------------------- saving

    /**
     * Describes the places of all panels.
     *
     * @return a text for {@link #restore(String, Function)}
     */
    public String save() {
        StringBuilder sb = new StringBuilder();
        if (content != null) {
            write(content, sb);
        }
        for (Floating window : windows) {
            boolean placed = window.getWidth() > 0;
            sb.append(sb.length() == 0 ? "" : " ").append(String.format(Locale.ROOT, "window %.0f %.0f %.0f %.0f ",
                    placed ? window.getX() : window.place[0], placed ? window.getY() : window.place[1],
                    placed ? window.getWidth() : window.place[2], placed ? window.getHeight() : window.place[3]));
            write(window.group, sb);
        }
        return sb.toString();
    }

    private static void write(UiElement e, StringBuilder sb) {
        if (e instanceof SplitPane) {
            SplitPane split = (SplitPane) e;
            sb.append(split.isVertical() ? "rows " : "columns ")
                    .append(String.format(Locale.ROOT, "%.4f", split.getRatio())).append(" (");
            write(split.getFirst(), sb);
            sb.append(' ');
            write(split.getSecond(), sb);
            sb.append(')');
        } else {
            TabPane group = (TabPane) e;
            sb.append("tabs ").append(group.getTabs().indexOf(group.getSelected())).append(" (");
            for (Tab tab : group.getTabs()) {
                sb.append('"').append(tab.getTitle().replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
                if (tab.isClosable()) {
                    sb.append('*');
                }
            }
            sb.append(')');
        }
    }

    /**
     * Puts all panels where they were when the layout was saved.
     *
     * @param layout the text from {@link #save()}
     * @param panels finds or makes the panel for a title, or returns null to
     *     leave it out
     * @throws IllegalArgumentException if the text is damaged; the layout stays
     *     as it is then
     */
    public void restore(String layout, Function<String, UiElement> panels) {
        Reader reader = new Reader(layout, panels);
        // Nothing moves before all of it was read, because the end can be damaged.
        Supplier<UiElement> docked = layout.isEmpty() || layout.startsWith("window ") ? null : reader.read();
        List<Runnable> floating = reader.readWindows();
        for (Floating window : new ArrayList<>(windows)) {
            windows.remove(window);
            window.close();
        }
        if (content != null) {
            content.removeFromParent();
            content = null;
        }
        UiElement next = docked == null ? null : docked.get();
        if (next != null) {
            show(next);
        }
        floating.forEach(Runnable::run);
    }

    /** Reads what write() has written. */
    private final class Reader {
        private final String text;
        private final Function<String, UiElement> panels;
        private int at;

        Reader(String text, Function<String, UiElement> panels) {
            this.text = text;
            this.panels = panels;
        }

        private IllegalArgumentException damaged() {
            return new IllegalArgumentException("Damaged layout at " + at + ": " + text);
        }

        private String word() {
            int start = at;
            while (at < text.length() && text.charAt(at) != ' ') {
                at++;
            }
            String word = text.substring(start, at);
            expect(' ');
            return word;
        }

        private void expect(char c) {
            if (at >= text.length() || text.charAt(at) != c) {
                throw damaged();
            }
            at++;
        }

        private float number() {
            try {
                return Float.parseFloat(word());
            } catch (NumberFormatException ex) {
                throw damaged();
            }
        }

        /** Reads all windows, and returns what opens them. */
        List<Runnable> readWindows() {
            List<Runnable> result = new ArrayList<>();
            while (at < text.length()) {
                if (at > 0) {
                    expect(' ');
                }
                if (!"window".equals(word())) {
                    throw damaged();
                }
                float x = number();
                float y = number();
                float width = number();
                float height = number();
                if (!text.startsWith("tabs ", at)) {
                    throw damaged();
                }
                Supplier<UiElement> group = read();
                result.add(() -> {
                    UiElement made = group.get();
                    if (made != null) {
                        open((TabPane) made, x, y, width, height);
                    }
                });
            }
            return result;
        }

        /** Reads a part, and returns what makes it, or null if none of its panels is there any more. */
        Supplier<UiElement> read() {
            String kind = word();
            float number = number();
            expect('(');
            if ("tabs".equals(kind)) {
                return readTabs((int) number);
            }
            if (!"rows".equals(kind) && !"columns".equals(kind)) {
                throw damaged();
            }
            Supplier<UiElement> readFirst = read();
            expect(' ');
            Supplier<UiElement> readSecond = read();
            expect(')');
            return () -> {
                UiElement first = readFirst.get();
                UiElement second = readSecond.get();
                if (first == null || second == null) {
                    return first == null ? second : first;
                }
                return new SplitPane("rows".equals(kind), number, first, second);
            };
        }

        private Supplier<UiElement> readTabs(int selected) {
            List<String> titles = new ArrayList<>();
            List<Boolean> closable = new ArrayList<>();
            while (at < text.length() && text.charAt(at) == '"') {
                titles.add(title());
                closable.add(at < text.length() && text.charAt(at) == '*');
                at += closable.get(closable.size() - 1) ? 1 : 0;
            }
            expect(')');
            return () -> makeTabs(titles, closable, selected);
        }

        private UiElement makeTabs(List<String> titles, List<Boolean> closable, int selected) {
            List<Tab> tabs = new ArrayList<>();
            Tab chosen = null;
            for (int i = 0; i < titles.size(); i++) {
                UiElement panel = panels.apply(titles.get(i));
                if (panel != null) {
                    Tab tab = new Tab(titles.get(i), panel);
                    tabs.add(closable.get(i) ? tab.closable() : tab);
                    chosen = i == selected ? tab : chosen;
                }
            }
            if (tabs.isEmpty()) {
                return null;
            }
            TabPane group = group(tabs.toArray(new Tab[0]));
            if (chosen != null) {
                group.choose(chosen);
            }
            return group;
        }

        private String title() {
            StringBuilder sb = new StringBuilder();
            at++;
            while (at < text.length() && text.charAt(at) != '"') {
                if (text.charAt(at) == '\\') {
                    at++;
                }
                if (at < text.length()) {
                    sb.append(text.charAt(at++));
                }
            }
            expect('"');
            return sb.toString();
        }
    }
}
