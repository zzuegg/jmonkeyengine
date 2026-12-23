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
import com.jme3.ui.Narrator;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

    /** The size of the rows, and the same with the larger texts that the user may want. */
    private float givenHeight = 26;

    private float givenWidth;
    /** How much larger the rows have become since they were placed. */
    private float grown = 1;
    private float rowHeight = 26;
    /** The smallest width of an item if several of them share a row, else 0. */
    private float tileWidth;
    private int columns = 1;
    private boolean multiple;
    /** Where the arrow keys start, and where a range with the shift key does. */
    private final Mark lead = new Mark();
    private final Mark pivot = new Mark();
    private T revealed;
    /** Told about the content of rows that no item needs now, or null. */
    private Consumer<UiElement> hiddenListener;
    /** For each heading the index of the item below it, in rising order. */
    private int[] headings = {};
    /** What each heading is for, so that it keeps its element when others come and go. */
    private List<?> headingKeys = List.of();
    private Supplier<? extends UiElement> headingMaker;
    private BiConsumer<UiElement, Integer> headingBinder;
    private final List<Heading> headingRows = new ArrayList<>();

    private static final class Heading {
        private UiElement element;
        private int index = -1;
        private Object key;
        private boolean stale;
    }

    private static final class Row {
        private UiElement element;
        private int index = -1;
        private Object item;
        private boolean stale;
    }

    /** An item, and where it was seen last, because finding it takes long in a large list. */
    private final class Mark {
        private T item;
        private int index = -1;

        void set(T newItem, int newIndex) {
            item = newItem;
            index = newIndex;
        }

        /** Returns the index of the item, or -1 if it is gone. */
        int find() {
            if (item == null) {
                return -1;
            }
            int found = indexOf(item, index);
            if (found >= 0) {
                index = found;
            }
            return found;
        }
    }

    /** Is as high as all rows together. */
    private static final class Body extends UiElement {
        private ListView<?> list;

        Body() {
            super("list-body");
        }

        @Override
        protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
            list.countColumns(availableWidth);
            store.set(availableWidth < Float.POSITIVE_INFINITY ? availableWidth : list.getContentLength(),
                    list.getContentHeightOfRows());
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
            // It keeps its item, so that a drag or text in it goes on.
            row.stale = true;
        }
        for (Heading heading : headingRows) {
            heading.stale = true;
        }
        setContentHeight(getContentHeightOfRows());
        getContent().requestLayout();
    }

    /**
     * Sets what makes the headings between the items. The heading of the items at
     * the top stays in view while they scroll.
     *
     * @param maker makes a heading
     * @param binder shows a heading, whose index it gets
     */
    void setHeadings(Supplier<? extends UiElement> maker, BiConsumer<UiElement, Integer> binder) {
        headingMaker = maker;
        headingBinder = binder;
    }

    /**
     * Shows other items, with a heading above each of the given indexes. Several
     * can be at the same one. The keys tell the headings apart.
     */
    void setItems(List<? extends T> newItems, int[] newHeadings, List<?> keys) {
        headingKeys = keys;
        headings = newHeadings;
        setItems(newItems);
    }

    private float getContentHeightOfRows() {
        return ((items.size() + columns - 1) / columns + headings.length) * rowHeight;
    }

    /** Returns the number of headings above an item. */
    private int headingsAbove(int index) {
        int from = 0;
        int to = headings.length;
        while (from < to) {
            int middle = (from + to) >>> 1;
            if (headings[middle] <= index) {
                from = middle + 1;
            } else {
                to = middle;
            }
        }
        return from;
    }

    /** Returns the number of headings in the rows before a row, which counts both. */
    private int headingsBefore(int row) {
        int from = 0;
        int to = headings.length;
        while (from < to) {
            int middle = (from + to) >>> 1;
            if (headings[middle] + middle < row) {
                from = middle + 1;
            } else {
                to = middle;
            }
        }
        return from;
    }

    /** Returns the top edge of an item. */
    private float topOf(int index) {
        return (index / columns + headingsAbove(index)) * rowHeight;
    }

    /** Glides just as far as it takes to show an item, and not below the heading that stays in view. */
    private void revealRow(int index) {
        float covered = headings.length > 0 ? rowHeight : 0;
        reveal(getScroll(false), Math.max(0, topOf(index) - covered), 0, rowHeight + covered);
    }

    /** Goes to an item at once, if it can't be seen. */
    void jumpToRow(int index, float left) {
        float covered = headings.length > 0 ? rowHeight : 0;
        float top = topOf(index);
        jumpTo(left, Math.max(top + rowHeight - getViewHeight(), Math.min(top - covered, getScrollTop())));
    }

    private void countColumns(float width) {
        int count = tileWidth <= 0 || width >= Float.MAX_VALUE ? 1 : Math.max(1, (int) (width / tileWidth));
        if (count != columns) {
            columns = count;
            setContentHeight(getContentHeightOfRows());
        }
    }

    /**
     * Places the items beside each other, such as pictures in a gallery. As many
     * of them as fit are in each row.
     *
     * @param width the smallest width of an item, or 0 for one item in each row
     * @param height the height of an item
     * @return this list
     */
    public ListView<T> setTiles(float width, float height) {
        givenWidth = width;
        givenHeight = height;
        scaleRows();
        addClass("tiles");
        countColumns(getViewWidth());
        refresh();
        return this;
    }

    /** Tells whether the size of the rows has changed. */
    private boolean scaleRows() {
        float scale = getTextScale();
        float before = rowHeight;
        // Whole units, so that all rows look the same.
        rowHeight = scale == 1 ? givenHeight : Math.round(givenHeight * scale);
        tileWidth = givenWidth * scale;
        return rowHeight != before;
    }

    @Override
    protected void onStyleChanged() {
        super.onStyleChanged();
        float before = rowHeight;
        if (scaleRows()) {
            // The same items stay in view.
            grown *= rowHeight / before;
            refresh();
        }
    }

    private int indexOf(Object item, int hint) {
        return hint >= 0 && hint < items.size() && Objects.equals(items.get(hint), item) ? hint : items.indexOf(item);
    }

    /**
     * Sets the height of the rows. It grows with {@link com.jme3.ui.UiContext#setTextScale larger
     * texts}.
     *
     * @param height the height
     * @return this list
     */
    public ListView<T> setRowHeight(float height) {
        givenHeight = height;
        scaleRows();
        refresh();
        return this;
    }

    /**
     * Returns the height of the rows for texts of the usual size.
     *
     * @return the height
     */
    public float getRowHeight() {
        return givenHeight;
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
        if (selected.size() == 1 && selected.contains(lead.item)) {
            // The usual case must not depend on the length of the list.
            if (lead.find() >= 0) {
                result.add(items.get(lead.index));
            }
        } else if (!selected.isEmpty()) {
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
        if (!selection.isEmpty() && !new HashSet<T>(selection).contains(lead.item)) {
            T first = selection.iterator().next();
            lead.set(first, -1);
            pivot.set(first, -1);
        }
        select(selection, false);
    }

    /** Calls back when a row is not needed any more, so that it can let go of its item. */
    void onRowHidden(Consumer<UiElement> listener) {
        hiddenListener = listener;
    }

    /** Lets go of all items but some, also of those that are selected but not in the list now. */
    void forgetAllBut(Set<T> known) {
        selected.retainAll(known);
        for (Mark mark : List.of(lead, pivot)) {
            if (!known.contains(mark.item)) {
                mark.set(null, -1);
            }
        }
        if (!known.contains(revealed)) {
            revealed = null;
        }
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
        if (getViewHeight() <= 0) {
            // Nothing is known about the room yet.
            revealed = item;
            return;
        }
        int index = item.equals(lead.item) ? lead.find() : items.indexOf(item);
        if (index >= 0) {
            revealRow(index);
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
        if (revealed != null && getViewHeight() > 0) {
            int index = items.indexOf(revealed);
            revealed = null;
            if (topOf(index) + rowHeight > getViewHeight()) {
                jumpTo(getScroll(false), topOf(index) + rowHeight - getViewHeight());
            }
        }
        placeRows();
    }

    @Override
    protected String getSpokenValue(Narrator narrator) {
        int index = lead.find();
        if (index < 0) {
            return items.isEmpty() ? narrator.translate("empty") : "";
        }
        for (Row row : rows) {
            if (row.index == index && !row.stale) {
                UiElement content = row.element.getElements().get(0);
                String state =
                        content.hasState("expanded")
                                ? ", " + narrator.translate("expanded")
                                : content.hasState("collapsed")
                                        ? ", " + narrator.translate("collapsed")
                                        : "";
                return Narrator.textIn(row.element)
                        + state
                        + ", "
                        + narrator.translate("{0} of {1}", index + 1, items.size());
            }
        }
        // It comes when the list has scrolled there.
        return null;
    }

    /** Gives each visible item a row. */
    private void placeRows() {
        if (grown != 1) {
            float top = getScrollTop() * grown;
            int chosen = lead.find();
            float from = chosen < 0 ? -1 : topOf(chosen);
            boolean inView = from >= top - 1 && from + rowHeight <= top + getViewHeight() * grown + 1;
            grown = 1;
            jumpTo(getScroll(false), top);
            if (inView) {
                jumpToRow(chosen, getScroll(false));
            }
        }
        int firstRow = Math.max(0, (int) Math.floor(getScroll(true) / rowHeight));
        int endRow = (int) Math.floor((getScroll(true) + getViewHeight()) / rowHeight) + 1;
        placeHeadings(firstRow, endRow);
        int first = (firstRow - headingsBefore(firstRow)) * columns;
        int last = Math.min(items.size(), (endRow - headingsBefore(endRow)) * columns) - 1;
        int needed = Math.max(0, last - first + 1);
        while (rows.size() < needed) {
            Row row = makeRow();
            rows.add(row);
            getContent().add(row.element);
        }
        // An item keeps its row while it scrolls or moves in the list, so that
        // animations, drags and typed text stay with it.
        List<Row> free = new ArrayList<>();
        Row[] byIndex = new Row[needed];
        for (Row row : rows) {
            if (row.index >= first && row.index <= last && Objects.equals(row.item, items.get(row.index))) {
                byIndex[row.index - first] = row;
            } else {
                free.add(row);
            }
        }
        Map<Object, Row> moved = new HashMap<>();
        for (Row row : free) {
            if (row.stale && row.index >= 0) {
                moved.put(row.item, row);
            }
        }
        for (int i = 0; i < needed && !moved.isEmpty(); i++) {
            Row row = byIndex[i] == null ? moved.remove(items.get(first + i)) : null;
            if (row != null) {
                byIndex[i] = row;
                free.remove(row);
            }
        }
        for (int i = 0; i < needed; i++) {
            if (byIndex[i] == null) {
                byIndex[i] = free.remove(free.size() - 1);
                byIndex[i].stale = true;
            }
            if (byIndex[i].stale) {
                show(byIndex[i], first + i);
            }
        }
        for (Row row : free) {
            row.stale = false;
            row.index = -1;
            row.item = null;
            if (row.element.isShown()) {
                row.element.setShown(false);
                if (hiddenListener != null) {
                    hiddenListener.accept(row.element.getElements().get(0));
                }
            }
        }
        float width = getContent().getContentWidth() / columns;
        for (int i = 0; i < needed; i++) {
            UiElement e = byIndex[i].element;
            e.arrange(getContent().getContentLeft() + (first + i) % columns * width,
                    getContent().getContentTop() + topOf(first + i), width, rowHeight);
        }
    }

    /** Goes up to a heading if it is only in view because it stays there, for example when its items go. */
    void jumpToHeading(int index) {
        jumpTo(getScroll(false), Math.min(getScrollTop(), (headings[index] + index) * rowHeight));
    }

    private boolean hasFocus(Heading heading) {
        return getRoot() != null
                && getRoot().getContext().getInput().getFocus() == heading.element.getElements().get(0);
    }

    private void focusList() {
        getRoot().getContext().getInput().setFocus(this, true);
    }

    /** Gives the headings in some rows an element each, and one to that of the first row. */
    private void placeHeadings(int firstRow, int endRow) {
        if (headings.length == 0 && headingRows.isEmpty()) {
            return;
        }
        int first = Math.max(0, headingsBefore(firstRow + 1) - 1);
        int needed = Math.max(0, Math.min(headings.length, headingsBefore(endRow)) - first);
        List<Heading> free = new ArrayList<>(headingRows);
        Heading[] byIndex = new Heading[needed];
        for (int i = 0; i < needed; i++) {
            for (Heading heading : free) {
                if (heading.index >= 0 && Objects.equals(heading.key, headingKeys.get(first + i))) {
                    byIndex[i] = heading;
                    heading.stale |= heading.index != first + i;
                    free.remove(heading);
                    break;
                }
            }
        }
        for (Heading heading : free) {
            // The keys must not turn the group that its element is for next.
            if (heading.index >= 0 && hasFocus(heading)) {
                focusList();
            }
            heading.index = -1;
            heading.key = null;
        }
        for (int i = 0; i < needed; i++) {
            if (byIndex[i] == null) {
                if (free.isEmpty()) {
                    Heading made = new Heading();
                    made.element = new UiElement("list-heading").add(headingMaker.get());
                    headingRows.add(made);
                    getContent().add(made.element);
                    free.add(made);
                }
                byIndex[i] = free.remove(free.size() - 1);
                byIndex[i].stale = true;
            }
            Heading heading = byIndex[i];
            if (heading.stale) {
                heading.stale = false;
                boolean other = heading.index < 0;
                heading.index = first + i;
                heading.key = headingKeys.get(first + i);
                if (!heading.element.isShown()) {
                    heading.element.setShown(true);
                }
                headingBinder.accept(heading.element.getElements().get(0), heading.index);
                if (other) {
                    heading.element.skipTransitions();
                }
            }
        }
        for (Heading heading : free) {
            if (heading.element.isShown()) {
                heading.element.setShown(false);
            }
        }
        UiElement body = getContent();
        for (int i = 0; i < needed; i++) {
            int index = first + i;
            float top = (headings[index] + index) * rowHeight;
            if (i == 0) {
                // The next heading pushes it away.
                float next = index + 1 < headings.length ? (headings[index + 1] + index + 1) * rowHeight
                        : Float.POSITIVE_INFINITY;
                top = Math.max(top, Math.min(getScroll(true), next - rowHeight));
            }
            byIndex[i].element.arrange(body.getContentLeft() + getScroll(false), body.getContentTop() + top,
                    getViewWidth(), rowHeight);
        }
    }

    private Row makeRow() {
        Row row = new Row();
        row.element = new UiElement("list-row").add(rowMaker.get());
        row.element.on(EventType.POINTER_DOWN, e -> {
            // The press selects, because a drag may follow. One on a selected item
            // keeps the others, because the drag or a menu is for all of them.
            if (row.index >= 0 && !(selected.contains(row.item) && (e.getModifiers() == 0
                    || e.getButton() != PointerEvent.PRIMARY))) {
                choose(indexOf(row), e.getModifiers());
            }
        });
        row.element.onClick(e -> {
            e.consume();
            int index = indexOf(row);
            if (index >= 0 && e.getClickCount() == 2) {
                open(items.get(index));
            } else if (index >= 0 && e.getModifiers() == 0) {
                choose(index, 0);
            }
        });
        return row;
    }

    /** Finds the item of a row, which the program can have moved or taken out since it was placed. */
    private int indexOf(Row row) {
        return row.index < 0 ? -1 : indexOf(row.item, row.index);
    }

    private void show(Row row, int index) {
        T item = items.get(index);
        boolean other = !Objects.equals(row.item, item);
        row.index = index;
        row.item = item;
        row.stale = false;
        if (!row.element.isShown()) {
            row.element.setShown(true);
        }
        row.element.setState("selected", selected.contains(item));
        row.element.setState("odd", index % 2 != 0);
        binder.accept(row.element.getElements().get(0), item);
        if (other) {
            row.element.skipTransitions();
        }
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

    private void open(T item) {
        for (Consumer<? super T> listener : new ArrayList<>(openListeners)) {
            listener.accept(item);
        }
    }

    private void choose(int index, int modifiers) {
        if (index < 0) {
            return;
        }
        T item = items.get(index);
        Set<T> next = new HashSet<>();
        int start = multiple && (modifiers & KeyEvent.SHIFT) != 0 ? pivot.find() : -1;
        if (start >= 0) {
            for (int i = Math.min(index, start); i <= Math.max(index, start); i++) {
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
            pivot.set(item, index);
        }
        lead.set(item, index);
        select(next, true);
    }

    /** Returns the item that the arrow keys start from, or null. */
    T getLead() {
        int index = lead.find();
        return index < 0 ? null : items.get(index);
    }

    /** Selects an item as if the user had clicked it, and scrolls there. */
    void goTo(int index, int modifiers) {
        choose(index, modifiers);
        revealRow(index);
    }

    private void key(KeyEvent e) {
        // If the item is gone, its neighbors are still a good place to go on.
        int to = lead.find() >= 0 ? lead.index : Math.min(lead.index, items.size() - 1);
        int page = Math.max(1, (int) (getViewHeight() / rowHeight) - 1) * columns;
        Heading from = null;
        for (Heading heading : headingRows) {
            from = heading.index >= 0 && hasFocus(heading) ? heading : from;
        }
        switch (e.getKeyCode()) {
            case KeyInput.KEY_UP:
                to = from != null ? headings[from.index] - 1 : to - (to >= columns ? columns : 0);
                break;
            case KeyInput.KEY_DOWN:
                to = from != null ? headings[from.index] : to + (lead.index < 0 ? 1 : columns);
                break;
            case KeyInput.KEY_LEFT:
            case KeyInput.KEY_RIGHT:
                if (columns == 1) {
                    return;
                }
                to += e.getKeyCode() == KeyInput.KEY_LEFT ? -1 : 1;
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
                    open(getLead());
                }
                return;
            default:
                return;
        }
        if (!items.isEmpty()) {
            e.consume();
            if (from != null) {
                // Return is for the item from now on.
                focusList();
            }
            goTo(Math.max(0, Math.min(items.size() - 1, to)), e.getModifiers() & KeyEvent.SHIFT);
        }
    }
}
