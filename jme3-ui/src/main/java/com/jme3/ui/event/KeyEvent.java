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

import com.jme3.scene.Spatial;

/**
 * An event of a key.
 */
public final class KeyEvent extends UiEvent {

    /** A shift key. */
    public static final int SHIFT = 1;
    /** A control key. */
    public static final int CTRL = 2;
    /** An alt key. */
    public static final int ALT = 4;
    /** A command or windows key. */
    public static final int META = 8;

    private final int keyCode;
    private final int modifiers;
    private final boolean repeating;

    /**
     * Creates an event.
     *
     * @param target the spatial that has the keyboard
     * @param keyCode the key, one of the constants of
     *     {@link com.jme3.input.KeyInput}
     * @param modifiers the modifier keys that are held, added together
     * @param repeating true if the key was down before
     */
    public KeyEvent(Spatial target, int keyCode, int modifiers, boolean repeating) {
        super(target);
        this.keyCode = keyCode;
        this.modifiers = modifiers;
        this.repeating = repeating;
    }

    /**
     * Returns the key.
     *
     * @return one of the constants of {@link com.jme3.input.KeyInput}
     */
    public int getKeyCode() {
        return keyCode;
    }

    /**
     * Returns the modifier keys that are held.
     *
     * @return the modifiers, added together
     */
    public int getModifiers() {
        return modifiers;
    }

    /**
     * Tells whether a modifier key is held.
     *
     * @param modifier one of the constants of this class
     * @return true if it is held
     */
    public boolean isHeld(int modifier) {
        return (modifiers & modifier) != 0;
    }

    /**
     * Tells whether the key for commands is held, which is command on a Mac and
     * control elsewhere.
     *
     * @return true if control or command is held, without alt
     */
    public boolean isCommand() {
        // AltGr arrives as control with alt and types characters.
        return (modifiers & (CTRL | META)) != 0 && (modifiers & ALT) == 0;
    }

    /**
     * Tells whether the key was down before.
     *
     * @return true for repeats
     */
    public boolean isRepeating() {
        return repeating;
    }
}
