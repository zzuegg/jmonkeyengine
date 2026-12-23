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

/**
 * A kind of event that elements and spatials can listen to. Widgets can create
 * their own kinds.
 *
 * @param <E> the class of the events
 */
public final class EventType<E> {

    /** The pointer came over the target. Does not bubble. */
    public static final EventType<PointerEvent> POINTER_ENTER = new EventType<>("pointer enter");
    /** The pointer left the target. Does not bubble. */
    public static final EventType<PointerEvent> POINTER_LEAVE = new EventType<>("pointer leave");
    /** The pointer moved over the target, or anywhere while the target holds it. */
    public static final EventType<PointerEvent> POINTER_MOVE = new EventType<>("pointer move");
    /** A button went down. */
    public static final EventType<PointerEvent> POINTER_DOWN = new EventType<>("pointer down");
    /** A button went up. The target of the press gets this, wherever the pointer is. */
    public static final EventType<PointerEvent> POINTER_UP = new EventType<>("pointer up");
    /**
     * The target does not hold the pointer any more, although the button did
     * not go up: it was disabled or taken out of the scene, or the user pressed
     * escape during a drag. No other event of the press follows.
     */
    public static final EventType<PointerEvent> POINTER_CANCEL = new EventType<>("pointer cancel");
    /** A press and a release on the same target, or a trigger by keyboard or gamepad. */
    public static final EventType<PointerEvent> CLICK = new EventType<>("click");
    /** A press and a release with the secondary button. */
    public static final EventType<PointerEvent> CONTEXT_CLICK = new EventType<>("context click");
    /** The wheel turned. */
    public static final EventType<PointerEvent> SCROLL = new EventType<>("scroll");

    /** The pointer moved far enough with a button down. A listener can give the drag some data. */
    public static final EventType<PointerEvent> DRAG_START = new EventType<>("drag start");
    /** The pointer moved during a drag. */
    public static final EventType<PointerEvent> DRAG = new EventType<>("drag");
    /** The button went up after a drag. */
    public static final EventType<PointerEvent> DRAG_END = new EventType<>("drag end");
    /** A drag with data is over the target, which consumes the event if it would take the data. */
    public static final EventType<PointerEvent> DRAG_OVER = new EventType<>("drag over");
    /** A drag with data left the target. */
    public static final EventType<PointerEvent> DRAG_LEAVE = new EventType<>("drag leave");
    /** Data was dropped on the target. */
    public static final EventType<PointerEvent> DROP = new EventType<>("drop");

    /** The target got the keyboard. Does not bubble. */
    public static final EventType<UiEvent> FOCUS = new EventType<>("focus");
    /** The target lost the keyboard. Does not bubble. */
    public static final EventType<UiEvent> BLUR = new EventType<>("blur");
    /** A key went down, or repeats. */
    public static final EventType<KeyEvent> KEY_DOWN = new EventType<>("key down");
    /** A key went up. */
    public static final EventType<KeyEvent> KEY_UP = new EventType<>("key up");
    /** Text was typed. */
    public static final EventType<TextEvent> TEXT = new EventType<>("text");
    /** An input method changed the text that it is composing. */
    public static final EventType<ComposeEvent> COMPOSE = new EventType<>("compose");

    private final String name;

    /**
     * Creates a kind of event.
     *
     * @param name a name for messages
     */
    public EventType(String name) {
        this.name = name;
    }

    @Override
    public String toString() {
        return name;
    }
}
