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
import com.jme3.ui.UiRoot;

/**
 * The row at the bottom of an application: a text at the left, and widgets at
 * the right. Style sheets call it "status-bar".
 */
public class StatusBar extends UiElement implements UiRoot.Updating {

    private final Label text = new Label("");
    private String permanent = "";
    private float timeLeft;

    /**
     * Creates an empty row.
     */
    public StatusBar() {
        super("status-bar");
        super.add(text.css("flex: 1; min-width: 0; text-overflow: ellipsis; overflow: hidden"));
    }

    /**
     * Changes the text.
     *
     * @param text the text
     */
    public void setText(String text) {
        permanent = text;
        timeLeft = 0;
        this.text.setText(text);
    }

    /**
     * Shows a text for a while, for example "Saved".
     *
     * @param text the text
     * @param seconds how long it stays
     */
    public void show(String text, float seconds) {
        this.text.setText(text);
        timeLeft = seconds;
        if (getRoot() != null) {
            getRoot().addUpdating(this);
        }
    }

    /**
     * Returns the text that is shown now.
     *
     * @return the text
     */
    public String getText() {
        return text.getText();
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        if (timeLeft > 0) {
            getRoot().addUpdating(this);
        }
    }

    @Override
    public void update(float tpf) {
        timeLeft -= tpf;
        if (timeLeft <= 0) {
            text.setText(permanent);
            getRoot().removeUpdating(this);
        }
    }
}
