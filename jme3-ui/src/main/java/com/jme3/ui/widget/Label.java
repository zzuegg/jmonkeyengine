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
import com.jme3.math.Vector2f;
import com.jme3.ui.Painter;
import com.jme3.ui.UiContext;
import com.jme3.ui.UiElement;
import com.jme3.ui.font.UiFont;
import com.jme3.ui.style.ComputedStyle;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Shadow;
import com.jme3.ui.style.Styles;
import com.jme3.ui.style.Styles.TextDecoration;
import com.jme3.ui.style.Styles.TextOverflow;
import com.jme3.ui.style.Styles.WhiteSpace;
import com.jme3.ui.text.TextLayout;
import java.util.List;

/**
 * Text. Style sheets call it "label".
 */
public class Label extends UiElement {

    private String text;
    private TextLayout layout;
    private float layoutWidth = Float.NaN;
    private ComputedStyle layoutStyle;

    /**
     * Creates a label.
     *
     * @param text the text, where line feeds start new lines
     */
    public Label(String text) {
        super("label");
        this.text = text == null ? "" : text;
    }

    /**
     * Returns the text.
     *
     * @return the text (not null)
     */
    public String getText() {
        return text;
    }

    /**
     * Changes the text.
     *
     * @param text the new text
     */
    public void setText(String text) {
        String next = text == null ? "" : text;
        if (!next.equals(this.text)) {
            this.text = next;
            layout = null;
            requestLayout();
        }
    }

    @Override
    protected void onStyleChanged() {
        layout = null;
    }

    private TextLayout layout(float width) {
        ComputedStyle s = getStyle();
        UiContext context = getRoot().getContext();
        if (layout == null || layoutWidth != width || layoutStyle != s) {
            UiFont font = context.getFont(s.get(Styles.FONT));
            boolean ellipsis = s.get(Styles.TEXT_OVERFLOW) == TextOverflow.ELLIPSIS;
            boolean wraps = s.get(Styles.WHITE_SPACE) == WhiteSpace.NORMAL;
            layout = new TextLayout(text, font, s.get(Styles.FONT_SIZE).getValue(), s.get(Styles.LINE_HEIGHT),
                    s.get(Styles.LETTER_SPACING), width, wraps, ellipsis);
            if (layout.getLineCount() > 1 && wraps || ellipsis && layout.getWidth() > width - 2 * layout.getSize()) {
                // Boxes are rounded to pixels, and the part of a pixel that is lost must not break a line.
                TextLayout whole = new TextLayout(text, font, s.get(Styles.FONT_SIZE).getValue(),
                        s.get(Styles.LINE_HEIGHT), s.get(Styles.LETTER_SPACING), Float.POSITIVE_INFINITY, wraps,
                        ellipsis);
                if (whole.getWidth() <= width + 1) {
                    layout = whole;
                }
            }
            layoutWidth = width;
            layoutStyle = s;
        }
        return layout;
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        TextLayout t = layout(availableWidth);
        // Rounded up, so that the text does not break differently when it gets this width.
        store.set((float) Math.ceil(t.getWidth()), t.getHeight());
    }

    @Override
    protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
        layout(contentWidth).align(getStyle().get(Styles.TEXT_ALIGN), contentWidth);
    }

    @Override
    protected void paintContent(Painter painter) {
        TextLayout t = layout(getContentWidth());
        t.align(getStyle().get(Styles.TEXT_ALIGN), getContentWidth());
        paintText(painter, t, getContentLeft(), getContentTop(), getStyle());
    }

    /**
     * Draws text with the color, outline and shadows of a style.
     *
     * @param painter draws into an element
     * @param t the text
     * @param left the left edge of the text
     * @param top the top edge of the text
     * @param s the style
     */
    static void paintText(Painter painter, TextLayout t, float left, float top, ComputedStyle s) {
        paintText(painter, t, left, top, s, Integer.MAX_VALUE);
    }

    /** Draws only the glyphs of the chars before a limit. */
    static void paintText(Painter painter, TextLayout t, float left, float top, ComputedStyle s, int limit) {
        List<Shadow> shadows = s.get(Styles.TEXT_SHADOW);
        for (int i = shadows.size() - 1; i >= 0; i--) {
            for (int g = 0; g < t.getGlyphCount(); g++) {
                if (t.getGlyphChar(g) >= limit) {
                    continue;
                }
                painter.glyphShadow(t.getFont(), t.getGlyph(g), left + t.getGlyphX(g),
                        top + t.getGlyphBaseline(g), t.getSize(), shadows.get(i));
            }
        }
        ColorRGBA color = s.get(Styles.COLOR);
        float outline = s.get(Styles.TEXT_OUTLINE_WIDTH);
        ColorRGBA outlineColor = s.get(Styles.TEXT_OUTLINE_COLOR);
        for (int g = 0; g < t.getGlyphCount(); g++) {
            if (t.getGlyphChar(g) < limit) {
                painter.glyph(t.getFont(), t.getGlyph(g), left + t.getGlyphX(g), top + t.getGlyphBaseline(g),
                        t.getSize(), color, outline, outlineColor);
            }
        }
        TextDecoration decoration = s.get(Styles.TEXT_DECORATION);
        for (int line = 0; line < t.getLineCount() && decoration != TextDecoration.NONE; line++) {
            float[] ranges = t.getDecorationRanges(line, limit);
            float thick = Math.max(1, Math.round(t.getSize() / 14));
            float y = top + line * t.getLineHeight() + t.getFirstBaseline()
                    + Math.round(t.getSize() * (decoration == TextDecoration.UNDERLINE ? 0.13f : -0.3f));
            for (int i = 0; i < ranges.length; i += 2) {
                painter.rect(left + ranges[i], y, ranges[i + 1] - ranges[i], thick, Paint.color(color));
            }
        }
    }
}
