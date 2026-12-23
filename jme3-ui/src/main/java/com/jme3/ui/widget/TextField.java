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
import com.jme3.ui.layout.UiLayout;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * One line of text to edit. Style sheets call it "text-field". The hint has the
 * class "placeholder".
 */
public class TextField extends TextInput {

    private final UiElement view = new UiElement("text-view");
    private final List<Consumer<? super String>> submitListeners = new ArrayList<>();

    /**
     * Creates a text field.
     *
     * @param text the text at first
     */
    public TextField(String text) {
        super("text-field", text, false);
        view.set(Styles.OVERFLOW, Styles.Overflow.HIDDEN);
        view.setLayout(new Line());
        view.add(getPlaceholderLabel(), getEditor());
        add(view);
        on(EventType.KEY_DOWN, e -> {
            if (e.getKeyCode() == KeyInput.KEY_RETURN || e.getKeyCode() == KeyInput.KEY_NUMPADENTER) {
                e.consume();
                if (isWrong()) {
                    return;
                }
                for (Consumer<? super String> listener : new ArrayList<>(submitListeners)) {
                    listener.accept(getValue());
                }
            }
        });
        setValue(text);
    }

    /** Lets the text be wider than the field. */
    private final class Line implements UiLayout {

        @Override
        public void measure(UiElement container, float availableWidth, float availableHeight, Vector2f store) {
            getEditor().measure(Float.POSITIVE_INFINITY, availableHeight, Float.NaN, Float.NaN, store);
            // A field does not grow with its text.
            store.x = 160;
        }

        @Override
        public void arrange(UiElement container, float left, float top, float width, float height) {
            Vector2f size = new Vector2f();
            getEditor().measure(Float.POSITIVE_INFINITY, height, Float.NaN, Float.NaN, size);
            getEditor().arrange(left, top + (height - size.y) * 0.5f, Math.max(width, size.x), size.y);
            getPlaceholderLabel().measure(width, height, Float.NaN, Float.NaN, size);
            getPlaceholderLabel().arrange(left, top + (height - size.y) * 0.5f, width, size.y);
            revealCaret();
        }
    }

    /**
     * Calls back when the user presses the enter key.
     *
     * @param listener gets the text
     * @return this field
     */
    public TextField onSubmit(Consumer<? super String> listener) {
        submitListeners.add(listener);
        return this;
    }

    /**
     * Shows dots instead of letters.
     *
     * @param password true for dots
     * @return this field
     */
    public TextField setPassword(boolean password) {
        getEditor().setPassword(password);
        return this;
    }

    @Override
    void revealCaret() {
        float[] box = getEditor().getCaretBox();
        float width = view.getContentWidth();
        float max = Math.max(0, getEditor().getWidth() - width);
        float scroll = Math.max(box[0] + box[2] - width, Math.min(box[0], view.getScrollX()));
        view.setScroll(Math.round(Math.max(0, Math.min(max, scroll))), 0);
    }

    @Override
    void onFocusChanged(boolean focused) {
        if (!focused) {
            view.setScroll(0, 0);
        }
    }
}
