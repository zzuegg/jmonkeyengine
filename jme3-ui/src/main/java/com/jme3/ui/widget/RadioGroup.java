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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Lets the user choose one of a few options that are all visible. Style sheets
 * call it "radio-group" and each option "radio". With the class "segmented" it
 * looks like joined buttons.
 *
 * @param <T> the type of the options
 */
public class RadioGroup<T> extends ValueElement<T> {

    private final Map<T, UiElement> options = new LinkedHashMap<>();

    /**
     * Creates a group without options.
     *
     * @param value the option that is chosen at first, or null for none
     */
    public RadioGroup(T value) {
        super("radio-group", value);
    }

    /**
     * Adds an option.
     *
     * @param option the option
     * @param text the text to show for it
     * @return this group
     */
    public RadioGroup<T> option(T option, String text) {
        UiElement radio = new UiElement("radio");
        radio.add(new UiElement("mark").add(new UiElement("dot")), new Label(text));
        radio.getInteraction().setFocusable(true);
        radio.onClick(e -> {
            e.consume();
            edit(option);
        });
        options.put(option, radio);
        add(radio);
        radio.setState("checked", Objects.equals(option, getValue()));
        return this;
    }

    @Override
    protected void onValueChanged() {
        options.forEach((option, radio) -> radio.setState("checked", Objects.equals(option, getValue())));
    }
}
