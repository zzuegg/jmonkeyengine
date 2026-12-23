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
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Spatial;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.UiRoot;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.List;

/**
 * Floats above the other elements of a panel until the user presses outside of
 * it or the escape key. Style sheets call it "popup".
 */
public class Popup extends UiElement implements UiRoot.Updating {

    /**
     * Where a popup appears.
     */
    public enum Side {
        /** Below the anchor, or above it if there is no room. */
        BELOW,
        /** To the right of the anchor, or to the left if there is no room. */
        BESIDE,
        /** At a point of the anchor. */
        POINT
    }

    private final List<Runnable> closeListeners = new ArrayList<>();
    private UiElement anchor;
    private Side side = Side.BELOW;
    private float pointX;
    private float pointY;
    private Spatial focusBefore;
    private UiInput input;
    private Vector2f lastAnchor = new Vector2f();

    /**
     * Creates a closed popup.
     */
    public Popup() {
        super("popup");
        set(Styles.POSITION, Styles.Position.ABSOLUTE);
        set(Styles.Z_INDEX, 1000f);
    }

    /**
     * Opens the popup beside an element.
     *
     * @param anchor an element of the panel in which the popup opens
     * @param side where it appears
     */
    public void open(UiElement anchor, Side side) {
        close();
        UiRoot root = anchor.getRoot();
        if (root == null) {
            throw new IllegalStateException("The anchor " + anchor + " is not in a panel");
        }
        this.anchor = anchor;
        this.side = side;
        input = root.getContext().getInput();
        focusBefore = input.getFocus();
        root.add(this);
        root.addUpdating(this);
        if (isDismissable()) {
            input.addOverlay(this, anchor, this::close);
            anchor.setState("open", true);
        }
        setState("open", true);
    }

    /**
     * Opens the popup at a point.
     *
     * @param anchor an element of the panel in which the popup opens
     * @param x the point in that element, from the left
     * @param y the point in that element, from the top
     */
    public void openAt(UiElement anchor, float x, float y) {
        pointX = x;
        pointY = y;
        open(anchor, Side.POINT);
    }

    /** Tells whether a press outside closes the popup. */
    boolean isDismissable() {
        return true;
    }

    /**
     * Tells whether the popup is open.
     *
     * @return true if it is open
     */
    public boolean isOpen() {
        return anchor != null;
    }

    /**
     * Returns the element that the popup was opened from.
     *
     * @return the element, or null if the popup is closed
     */
    public UiElement getAnchor() {
        return anchor;
    }

    /**
     * Closes the popup and gives the keyboard back.
     */
    public void close() {
        if (anchor == null) {
            return;
        }
        boolean hadFocus = input.getFocus() != null && isAround(input.getFocus());
        input.removeOverlay(this);
        if (isDismissable()) {
            anchor.setState("open", false);
        }
        setState("open", false);
        anchor = null;
        removeFromParent();
        if (hadFocus) {
            input.setFocus(focusBefore, false);
        }
        focusBefore = null;
        for (Runnable listener : new ArrayList<>(closeListeners)) {
            listener.run();
        }
    }

    @Override
    protected void onDetached() {
        // The whole screen can be taken away while a popup is open.
        close();
        super.onDetached();
    }

    private boolean isAround(Spatial s) {
        for (Spatial p = s; p != null; p = p.getParent()) {
            if (p == this) {
                return true;
            }
        }
        return false;
    }

    /**
     * Calls back when the popup closes.
     *
     * @param listener called after it has closed
     * @return this popup
     */
    public Popup onClose(Runnable listener) {
        closeListeners.add(listener);
        return this;
    }

    @Override
    public void update(float tpf) {
        if (anchor == null) {
            return;
        }
        if (anchor.getRoot() == null) {
            close();
            return;
        }
        Vector2f now = anchor.convertPoint(0, 0, getRoot());
        if (now.distanceSquared(lastAnchor) > 0.01f) {
            lastAnchor = now;
            requestLayout();
        }
    }

    @Override
    protected Vector2f placeFloating(float left, float top, Vector2f size, float areaWidth, float areaHeight) {
        if (anchor == null || anchor.getRoot() != getRoot()) {
            return new Vector2f(left, top);
        }
        Vector2f start = anchor.convertPoint(0, 0, getRoot());
        Vector2f end = anchor.convertPoint(anchor.getWidth(), anchor.getHeight(), getRoot());
        // A panel in the world is not the edge of the screen, so popups may stick out.
        boolean screen = getRoot().getQueueBucket() == Bucket.Gui;
        float right = screen ? areaWidth : Float.POSITIVE_INFINITY;
        float bottom = screen ? areaHeight : Float.POSITIVE_INFINITY;
        float x;
        float y;
        switch (side) {
            case BELOW:
                x = start.x;
                y = end.y + size.y > bottom && start.y >= size.y ? start.y - size.y : end.y;
                break;
            case BESIDE:
                x = end.x + size.x > right && start.x >= size.x ? start.x - size.x : end.x;
                y = start.y;
                break;
            default:
                Vector2f p = anchor.convertPoint(pointX, pointY, getRoot());
                x = p.x;
                y = p.y;
                break;
        }
        if (screen) {
            x = Math.max(0, Math.min(x, right - size.x));
            y = Math.max(0, Math.min(y, bottom - size.y));
        }
        return new Vector2f(x, y);
    }
}
