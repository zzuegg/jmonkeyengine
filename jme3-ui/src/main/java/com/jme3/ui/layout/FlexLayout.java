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
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Styles;
import com.jme3.ui.style.Styles.Align;
import com.jme3.ui.style.Styles.Direction;
import com.jme3.ui.style.Styles.Justify;
import com.jme3.ui.style.Styles.Overflow;
import com.jme3.ui.style.StyleProperty;
import java.util.List;

/**
 * Places children in a row or a column that can stretch, shrink and wrap, by
 * the rules of CSS flexbox.
 */
public final class FlexLayout implements UiLayout {

    /** The shared instance. */
    public static final FlexLayout INSTANCE = new FlexLayout();

    /** One child while it is laid out. "Main" is along the row or column. */
    private static final class Item {
        private UiElement element;
        private float main;
        /** The size that the content asks for, without the free space. */
        private float natural;
        private float cross;
        private float marginMain;
        private float marginCross;
        private float marginMainStart;
        private float marginCrossStart;
        private int autoMargins;
        private boolean autoStart;
        private float min;
        private float max;
        private boolean frozen;
    }

    static Align alignOf(UiElement container, UiElement child) {
        Align own = child.getStyle().get(Styles.ALIGN_SELF);
        return own == Align.AUTO ? container.getStyle().get(Styles.ALIGN_ITEMS) : own;
    }

    @Override
    public void measure(UiElement container, float availableWidth, float availableHeight, Vector2f store) {
        solve(container, availableWidth, availableHeight, false, 0, 0, store);
    }

    @Override
    public void arrange(UiElement container, float x, float y, float width, float height) {
        solve(container, width, height, true, x, y, new Vector2f());
    }

    private static float length(ComputedStyle s, StyleProperty<Length> p, float base, float fallback) {
        return s.get(p).resolve(base < Float.POSITIVE_INFINITY ? base : Float.NaN, fallback);
    }

    private void solve(UiElement container, float width, float height, boolean place, float x, float y,
            Vector2f store) {
        ComputedStyle style = container.getStyle();
        Direction direction = style.get(Styles.FLEX_DIRECTION);
        boolean row = direction.isRow();
        float mainSize = row ? width : height;
        float crossSize = row ? height : width;
        float gap = length(style, row ? Styles.COLUMN_GAP : Styles.ROW_GAP, mainSize, 0);
        float lineGap = length(style, row ? Styles.ROW_GAP : Styles.COLUMN_GAP, crossSize, 0);
        boolean wrap = style.get(Styles.FLEX_WRAP) && mainSize < Float.POSITIVE_INFINITY;

        List<UiElement> children = container.getFlowElements();
        int count = children.size();
        Item[] items = new Item[count];
        Vector2f size = new Vector2f();
        for (int i = 0; i < count; i++) {
            items[i] = prepare(container, children.get(i), row, width, height, place, size);
        }

        float usedMain = 0;
        float usedCross = 0;
        int start = 0;
        while (start < count) {
            int end = start;
            float sum = 0;
            float natural = 0;
            while (end < count) {
                float next = items[end].main + items[end].marginMain + (end > start ? gap : 0);
                if (wrap && end > start && sum + next > mainSize + 0.01f) {
                    break;
                }
                sum += next;
                natural += next - items[end].main + items[end].natural;
                end++;
            }
            if (mainSize < Float.POSITIVE_INFINITY) {
                share(items, start, end, mainSize - sum, row, width, height, size);
            }
            boolean single = start == 0 && end == count;
            usedCross += start > 0 ? lineGap : 0;
            float lineCross = 0;
            sum = gap * (end - start - 1);
            for (int i = start; i < end; i++) {
                Item item = items[i];
                boolean fill = place && single && stretches(container, item, row);
                measure(item, row, width, height, fill ? crossSize - item.marginCross : Float.NaN, size);
                lineCross = Math.max(lineCross, item.cross + item.marginCross);
                sum += item.main + item.marginMain;
            }
            if (place) {
                if (single) {
                    lineCross = crossSize;
                }
                placeLine(container, items, start, end, direction, mainSize, mainSize - sum, gap, lineCross,
                        usedCross, x, y, width, height, size);
            }
            // Free space is only for containers whose size is set by others.
            usedMain = Math.max(usedMain, Math.min(natural, mainSize));
            usedCross += lineCross;
            start = end;
        }
        store.set(row ? usedMain : usedCross, row ? usedCross : usedMain);
    }

    private static boolean stretches(UiElement container, Item item, boolean row) {
        ComputedStyle s = item.element.getStyle();
        return alignOf(container, item.element) == Align.STRETCH
                && s.get(row ? Styles.HEIGHT : Styles.WIDTH).isAuto()
                && !(s.get(Styles.ASPECT_RATIO) > 0 && !s.get(row ? Styles.WIDTH : Styles.HEIGHT).isAuto());
    }

    private static Item prepare(UiElement container, UiElement e, boolean row, float width, float height,
            boolean place, Vector2f size) {
        ComputedStyle s = e.getStyle();
        Item item = new Item();
        item.element = e;
        item.marginMain = row ? e.getHorizontalMargin(width) : e.getVerticalMargin(width);
        item.marginCross = row ? e.getVerticalMargin(width) : e.getHorizontalMargin(width);
        boolean reverse = container.getStyle().get(Styles.FLEX_DIRECTION).isReverse();
        StyleProperty<Length> first = row ? Styles.MARGIN_LEFT : Styles.MARGIN_TOP;
        StyleProperty<Length> last = row ? Styles.MARGIN_RIGHT : Styles.MARGIN_BOTTOM;
        if (reverse) {
            StyleProperty<Length> swap = first;
            first = last;
            last = swap;
        }
        item.marginMainStart = length(s, first, width, 0);
        item.marginCrossStart = length(s, row ? Styles.MARGIN_TOP : Styles.MARGIN_LEFT, width, 0);
        item.autoStart = s.get(first).isAuto();
        item.autoMargins = (item.autoStart ? 1 : 0) + (s.get(last).isAuto() ? 1 : 0);

        float mainSize = row ? width : height;
        item.min = length(s, row ? Styles.MIN_WIDTH : Styles.MIN_HEIGHT, mainSize, -1);
        item.max = length(s, row ? Styles.MAX_WIDTH : Styles.MAX_HEIGHT, mainSize, Float.POSITIVE_INFINITY);
        float basis = length(s, Styles.FLEX_BASIS, mainSize, -1);
        if (basis >= 0 && mainSize < Float.POSITIVE_INFINITY) {
            item.main = basis;
            item.natural = basis;
            if (!place) {
                e.measure(row ? Float.POSITIVE_INFINITY : width - item.marginCross,
                        row ? height - item.marginCross : Float.POSITIVE_INFINITY, Float.NaN, Float.NaN, size);
                item.natural = row ? size.x : size.y;
            }
        } else {
            // How large it would be with all the space of the line.
            float cross = !row && width < Float.POSITIVE_INFINITY && stretches(container, item, false)
                    ? width - item.marginCross : Float.NaN;
            e.measure(row ? Float.POSITIVE_INFINITY : width - item.marginCross,
                    row ? height - item.marginCross : Float.POSITIVE_INFINITY, row ? Float.NaN : cross,
                    Float.NaN, size);
            float own = length(s, row ? Styles.WIDTH : Styles.HEIGHT, mainSize, -1);
            item.main = own >= 0 ? own : row ? size.x : size.y;
            item.natural = item.main;
        }
        item.main = Math.max(Math.max(item.min, 0), Math.min(item.max, item.main));
        item.natural = Math.max(Math.max(item.min, 0), Math.min(item.max, item.natural));
        return item;
    }

    private static void measure(Item item, boolean row, float width, float height, float cross, Vector2f size) {
        float across = (row ? height : width) - item.marginCross;
        item.element.measure(row ? item.main : across, row ? across : item.main, row ? item.main : cross,
                row ? cross : item.main, size);
        item.cross = row ? size.y : size.x;
    }

    /** Gives free space to the items of a line, or takes missing space from them. */
    private static void share(Item[] items, int start, int end, float freeSpace, boolean row, float width,
            float height, Vector2f size) {
        boolean grow = freeSpace > 0;
        if (Math.abs(freeSpace) < 0.01f) {
            return;
        }
        for (int i = start; i < end; i++) {
            Item item = items[i];
            item.frozen = weight(item, grow) <= 0;
            if (!grow && !item.frozen && item.min < 0) {
                item.min = smallest(item, row, width, height, size);
            }
        }
        // Items that hit a limit leave the rest to the others, so this can take several rounds.
        float free = freeSpace;
        for (int round = start; round < end && Math.abs(free) > 0.01f; round++) {
            float weights = 0;
            for (int i = start; i < end; i++) {
                weights += items[i].frozen ? 0 : weight(items[i], grow);
            }
            if (weights <= 0) {
                return;
            }
            // Shares that add up to less than one leave space over.
            float total = grow ? free * Math.min(1, weights) : free;
            float given = 0;
            for (int i = start; i < end; i++) {
                Item item = items[i];
                if (item.frozen) {
                    continue;
                }
                float wanted = item.main + total * weight(item, grow) / weights;
                float limited = Math.max(Math.max(0, item.min), Math.min(item.max, wanted));
                given += limited - item.main;
                item.main = limited;
                item.frozen = limited != wanted;
            }
            free -= given;
            if (Math.abs(total - given) < 0.01f) {
                return;
            }
        }
    }

    private static float weight(Item item, boolean grow) {
        ComputedStyle s = item.element.getStyle();
        return grow ? s.get(Styles.FLEX_GROW) : s.get(Styles.FLEX_SHRINK) * item.main;
    }

    /** The size that an item keeps when space is missing, so that its content stays readable. */
    private static float smallest(Item item, boolean row, float width, float height, Vector2f size) {
        UiElement e = item.element;
        if (e.getStyle().get(Styles.OVERFLOW) != Overflow.VISIBLE) {
            return 0;
        }
        if (row) {
            e.measureContent(0, height - item.marginCross, size);
            return Math.min(item.main, size.x);
        }
        e.measureContent(width - item.marginCross, Float.POSITIVE_INFINITY, size);
        return Math.min(item.main, size.y);
    }

    private static void placeLine(UiElement container, Item[] items, int start, int end, Direction direction,
            float mainSize, float freeSpace, float gap, float lineCross, float lineStart, float x, float y,
            float width, float height, Vector2f size) {
        boolean row = direction.isRow();
        int n = end - start;
        int autos = 0;
        for (int i = start; i < end; i++) {
            autos += items[i].autoMargins;
        }
        float before = 0;
        float between = 0;
        float free = freeSpace;
        float auto = autos > 0 ? Math.max(0, free) / autos : 0;
        if (autos == 0) {
            Justify justify = container.getStyle().get(Styles.JUSTIFY_CONTENT);
            float spread = Math.max(0, free);
            switch (justify) {
                case CENTER:
                    before = free * 0.5f;
                    break;
                case END:
                    before = free;
                    break;
                case SPACE_BETWEEN:
                    between = n > 1 ? spread / (n - 1) : 0;
                    break;
                case SPACE_AROUND:
                    between = spread / n;
                    before = between * 0.5f;
                    break;
                case SPACE_EVENLY:
                    between = spread / (n + 1);
                    before = between;
                    break;
                default:
                    break;
            }
        }
        float pos = before;
        for (int i = start; i < end; i++) {
            Item item = items[i];
            pos += item.marginMainStart + (item.autoStart ? auto : 0);
            if (stretches(container, item, row)) {
                measure(item, row, width, height, Math.max(0, lineCross - item.marginCross), size);
            }
            float left = lineCross - item.cross - item.marginCross;
            Align align = alignOf(container, item.element);
            float across = lineStart + item.marginCrossStart
                    + (align == Align.CENTER ? left * 0.5f : align == Align.END ? left : 0);
            float main = direction.isReverse() ? mainSize - pos - item.main : pos;
            item.element.arrange(x + (row ? main : across), y + (row ? across : main),
                    row ? item.main : item.cross, row ? item.cross : item.main);
            pos += item.main + item.marginMain - item.marginMainStart + gap + between
                    + (item.autoMargins - (item.autoStart ? 1 : 0)) * auto;
        }
    }
}
