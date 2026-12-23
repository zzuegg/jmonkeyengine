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

/**
 * Several lines of text to edit, with a scroll bar. Style sheets call it
 * "text-area".
 */
public class TextArea extends TextInput {

    private final ScrollPane pane;

    /**
     * Creates a text area.
     *
     * @param text the text at first
     */
    public TextArea(String text) {
        super("text-area", text, true);
        pane = new ScrollPane(getEditor()) {
            @Override
            protected void onScrolled() {
                float line = getEditor().getCaretBox()[3];
                if (line > 0) {
                    getEditor().setPageLines((int) (getViewHeight() / line) - 1);
                }
            }
        };
        fill(getPlaceholderLabel());
        UiElement stack = new UiElement("text-view").css("flex: 1");
        stack.add(pane.css("flex: 1"), getPlaceholderLabel());
        add(stack);
        setValue(text);
    }

    @Override
    void scrollLines(int lines) {
        pane.scrollBy(0, lines * getEditor().getCaretBox()[3]);
    }

    @Override
    void revealCaret() {
        float[] box = getEditor().getCaretBox();
        pane.reveal(box[0], box[1], box[2], box[3]);
    }

    @Override
    void textEdited(String text) {
        super.textEdited(text);
        if (getRoot() != null) {
            // The caret can be below what fitted before.
            getRoot().update(0);
            revealCaret();
        }
    }
}
