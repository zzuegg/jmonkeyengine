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
import com.jme3.ui.event.UiAction;
import com.jme3.ui.layout.UiLayout;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Rows with several columns. The user can sort by a click on a title, and drag
 * the edges of the titles to make columns wider and the titles to move them. The
 * context menu of the titles hides columns. Like {@link ListView}, it can hold
 * any number of rows. Style sheets call it "table", and what is in it
 * "table-head", "table-title" and "table-cell"; cells of columns that stay in
 * place have the class "pinned".
 *
 * @param <T> the type of the rows
 */
public class Table<T> extends UiElement {

    private static final float MIN_WIDTH = 40;

    private static final class Column<T> {
        private float width;
        private UiElement title;
        private Icon arrow;
        private Supplier<? extends UiElement> maker;
        private BiConsumer<UiElement, ? super T> binder;
        private Comparator<? super T> order;
        private String name;
        private boolean shown = true;
        /** For columns of texts, or null. */
        private Function<? super T, String> text;
        private BiConsumer<? super T, String> setter;
    }

    private final List<Column<T>> columns = new ArrayList<>();
    /** The same columns as the user has arranged them. */
    private final List<Column<T>> order = new ArrayList<>();
    private int pinned;
    private Predicate<? super T> filter = row -> true;
    /** The cell that the user types in, or null. */
    private TextField field;
    private UiElement fieldRow;
    private T fieldItem;
    private Column<T> fieldColumn;
    /** A typed text has been stored while the list was placing its rows. */
    private boolean refreshLater;
    private final UiElement head = new UiElement("table-head");
    private final ColumnLayout columnLayout = new ColumnLayout();
    private final ListView<T> list;
    private List<? extends T> source = List.of();
    private Column<T> sortColumn;
    private boolean descending;

    /** Places the cells of a row below the titles. */
    private final class ColumnLayout implements UiLayout {

        @Override
        public void measure(UiElement container, float availableWidth, float availableHeight, Vector2f store) {
            float width = 0;
            float height = 0;
            for (Column<T> column : order) {
                if (column.shown) {
                    cell(container, column).measure(column.width, availableHeight, column.width, Float.NaN, store);
                    width += column.width;
                    height = Math.max(height, store.y);
                }
            }
            store.set(width, height);
        }

        @Override
        public void arrange(UiElement container, float left, float top, float width, float height) {
            List<Column<T>> shown = shownColumns();
            float scroll = list == null ? 0 : list.getScroll(false);
            float x = left;
            for (int i = 0; i < shown.size(); i++) {
                boolean last = i == shown.size() - 1;
                float w = shown.get(i).width;
                // The last column takes what is left.
                w = last ? Math.max(w, left + width - x) : w;
                cell(container, shown.get(i)).arrange(i < pinned ? x + scroll : x, top, w, height);
                x += w;
            }
        }

        private UiElement cell(UiElement container, Column<T> column) {
            return container.getElements().get(columns.indexOf(column));
        }
    }

    private List<Column<T>> shownColumns() {
        List<Column<T>> shown = new ArrayList<>(order);
        shown.removeIf(column -> !column.shown);
        return shown;
    }

    /**
     * Creates a table without columns.
     */
    public Table() {
        super("table");
        head.setLayout(columnLayout);
        UiElement headView = new UiElement("table-head-view");
        headView.set(Styles.OVERFLOW, Styles.Overflow.HIDDEN);
        headView.add(head);
        headView.on(EventType.CONTEXT_CLICK, e -> {
            e.consume();
            chooseColumns(e.getPoint(headView), headView);
        });
        list = new ListView<>(this::makeRow, this::bindRow) {
            @Override
            protected void onScrolled() {
                super.onScrolled();
                if (refreshLater) {
                    refresh();
                }
                headView.setScroll(getScroll(false), 0);
                if (pinned > 0) {
                    arrangeAgain();
                }
            }

            @Override
            float getContentLength() {
                float width = 0;
                for (Column<T> column : order) {
                    width += column.shown ? column.width : 0;
                }
                return Math.max(width, getViewWidth());
            }
        };
        list.setHorizontal(true);
        list.css("flex: 1");
        list.on(EventType.KEY_DOWN, this::key);
        add(headView, list);
    }

    private UiElement makeRow() {
        UiElement row = new UiElement("table-row");
        row.setLayout(columnLayout);
        for (Column<T> column : columns) {
            UiElement cell = new UiElement("table-cell").add(column.maker.get());
            cell.onClick(e -> {
                if (e.getClickCount() == 2 && column.setter != null && list.getItemAt(row) != null) {
                    e.consume();
                    startTyping(row, list.getItemAt(row), column);
                }
            });
            row.add(cell);
        }
        showCells(row);
        return row;
    }

    /** Hides the cells of hidden columns, and marks those that stay in place. */
    private void showCells(UiElement row) {
        List<Column<T>> shown = shownColumns();
        for (int i = 0; i < columns.size(); i++) {
            int place = shown.indexOf(columns.get(i));
            UiElement cell = row.getElements().get(i);
            cell.setShown(place >= 0);
            if (place >= 0 && place < pinned) {
                cell.addClass("pinned");
            } else {
                cell.removeClass("pinned");
            }
        }
    }

    private void arrangeAgain() {
        head.requestLayout();
        for (UiElement row : list.getContent().getElements()) {
            row.getElements().get(0).requestLayout();
        }
    }

    private void columnsChanged() {
        stopTyping(true);
        showCells(head);
        for (UiElement row : list.getContent().getElements()) {
            showCells(row.getElements().get(0));
        }
        arrangeAgain();
        list.requestLayout();
    }

    private void bindRow(UiElement row, T item) {
        if (row == fieldRow && item != fieldItem && storeTyped()) {
            // Not now, because the list is going through its items.
            refreshLater = true;
        }
        for (int i = 0; i < columns.size(); i++) {
            columns.get(i).binder.accept(row.getElements().get(i).getElements().get(0), item);
        }
    }

    /**
     * Adds a column of texts. Add all columns before the first rows.
     *
     * @param title the title
     * @param width the width at first
     * @param text finds the text of a row
     * @param order sorts the rows by this column, or null if that is not
     *     possible
     * @return this table
     */
    public Table<T> column(String title, float width, Function<? super T, String> text,
            Comparator<? super T> order) {
        column(title, width, () -> new Label(""), (label, item) -> ((Label) label).setText(text.apply(item)), order);
        columns.get(columns.size() - 1).text = text;
        return this;
    }

    /**
     * Lets the user change the texts of the column that was added last, with a
     * double click or the F2 key. The enter key keeps the new text, the escape
     * key the old one, and the tab key goes on to the next cell.
     *
     * @param setter writes the text into a row. It can refuse a text by doing
     *     nothing, because the table reads the row again
     * @return this table
     */
    public Table<T> editable(BiConsumer<? super T, String> setter) {
        Column<T> last = columns.get(columns.size() - 1);
        if (last.text == null) {
            throw new IllegalStateException("Only columns of texts can be changed this way");
        }
        last.setter = setter;
        return this;
    }

    /**
     * Adds a column of any widgets. Add all columns before the first rows.
     *
     * @param title the title
     * @param width the width at first
     * @param maker makes the content of a cell
     * @param binder shows a row in the content that maker made
     * @param order sorts the rows by this column, or null if that is not
     *     possible
     * @return this table
     */
    public Table<T> column(String title, float width, Supplier<? extends UiElement> maker,
            BiConsumer<UiElement, ? super T> binder, Comparator<? super T> order) {
        Column<T> column = new Column<>();
        column.name = title;
        column.width = width;
        column.maker = maker;
        column.binder = binder;
        column.order = order;
        column.arrow = new Icon("chevron-up");
        column.arrow.setShown(false);
        UiElement grip = new UiElement("table-grip");
        column.title = new UiElement("table-title").add(new Label(title), column.arrow, grip);
        if (order != null) {
            column.title.onClick(e -> {
                e.consume();
                sortBy(column, sortColumn == column && !descending);
            });
        }
        float[] start = new float[1];
        grip.on(EventType.DRAG_START, e -> {
            e.consume();
            start[0] = column.width;
        });
        grip.on(EventType.DRAG, e -> {
            e.consume();
            resize(column, start[0], e);
        });
        // A click on the edge must not sort.
        grip.onClick(PointerEvent::consume);
        column.title.on(EventType.DRAG_START, e -> {
            if (e.getButton() == PointerEvent.PRIMARY) {
                e.consume();
                column.title.setState("dragging", true);
            }
        });
        column.title.on(EventType.DRAG, e -> {
            if (column.title.hasState("dragging")) {
                e.consume();
                drag(column, e);
            }
        });
        column.title.on(EventType.DRAG_END, e -> column.title.setState("dragging", false));
        column.title.on(EventType.POINTER_CANCEL, e -> column.title.setState("dragging", false));
        columns.add(column);
        this.order.add(column);
        head.add(column.title);
        return this;
    }

    private void resize(Column<T> column, float start, PointerEvent e) {
        Vector2f p = e.getPoint(column.title);
        if (p != null) {
            column.width = Math.max(MIN_WIDTH, p.x);
            arrangeAgain();
        }
    }

    // -------------------------------------------------------------- columns

    /** Moves a column once the pointer is over the other half of the one beside it. */
    private void drag(Column<T> column, PointerEvent e) {
        Vector2f p = e.getPoint(head);
        if (p == null) {
            return;
        }
        List<Column<T>> shown = shownColumns();
        int index = shown.indexOf(column);
        for (int side = -1; side <= 1; side += 2) {
            Column<T> other = index + side < 0 || index + side >= shown.size() ? null : shown.get(index + side);
            if (other != null) {
                float middle = other.title.getX() + other.title.getWidth() * 0.5f;
                // Behind the middle of where the column would be, or two of different widths would jump around.
                float there = side < 0 ? other.title.getX() + column.title.getWidth()
                        : other.title.getX() + other.title.getWidth() - column.title.getWidth();
                if (side < 0 ? p.x < Math.min(middle, there) : p.x > Math.max(middle, there)) {
                    moveColumn(columns.indexOf(column), order.indexOf(other));
                    return;
                }
            }
        }
    }

    private void chooseColumns(Vector2f p, UiElement anchor) {
        if (p == null) {
            return;
        }
        Menu menu = new Menu();
        int shown = shownColumns().size();
        for (Column<T> column : order) {
            UiAction action = new UiAction(column.name, () -> setColumnShown(columns.indexOf(column), !column.shown));
            // Without any title, there would be no way back.
            action.setEnabled(!column.shown || shown > 1);
            menu.add(action.checkable(column.shown));
        }
        menu.openAt(anchor, p.x, p.y);
    }

    /**
     * Shows or hides a column.
     *
     * @param column the index of the column, in the order in which they were
     *     added
     * @param shown true to show it
     */
    public void setColumnShown(int column, boolean shown) {
        columns.get(column).shown = shown;
        columnsChanged();
    }

    /**
     * Tells whether a column is shown.
     *
     * @param column the index of the column, in the order in which they were
     *     added
     * @return true if it is
     */
    public boolean isColumnShown(int column) {
        return columns.get(column).shown;
    }

    /**
     * Moves a column to another place.
     *
     * @param column the index of the column, in the order in which they were
     *     added
     * @param place its new place from the left, which also counts hidden ones
     */
    public void moveColumn(int column, int place) {
        Column<T> moved = columns.get(column);
        order.remove(moved);
        order.add(Math.max(0, Math.min(order.size(), place)), moved);
        columnsChanged();
    }

    /**
     * Keeps the first columns in place while the others scroll.
     *
     * @param count the number of columns, or 0
     * @return this table
     */
    public Table<T> setPinned(int count) {
        pinned = count;
        columnsChanged();
        return this;
    }

    /**
     * Describes how the user has arranged the columns and sorted the rows.
     *
     * @return a text for {@link #restoreColumns}
     */
    public String saveColumns() {
        StringBuilder sb = new StringBuilder();
        for (Column<T> column : order) {
            sb.append(Math.round(column.width)).append(column.shown ? " shown" : " hidden")
                    .append(column != sortColumn ? " - " : descending ? " down " : " up ").append(column.name)
                    .append('\n');
        }
        return sb.toString();
    }

    /**
     * Arranges the columns as they were. Columns are found by their titles, and
     * those that are not in the text stay behind the others.
     *
     * @param text the text from {@link #saveColumns()}; damaged lines are left
     *     out
     */
    public void restoreColumns(String text) {
        List<Column<T>> known = new ArrayList<>();
        Column<T> sorted = null;
        boolean down = false;
        for (String line : text.split("\n")) {
            String[] parts = line.split(" ", 4);
            for (Column<T> column : columns) {
                if (parts.length == 4 && column.name.equals(parts[3]) && parts[0].matches("\\d{1,5}")
                        && !known.contains(column)) {
                    known.add(column);
                    column.width = Math.max(MIN_WIDTH, Integer.parseInt(parts[0]));
                    column.shown = !parts[1].equals("hidden");
                    if (column.order != null && !parts[2].equals("-")) {
                        sorted = column;
                        down = parts[2].equals("down");
                    }
                    break;
                }
            }
        }
        if (!known.isEmpty()) {
            sortBy(sorted, down);
        }
        order.removeAll(known);
        order.addAll(0, known);
        if (shownColumns().isEmpty()) {
            order.forEach(column -> column.shown = true);
        }
        columnsChanged();
    }

    // --------------------------------------------------------------- typing

    private void key(KeyEvent e) {
        if (e.getKeyCode() == KeyInput.KEY_F2 && list.getLead() != null) {
            for (Column<T> column : shownColumns()) {
                if (column.setter != null) {
                    e.consume();
                    edit(list.getLead(), column);
                    break;
                }
            }
        }
    }

    private void fieldKey(KeyEvent e) {
        if (e.getKeyCode() == KeyInput.KEY_ESCAPE) {
            stopTyping(false);
            focusList();
        } else if (e.getKeyCode() == KeyInput.KEY_TAB) {
            typeBeside(e.isHeld(KeyEvent.SHIFT) ? -1 : 1);
        } else if (e.isCommand()) {
            return;
        }
        // The list must not go to another row.
        e.consume();
    }

    /** Goes on with the next cell that can be changed, also in the next row. */
    private void typeBeside(int way) {
        List<Column<T>> possible = shownColumns();
        possible.removeIf(column -> column.setter == null);
        int next = possible.indexOf(fieldColumn) + way;
        T item = fieldItem;
        // Read before the change, because that can sort the row away.
        int row = list.getItems().indexOf(item);
        if (next < 0 || next >= possible.size()) {
            row += way;
            item = row < 0 || row >= list.getItems().size() ? null : list.getItems().get(row);
            next = next < 0 ? possible.size() - 1 : 0;
        }
        stopTyping(true);
        if (item == null || !list.getItems().contains(item)) {
            focusList();
        } else {
            list.setSelection(List.of(item));
            edit(item, possible.get(next));
        }
    }

    /**
     * Lets the user type in a cell, as a double click does. Nothing happens
     * while the row or the column is not shown.
     *
     * @param item the row
     * @param column the index of a column that can be changed, in the order in
     *     which they were added
     */
    public void edit(T item, int column) {
        if (columns.get(column).setter == null) {
            throw new IllegalArgumentException("Column " + column + " can't be changed");
        }
        edit(item, columns.get(column));
    }

    private void edit(T item, Column<T> column) {
        int index = list.getItems().indexOf(item);
        if (index < 0 || getRoot() == null || !column.shown) {
            return;
        }
        // At once, because there is no cell to type in before the row can be seen.
        float top = index * list.getRowHeight();
        float now = list.getScrollTop();
        list.jumpTo(scrollTo(column), Math.max(top + list.getRowHeight() - list.getViewHeight(),
                Math.min(top, now)));
        getRoot().update(0);
        for (UiElement row : list.getContent().getElements()) {
            if (row.isShown() && list.getItemAt(row) == item) {
                startTyping(row.getElements().get(0), item, column);
                return;
            }
        }
    }

    /** Returns how far to scroll to the side so that a column can be seen beside the pinned ones. */
    private float scrollTo(Column<T> column) {
        float now = list.getScroll(false);
        float left = 0;
        float covered = 0;
        List<Column<T>> shown = shownColumns();
        int index = shown.indexOf(column);
        if (index < pinned) {
            return now;
        }
        for (int i = 0; i < index; i++) {
            left += shown.get(i).width;
            covered += i < pinned ? shown.get(i).width : 0;
        }
        return Math.min(left - covered, Math.max(now, left + column.width - list.getViewWidth()));
    }

    private void startTyping(UiElement row, T item, Column<T> column) {
        stopTyping(true);
        field = new TextField(column.text.apply(item));
        fieldRow = row;
        fieldItem = item;
        fieldColumn = column;
        row.getElements().get(columns.indexOf(column)).add(field);
        field.on(EventType.KEY_DOWN, this::fieldKey);
        // A double click selects a word, and must not start to type again.
        field.onClick(PointerEvent::consume);
        field.onSubmit(text -> {
            stopTyping(true);
            focusList();
        });
        TextField now = field;
        now.on(EventType.BLUR, e -> {
            if (now == field) {
                stopTyping(true);
            }
        });
        // The field can only get the focus once its style is known.
        getRoot().update(0);
        now.requestFocus();
        now.select(0, now.getValue().length());
    }

    private void focusList() {
        if (getRoot() != null) {
            getRoot().getContext().getInput().setFocus(list, true);
        }
    }

    private void stopTyping(boolean keep) {
        if (keep) {
            if (storeTyped()) {
                refresh();
            }
        } else if (field != null) {
            closeField();
        }
    }

    /** Ends typing and writes the text into the row. Returns false if nothing has changed. */
    private boolean storeTyped() {
        if (field == null) {
            return false;
        }
        String text = field.getValue();
        T item = fieldItem;
        Column<T> column = fieldColumn;
        closeField();
        if (text.equals(column.text.apply(item))) {
            return false;
        }
        column.setter.accept(item, text);
        return true;
    }

    private void closeField() {
        TextField old = field;
        // First, because taking the field out takes the focus from it.
        field = null;
        fieldRow = null;
        fieldItem = null;
        fieldColumn = null;
        old.removeFromParent();
    }

    @Override
    protected void onDetached() {
        stopTyping(true);
        super.onDetached();
    }

    // ----------------------------------------------------------------- rows

    /** Sorts by a column, or not at all if it is null. */
    private void sortBy(Column<T> column, boolean down) {
        sortColumn = column;
        descending = down;
        for (Column<T> c : columns) {
            c.arrow.setShown(c == column);
        }
        if (column != null) {
            column.arrow.setSymbol(down ? "chevron-down" : "chevron-up");
        }
        refresh();
    }

    /**
     * Sorts the rows as a click on a title does.
     *
     * @param column the index of the column
     * @param descending true to start with the largest
     */
    public void sortBy(int column, boolean descending) {
        if (columns.get(column).order == null) {
            throw new IllegalArgumentException("Column " + column + " has no order");
        }
        sortBy(columns.get(column), descending);
    }

    /**
     * Shows other rows. The given list is never changed.
     *
     * @param rows the rows
     * @return this table
     */
    public Table<T> setRows(List<? extends T> rows) {
        source = rows;
        refresh();
        return this;
    }

    /**
     * Shows only some of the rows.
     *
     * @param filter chooses the rows
     * @return this table
     */
    public Table<T> setFilter(Predicate<? super T> filter) {
        this.filter = filter;
        refresh();
        return this;
    }

    /**
     * Shows only the rows that have a text in one of the columns of texts,
     * whether they are shown or not. This replaces the filter.
     *
     * @param text what to look for, without regard to upper case; an empty
     *     text shows all rows
     */
    public void search(String text) {
        String wanted = text.trim().toLowerCase(Locale.ROOT);
        setFilter(row -> wanted.isEmpty() || columns.stream().anyMatch(column -> column.text != null
                && column.text.apply(row).toLowerCase(Locale.ROOT).contains(wanted)));
    }

    /**
     * Shows changes of the rows and sorts them again.
     */
    public void refresh() {
        refreshLater = false;
        List<T> sorted = new ArrayList<>(source);
        sorted.removeIf(filter.negate());
        if (sortColumn != null) {
            Comparator<? super T> rule = sortColumn.order;
            sorted.sort(descending ? rule.reversed() : rule);
        }
        list.setItems(sorted);
    }

    /**
     * Returns the list that shows the rows, for selection and scrolling.
     *
     * @return the list (not null)
     */
    public ListView<T> getList() {
        return list;
    }
}
