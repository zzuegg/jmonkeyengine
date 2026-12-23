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
import com.jme3.ui.event.UiEvent;

/**
 * The bar of a {@link ScrollPane}. Style sheets call it "scroll-bar" and the
 * part that moves "thumb". It has the class "vertical" or "horizontal".
 */
final class ScrollBar extends UiElement {

    private static final float MIN_THUMB = 24;

    private final ScrollPane pane;
    private final boolean vertical;
    private final UiElement thumb = new UiElement("thumb");
    private float grab = Float.NaN;

    ScrollBar(ScrollPane pane, boolean vertical) {
        super("scroll-bar");
        this.pane = pane;
        this.vertical = vertical;
        addClass(vertical ? "vertical" : "horizontal");
        add(thumb);
        on(EventType.POINTER_DOWN, this::down);
        on(EventType.POINTER_MOVE, this::move);
        on(EventType.POINTER_UP, e -> letGo());
        on(EventType.POINTER_CANCEL, e -> letGo());
        on(EventType.DRAG, UiEvent::consume);
    }

    private void letGo() {
        grab = Float.NaN;
        setState("dragging", false);
    }

    private float length() {
        return vertical ? getContentHeight() : getContentWidth();
    }

    private float thumbLength() {
        float view = vertical ? pane.getViewHeight() : pane.getViewWidth();
        float all = view + pane.getMaxScroll(vertical);
        return all <= 0 ? length() : Math.min(length(), Math.max(MIN_THUMB, length() * view / all));
    }

    private float thumbStart() {
        float max = pane.getMaxScroll(vertical);
        return max <= 0 ? 0 : (length() - thumbLength()) * pane.getScroll(vertical) / max;
    }

    private void down(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (e.getButton() != PointerEvent.PRIMARY || p == null) {
            return;
        }
        e.consume();
        float at = vertical ? p.y : p.x;
        float start = thumbStart();
        if (at >= start && at <= start + thumbLength()) {
            grab = at - start;
            setState("dragging", true);
        } else {
            float page = (vertical ? pane.getViewHeight() : pane.getViewWidth()) * 0.9f;
            pane.scrollBy(vertical ? 0 : at < start ? -page : page, vertical ? at < start ? -page : page : 0);
        }
    }

    private void move(PointerEvent e) {
        Vector2f p = Float.isNaN(grab) ? null : e.getPoint(this);
        if (p == null) {
            return;
        }
        e.consume();
        float free = length() - thumbLength();
        float to = free <= 0 ? 0 : ((vertical ? p.y : p.x) - grab) / free * pane.getMaxScroll(vertical);
        pane.jumpTo(vertical ? pane.getScroll(false) : to, vertical ? to : pane.getScroll(true));
    }

    /** Moves the thumb without a new layout of the panel. */
    void follow() {
        arrangeInside(getContentLeft(), getContentTop(), getContentWidth(), getContentHeight());
    }

    @Override
    protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
        if (vertical) {
            thumb.arrange(left, top + thumbStart(), contentWidth, thumbLength());
        } else {
            thumb.arrange(left + thumbStart(), top, thumbLength(), contentHeight);
        }
    }
}
