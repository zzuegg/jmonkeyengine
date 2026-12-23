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
package com.jme3.ui.event;

import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;

/**
 * An event of the mouse, a finger, or something that acts like them.
 */
public final class PointerEvent extends UiEvent {

    /** The primary button, usually the left one. */
    public static final int PRIMARY = 0;
    /** The secondary button, usually the right one. */
    public static final int SECONDARY = 1;
    /** The wheel button. */
    public static final int MIDDLE = 2;

    private final float x;
    private final float y;
    private final int button;
    private final int clickCount;
    private final int modifiers;
    private final float deltaX;
    private final float deltaY;
    private final Ray ray;
    private final Vector3f contact;
    private final Drag drag;

    /**
     * What the events of one drag have in common.
     */
    public static final class Drag {
        private final float startX;
        private final float startY;
        private Object data;

        /**
         * Creates a drag.
         *
         * @param startX where the button went down
         * @param startY where the button went down
         */
        public Drag(float startX, float startY) {
            this.startX = startX;
            this.startY = startY;
        }
    }

    /**
     * Creates an event.
     *
     * @param target the spatial under the pointer, or the one that holds it
     * @param x the place on the screen, from the left
     * @param y the place on the screen, from the bottom
     * @param button the button, or -1 if the event is not about one
     * @param clickCount 2 for the second of two quick clicks, and so on
     * @param modifiers the keys that are held, see {@link KeyEvent}
     * @param deltaX the movement or the scroll distance
     * @param deltaY the movement or the scroll distance
     * @param ray the ray from the viewer through the pointer, in world
     *     coordinates, or null
     * @param contact the point that the ray hit, in world coordinates, or null
     * @param drag the drag that the event is a part of, or null
     */
    public PointerEvent(Spatial target, float x, float y, int button, int clickCount, int modifiers, float deltaX,
            float deltaY, Ray ray, Vector3f contact, Drag drag) {
        super(target);
        this.x = x;
        this.y = y;
        this.button = button;
        this.clickCount = clickCount;
        this.modifiers = modifiers;
        this.deltaX = deltaX;
        this.deltaY = deltaY;
        this.ray = ray;
        this.contact = contact;
        this.drag = drag;
    }

    /**
     * Returns the place on the screen.
     *
     * @return the distance from the left, in pixels
     */
    public float getX() {
        return x;
    }

    /**
     * Returns the place on the screen.
     *
     * @return the distance from the bottom, in pixels
     */
    public float getY() {
        return y;
    }

    /**
     * Returns the button.
     *
     * @return the button, or -1 if the event is not about one
     */
    public int getButton() {
        return button;
    }

    /**
     * Returns how many quick clicks this is the last of.
     *
     * @return 1 for a single click, 2 for a double click
     */
    public int getClickCount() {
        return clickCount;
    }

    /**
     * Returns the keys that are held.
     *
     * @return the modifiers of {@link KeyEvent}, added together
     */
    public int getModifiers() {
        return modifiers;
    }

    /**
     * Tells whether a modifier key is held.
     *
     * @param modifier one of the modifiers of {@link KeyEvent}
     * @return true if it is held
     */
    public boolean isHeld(int modifier) {
        return (modifiers & modifier) != 0;
    }

    /**
     * Returns the movement to the right since the last event, or how far the
     * wheel scrolled to the right.
     *
     * @return pixels, or wheel notches
     */
    public float getDeltaX() {
        return deltaX;
    }

    /**
     * Returns the movement up since the last event, or how far the wheel
     * scrolled up.
     *
     * @return pixels, or wheel notches
     */
    public float getDeltaY() {
        return deltaY;
    }

    /**
     * Returns the ray from the viewer through the pointer.
     *
     * @return the ray in world coordinates, or null for the keyboard
     */
    public Ray getRay() {
        return ray;
    }

    /**
     * Returns the point that the ray hit.
     *
     * @return the point in world coordinates, or null
     */
    public Vector3f getContactPoint() {
        return contact;
    }

    /**
     * Converts the pointer to the coordinates of an element, in 2D as in 3D.
     *
     * @param element the element
     * @return the distances from the left and from the top of the element, or
     *     null if there is no such point, for example for a click by keyboard
     */
    public Vector2f getPoint(UiElement element) {
        UiRoot root = element.getRoot();
        return root == null || ray == null ? null : root.project(element, ray);
    }

    /**
     * Returns the movement since the button went down. A drag with a ray, as in
     * VR, has none on the screen; use {@link #getPoint} for it.
     *
     * @return pixels to the right, or 0 if this is not a drag
     */
    public float getDragX() {
        return drag == null ? 0 : x - drag.startX;
    }

    /**
     * Returns the movement since the button went down.
     *
     * @return pixels up, or 0 if this is not a drag
     */
    public float getDragY() {
        return drag == null ? 0 : y - drag.startY;
    }

    /**
     * Gives a drag something to carry, which turns it into drag and drop. Call
     * this when the drag starts.
     *
     * @param data what is dragged
     */
    public void setDragData(Object data) {
        if (drag == null) {
            throw new IllegalStateException("Only drags can carry data");
        }
        drag.data = data;
    }

    /**
     * Returns what the drag carries.
     *
     * @return the data, or null
     */
    public Object getDragData() {
        return drag == null ? null : drag.data;
    }
}
