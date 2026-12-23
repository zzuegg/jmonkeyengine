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
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Items inside of items, such as a scene graph or the files in a folder. The
 * tree reads the items through functions, so any data can be shown without
 * copying it. Style sheets call it "tree-view" and each row "list-row".
 *
 * @param <T> the type of the items
 */
public class TreeView<T> extends UiElement {

    private static final float INDENT = 16;

    /**
     * Decides about items that the user drags onto others.
     *
     * @param <T> the type of the items
     */
    public interface Mover<T> {
        /**
         * Tells whether an item can be put into another one.
         *
         * @param item the item that is dragged
         * @param parent the item under the pointer
         * @return true to allow it
         */
        boolean canMove(T item, T parent);

        /**
         * Puts an item into another one.
         *
         * @param item the item that was dragged
         * @param parent its new parent
         */
        void move(T item, T parent);

        /**
         * Tells whether the user can choose the place among the other items in
         * the same parent.
         *
         * @return true to allow dropping between items
         */
        default boolean isOrdered() {
            return false;
        }

        /**
         * Puts all selected items into another one.
         *
         * @param items the items that were dragged, in the order of the tree
         * @param parent their new parent
         * @param index the place among the items that are in the parent now,
         *     or -1 for the end
         */
        default void move(List<T> items, T parent, int index) {
            for (T item : items) {
                move(item, parent);
            }
        }
    }

    /** Where a drop on a row goes. */
    private enum Zone { ABOVE, INTO, BELOW }

    private final Function<? super T, ? extends List<? extends T>> childrenOf;
    private Function<? super T, ? extends T> parentOf;
    private final Function<? super T, String> text;
    private Function<? super T, String> icon;
    private final ListView<T> list;
    private final Map<T, Integer> depths = new IdentityHashMap<>();
    /** What each visible item is in. The outermost ones are in null. */
    private final Map<T, T> parents = new HashMap<>();
    private final Set<T> expanded = new HashSet<>();
    private final List<T> visible = new ArrayList<>();
    private List<T> roots = List.of();
    /** A copy, because the application can change its list and set it again. */
    private Set<T> shownRoots = Set.of();
    private Mover<T> mover;
    /** The item under the last press. */
    private T pressed;

    /** The content of a row. */
    private final class Row extends UiElement {
        private final Icon arrow = new Icon("chevron-right");
        private final Icon symbol = new Icon("file");
        private final Label label = new Label("");
        private T item;

        Row() {
            super("tree-item");
            arrow.addClass("arrow");
            symbol.addClass("symbol");
            add(arrow, symbol, label);
            arrow.on(EventType.POINTER_DOWN, e -> {
                e.consume();
                if (e.getButton() == PointerEvent.PRIMARY) {
                    setExpanded(item, !isExpanded(item));
                }
            });
            arrow.onClick(PointerEvent::consume);
            // Selecting the item can scroll, and give this row another one.
            on(EventType.POINTER_DOWN, e -> pressed = e.getButton() == PointerEvent.PRIMARY ? item : null);
            on(EventType.DRAG_START, e -> {
                if (mover != null && pressed != null) {
                    drag(e);
                }
            });
            on(EventType.DRAG_OVER, e -> {
                Zone zone = zoneOf(e);
                mark(zone);
                if (zone != null) {
                    e.consume();
                }
            });
            on(EventType.DRAG_LEAVE, e -> mark(null));
            getInteraction().onState("drop", on -> {
                if (!on) {
                    mark(null);
                }
            });
            on(EventType.DROP, e -> {
                Zone zone = zoneOf(e);
                if (zone != null) {
                    e.consume();
                    drop(draggedBy(e), zone);
                }
            });
        }

        private void drag(PointerEvent e) {
            List<T> items = new ArrayList<>(list.getSelection());
            if (!items.contains(pressed)) {
                items = List.of(pressed);
            }
            List<T> all = items;
            // What lies in another dragged item moves with it.
            List<T> outer = new ArrayList<>(all);
            outer.removeIf(x -> all.stream().anyMatch(other -> other != x && isInside(x, other)));
            Object data = outer.size() == 1 ? outer.get(0) : new ArrayList<>(outer);
            String shown = outer.size() == 1 ? text.apply(outer.get(0)) : outer.size() + " items";
            DragLabel.start(e, getRoot(), data, new Label(shown));
        }

        private void mark(Zone zone) {
            setState("above", zone == Zone.ABOVE);
            setState("into", zone == Zone.INTO);
            setState("below", zone == Zone.BELOW);
        }

        /** Returns where the dragged items would go, or null if they can't go there. */
        private Zone zoneOf(PointerEvent e) {
            List<T> items = draggedBy(e);
            Vector2f p = e.getPoint(this);
            if (items.isEmpty() || p == null) {
                return null;
            }
            boolean into = canMove(items, item);
            if (mover.isOrdered() && parents.get(item) != null && canMove(items, parents.get(item))) {
                float edge = into ? 0.27f : 0.5f;
                if (p.y < getHeight() * edge) {
                    return Zone.ABOVE;
                }
                if (p.y > getHeight() * (1 - edge)) {
                    return Zone.BELOW;
                }
            }
            return into ? Zone.INTO : null;
        }

        private void drop(List<T> items, Zone zone) {
            T parent = zone == Zone.INTO ? item : parents.get(item);
            int index = -1;
            boolean open = expanded.contains(item) && !childrenOf.apply(item).isEmpty();
            if (zone == Zone.BELOW && open && canMove(items, item)) {
                // The line is drawn between the item and the first one in it.
                parent = item;
                index = 0;
            } else if (zone != Zone.INTO) {
                index = childrenOf.apply(parent).indexOf(item) + (zone == Zone.BELOW ? 1 : 0);
            }
            mover.move(items, parent, index);
            expanded.add(parent);
            refresh();
            list.setSelection(items);
        }

        private void show(T next) {
            item = next;
            arrow.set(Styles.MARGIN_LEFT, Length.px(depths.getOrDefault(item, 0) * INDENT));
            boolean leaf = childrenOf.apply(item).isEmpty();
            arrow.setState("leaf", leaf);
            arrow.setState("expanded", !leaf && expanded.contains(item));
            setState("expanded", !leaf && expanded.contains(item));
            setState("collapsed", !leaf && !expanded.contains(item));
            symbol.setShown(icon != null);
            if (icon != null) {
                symbol.setSymbol(icon.apply(item));
            }
            label.setText(text.apply(item));
        }
    }

    /**
     * Creates a tree.
     *
     * @param children finds the items in an item, which can be an empty list
     * @param text finds the text of an item
     */
    public TreeView(Function<? super T, ? extends List<? extends T>> children, Function<? super T, String> text) {
        super("tree-view");
        this.childrenOf = children;
        this.text = text;
        list = new ListView<>(Row::new, this::bind);
        list.css("flex: 1");
        list.onRowHidden(this::unbind);
        add(list);
        list.on(EventType.KEY_DOWN, this::key);
        list.onOpen(item -> setExpanded(item, !isExpanded(item)));
    }

    @SuppressWarnings("unchecked")
    private void bind(UiElement row, T item) {
        ((Row) row).show(item);
    }

    /** A row that is not needed now must not keep a closed scene in memory. */
    @SuppressWarnings("unchecked")
    private void unbind(UiElement row) {
        ((Row) row).item = null;
    }

    private boolean canMove(List<T> items, T parent) {
        for (T moved : items) {
            if (isInside(parent, moved) || !mover.canMove(moved, parent)) {
                return false;
            }
        }
        return true;
    }

    /** Returns the dragged items if they are from this tree, else an empty list. */
    @SuppressWarnings("unchecked")
    private List<T> draggedBy(PointerEvent e) {
        Object data = e.getDragData();
        if (mover == null || data == null) {
            return List.of();
        }
        List<Object> items = data instanceof List && !parents.containsKey(data) ? (List<Object>) data : List.of(data);
        return parents.keySet().containsAll(items) ? (List<T>) items : List.of();
    }

    private boolean isInside(T item, Object ancestor) {
        T at = item;
        // The number of steps is limited in case equal items lie in each other.
        for (int i = 0; at != null && i <= parents.size(); i++) {
            if (at.equals(ancestor)) {
                return true;
            }
            at = parents.get(at);
        }
        return false;
    }

    /**
     * Returns the list that shows the rows, for selection and scrolling.
     *
     * @return the list (not null)
     */
    public ListView<T> getList() {
        return list;
    }

    /**
     * Shows other items. If one of the outermost items was there before, all
     * expanded and selected items stay so. Otherwise this is another tree, also
     * if it is empty, and only what can be seen in it stays expanded and
     * selected. So expand items inside of collapsed ones after this call.
     *
     * @param roots the outermost items
     * @return this tree
     */
    public TreeView<T> setRoots(List<T> roots) {
        boolean other = !shownRoots.isEmpty() && Collections.disjoint(shownRoots, roots);
        this.roots = roots;
        refresh();
        if (other) {
            expanded.retainAll(parents.keySet());
            list.forgetAllBut(parents.keySet());
            pressed = null;
        }
        return this;
    }

    /**
     * Shows a symbol in front of each item.
     *
     * @param icon finds the name of the {@link Icon} for an item
     * @return this tree
     */
    public TreeView<T> setIcons(Function<? super T, String> icon) {
        this.icon = icon;
        refresh();
        return this;
    }

    /**
     * Lets the user drag items onto others.
     *
     * @param mover decides and does it, or null to stop it
     * @return this tree
     */
    public TreeView<T> setMover(Mover<T> mover) {
        this.mover = mover;
        return this;
    }

    /**
     * Calls back when the user selects something else.
     *
     * @param listener gets the selected items in the order of the tree
     * @return this tree
     */
    public TreeView<T> onSelect(Consumer<? super List<T>> listener) {
        list.onSelect(listener);
        return this;
    }

    /**
     * Shows changes of the items.
     */
    public final void refresh() {
        visible.clear();
        depths.clear();
        parents.clear();
        shownRoots = new HashSet<>(roots);
        for (T root : roots) {
            collect(root, null, 0);
        }
        list.setItems(visible);
    }

    private void collect(T item, T parent, int depth) {
        visible.add(item);
        depths.put(item, depth);
        parents.putIfAbsent(item, parent);
        if (expanded.contains(item)) {
            for (T child : childrenOf.apply(item)) {
                collect(child, item, depth + 1);
            }
        }
    }

    /**
     * Tells whether the items in an item are shown.
     *
     * @param item the item
     * @return true if they are shown
     */
    public boolean isExpanded(T item) {
        return expanded.contains(item);
    }

    /**
     * Shows or hides the items in an item.
     *
     * @param item the item
     * @param on true to show them
     */
    public void setExpanded(T item, boolean on) {
        if (on ? expanded.add(item) : expanded.remove(item)) {
            refresh();
        }
    }

    /**
     * Selects items. Listeners are not told.
     *
     * @param selection the items to select
     */
    public void setSelection(Collection<? extends T> selection) {
        list.setSelection(selection);
    }

    /**
     * Tells what an item is in. Without this, {@link #reveal} has to look
     * through the whole tree.
     *
     * @param parentOf finds the item around another one, or null for a root
     * @return this tree
     */
    public TreeView<T> setParents(Function<? super T, ? extends T> parentOf) {
        this.parentOf = parentOf;
        return this;
    }

    /**
     * Opens everything around an item and scrolls to it.
     *
     * @param item the item
     */
    public void reveal(T item) {
        if (parentOf != null) {
            for (T around = parentOf.apply(item); around != null; around = parentOf.apply(around)) {
                expanded.add(around);
            }
        } else {
            for (T root : roots) {
                if (expandTo(root, item)) {
                    break;
                }
            }
        }
        refresh();
        list.reveal(item);
    }

    private boolean expandTo(T from, T item) {
        if (from.equals(item)) {
            return true;
        }
        for (T child : childrenOf.apply(from)) {
            if (expandTo(child, item)) {
                expanded.add(from);
                return true;
            }
        }
        return false;
    }

    private void key(KeyEvent e) {
        T item = list.getLead();
        if (item == null) {
            return;
        }
        boolean open = isExpanded(item) && !childrenOf.apply(item).isEmpty();
        if (e.getKeyCode() == KeyInput.KEY_RIGHT && !childrenOf.apply(item).isEmpty()) {
            e.consume();
            if (open) {
                list.goTo(visible.indexOf(item) + 1, 0);
            } else {
                setExpanded(item, true);
            }
        } else if (e.getKeyCode() == KeyInput.KEY_LEFT) {
            e.consume();
            if (open) {
                setExpanded(item, false);
            } else if (parents.get(item) != null) {
                list.goTo(visible.indexOf(parents.get(item)), 0);
            }
        }
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        super.measureInside(availableWidth, availableHeight, store);
        store.x = Math.max(store.x, Math.min(160, availableWidth));
    }
}
