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
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.event.UiEvent;

/**
 * Chooses a number from a range by moving a thumb. Style sheets call it
 * "slider", and what is in it "track", "range" and "thumb". With the class
 * "vertical" the largest number is at the top.
 */
public class Slider extends ValueElement<Float> {

    private final UiElement track = new UiElement("track");
    private final UiElement range = new UiElement("range");
    private final UiElement thumb = new UiElement("thumb");
    private final float min;
    private final float max;
    private final float step;
    private boolean dragging;
    /** Where the thumb was taken, from its middle. */
    private float grab;

    /**
     * Creates a slider.
     *
     * @param min the smallest number
     * @param max the largest number
     * @param value the first number
     */
    public Slider(float min, float max, float value) {
        this(min, max, 0, value);
    }

    /**
     * Creates a slider that stops at certain numbers only.
     *
     * @param min the smallest number
     * @param max the largest number
     * @param step the distance between two numbers, or 0 to allow all
     * @param value the first number
     */
    public Slider(float min, float max, float step, float value) {
        super("slider", value);
        if (!(max > min)) {
            throw new IllegalArgumentException("The range " + min + " to " + max + " is empty");
        }
        this.min = min;
        this.max = max;
        this.step = step;
        add(track, range, thumb);
        getInteraction().setFocusable(true);
        on(EventType.POINTER_DOWN, this::point);
        on(EventType.POINTER_MOVE, this::point);
        on(EventType.POINTER_UP, e -> letGo());
        on(EventType.POINTER_CANCEL, e -> {
            letGo();
            revert();
        });
        // Keeps a panel around it from being dragged along.
        on(EventType.DRAG, UiEvent::consume);
        on(EventType.KEY_DOWN, this::key);
        setValue(value);
    }

    private boolean isVertical() {
        return hasStyleClass("vertical");
    }

    private void letGo() {
        dragging = false;
        setState("dragging", false);
    }

    private void point(PointerEvent e) {
        if (e.getButton() != PointerEvent.PRIMARY) {
            return;
        }
        e.consume();
        Vector2f p = e.getPoint(this);
        if (p == null) {
            return;
        }
        boolean vertical = isVertical();
        float half = (vertical ? thumb.getHeight() : thumb.getWidth()) * 0.5f;
        if (!dragging) {
            dragging = true;
            finishEdit();
            setState("dragging", true);
            float middle = half + (vertical ? thumb.getY() : thumb.getX());
            grab = (vertical ? p.y : p.x) - middle;
            if (Math.abs(grab) > half) {
                // The press was beside the thumb, which jumps there.
                grab = 0;
            }
        }
        float length = (vertical ? getContentHeight() : getContentWidth()) - 2 * half;
        float at = (vertical ? p.y - getContentTop() : p.x - getContentLeft()) - half - grab;
        float fraction = length <= 0 ? 0 : at / length;
        edit(min + (max - min) * (vertical ? 1 - fraction : fraction));
    }

    private void key(KeyEvent e) {
        float move = step > 0 ? step : (max - min) / (e.isHeld(KeyEvent.SHIFT) ? 100 : 20);
        switch (e.getKeyCode()) {
            case KeyInput.KEY_LEFT:
            case KeyInput.KEY_DOWN:
                move = -move;
                break;
            case KeyInput.KEY_RIGHT:
            case KeyInput.KEY_UP:
                break;
            case KeyInput.KEY_HOME:
                move = min - max;
                break;
            case KeyInput.KEY_END:
                move = max - min;
                break;
            default:
                return;
        }
        boolean across = e.getKeyCode() == KeyInput.KEY_LEFT || e.getKeyCode() == KeyInput.KEY_RIGHT;
        boolean along = e.getKeyCode() == KeyInput.KEY_UP || e.getKeyCode() == KeyInput.KEY_DOWN;
        if (isVertical() ? across : along) {
            // The other two arrow keys move the focus.
            return;
        }
        e.consume();
        edit(getValue() + move);
    }

    @Override
    protected Float accept(Float next) {
        float v = Float.isNaN(next) ? min : next;
        if (step > 0) {
            v = min + Math.round((v - min) / step) * step;
        }
        return Math.max(min, Math.min(max, v));
    }

    @Override
    protected boolean isEditing() {
        return dragging;
    }

    @Override
    protected String getSpokenValue(Narrator narrator) {
        return Narrator.textOf(getValue());
    }

    @Override
    protected void onValueChanged() {
        requestLayout();
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        thumb.measure(availableWidth, availableHeight, Float.NaN, Float.NaN, store);
        float size = Math.max(store.x, store.y);
        store.set(isVertical() ? size : 120, isVertical() ? 120 : size);
    }

    @Override
    protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
        Vector2f size = new Vector2f();
        thumb.measure(contentWidth, contentHeight, Float.NaN, Float.NaN, size);
        float fraction = (getValue() - min) / (max - min);
        boolean vertical = isVertical();
        float w = size.x;
        float h = size.y;
        float x = vertical ? left + (contentWidth - w) * 0.5f : left + (contentWidth - w) * fraction;
        float y = vertical ? top + (contentHeight - h) * (1 - fraction) : top + (contentHeight - h) * 0.5f;
        thumb.arrange(x, y, w, h);
        track.measure(contentWidth, contentHeight, Float.NaN, Float.NaN, size);
        if (vertical) {
            float across = left + (contentWidth - size.x) * 0.5f;
            track.arrange(across, top, size.x, contentHeight);
            range.arrange(across, y + h * 0.5f, size.x, top + contentHeight - y - h * 0.5f);
        } else {
            float down = top + (contentHeight - size.y) * 0.5f;
            track.arrange(left, down, contentWidth, size.y);
            range.arrange(left, down, x + w * 0.5f - left, size.y);
        }
    }
}
