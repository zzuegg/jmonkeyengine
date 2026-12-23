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
package com.jme3.ui.layout;

import com.jme3.math.Vector2f;
import com.jme3.ui.UiElement;
import com.jme3.ui.style.Styles;
import com.jme3.ui.style.Styles.Align;
import com.jme3.ui.style.Styles.Justify;
import java.util.List;

/**
 * Puts children on top of each other. "align-items" places them vertically and
 * "justify-content" horizontally; without them, children fill the content area.
 */
public final class StackLayout implements UiLayout {

    /** The shared instance. */
    public static final StackLayout INSTANCE = new StackLayout();

    @Override
    public void measure(UiElement container, float availableWidth, float availableHeight, Vector2f store) {
        float width = 0;
        float height = 0;
        List<UiElement> children = container.getFlowElements();
        for (int i = 0; i < children.size(); i++) {
            UiElement e = children.get(i);
            float mx = e.getHorizontalMargin(availableWidth);
            float my = e.getVerticalMargin(availableWidth);
            e.measure(availableWidth - mx, availableHeight - my, Float.NaN, Float.NaN, store);
            width = Math.max(width, store.x + mx);
            height = Math.max(height, store.y + my);
        }
        store.set(width, height);
    }

    @Override
    public void arrange(UiElement container, float x, float y, float width, float height) {
        Vector2f size = new Vector2f();
        Justify justify = container.getStyle().get(Styles.JUSTIFY_CONTENT);
        List<UiElement> children = container.getFlowElements();
        for (int i = 0; i < children.size(); i++) {
            UiElement e = children.get(i);
            float mx = e.getHorizontalMargin(width);
            float my = e.getVerticalMargin(width);
            Align align = FlexLayout.alignOf(container, e);
            boolean fillY = align == Align.STRETCH && e.getStyle().get(Styles.HEIGHT).isAuto();
            boolean fillX = justify == Justify.START && e.getStyle().get(Styles.WIDTH).isAuto()
                    && align == Align.STRETCH;
            e.measure(width - mx, height - my, fillX ? width - mx : Float.NaN, fillY ? height - my : Float.NaN,
                    size);
            float freeX = width - mx - size.x;
            float freeY = height - my - size.y;
            float shiftX = justify == Justify.CENTER ? freeX * 0.5f : justify == Justify.END ? freeX : 0;
            float shiftY = align == Align.CENTER ? freeY * 0.5f : align == Align.END ? freeY : 0;
            e.arrange(x + e.getStyle().get(Styles.MARGIN_LEFT).resolve(width, 0) + shiftX,
                    y + e.getStyle().get(Styles.MARGIN_TOP).resolve(width, 0) + shiftY, size.x, size.y);
        }
    }
}
