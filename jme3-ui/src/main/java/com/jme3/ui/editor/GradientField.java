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
package com.jme3.ui.editor;

import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Popup;
import com.jme3.ui.widget.ValueElement;

/**
 * Shows a {@link Gradient} and opens a {@link GradientEditor} on a click. Style
 * sheets call it "color-button", like the field for a single color.
 */
public class GradientField extends ValueElement<Gradient> {

    private final Popup popup = new Popup();
    private final GradientEditor editor;
    private final UiElement swatch;
    private boolean own;

    /**
     * Creates a field.
     *
     * @param gradient the first value
     */
    public GradientField(Gradient gradient) {
        super("color-button", gradient);
        swatch = new UiElement("swatch") {
            @Override
            protected void paintContent(Painter painter) {
                if (isMixed()) {
                    painter.rect(Math.round(getWidth() / 2) - 6, Math.round(getHeight() / 2) - 1, 12, 2,
                            Paint.color(GradientField.this.getStyle(Styles.COLOR)));
                } else {
                    GradientEditor.paint(painter, getValue(), 0, getWidth(), getHeight());
                }
            }
        };
        editor = new GradientEditor(gradient);
        editor.onChange(gradientOfUser -> {
            own = true;
            edit(gradientOfUser);
            own = false;
        });
        // What happens in the popup does not reach this element by itself.
        editor.onFinish(this::finishEdit);
        editor.onCancel(this::revert);
        popup.on(EventType.POINTER_UP, e -> finishEdit());
        popup.on(EventType.BLUR, e -> finishEdit());
        popup.add(editor);
        add(swatch);
        getInteraction().setFocusable(true);
        onClick(e -> {
            e.consume();
            if (popup.isOpen()) {
                popup.close();
            } else {
                editor.setValue(getValue());
                editor.setMixed(isMixed());
                popup.open(this, Popup.Side.BELOW);
            }
        });
    }

    /**
     * Lets the user choose colors that are brighter than white.
     *
     * @param bright true to show the intensity
     * @return this widget
     */
    public GradientField setBright(boolean bright) {
        editor.setBright(bright);
        return this;
    }

    @Override
    protected void onValueChanged() {
        swatch.requestPaint();
        if (!own && popup.isOpen()) {
            // For example after undoing.
            editor.setMixed(isMixed());
            editor.setValue(getValue());
        }
    }

    @Override
    protected void onDetached() {
        popup.close();
        super.onDetached();
    }
}
