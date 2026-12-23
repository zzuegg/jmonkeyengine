/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.input.event;

import com.jme3.input.InputManager;

/**
 * Tells to move through a user interface, independent of which part of a gamepad
 * was used: the D-pad or the left stick for the directions, A for ACCEPT, B for
 * CANCEL, and the shoulder buttons for PREVIOUS and NEXT.
 * <p>
 * Consuming it also consumes the events of the joystick that caused it.
 *
 * @see InputManager#setNavigationEventsEnabled(boolean)
 */
public class NavigationEvent extends InputEvent {

    /**
     * What to do.
     */
    public enum Action {
        UP, DOWN, LEFT, RIGHT, ACCEPT, CANCEL, NEXT, PREVIOUS
    }

    private final Action action;
    private final boolean pressed;
    private final InputEvent[] causes;

    /**
     * @param action  what to do
     * @param pressed whether it starts or ends
     * @param causes  the events that caused it, none if it is repeated
     */
    public NavigationEvent(Action action, boolean pressed, InputEvent... causes) {
        this.action = action;
        this.pressed = pressed;
        this.causes = causes;
    }

    public Action getAction() {
        return action;
    }

    /**
     * @return true for a press, which includes repeated ones, false for the release
     */
    public boolean isPressed() {
        return pressed;
    }

    /**
     * @return true if this is sent because the button or stick is still held
     */
    public boolean isRepeating() {
        return pressed && causes.length == 0;
    }

    @Override
    public boolean isConsumed() {
        if (consumed) {
            return true;
        }
        for (InputEvent cause : causes) {
            // One event can cause a release and a press, and whoever consumes
            // the first one still has to get the second one.
            if (cause.isConsumed() && !cause.consumedByNavigation) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void setConsumed() {
        super.setConsumed();
        for (InputEvent cause : causes) {
            if (!cause.isConsumed()) {
                cause.setConsumed();
                cause.consumedByNavigation = true;
            }
        }
    }

    @Override
    public String toString() {
        return "Navigation(" + action + (isRepeating() ? ", REPEATING)" : pressed ? ", PRESSED)" : ", RELEASED)");
    }
}
