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

/**
 * Shares its space between two elements with a border that the user can move.
 * Style sheets call it "split-pane" and the border "divider". It has the class
 * "horizontal" when the elements are side by side, or "vertical".
 */
public class SplitPane extends UiElement {

    private static final float MIN_SIZE = 40;

    private final boolean vertical;
    private final UiElement divider = new UiElement("divider");
    private UiElement first;
    private UiElement second;
    private float ratio;
    private float grab;

    /**
     * Creates a split pane.
     *
     * @param vertical true to put the second element below the first one, false
     *     to put it to the right
     * @param ratio the share of the first element, from 0 to 1
     * @param first the first element
     * @param second the second element
     */
    public SplitPane(boolean vertical, float ratio, UiElement first, UiElement second) {
        super("split-pane");
        this.vertical = vertical;
        this.ratio = ratio;
        this.first = first;
        this.second = second;
        addClass(vertical ? "vertical" : "horizontal");
        add(first, second, divider);
        divider.on(EventType.POINTER_DOWN, e -> {
            Vector2f p = e.getPoint(divider);
            if (p != null && e.getButton() == PointerEvent.PRIMARY) {
                e.consume();
                grab = vertical ? p.y : p.x;
                divider.setState("dragging", true);
            }
        });
        divider.on(EventType.POINTER_MOVE, e -> {
            Vector2f p = e.getPoint(this);
            if (p != null && e.getButton() == PointerEvent.PRIMARY) {
                e.consume();
                float free = getFree();
                float at = vertical ? p.y - getContentTop() : p.x - getContentLeft();
                setRatio(free <= 0 ? 0.5f : (at - grab) / free);
            }
        });
        divider.on(EventType.POINTER_UP, e -> divider.setState("dragging", false));
        divider.on(EventType.POINTER_CANCEL, e -> divider.setState("dragging", false));
        divider.on(EventType.DRAG, PointerEvent::consume);
    }

    /** The space of both elements together. */
    private float getFree() {
        return vertical ? getContentHeight() - divider.getHeight() : getContentWidth() - divider.getWidth();
    }

    /**
     * Returns the share of the first element.
     *
     * @return a number from 0 to 1
     */
    public float getRatio() {
        return ratio;
    }

    /**
     * Moves the border.
     *
     * @param ratio the share of the first element, from 0 to 1
     */
    public void setRatio(float ratio) {
        float next = Math.max(0, Math.min(1, ratio));
        if (next != this.ratio) {
            this.ratio = next;
            requestLayout();
        }
    }

    /**
     * Tells how the elements are placed.
     *
     * @return true if the second one is below the first one
     */
    public boolean isVertical() {
        return vertical;
    }

    /**
     * Returns the first element.
     *
     * @return the left or upper element
     */
    public UiElement getFirst() {
        return first;
    }

    /**
     * Returns the second element.
     *
     * @return the right or lower element
     */
    public UiElement getSecond() {
        return second;
    }

    /**
     * Puts another element in the place of one of the two.
     *
     * @param old the element to take out
     * @param next the element to put in
     */
    public void replace(UiElement old, UiElement next) {
        if (old != first && old != second) {
            throw new IllegalArgumentException(old + " is not in this split pane");
        }
        if (old == first) {
            first = next;
        } else {
            second = next;
        }
        old.removeFromParent();
        attachChildAt(next, 0);
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        first.measure(availableWidth, availableHeight, Float.NaN, Float.NaN, store);
        float w = store.x;
        float h = store.y;
        second.measure(availableWidth, availableHeight, Float.NaN, Float.NaN, store);
        store.set(vertical ? Math.max(w, store.x) : w + store.x, vertical ? h + store.y : Math.max(h, store.y));
    }

    @Override
    protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
        Vector2f size = new Vector2f();
        divider.measure(contentWidth, contentHeight, Float.NaN, Float.NaN, size);
        float thick = vertical ? size.y : size.x;
        float free = Math.max(0, (vertical ? contentHeight : contentWidth) - thick);
        float min = Math.min(MIN_SIZE, free * 0.5f);
        float a = Math.max(min, Math.min(free - min, free * ratio));
        if (vertical) {
            first.arrange(left, top, contentWidth, a);
            divider.arrange(left, top + a, contentWidth, thick);
            second.arrange(left, top + a + thick, contentWidth, free - a);
        } else {
            first.arrange(left, top, a, contentHeight);
            divider.arrange(left + a, top, thick, contentHeight);
            second.arrange(left + a + thick, top, free - a, contentHeight);
        }
    }
}
