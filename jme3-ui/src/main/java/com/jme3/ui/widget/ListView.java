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
import com.jme3.scene.Spatial;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A list of any length. Only the rows that can be seen exist as elements, and
 * they are used again for other items while the list scrolls, so a list of a
 * million items is as fast as one of ten. Style sheets call it "list-view" and
 * each row "list-row". All rows have the same height.
 *
 * @param <T> the type of the items
 */
public class ListView<T> extends ScrollPane {

    private final Supplier<? extends UiElement> rowMaker;
    private final BiConsumer<UiElement, ? super T> binder;
    private final List<Row> rows = new ArrayList<>();
    private final List<Consumer<? super List<T>>> selectionListeners = new ArrayList<>();
    private final List<Consumer<? super T>> openListeners = new ArrayList<>();
    private final Set<T> selected = new HashSet<>();
    private List<? extends T> items = List.of();
    private float rowHeight = 26;
    private boolean multiple;
    private int lead = -1;
    private int pivot = -1;

    private static final class Row {
        private UiElement element;
        private int index = -1;
        private Object item;
    }

    /** Is as high as all rows together. */
    private static final class Body extends UiElement {
        private ListView<?> list;

        Body() {
            super("list-body");
        }

        @Override
        protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
            store.set(availableWidth < Float.POSITIVE_INFINITY ? availableWidth : list.getContentLength(),
                    list.items.size() * list.rowHeight);
        }

        @Override
        protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
            list.placeRows();
        }
    }

    /**
     * Creates a list whose rows are made and filled by the caller.
     *
     * @param rowMaker makes the content of a row
     * @param binder shows an item in the content that rowMaker made; it is
     *     called again when the row is used for another item
     */
    public ListView(Supplier<? extends UiElement> rowMaker, BiConsumer<UiElement, ? super T> binder) {
        super(new Body());
        ((Body) getContent()).list = this;
        addType("list-view");
        this.rowMaker = rowMaker;
        this.binder = binder;
        getInteraction().setFocusable(true);
        on(EventType.KEY_DOWN, this::key);
        onClick(e -> {
            if (e.getTarget() == this) {
                select(List.of(), true);
            }
        });
    }

    /**
     * Creates a list of texts.
     *
     * @param <T> the type of the items
     * @param text finds the text of an item
     * @return a new list
     */
    public static <T> ListView<T> ofText(Function<? super T, String> text) {
        return new ListView<>(() -> new Label(""), (label, item) -> ((Label) label).setText(text.apply(item)));
    }

    /**
     * Shows other items. The list is read while it is shown, so call {@link
     * #refresh()} when it changes.
     *
     * @param items the items (not null)
     * @return this list
     */
    public ListView<T> setItems(List<? extends T> items) {
        this.items = items;
        lead = Math.min(lead, items.size() - 1);
        refresh();
        return this;
    }

    /**
     * Returns the items.
     *
     * @return the items
     */
    public List<? extends T> getItems() {
        return items;
    }

    /**
     * Shows changes of the items.
     */
    public void refresh() {
        for (Row row : rows) {
            row.index = -1;
            row.item = null;
        }
        getContent().requestLayout();
    }

    /**
     * Sets the height of the rows.
     *
     * @param height the height
     * @return this list
     */
    public ListView<T> setRowHeight(float height) {
        rowHeight = height;
        refresh();
        return this;
    }

    /**
     * Returns the height of the rows.
     *
     * @return the height
     */
    public float getRowHeight() {
        return rowHeight;
    }

    /**
     * Lets the user select several items, with the control and shift keys.
     *
     * @param multiple true to allow it
     * @return this list
     */
    public ListView<T> setMultiple(boolean multiple) {
        this.multiple = multiple;
        return this;
    }

    /**
     * Calls back when the user selects something else.
     *
     * @param listener gets the selected items in the order of the list
     * @return this list
     */
    public ListView<T> onSelect(Consumer<? super List<T>> listener) {
        selectionListeners.add(listener);
        return this;
    }

    /**
     * Calls back when the user double-clicks an item or presses enter on it.
     *
     * @param listener gets the item
     * @return this list
     */
    public ListView<T> onOpen(Consumer<? super T> listener) {
        openListeners.add(listener);
        return this;
    }

    /**
     * Returns the selected items.
     *
     * @return the items, in the order of the list
     */
    public List<T> getSelection() {
        List<T> result = new ArrayList<>();
        if (!selected.isEmpty()) {
            for (T item : items) {
                if (selected.contains(item)) {
                    result.add(item);
                }
            }
        }
        return result;
    }

    /**
     * Selects items. Listeners are not told.
     *
     * @param selection the items to select
     */
    public void setSelection(Collection<? extends T> selection) {
        select(selection, false);
    }

    private void select(Collection<? extends T> selection, boolean byUser) {
        Set<T> next = new HashSet<>(selection);
        if (next.equals(selected)) {
            return;
        }
        selected.clear();
        selected.addAll(next);
        for (Row row : rows) {
            row.element.setState("selected", row.index >= 0 && selected.contains(row.item));
        }
        if (byUser) {
            List<T> now = getSelection();
            for (Consumer<? super List<T>> listener : new ArrayList<>(selectionListeners)) {
                listener.accept(now);
            }
        }
    }

    /**
     * Scrolls until an item can be seen.
     *
     * @param item the item
     */
    public void reveal(T item) {
        int index = items.indexOf(item);
        if (index >= 0) {
            reveal(getScroll(false), index * rowHeight, 0, rowHeight);
        }
    }

    /** The width that the rows want when the list scrolls to the sides. */
    float getContentLength() {
        float width = 0;
        Vector2f size = new Vector2f();
        for (Row row : rows) {
            if (row.index >= 0) {
                row.element.measureContent(Float.POSITIVE_INFINITY, rowHeight, size);
                width = Math.max(width, size.x);
            }
        }
        return width;
    }

    @Override
    protected void onScrolled() {
        placeRows();
    }

    /** Gives each visible item a row. */
    private void placeRows() {
        int first = Math.max(0, (int) Math.floor(getScroll(true) / rowHeight));
        int last = Math.min(items.size() - 1, (int) Math.floor((getScroll(true) + getViewHeight()) / rowHeight));
        int needed = Math.max(0, last - first + 1);
        while (rows.size() < needed) {
            Row row = makeRow();
            rows.add(row);
            getContent().add(row.element);
        }
        // An item keeps its row while it scrolls, so its animations go on.
        int size = rows.size();
        List<Row> free = new ArrayList<>();
        Row[] byIndex = new Row[needed];
        for (Row row : rows) {
            if (row.index >= first && row.index <= last && row.item == items.get(row.index)) {
                byIndex[row.index - first] = row;
            } else {
                free.add(row);
            }
        }
        for (int i = 0; i < needed; i++) {
            if (byIndex[i] == null) {
                byIndex[i] = free.remove(free.size() - 1);
                show(byIndex[i], first + i);
            }
        }
        for (Row row : free) {
            if (row.index >= 0 || row.element.isShown() && size > 0) {
                row.index = -1;
                row.item = null;
                row.element.setShown(false);
            }
        }
        float width = getContent().getContentWidth();
        for (int i = 0; i < needed; i++) {
            UiElement e = byIndex[i].element;
            e.arrange(getContent().getContentLeft(), getContent().getContentTop() + (first + i) * rowHeight, width,
                    rowHeight);
        }
    }

    private Row makeRow() {
        Row row = new Row();
        row.element = new UiElement("list-row").add(rowMaker.get());
        row.element.on(EventType.POINTER_DOWN, e -> {
            // The press selects, because a drag may follow.
            if (row.index >= 0 && !(selected.contains(row.item) && e.getButton() == PointerEvent.PRIMARY
                    && e.getModifiers() == 0)) {
                choose(row.index, e.getModifiers());
            }
        });
        row.element.onClick(e -> {
            e.consume();
            if (row.index < 0) {
                return;
            }
            if (e.getClickCount() == 2) {
                open(row.index);
            } else if (e.getModifiers() == 0) {
                choose(row.index, 0);
            }
        });
        return row;
    }

    private void show(Row row, int index) {
        T item = items.get(index);
        row.index = index;
        row.item = item;
        row.element.setShown(true);
        row.element.setState("selected", selected.contains(item));
        row.element.setState("odd", index % 2 != 0);
        binder.accept(row.element.getElements().get(0), item);
    }

    /**
     * Finds the item whose row contains a spatial, for example the target of a
     * drop.
     *
     * @param spatial something in a row
     * @return the item, or null if it is not in a row of this list
     */
    @SuppressWarnings("unchecked")
    public T getItemAt(Spatial spatial) {
        for (Spatial s = spatial; s != null && s != this; s = s.getParent()) {
            for (Row row : rows) {
                if (row.element == s) {
                    return (T) row.item;
                }
            }
        }
        return null;
    }

    private void open(int index) {
        T item = items.get(index);
        for (Consumer<? super T> listener : new ArrayList<>(openListeners)) {
            listener.accept(item);
        }
    }

    private void choose(int index, int modifiers) {
        T item = items.get(index);
        Set<T> next = new HashSet<>();
        if (multiple && (modifiers & KeyEvent.SHIFT) != 0 && pivot >= 0 && pivot < items.size()) {
            for (int i = Math.min(index, pivot); i <= Math.max(index, pivot); i++) {
                next.add(items.get(i));
            }
        } else {
            if (multiple && (modifiers & (KeyEvent.CTRL | KeyEvent.META)) != 0) {
                next.addAll(selected);
                if (!next.remove(item)) {
                    next.add(item);
                }
            } else {
                next.add(item);
            }
            pivot = index;
        }
        lead = index;
        select(next, true);
    }

    /** Returns the item that the arrow keys start from, or null. */
    T getLead() {
        return lead >= 0 && lead < items.size() ? items.get(lead) : null;
    }

    private void key(KeyEvent e) {
        int to = lead;
        int page = Math.max(1, (int) (getViewHeight() / rowHeight) - 1);
        switch (e.getKeyCode()) {
            case KeyInput.KEY_UP:
                to--;
                break;
            case KeyInput.KEY_DOWN:
                to++;
                break;
            case KeyInput.KEY_PGUP:
                to -= page;
                break;
            case KeyInput.KEY_PGDN:
                to += page;
                break;
            case KeyInput.KEY_HOME:
                to = 0;
                break;
            case KeyInput.KEY_END:
                to = items.size() - 1;
                break;
            case KeyInput.KEY_A:
                if (e.isCommand() && multiple) {
                    e.consume();
                    select(new ArrayList<>(items), true);
                }
                return;
            case KeyInput.KEY_RETURN:
            case KeyInput.KEY_NUMPADENTER:
                if (getLead() != null) {
                    e.consume();
                    open(lead);
                }
                return;
            default:
                return;
        }
        if (!items.isEmpty()) {
            e.consume();
            to = Math.max(0, Math.min(items.size() - 1, to));
            choose(to, e.getModifiers() & KeyEvent.SHIFT);
            reveal(getScroll(false), to * rowHeight, 0, rowHeight);
        }
    }
}
