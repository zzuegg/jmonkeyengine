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
    }

    private final Function<? super T, ? extends List<? extends T>> childrenOf;
    private final Function<? super T, String> text;
    private Function<? super T, String> icon;
    private final ListView<T> list;
    private final Map<T, Integer> depths = new IdentityHashMap<>();
    /** What each visible item is in. The outermost ones are in null. */
    private final Map<T, T> parents = new HashMap<>();
    private final Set<T> expanded = new HashSet<>();
    private final List<T> visible = new ArrayList<>();
    private List<T> roots = List.of();
    private Mover<T> mover;

    /** The content of a row. */
    private final class Row extends UiElement {
        private final Icon arrow = new Icon("chevron-right");
        private final Icon symbol = new Icon("file");
        private final Label label = new Label("");
        private T item;
        private T pressed;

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
                    e.consume();
                    e.setDragData(pressed);
                }
            });
            on(EventType.DRAG_OVER, e -> {
                if (dropped(e) != null) {
                    e.consume();
                }
            });
            on(EventType.DROP, e -> {
                T moved = dropped(e);
                if (moved != null) {
                    e.consume();
                    mover.move(moved, item);
                    expanded.add(item);
                    refresh();
                }
            });
        }

        @SuppressWarnings("unchecked")
        private T dropped(PointerEvent e) {
            Object data = e.getDragData();
            return mover != null && data != null && parents.containsKey(data) && !isInside(item, data)
                    && mover.canMove((T) data, item) ? (T) data : null;
        }

        private void show(T next) {
            item = next;
            arrow.set(Styles.MARGIN_LEFT, Length.px(depths.getOrDefault(item, 0) * INDENT));
            boolean leaf = childrenOf.apply(item).isEmpty();
            arrow.setState("leaf", leaf);
            arrow.setState("expanded", !leaf && expanded.contains(item));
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
        add(list);
        list.on(EventType.KEY_DOWN, this::key);
        list.onOpen(item -> setExpanded(item, !isExpanded(item)));
    }

    @SuppressWarnings("unchecked")
    private void bind(UiElement row, T item) {
        ((Row) row).show(item);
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
     * Shows other items.
     *
     * @param roots the outermost items
     * @return this tree
     */
    public TreeView<T> setRoots(List<T> roots) {
        this.roots = roots;
        refresh();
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
     * Opens everything around an item and scrolls to it.
     *
     * @param item the item
     */
    public void reveal(T item) {
        for (T root : roots) {
            if (expandTo(root, item)) {
                break;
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
