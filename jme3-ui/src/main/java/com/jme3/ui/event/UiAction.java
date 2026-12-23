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

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Something that the user can do, such as "Save". One action can be behind a
 * button, a menu entry, a shortcut and an object of the scene at the same time;
 * switching it off or renaming it changes all of them.
 */
public class UiAction {

    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final Runnable command;
    private String text;
    private KeyStroke shortcut;
    private String icon;
    private boolean enabled = true;
    private boolean checkable;
    private boolean checked;

    /**
     * Creates an action.
     *
     * @param text the text that buttons and menus show
     * @param command what it does
     */
    public UiAction(String text, Runnable command) {
        this.text = text;
        this.command = command;
    }

    /**
     * Does what the action is for, if it is switched on. An action that can be
     * checked changes its check first.
     *
     * @return true if it was done
     */
    public boolean run() {
        if (!enabled) {
            return false;
        }
        if (checkable) {
            setChecked(!checked);
        }
        command.run();
        return true;
    }

    /**
     * Returns the text.
     *
     * @return the text that buttons and menus show
     */
    public String getText() {
        return text;
    }

    /**
     * Changes the text.
     *
     * @param text the text that buttons and menus show
     */
    public void setText(String text) {
        this.text = text;
        changed();
    }

    /**
     * Returns the shortcut.
     *
     * @return the key stroke, or null
     */
    public KeyStroke getShortcut() {
        return shortcut;
    }

    /**
     * Sets the shortcut. It works once the action is added to the input, see
     * {@code UiInput.addAction}.
     *
     * @param keys for example "ctrl+s", or null for none
     * @return this action
     */
    public UiAction shortcut(String keys) {
        shortcut = keys == null ? null : KeyStroke.parse(keys);
        changed();
        return this;
    }

    /**
     * Returns the icon.
     *
     * @return the name of a symbol, or null
     */
    public String getIcon() {
        return icon;
    }

    /**
     * Sets an icon. Menus show it beside the text, and tool bars instead of
     * the text.
     *
     * @param icon the name of a symbol, for example "save"
     * @return this action
     */
    public UiAction icon(String icon) {
        this.icon = icon;
        return this;
    }

    /**
     * Tells whether the action can be done now.
     *
     * @return false if it is switched off
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Switches the action on or off, with everything that triggers it.
     *
     * @param enabled false to switch it off
     */
    public void setEnabled(boolean enabled) {
        if (enabled != this.enabled) {
            this.enabled = enabled;
            changed();
        }
    }

    /**
     * Makes the action one that is on or off, like "Show grid".
     *
     * @param initial true to start with the check set
     * @return this action
     */
    public UiAction checkable(boolean initial) {
        checkable = true;
        checked = initial;
        changed();
        return this;
    }

    /**
     * Tells whether the action has a check.
     *
     * @return true if it is on or off
     */
    public boolean isCheckable() {
        return checkable;
    }

    /**
     * Tells whether the check is set.
     *
     * @return true if it is on
     */
    public boolean isChecked() {
        return checked;
    }

    /**
     * Sets or clears the check, without doing the action.
     *
     * @param checked true for on
     */
    public void setChecked(boolean checked) {
        if (checked != this.checked) {
            this.checked = checked;
            changed();
        }
    }

    /**
     * Calls back when the text, the shortcut or a state has changed.
     *
     * @param listener called after each change
     */
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    /**
     * Stops calling back.
     *
     * @param listener the listener
     */
    public void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    private void changed() {
        for (Runnable listener : listeners) {
            listener.run();
        }
    }
}
