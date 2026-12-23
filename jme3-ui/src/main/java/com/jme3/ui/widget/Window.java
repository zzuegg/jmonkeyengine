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
import com.jme3.ui.Narrator;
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

    /** Covers what is behind a modal window, and goes when the window goes. */
    private final class Shade extends UiElement implements UiRoot.Updating {
        Shade() {
            super("shade");
        }

        @Override
        protected void onAttached() {
            getRoot().addUpdating(this);
        }

        @Override
        public void update(float tpf) {
            if (Window.this.getRoot() == null) {
                removeFromParent();
            }
        }
    }

    private static final float MIN_WIDTH = 120;
    private static final float MIN_HEIGHT = 60;

    private final UiElement titleBar = new UiElement("window-title");
    private final UiElement content = new UiElement("window-content");
    private final UiElement shade = new Shade();
    private final Label title;
    private final List<Runnable> closeListeners = new ArrayList<>();
    private boolean placed;
    private boolean closing;
    private UiInput modalIn;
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
            Vector2f p = e.getButton() == PointerEvent.PRIMARY ? e.getPoint(this) : null;
            if (p != null) {
                e.consume();
                grab[0] = p.x;
                grab[1] = p.y;
            }
        });
        titleBar.on(EventType.DRAG, e -> {
            Vector2f p = e.getButton() == PointerEvent.PRIMARY ? e.getPoint(getParentElement()) : null;
            if (p != null) {
                e.consume();
                UiElement around = getParentElement();
                moveTo(reachable(p.x - grab[0], 40 - getWidth(), around.getWidth() - 40),
                        reachable(p.y - grab[1], 0, around.getHeight() - 24));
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
            Vector2f p = e.getButton() == PointerEvent.PRIMARY ? e.getPoint(getParentElement()) : null;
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

    @Override
    protected String findSpokenName(Narrator narrator) {
        return title.getText();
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
     * Opens the window and blocks everything else until it is closed. The
     * escape key closes it.
     *
     * @param root the panel to open it in
     */
    public void openModal(UiRoot root) {
        if (getRoot() != null) {
            return;
        }
        modalIn = root.getContext().getInput();
        // A window that is opened from another one covers that too.
        long below = root.getElements().stream().filter(e -> e instanceof Shade).count();
        shade.css("position: absolute; inset: 0");
        shade.set(Styles.Z_INDEX, 900f + below * 2);
        set(Styles.Z_INDEX, 901f + below * 2);
        root.add(shade, this);
        modalIn.addModal(this, this::close);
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
     * Closes the window.
     */
    public void close() {
        if (getRoot() == null) {
            return;
        }
        closing = true;
        removeFromParent();
        closing = false;
        shade.removeFromParent();
        tellClosed();
    }

    private void tellClosed() {
        for (Runnable listener : new ArrayList<>(closeListeners)) {
            listener.run();
        }
    }

    @Override
    protected void onDetached() {
        // The whole screen can be taken away while the window is open.
        super.onDetached();
        if (modalIn != null) {
            UiInput input = modalIn;
            modalIn = null;
            set(Styles.Z_INDEX, null);
            input.removeModal(this);
        }
        if (!closing) {
            tellClosed();
        }
    }

    private static float reachable(float at, float low, float high) {
        return Math.max(low, Math.min(at, high));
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
        // A part of the title always stays where it can be reached.
        return new Vector2f(reachable(left, 40 - size.x, areaWidth - 40), reachable(top, 0, areaHeight - 24));
    }
}
