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
import com.jme3.ui.UiRoot;
import com.jme3.ui.style.Styles;
import java.util.function.Supplier;

/**
 * Explains an element while the pointer rests on it. Style sheets call it
 * "tooltip".
 */
public final class Tooltip extends Popup {

    private static final float DELAY = 0.45f;

    private final UiElement target;
    private final Supplier<? extends UiElement> content;
    private UiRoot waitingIn;
    private Vector2f place;
    private float time;

    private Tooltip(UiElement target, Supplier<? extends UiElement> content) {
        this.target = target;
        this.content = content;
        addType("tooltip");
        set(Styles.POINTER_EVENTS, Styles.PointerEvents.NONE);
    }

    /**
     * Gives an element a tooltip with text.
     *
     * @param target the element to explain
     * @param text the text
     */
    public static void attach(UiElement target, String text) {
        attach(target, new Label(text));
        target.getInteraction().setSpokenHint(text);
    }

    /**
     * Gives an element a tooltip with any content.
     *
     * @param target the element to explain
     * @param content what the tooltip shows
     */
    public static void attach(UiElement target, UiElement content) {
        attach(target, () -> content);
    }

    /**
     * Gives an element a tooltip whose content is made each time.
     *
     * @param target the element to explain
     * @param content makes what the tooltip shows, or returns null to show none
     */
    public static void attach(UiElement target, Supplier<? extends UiElement> content) {
        Tooltip tip = new Tooltip(target, content);
        // Disabled elements get no events, but they need an explanation most.
        target.getInteraction().onState("hover", on -> {
            tip.stop();
            if (on) {
                tip.start();
            }
        });
        target.getInteraction().onState("pressed", on -> tip.stop());
    }

    private void start() {
        waitingIn = target.getRoot();
        place = null;
        if (waitingIn != null) {
            // It only becomes a part of the panel once it is shown.
            waitingIn.addUpdating(this);
        }
    }

    private void stop() {
        if (waitingIn != null) {
            waitingIn.removeUpdating(this);
            waitingIn = null;
        }
        close();
    }

    @Override
    boolean isDismissable() {
        return false;
    }

    @Override
    public void update(float tpf) {
        if (isOpen()) {
            super.update(tpf);
            return;
        }
        if (waitingIn == null || target.getRoot() != waitingIn) {
            stop();
            return;
        }
        Vector2f p = waitingIn.getContext().getInput().getPointer(target);
        if (p == null || place == null || p.distanceSquared(place) > 0.01f) {
            place = p;
            time = 0;
            return;
        }
        time += tpf;
        if (time >= DELAY) {
            waitingIn.removeUpdating(this);
            waitingIn = null;
            detachAllChildren();
            UiElement shown = content.get();
            if (shown != null) {
                add(shown);
                openAt(target, p.x + 10, p.y + 18);
            }
        }
    }
}
