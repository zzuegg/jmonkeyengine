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

import com.jme3.ui.UiElement;
import com.jme3.ui.event.UiAction;

/**
 * Something to click, with text or any other elements in it. Style sheets call
 * it "button".
 */
public class Button extends UiElement {

    private Label label;
    private UiAction action;
    private final Runnable follower = this::followAction;

    /**
     * Creates a button without content.
     */
    public Button() {
        super("button");
        getInteraction().setFocusable(true);
    }

    /**
     * Creates a button with text.
     *
     * @param text the text
     */
    public Button(String text) {
        this();
        setText(text);
    }

    /**
     * Creates a button that does an action, and follows its text and state.
     *
     * @param action the action
     */
    public Button(UiAction action) {
        this(action.getText());
        this.action = action;
        getInteraction().setAction(action);
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        // An action often lives longer than its buttons, and must not keep them.
        if (action != null) {
            action.addListener(follower);
            followAction();
        }
    }

    @Override
    protected void onDetached() {
        if (action != null) {
            action.removeListener(follower);
        }
        super.onDetached();
    }

    private void followAction() {
        setText(action.getText());
    }

    /**
     * Returns the text.
     *
     * @return the text, or an empty string
     */
    public String getText() {
        return label == null ? "" : label.getText();
    }

    /**
     * Changes the text.
     *
     * @param text the new text
     */
    public final void setText(String text) {
        if (label == null) {
            label = new Label(text);
            add(label);
        } else {
            label.setText(text);
        }
    }
}
