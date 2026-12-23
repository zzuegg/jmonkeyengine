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

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.text.TextLayout;
import java.util.Arrays;

/**
 * Shows how the camera of a {@link SceneView} is turned, and turns it to an
 * axis on a click. Style sheets call it "view-gizmo".
 */
public class ViewGizmo extends UiElement implements UiRoot.Updating {

    private static final String[] NAMES = {"X", "Y", "Z"};
    private static final ColorRGBA[] COLORS = {new ColorRGBA(1, 0.33f, 0.36f, 1),
        new ColorRGBA(0.45f, 0.83f, 0.3f, 1), new ColorRGBA(0.3f, 0.56f, 1, 1)};
    private static final float TURN_TIME = 0.25f;

    private final SceneView view;
    private int hovered = -1;
    private int seen;
    private Vector3f turnFrom;
    private Vector3f turnTo;
    private float turnTime;

    /**
     * Creates the gizmo.
     *
     * @param view the view to follow; add the gizmo to it or put it anywhere
     */
    public ViewGizmo(SceneView view) {
        super("view-gizmo");
        this.view = view;
        on(EventType.POINTER_MOVE, e -> setHovered(axisAt(e)));
        on(EventType.POINTER_LEAVE, e -> setHovered(-1));
        onClick(e -> {
            e.consume();
            int axis = axisAt(e);
            if (axis >= 0) {
                turnTo(direction(axis));
            }
        });
    }

    private void setHovered(int axis) {
        if (axis != hovered) {
            hovered = axis;
            requestPaint();
        }
    }

    /** Directions 0 to 2 are the axes, and 3 to 5 the opposite ones. */
    private static Vector3f direction(int axis) {
        Vector3f d = new Vector3f();
        d.set(axis % 3, axis < 3 ? 1 : -1);
        return d;
    }

    private void turnTo(Vector3f direction) {
        turnFrom = view.getCamera().getLocation().subtract(view.getCenter());
        // Straight from above, the picture would have no clear direction.
        Vector3f d = Math.abs(direction.y) > 0.9f ? new Vector3f(0, direction.y, 0.001f) : direction;
        turnTo = d.normalize().multLocal(turnFrom.length());
        turnTime = 0;
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        getRoot().addUpdating(this);
    }

    @Override
    public void update(float tpf) {
        if (turnTo != null) {
            turnTime = Math.min(TURN_TIME, turnTime + tpf);
            float t = turnTime / TURN_TIME;
            t = t * t * (3 - 2 * t);
            Vector3f offset = turnFrom.clone().interpolateLocal(turnTo, t);
            // Around the middle instead of through it.
            float length = Math.max(1e-3f, offset.length());
            offset.multLocal(turnTo.length() / length);
            Vector3f center = view.getCenter();
            view.getCamera().setLocation(center.add(offset));
            view.lookAt(center);
            turnTo = turnTime >= TURN_TIME ? null : turnTo;
        }
        int now = view.getCamera().getRotation().hashCode();
        if (now != seen) {
            seen = now;
            requestPaint();
        }
    }

    private float reach() {
        return Math.min(getWidth(), getHeight()) * 0.5f - 9;
    }

    private Vector2f place(int axis) {
        Vector3f d = direction(axis);
        return new Vector2f(getWidth() * 0.5f - d.dot(view.getCamera().getLeft()) * reach(),
                getHeight() * 0.5f - d.dot(view.getCamera().getUp()) * reach());
    }

    private Integer[] fromBack() {
        Integer[] order = {0, 1, 2, 3, 4, 5};
        Vector3f forward = view.getCamera().getDirection();
        Arrays.sort(order, (a, b) -> Float.compare(direction(b).dot(forward), direction(a).dot(forward)));
        return order;
    }

    private int axisAt(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        Integer[] order = fromBack();
        for (int i = 5; i >= 0 && p != null; i--) {
            if (place(order[i]).distance(p) < 9) {
                return order[i];
            }
        }
        return -1;
    }

    @Override
    protected void paintContent(Painter p) {
        for (int axis : fromBack()) {
            Vector2f at = place(axis);
            ColorRGBA c = COLORS[axis % 3];
            boolean lit = axis == hovered;
            if (axis < 3) {
                p.line(getWidth() * 0.5f, getHeight() * 0.5f, at.x, at.y, 2, c);
                p.circle(at.x, at.y, 8.5f, Paint.color(lit ? ColorRGBA.White : c));
                TextLayout t = new TextLayout(NAMES[axis], getRoot().getContext().getFont(getStyle(Styles.FONT)), 11, 1,
                        0, Float.POSITIVE_INFINITY, false, false);
                p.text(t, at.x - t.getWidth() * 0.5f, at.y - t.getHeight() * 0.5f, new ColorRGBA(0.08f, 0.09f, 0.11f, 1));
            } else {
                p.circle(at.x, at.y, 7, Paint.color(new ColorRGBA(c.r * 0.45f, c.g * 0.45f, c.b * 0.45f, 0.9f)));
                p.circle(at.x, at.y, 5.5f, Paint.color(lit ? ColorRGBA.White
                        : new ColorRGBA(c.r * 0.25f, c.g * 0.25f, c.b * 0.25f, 1)));
            }
        }
    }
}
