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

import com.jme3.math.Vector2f;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.layout.UiLayout;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Rows with several columns. The user can sort by a click on a title, and drag
 * the edges of the titles to make columns wider. Like {@link ListView}, it can
 * hold any number of rows. Style sheets call it "table", and what is in it
 * "table-head", "table-title" and "table-cell".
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
    }

    private final List<Column<T>> columns = new ArrayList<>();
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
            List<UiElement> cells = container.getFlowElements();
            for (int i = 0; i < cells.size(); i++) {
                cells.get(i).measure(columns.get(i).width, availableHeight, columns.get(i).width, Float.NaN, store);
                width += columns.get(i).width;
                height = Math.max(height, store.y);
            }
            store.set(width, height);
        }

        @Override
        public void arrange(UiElement container, float left, float top, float width, float height) {
            List<UiElement> cells = container.getFlowElements();
            float x = left;
            for (int i = 0; i < cells.size(); i++) {
                boolean last = i == cells.size() - 1;
                // The last column takes what is left.
                float w = last ? Math.max(columns.get(i).width, left + width - x) : columns.get(i).width;
                cells.get(i).arrange(x, top, w, height);
                x += w;
            }
        }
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
        list = new ListView<>(this::makeRow, this::bindRow) {
            @Override
            protected void onScrolled() {
                super.onScrolled();
                headView.setScroll(getScroll(false), 0);
            }

            @Override
            float getContentLength() {
                float width = 0;
                for (Column<T> column : columns) {
                    width += column.width;
                }
                return Math.max(width, getViewWidth());
            }
        };
        list.setHorizontal(true);
        list.css("flex: 1");
        add(headView, list);
    }

    private UiElement makeRow() {
        UiElement row = new UiElement("table-row");
        row.setLayout(columnLayout);
        for (Column<T> column : columns) {
            row.add(new UiElement("table-cell").add(column.maker.get()));
        }
        return row;
    }

    private void bindRow(UiElement row, T item) {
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
        return column(title, width, () -> new Label(""), (label, item) -> ((Label) label).setText(text.apply(item)),
                order);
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
        columns.add(column);
        head.add(column.title);
        return this;
    }

    private void resize(Column<T> column, float start, PointerEvent e) {
        Vector2f p = e.getPoint(column.title);
        if (p != null) {
            column.width = Math.max(MIN_WIDTH, p.x);
            head.requestLayout();
            for (UiElement row : list.getContent().getElements()) {
                row.getElements().get(0).requestLayout();
            }
        }
    }

    private void sortBy(Column<T> column, boolean down) {
        sortColumn = column;
        descending = down;
        for (Column<T> c : columns) {
            c.arrow.setShown(c == column);
        }
        column.arrow.setSymbol(down ? "chevron-down" : "chevron-up");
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
     * Shows changes of the rows and sorts them again.
     */
    public void refresh() {
        if (sortColumn == null) {
            list.setItems(source);
            return;
        }
        List<T> sorted = new ArrayList<>(source);
        Comparator<? super T> order = sortColumn.order;
        sorted.sort(descending ? order.reversed() : order);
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
