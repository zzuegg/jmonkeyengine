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
import com.jme3.ui.Narrator;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.Interaction;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.event.UiEvent;

/**
 * Chooses a part of a range with two thumbs, for example the smallest and the
 * largest size of particles. Dragging between the thumbs moves both. In the
 * value, x is the lower end and y the upper one. Style sheets call it
 * "range-slider", and what is in it "track", "range" and "thumb".
 */
public class RangeSlider extends ValueElement<Vector2f> {

    private static final int BOTH = 2;
    private static final int EITHER = 3;

    private final class Thumb extends UiElement {
        private final int index;

        Thumb(int index) {
            super("thumb");
            this.index = index;
        }

        @Override
        protected String findSpokenName(Narrator narrator) {
            Interaction whole = RangeSlider.this.getInteraction();
            // A name that was set is told with what is around the thumb.
            String name =
                    whole.getSpokenName().isEmpty()
                            ? RangeSlider.this.findSpokenName(narrator)
                            : "";
            String end = narrator.translate(index == 0 ? "smallest" : "largest");
            return name.isEmpty() ? end : name + ", " + end;
        }

        @Override
        protected String getSpokenValue(Narrator narrator) {
            return Narrator.textOf(index == 0 ? getValue().x : getValue().y);
        }
    }

    private final UiElement track = new UiElement("track");
    private final UiElement range = new UiElement("range");
    private final UiElement[] thumbs = {new Thumb(0), new Thumb(1)};
    private final float min;
    private final float max;
    private final float step;
    /** The thumb that is dragged, or BOTH, or EITHER until the direction is known, or -1. */
    private int dragged = -1;
    /** Where the pointer was when the drag began, and the value then. */
    private float grabbedAt;
    private Vector2f grabbed;

    /**
     * Creates a slider.
     *
     * @param min the smallest number
     * @param max the largest number
     * @param step the distance between two numbers, or 0 to allow all
     * @param low the lower end at first
     * @param high the upper end at first
     */
    public RangeSlider(float min, float max, float step, float low, float high) {
        super("range-slider", new Vector2f(low, high));
        if (!(max > min)) {
            throw new IllegalArgumentException("The range " + min + " to " + max + " is empty");
        }
        this.min = min;
        this.max = max;
        this.step = step;
        add(track, range, thumbs[0], thumbs[1]);
        for (int i = 0; i < 2; i++) {
            int index = i;
            thumbs[i].getInteraction().setFocusable(true);
            thumbs[i].on(EventType.KEY_DOWN, e -> key(e, index));
        }
        on(EventType.POINTER_DOWN, this::press);
        on(EventType.POINTER_MOVE, this::move);
        on(EventType.POINTER_UP, e -> letGo());
        on(EventType.POINTER_CANCEL, e -> {
            if (dragged >= 0) {
                letGo();
                revert();
            }
        });
        // Keeps a panel around it from being dragged along.
        on(EventType.DRAG, UiEvent::consume);
        setValue(getValue());
    }

    private void letGo() {
        dragged = -1;
        setState("dragging", false);
    }

    private float half() {
        return thumbs[0].getWidth() * 0.5f;
    }

    /** Returns the number at a place, which can lie outside of the range. */
    private float toNumber(float x) {
        float length = getContentWidth() - 2 * half();
        return length <= 0 ? min : min + (max - min) * (x - getContentLeft() - half()) / length;
    }

    private void press(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (e.getButton() != PointerEvent.PRIMARY || p == null) {
            return;
        }
        e.consume();
        finishEdit();
        float low = thumbs[0].getX() + half();
        float high = thumbs[1].getX() + half();
        grabbed = getValue();
        grabbedAt = toNumber(p.x);
        if (p.x > low + half() && p.x < high - half()) {
            dragged = BOTH;
        } else if (grabbed.x == grabbed.y && Math.abs(p.x - low) <= half()) {
            dragged = EITHER;
        } else {
            // Of two thumbs at the same place, the one that can go to the pointer.
            dragged = Math.abs(p.x - low) < Math.abs(p.x - high) || low == high && p.x < low ? 0 : 1;
            float middle = dragged == 0 ? low : high;
            if (Math.abs(p.x - middle) > half()) {
                // The press was beside the thumb, which jumps there.
                grabbedAt = dragged == 0 ? grabbed.x : grabbed.y;
            }
        }
        setState("dragging", true);
        move(e);
    }

    private void move(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (dragged < 0 || p == null) {
            return;
        }
        e.consume();
        float by = toNumber(p.x) - grabbedAt;
        if (dragged == BOTH) {
            if (step > 0) {
                // Whole steps that fit, or the distance between the ends would change.
                double down = Math.floor((grabbed.x - min) / step + 1e-4);
                double up = Math.floor((max - grabbed.y) / step + 1e-4);
                by = (float) Math.max(-down, Math.min(up, Math.round(by / step))) * step;
            } else {
                by = Math.max(min - grabbed.x, Math.min(max - grabbed.y, by));
            }
            edit(new Vector2f(grabbed.x + by, grabbed.y + by));
        } else if (dragged != EITHER || by != 0) {
            dragged = dragged != EITHER ? dragged : by < 0 ? 0 : 1;
            set(dragged, (dragged == 0 ? grabbed.x : grabbed.y) + by);
        }
    }

    /** Moves one end, but not beyond the other. */
    private void set(int index, float number) {
        Vector2f now = getValue();
        edit(index == 0 ? new Vector2f(Math.min(number, now.y), now.y) : new Vector2f(now.x, Math.max(number, now.x)));
    }

    private void key(KeyEvent e, int index) {
        float by = step > 0 ? step : (max - min) / (e.isHeld(KeyEvent.SHIFT) ? 100 : 20);
        float now = index == 0 ? getValue().x : getValue().y;
        switch (e.getKeyCode()) {
            case KeyInput.KEY_LEFT:
                set(index, now - by);
                break;
            case KeyInput.KEY_RIGHT:
                set(index, now + by);
                break;
            case KeyInput.KEY_HOME:
                set(index, min);
                break;
            case KeyInput.KEY_END:
                set(index, max);
                break;
            default:
                return;
        }
        e.consume();
    }

    private float round(float number) {
        float v = Float.isNaN(number) ? min : number;
        v = step > 0 ? min + Math.round((v - min) / step) * step : v;
        return Math.max(min, Math.min(max, v));
    }

    @Override
    protected Vector2f accept(Vector2f next) {
        float low = round(next.x);
        return new Vector2f(low, Math.max(low, round(next.y)));
    }

    /**
     * Returns the two ends.
     *
     * @return a copy with the lower end as x and the upper one as y
     */
    @Override
    public Vector2f getValue() {
        return super.getValue().clone();
    }

    @Override
    protected boolean isEditing() {
        return dragged >= 0;
    }

    @Override
    protected void onValueChanged() {
        requestLayout();
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        thumbs[0].measure(availableWidth, availableHeight, Float.NaN, Float.NaN, store);
        store.set(120, store.y);
    }

    @Override
    protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
        Vector2f size = new Vector2f();
        Vector2f value = getValue();
        for (int i = 0; i < 2; i++) {
            thumbs[i].measure(contentWidth, contentHeight, Float.NaN, Float.NaN, size);
            float part = ((i == 0 ? value.x : value.y) - min) / (max - min);
            thumbs[i].arrange(left + (contentWidth - size.x) * part, top + (contentHeight - size.y) * 0.5f, size.x,
                    size.y);
        }
        track.measure(contentWidth, contentHeight, Float.NaN, Float.NaN, size);
        float down = top + (contentHeight - size.y) * 0.5f;
        track.arrange(left, down, contentWidth, size.y);
        float from = thumbs[0].getX() + half();
        range.arrange(from, down, thumbs[1].getX() + half() - from, size.y);
    }
}
