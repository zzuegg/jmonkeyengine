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

import com.jme3.math.Vector2f;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.StyleProperty;
import com.jme3.ui.style.Styles;
import com.jme3.ui.text.TextFlow;
import java.util.ArrayList;
import java.util.List;

/**
 * A part of a {@link RichText} with a look of its own. It can continue on the
 * next line, hold other spans, and have listeners. Its background is drawn
 * behind the text, and wider by the padding, which takes no room. Style sheets
 * call it "span".
 */
public class Span extends UiElement {

    private String text;
    /** The places of the text here and in the spans inside, each with x, y, width and height. */
    private final List<float[]> areas = new ArrayList<>();
    private final List<TextFlow.Piece> pieces = new ArrayList<>();
    /** Where this element is in the rich text. */
    private float originX;
    private float originY;
    private int visible = Integer.MAX_VALUE;
    /** The first and the last char of this span and what is in it, in the whole text. */
    private int start = Integer.MAX_VALUE;
    private int end;
    private RichText owner;

    /**
     * Creates a span with a text.
     *
     * @param text the text
     */
    public Span(String text) {
        this("span", text);
    }

    /**
     * Creates a span with others in it.
     *
     * @param children spans, icons and other elements
     */
    public Span(UiElement... children) {
        this("span", "");
        add(children);
    }

    Span(String type, String text) {
        super(type);
        this.text = text;
    }

    /**
     * Returns the text of this span, without those of the spans in it.
     *
     * @return the text
     */
    public String getText() {
        return text;
    }

    /**
     * Changes the text of this span. It comes before the spans in it.
     *
     * @param text the text
     */
    public void setText(String text) {
        if (!text.equals(this.text)) {
            this.text = text;
            requestLayout();
        }
    }

    void clearPieces() {
        areas.clear();
        pieces.clear();
        start = Integer.MAX_VALUE;
        end = 0;
    }

    void addPiece(TextFlow.Piece piece) {
        pieces.add(piece);
    }

    void addArea(TextFlow.Piece p) {
        start = Math.min(start, p.getStart());
        end = Math.max(end, p.getEnd());
        float x = p.getX();
        float y = p.getY();
        float width = p.getWidth();
        float height = p.getHeight();
        float[] last = areas.isEmpty() ? null : areas.get(areas.size() - 1);
        if (last != null && last[1] == y && last[3] == height && Math.abs(last[0] + last[2] - x) < 0.01f) {
            last[2] += width;
        } else {
            areas.add(new float[]{x, y, width, height});
        }
    }

    /** Takes the place of all areas together, in a parent whose corner is given. */
    void place(RichText richText, float parentX, float parentY, int visibleChars) {
        float left = Float.POSITIVE_INFINITY;
        float top = Float.POSITIVE_INFINITY;
        float right = Float.NEGATIVE_INFINITY;
        float bottom = Float.NEGATIVE_INFINITY;
        for (float[] a : areas) {
            left = Math.min(left, a[0]);
            top = Math.min(top, a[1]);
            right = Math.max(right, a[0] + a[2]);
            bottom = Math.max(bottom, a[1] + a[3]);
        }
        if (areas.isEmpty()) {
            arrange(0, 0, 0, 0);
        } else {
            left = (float) Math.floor(left);
            arrange(left - parentX, top - parentY, (float) Math.ceil(right) - left, bottom - top);
        }
        originX = parentX + getX();
        originY = parentY + getY();
        owner = richText;
        visible = visibleChars;
        requestPaint();
    }

    void setVisible(int visibleChars) {
        int before = Math.max(start, Math.min(end, visible));
        visible = visibleChars;
        if (before != Math.max(start, Math.min(end, visible))) {
            requestPaint();
        }
    }

    /** Tells whether some of the text has been typed. */
    boolean isBegun() {
        return visible > start || areas.isEmpty();
    }

    @Override
    protected boolean shows(UiElement child) {
        return owner == null || owner.isTyped(child);
    }

    float getOriginX() {
        return originX;
    }

    float getOriginY() {
        return originY;
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        store.set(0, 0);
    }

    @Override
    protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
        // The rich text places what is in here.
    }

    @Override
    protected void paintBox(Painter painter) {
        Paint background = getStyle(Styles.BACKGROUND);
        if (!background.isVisible() || visible < end) {
            return;
        }
        float more = padding(Styles.PADDING_LEFT);
        float after = padding(Styles.PADDING_RIGHT);
        for (float[] a : areas) {
            painter.box(a[0] - originX - more, a[1] - originY, a[2] + more + after, a[3], getCornerRadii(),
                    background, null, getStyle(Styles.BORDER_COLOR));
        }
    }

    private float padding(StyleProperty<Length> side) {
        return getStyle(side).resolve(getWidth(), 0);
    }

    @Override
    protected void paintContent(Painter painter) {
        for (TextFlow.Piece p : pieces) {
            int limit = p.getVisible(visible);
            if (limit > 0) {
                Label.paintText(painter, p.getLayout(), p.getX() - originX, p.getY() - originY, getStyle(), limit);
            }
        }
    }

    @Override
    protected boolean reactsAt(float localX, float localY) {
        if (peekInteraction() == null || !peekInteraction().isActive()) {
            return false;
        }
        float x = localX + originX;
        float y = localY + originY;
        for (float[] a : areas) {
            if (x >= a[0] && x < a[0] + a[2] && y >= a[1] && y < a[1] + a[3]) {
                return true;
            }
        }
        return false;
    }
}
