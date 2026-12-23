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
import com.jme3.ui.style.Styles;

/**
 * Explains an element while the pointer rests on it. Style sheets call it
 * "tooltip".
 */
public final class Tooltip extends Popup {

    private static final float DELAY = 0.45f;

    private float time;

    private Tooltip(UiElement content) {
        addType("tooltip");
        set(Styles.POINTER_EVENTS, Styles.PointerEvents.NONE);
        add(content);
    }

    /**
     * Gives an element a tooltip with text.
     *
     * @param target the element to explain
     * @param text the text
     */
    public static void attach(UiElement target, String text) {
        attach(target, new Label(text));
    }

    /**
     * Gives an element a tooltip with any content.
     *
     * @param target the element to explain
     * @param content what the tooltip shows
     */
    public static void attach(UiElement target, UiElement content) {
        Tooltip tip = new Tooltip(content);
        target.on(EventType.POINTER_ENTER, e -> tip.wait(target, e));
        target.on(EventType.POINTER_MOVE, e -> {
            if (tip.isOpen() && tip.time < DELAY) {
                tip.wait(target, e);
            }
        });
        target.on(EventType.POINTER_LEAVE, e -> tip.close());
        target.on(EventType.POINTER_DOWN, e -> tip.close());
    }

    private void wait(UiElement target, PointerEvent e) {
        Vector2f p = e.getPoint(target);
        if (p != null) {
            time = 0;
            setShown(false);
            openAt(target, p.x + 10, p.y + 18);
        }
    }

    @Override
    boolean isDismissable() {
        return false;
    }

    @Override
    public void update(float tpf) {
        super.update(tpf);
        time += tpf;
        setShown(time >= DELAY);
    }
}
