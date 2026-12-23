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

import com.jme3.input.KeyInput;
import com.jme3.math.Vector2f;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.layout.UiLayout;
import com.jme3.ui.style.Styles;

/**
 * Shows a part of something larger, which the user moves with the wheel, the
 * bars, or the keyboard. Style sheets call it "scroll-pane", the visible area
 * "scroll-view", and the bars "scroll-bar".
 */
public class ScrollPane extends UiElement implements UiRoot.Updating {

    private static final float NOTCH = 64;

    private final UiElement view = new UiElement("scroll-view");
    private final UiElement content;
    private final ScrollBar across = new ScrollBar(this, false);
    private final ScrollBar down = new ScrollBar(this, true);
    private final Vector2f contentSize = new Vector2f();
    private boolean horizontal;
    private float targetX;
    private float targetY;
    private float glideX;
    private float glideY;
    private boolean following;
    private boolean atEnd = true;

    /** Gives the content the room that it needs. */
    private final class ViewLayout implements UiLayout {

        @Override
        public void measure(UiElement container, float availableWidth, float availableHeight, Vector2f store) {
            content.measure(horizontal ? Float.POSITIVE_INFINITY : availableWidth, Float.POSITIVE_INFINITY,
                    Float.NaN, Float.NaN, store);
        }

        @Override
        public void arrange(UiElement container, float left, float top, float width, float height) {
            content.measure(horizontal ? Float.POSITIVE_INFINITY : width, Float.POSITIVE_INFINITY,
                    horizontal ? Float.NaN : width, Float.NaN, contentSize);
            contentSize.set(Math.max(contentSize.x, width), Math.max(contentSize.y, height));
            content.arrange(left, top, contentSize.x, contentSize.y);
        }
    }

    /**
     * Creates a pane with an empty column in it, see {@link #getContent()}.
     */
    public ScrollPane() {
        this(new UiElement("scroll-content"));
    }

    /**
     * Creates a pane.
     *
     * @param content the element that is moved
     */
    public ScrollPane(UiElement content) {
        super("scroll-pane");
        this.content = content;
        view.setLayout(new ViewLayout());
        view.set(Styles.OVERFLOW, Styles.Overflow.HIDDEN);
        view.add(content);
        add(view, across, down);
        on(EventType.SCROLL, this::wheel);
        on(EventType.KEY_DOWN, this::key);
    }

    /**
     * Returns the element that is moved. Add what the pane shows to it.
     *
     * @return the content (not null)
     */
    public UiElement getContent() {
        return content;
    }

    /**
     * Lets the content be wider than the pane.
     *
     * @param horizontal true to scroll to the sides too
     * @return this pane
     */
    public ScrollPane setHorizontal(boolean horizontal) {
        this.horizontal = horizontal;
        requestLayout();
        return this;
    }

    /**
     * Keeps the end in view while the content grows, for logs and chats. It
     * stops when the user scrolls up, and goes on when they are back at the end.
     *
     * @param following true to follow the end
     * @return this pane
     */
    public ScrollPane setFollowingEnd(boolean following) {
        this.following = following;
        requestLayout();
        return this;
    }

    /** Tells the pane about new content before the next layout, so that it can scroll there. */
    void setContentHeight(float height) {
        contentSize.y = Math.max(height, getViewHeight());
    }

    private void wheel(PointerEvent e) {
        float x = -e.getDeltaX();
        float y = -e.getDeltaY();
        if (e.isHeld(KeyEvent.SHIFT) && x == 0) {
            x = y;
            y = 0;
        }
        // At the end the pane around this one takes over.
        boolean canX = x < 0 ? targetX > 0 : x > 0 && targetX < getMaxScroll(false);
        boolean canY = y < 0 ? targetY > 0 : y > 0 && targetY < getMaxScroll(true);
        if (canX || canY) {
            e.consume();
            scrollBy(x * NOTCH, y * NOTCH);
        }
    }

    private void key(KeyEvent e) {
        float page = getViewHeight() * 0.9f;
        switch (e.getKeyCode()) {
            case KeyInput.KEY_PGUP:
                scrollBy(0, -page);
                break;
            case KeyInput.KEY_PGDN:
                scrollBy(0, page);
                break;
            case KeyInput.KEY_HOME:
                scrollTo(targetX, 0);
                break;
            case KeyInput.KEY_END:
                scrollTo(targetX, getMaxScroll(true));
                break;
            default:
                return;
        }
        e.consume();
    }

    /**
     * Returns the width of the visible area.
     *
     * @return the width
     */
    public float getViewWidth() {
        return view.getContentWidth();
    }

    /**
     * Returns the height of the visible area.
     *
     * @return the height
     */
    public float getViewHeight() {
        return view.getContentHeight();
    }

    float getMaxScroll(boolean vertical) {
        return vertical ? Math.max(0, contentSize.y - getViewHeight()) : Math.max(0, contentSize.x - getViewWidth());
    }

    float getScroll(boolean vertical) {
        return vertical ? view.getScrollY() : view.getScrollX();
    }

    /**
     * Returns how far the content is moved up.
     *
     * @return the distance from the top
     */
    public float getScrollTop() {
        return view.getScrollY();
    }

    /**
     * Glides to a place.
     *
     * @param left the distance from the left edge of the content
     * @param top the distance from the top edge of the content
     */
    public void scrollTo(float left, float top) {
        targetX = Math.max(0, Math.min(left, getMaxScroll(false)));
        targetY = Math.max(0, Math.min(top, getMaxScroll(true)));
        atEnd = targetY >= getMaxScroll(true) - 1;
        if (getRoot() != null) {
            getRoot().addUpdating(this);
        }
    }

    /**
     * Glides by a distance.
     *
     * @param x how far to the right
     * @param y how far down
     */
    public void scrollBy(float x, float y) {
        scrollTo(targetX + x, targetY + y);
    }

    /**
     * Goes to a place at once.
     *
     * @param left the distance from the left edge of the content
     * @param top the distance from the top edge of the content
     */
    public void jumpTo(float left, float top) {
        targetX = Math.max(0, Math.min(left, getMaxScroll(false)));
        targetY = Math.max(0, Math.min(top, getMaxScroll(true)));
        atEnd = targetY >= getMaxScroll(true) - 1;
        glideX = targetX;
        glideY = targetY;
        move(targetX, targetY);
    }

    /**
     * Glides just as far as it takes to show an area.
     *
     * @param left the left edge of the area in the content
     * @param top the top edge of the area in the content
     * @param width the width of the area
     * @param height the height of the area
     */
    public void reveal(float left, float top, float width, float height) {
        float x = Math.min(left, Math.max(targetX, left + width - getViewWidth()));
        float y = Math.min(top, Math.max(targetY, top + height - getViewHeight()));
        if (x != targetX || y != targetY) {
            scrollTo(x, y);
        }
    }

    private void move(float x, float y) {
        if (x != view.getScrollX() || y != view.getScrollY()) {
            view.setScroll(x, y);
            across.follow();
            down.follow();
            onScrolled();
        }
    }

    /**
     * Called after the content has moved or the pane has another size.
     */
    protected void onScrolled() {
    }

    @Override
    public void update(float tpf) {
        float ease = getRoot().getContext().isReducedMotion() ? 1 : 1 - (float) Math.exp(-22 * tpf);
        glideX += (targetX - glideX) * ease;
        glideY += (targetY - glideY) * ease;
        if (Math.abs(targetX - glideX) + Math.abs(targetY - glideY) < 0.5f) {
            glideX = targetX;
            glideY = targetY;
            getRoot().removeUpdating(this);
        }
        float grid = Math.max(getRoot().getPixelsPerUnit(), 1);
        // Text that moves by whole pixels does not shimmer.
        move(Math.round(glideX * grid) / grid, Math.round(glideY * grid) / grid);
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        view.measure(availableWidth, availableHeight, Float.NaN, Float.NaN, store);
    }

    @Override
    protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
        view.arrange(left, top, contentWidth, contentHeight);
        boolean needX = horizontal && getMaxScroll(false) > 0.5f;
        boolean needY = getMaxScroll(true) > 0.5f;
        Vector2f size = new Vector2f();
        across.measure(contentWidth, contentHeight, Float.NaN, Float.NaN, size);
        float thickX = needX ? size.y : 0;
        down.measure(contentWidth, contentHeight, Float.NaN, Float.NaN, size);
        float thickY = needY ? size.x : 0;
        across.arrange(left, top + contentHeight - thickX, contentWidth - thickY, thickX);
        down.arrange(left + contentWidth - thickY, top, thickY, contentHeight - thickX);
        if (following && atEnd && targetY < getMaxScroll(true)) {
            targetY = getMaxScroll(true);
            glideY = targetY;
            view.setScroll(view.getScrollX(), targetY);
        }
        targetX = Math.min(targetX, getMaxScroll(false));
        targetY = Math.min(targetY, getMaxScroll(true));
        glideX = Math.min(glideX, getMaxScroll(false));
        glideY = Math.min(glideY, getMaxScroll(true));
        view.setScroll(Math.min(view.getScrollX(), getMaxScroll(false)),
                Math.min(view.getScrollY(), getMaxScroll(true)));
        across.follow();
        down.follow();
        onScrolled();
    }
}
