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
package com.jme3.ui.layout;

import com.jme3.math.Vector2f;
import com.jme3.ui.UiElement;
import com.jme3.ui.style.ComputedStyle;
import com.jme3.ui.style.Styles;
import com.jme3.ui.style.Styles.Align;
import com.jme3.ui.style.TrackSize;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Places children in the cells of a grid, row by row. The columns come from the
 * "grid-columns" style, and children can cover several with "column-span".
 */
public final class GridLayout implements UiLayout {

    /** The shared instance. */
    public static final GridLayout INSTANCE = new GridLayout();

    private static final class Cell {
        private UiElement element;
        private int column;
        private int row;
        private int span;
    }

    private static final class Grid {
        private final List<Cell> cells = new ArrayList<>();
        private float[] columns;
        private float[] rows;
        private float columnGap;
        private float rowGap;
        private float width;
        private float height;
    }

    @Override
    public void measure(UiElement container, float availableWidth, float availableHeight, Vector2f store) {
        Grid grid = solve(container, availableWidth, availableHeight, false);
        store.set(grid.width, grid.height);
    }

    private static Grid solve(UiElement container, float width, float height, boolean exact) {
        ComputedStyle style = container.getStyle();
        Grid grid = new Grid();
        float widthBase = width < Float.POSITIVE_INFINITY ? width : Float.NaN;
        float heightBase = height < Float.POSITIVE_INFINITY ? height : Float.NaN;
        grid.columnGap = style.get(Styles.COLUMN_GAP).resolve(widthBase, 0);
        grid.rowGap = style.get(Styles.ROW_GAP).resolve(heightBase, 0);
        List<TrackSize> columnSizes = style.get(Styles.GRID_COLUMNS);
        List<TrackSize> rowSizes = style.get(Styles.GRID_ROWS);
        int columnCount = Math.max(1, columnSizes.size());

        int column = 0;
        int row = 0;
        List<UiElement> children = container.getFlowElements();
        for (int i = 0; i < children.size(); i++) {
            Cell cell = new Cell();
            cell.element = children.get(i);
            cell.span = Math.max(1, Math.min(columnCount, Math.round(cell.element.getStyle()
                    .get(Styles.COLUMN_SPAN))));
            if (column + cell.span > columnCount) {
                column = 0;
                row++;
            }
            cell.column = column;
            cell.row = row;
            column += cell.span;
            grid.cells.add(cell);
        }
        int rowCount = Math.max(rowSizes.size(), grid.cells.isEmpty() ? 0 : row + 1);

        Vector2f size = new Vector2f();
        // Columns: fixed ones first, then the content of automatic ones, then shares.
        float[] content = new float[columnCount];
        for (Cell cell : grid.cells) {
            if (cell.span == 1 && isContent(columnSizes, cell.column, exact || !Float.isNaN(widthBase))) {
                cell.element.measure(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NaN, Float.NaN, size);
                content[cell.column] = Math.max(content[cell.column],
                        size.x + cell.element.getHorizontalMargin(widthBase));
            }
        }
        grid.columns = tracks(columnSizes, columnCount, content, widthBase, grid.columnGap);
        grid.width = sum(grid.columns, 0, columnCount, grid.columnGap);

        float[] heights = new float[rowCount];
        for (Cell cell : grid.cells) {
            float cellWidth = sum(grid.columns, cell.column, cell.span, grid.columnGap);
            float inner = Math.max(0, cellWidth - cell.element.getHorizontalMargin(cellWidth));
            cell.element.measure(inner, Float.POSITIVE_INFINITY, fillsWidth(container, cell.element) ? inner
                    : Float.NaN, Float.NaN, size);
            heights[cell.row] = Math.max(heights[cell.row], size.y + cell.element.getVerticalMargin(cellWidth));
        }
        grid.rows = tracks(rowSizes, rowCount, heights, heightBase, grid.rowGap);
        grid.height = sum(grid.rows, 0, rowCount, grid.rowGap);
        return grid;
    }

    private static boolean fillsWidth(UiElement container, UiElement e) {
        return FlexLayout.alignOf(container, e) == Align.STRETCH && e.getStyle().get(Styles.WIDTH).isAuto();
    }

    private static boolean isContent(List<TrackSize> sizes, int index, boolean limited) {
        if (index >= sizes.size()) {
            return true;
        }
        TrackSize size = sizes.get(index);
        return size.getShare() > 0 ? !limited : size.getLength().isAuto();
    }

    private static float[] tracks(List<TrackSize> sizes, int count, float[] content, float available, float gap) {
        float[] result = Arrays.copyOf(content, count);
        float used = Math.max(0, count - 1) * gap;
        float shares = 0;
        for (int i = 0; i < count; i++) {
            TrackSize size = i < sizes.size() ? sizes.get(i) : null;
            if (size != null && size.getShare() > 0 && !Float.isNaN(available)) {
                shares += size.getShare();
                continue;
            }
            if (size != null && size.getShare() <= 0) {
                result[i] = size.getLength().resolve(available, content[i]);
            }
            used += result[i];
        }
        for (int i = 0; i < count && shares > 0; i++) {
            float share = i < sizes.size() ? sizes.get(i).getShare() : 0;
            if (share > 0) {
                result[i] = Math.max(0, available - used) * share / shares;
            }
        }
        return result;
    }

    private static float sum(float[] sizes, int first, int count, float gap) {
        float sum = Math.max(0, count - 1) * gap;
        for (int i = first; i < first + count; i++) {
            sum += sizes[i];
        }
        return sum;
    }

    @Override
    public void arrange(UiElement container, float x, float y, float width, float height) {
        Grid grid = solve(container, width, height, true);
        Vector2f size = new Vector2f();
        for (Cell cell : grid.cells) {
            UiElement e = cell.element;
            float left = x + sum(grid.columns, 0, cell.column, grid.columnGap)
                    + (cell.column > 0 ? grid.columnGap : 0);
            float top = y + sum(grid.rows, 0, cell.row, grid.rowGap) + (cell.row > 0 ? grid.rowGap : 0);
            float cellWidth = sum(grid.columns, cell.column, cell.span, grid.columnGap);
            float cellHeight = grid.rows[cell.row];
            float innerWidth = Math.max(0, cellWidth - e.getHorizontalMargin(cellWidth));
            float innerHeight = Math.max(0, cellHeight - e.getVerticalMargin(cellWidth));
            Align align = FlexLayout.alignOf(container, e);
            boolean fillY = align == Align.STRETCH && e.getStyle().get(Styles.HEIGHT).isAuto();
            e.measure(innerWidth, innerHeight, fillsWidth(container, e) ? innerWidth : Float.NaN,
                    fillY ? innerHeight : Float.NaN, size);
            float shift = align == Align.CENTER ? (innerHeight - size.y) * 0.5f
                    : align == Align.END ? innerHeight - size.y : 0;
            e.arrange(left + e.getStyle().get(Styles.MARGIN_LEFT).resolve(cellWidth, 0),
                    top + e.getStyle().get(Styles.MARGIN_TOP).resolve(cellWidth, 0) + shift, size.x, size.y);
        }
    }
}
