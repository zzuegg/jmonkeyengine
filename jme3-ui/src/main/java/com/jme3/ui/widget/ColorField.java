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

import com.jme3.math.ColorRGBA;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;

/**
 * Shows a color and opens a {@link ColorPicker} on a click. Style sheets call
 * it "color-button".
 */
public class ColorField extends ValueElement<ColorRGBA> {

    private final Popup popup = new Popup();
    private final ColorPicker picker;
    private final UiElement swatch;

    /**
     * Creates a color field.
     *
     * @param color the first color, in sRGB
     */
    public ColorField(ColorRGBA color) {
        super("color-button", color.clone());
        swatch = new UiElement("swatch") {
            @Override
            protected void paintContent(Painter painter) {
                float[] r = getCornerRadii();
                if (isMixed()) {
                    painter.rect(Math.round(getWidth() / 2) - 6, Math.round(getHeight() / 2) - 1, 12, 2,
                            Paint.color(ColorField.this.getStyle(Styles.COLOR)));
                    return;
                }
                if (getValue().a < 1) {
                    ColorPicker.checker(painter, getWidth(), getHeight(), r);
                }
                painter.box(0, 0, getWidth(), getHeight(), r, Paint.color(getValue()), null, null);
            }
        };
        picker = new ColorPicker(color);
        picker.onChange(this::edit);
        popup.add(picker);
        add(swatch);
        getInteraction().setFocusable(true);
        onClick(e -> {
            e.consume();
            if (popup.isOpen()) {
                popup.close();
            } else {
                picker.setValue(getValue());
                popup.open(this, Popup.Side.BELOW);
            }
        });
        setValue(color);
    }

    /**
     * Lets the user choose colors that are brighter than white, for lights and
     * things that glow.
     *
     * @param bright true to show the intensity
     * @return this widget
     */
    public ColorField setBright(boolean bright) {
        picker.setBright(bright);
        return this;
    }

    @Override
    protected ColorRGBA accept(ColorRGBA next) {
        return next.clone();
    }

    @Override
    protected void onValueChanged() {
        swatch.requestPaint();
    }

    @Override
    protected void onDetached() {
        popup.close();
        super.onDetached();
    }
}
