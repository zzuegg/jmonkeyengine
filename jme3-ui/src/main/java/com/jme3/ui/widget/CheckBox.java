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

import com.jme3.ui.Narrator;
import com.jme3.ui.UiElement;
import java.util.List;

/**
 * Switches something on or off. Style sheets call it "checkbox", and the box in
 * it "mark". It has the state "checked" while it is on.
 */
public class CheckBox extends ValueElement<Boolean> {

    private final Icon symbol;

    /**
     * Creates a check box.
     *
     * @param text the text beside it, or an empty string for none
     * @param checked true to start switched on
     */
    public CheckBox(String text, boolean checked) {
        this("checkbox", new UiElement("mark").add(new Icon("check")), text, checked);
    }

    CheckBox(String type, UiElement mark, String text, boolean checked) {
        super(type, checked);
        List<UiElement> inside = mark.getElements();
        symbol = !inside.isEmpty() && inside.get(0) instanceof Icon ? (Icon) inside.get(0) : null;
        add(mark);
        if (!text.isEmpty()) {
            add(new Label(text));
        }
        getInteraction().setFocusable(true);
        onClick(e -> {
            e.consume();
            edit(!getValue());
        });
        setValue(checked);
    }

    @Override
    protected String findSpokenName(Narrator narrator) {
        String text = Narrator.textIn(this);
        return text.isEmpty() ? super.findSpokenName(narrator) : text;
    }

    @Override
    protected void onValueChanged() {
        setState("checked", getValue() && !isMixed());
        if (symbol != null) {
            symbol.setSymbol(isMixed() ? "minus" : "check");
        }
    }
}
