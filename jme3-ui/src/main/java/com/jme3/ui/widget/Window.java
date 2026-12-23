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
import com.jme3.scene.Spatial;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.List;

/**
 * A panel with a title that the user can move, resize and close. Style sheets
 * call it "window", and what is in it "window-title" and "window-content".
 */
public class Window extends UiElement {

    private static final float MIN_WIDTH = 120;
    private static final float MIN_HEIGHT = 60;

    private final UiElement titleBar = new UiElement("window-title");
    private final UiElement content = new UiElement("window-content");
    private final UiElement shade = new UiElement("shade");
    private final Label title;
    private final List<Runnable> closeListeners = new ArrayList<>();
    private boolean placed;
    private boolean modal;
    private Spatial modalBefore;
    private Spatial focusBefore;
    private float left;
    private float top;

    /**
     * Creates a window. It appears in the middle of the panel that it is
     * opened in.
     *
     * @param title the text of the title bar
     */
    public Window(String title) {
        super("window");
        this.title = new Label(title);
        set(Styles.POSITION, Styles.Position.ABSOLUTE);
        UiElement close = new Button().addClass("quiet").add(new Icon("close"));
        close.onClick(e -> close());
        titleBar.add(this.title, close);
        add(titleBar, content);
        on(EventType.POINTER_DOWN, e -> toFront());
        float[] grab = new float[2];
        titleBar.on(EventType.DRAG_START, e -> {
            Vector2f p = e.getPoint(this);
            if (p != null) {
                e.consume();
                grab[0] = p.x;
                grab[1] = p.y;
            }
        });
        titleBar.on(EventType.DRAG, e -> {
            Vector2f p = e.getPoint(getParentElement());
            if (p != null) {
                e.consume();
                // A part of the title always stays where it can be reached.
                float x = Math.max(40 - getWidth(), Math.min(p.x - grab[0], getParentElement().getWidth() - 40));
                float y = Math.max(0, Math.min(p.y - grab[1], getParentElement().getHeight() - 24));
                moveTo(x, y);
            }
        });
        addEdge("left: 0; top: 0; bottom: 0; width: 6px; cursor: ew-resize", -1, 0);
        addEdge("right: 0; top: 0; bottom: 0; width: 6px; cursor: ew-resize", 1, 0);
        addEdge("left: 0; right: 0; bottom: 0; height: 6px; cursor: ns-resize", 0, 1);
        addEdge("left: 0; bottom: 0; size: 12px; cursor: nesw-resize", -1, 1);
        addEdge("right: 0; bottom: 0; size: 12px; cursor: nwse-resize", 1, 1);
    }

    private void addEdge(String css, int sideX, int sideY) {
        UiElement edge = new UiElement("window-edge").css("position: absolute; " + css);
        // The right edge stays in place while the left one moves.
        float[] fixed = new float[1];
        edge.on(EventType.DRAG_START, e -> {
            e.consume();
            fixed[0] = getX() + getWidth();
        });
        edge.on(EventType.DRAG, e -> {
            Vector2f p = e.getPoint(getParentElement());
            if (p == null) {
                return;
            }
            e.consume();
            if (sideX < 0) {
                float x = Math.min(p.x, fixed[0] - MIN_WIDTH);
                set(Styles.WIDTH, Length.px(fixed[0] - x));
                moveTo(x, top);
            } else if (sideX > 0) {
                set(Styles.WIDTH, Length.px(Math.max(MIN_WIDTH, p.x - getX())));
            }
            if (sideY > 0) {
                set(Styles.HEIGHT, Length.px(Math.max(MIN_HEIGHT, p.y - getY())));
            }
        });
        edge.on(EventType.CLICK, PointerEvent::consume);
        add(edge);
    }

    /**
     * Returns the element that holds what the window shows.
     *
     * @return the content (not null)
     */
    public UiElement getContent() {
        return content;
    }

    /**
     * Changes the text of the title bar.
     *
     * @param text the new title
     */
    public void setTitle(String text) {
        title.setText(text);
    }

    /**
     * Opens the window.
     *
     * @param root the panel to open it in
     */
    public void open(UiRoot root) {
        if (getRoot() == null) {
            root.add(this);
        }
        toFront();
    }

    /**
     * Opens the window and blocks everything else until it is closed.
     *
     * @param root the panel to open it in
     */
    public void openModal(UiRoot root) {
        if (getRoot() != null) {
            return;
        }
        UiInput input = root.getContext().getInput();
        modal = true;
        modalBefore = input.getModal();
        focusBefore = input.getFocus();
        shade.css("position: absolute; inset: 0; z-index: 900");
        set(Styles.Z_INDEX, 901f);
        root.add(shade, this);
        input.setModal(this);
    }

    /**
     * Moves the window.
     *
     * @param x the left edge, in the panel
     * @param y the top edge, in the panel
     */
    public void moveTo(float x, float y) {
        placed = true;
        if (x != left || y != top) {
            left = x;
            top = y;
            requestLayout();
        }
    }

    /**
     * Puts the window over the others.
     */
    public void toFront() {
        UiElement p = getParentElement();
        if (p != null && p.getElements().get(p.getElements().size() - 1) != this) {
            for (int i = p.getChildIndex(this); i + 1 < p.getQuantity(); i++) {
                p.swapChildren(i, i + 1);
            }
        }
    }

    /**
     * Closes the window.
     */
    public void close() {
        if (getRoot() == null) {
            return;
        }
        UiInput input = getRoot().getContext().getInput();
        shade.removeFromParent();
        removeFromParent();
        if (modal) {
            modal = false;
            set(Styles.Z_INDEX, null);
            input.setModal(modalBefore);
            input.setFocus(focusBefore, false);
            modalBefore = null;
            focusBefore = null;
        }
        for (Runnable listener : new ArrayList<>(closeListeners)) {
            listener.run();
        }
    }

    /**
     * Calls back when the window closes.
     *
     * @param listener called after it has closed
     * @return this window
     */
    public Window onClose(Runnable listener) {
        closeListeners.add(listener);
        return this;
    }

    @Override
    protected Vector2f placeFloating(float x, float y, Vector2f size, float areaWidth, float areaHeight) {
        if (!placed) {
            left = Math.max(0, Math.round((areaWidth - size.x) * 0.5f));
            top = Math.max(0, Math.round((areaHeight - size.y) * 0.4f));
        }
        return new Vector2f(left, top);
    }
}
