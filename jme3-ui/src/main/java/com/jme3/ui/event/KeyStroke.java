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

import com.jme3.input.KeyInput;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A key with the modifiers that must be held, for shortcuts.
 */
public final class KeyStroke {

    private static final Map<String, Integer> KEYS = new HashMap<>();
    private static final Map<Integer, String> NAMES = new HashMap<>();

    static {
        String rows = "1234567890";
        for (int i = 0; i < rows.length(); i++) {
            key(rows.substring(i, i + 1), KeyInput.KEY_1 + i);
        }
        letters("qwertyuiop", KeyInput.KEY_Q);
        letters("asdfghjkl", KeyInput.KEY_A);
        letters("zxcvbnm", KeyInput.KEY_Z);
        for (int i = 0; i < 10; i++) {
            key("f" + (i + 1), KeyInput.KEY_F1 + i);
        }
        key("f11", KeyInput.KEY_F11);
        key("f12", KeyInput.KEY_F12);
        key("enter", KeyInput.KEY_RETURN);
        key("escape", KeyInput.KEY_ESCAPE);
        key("space", KeyInput.KEY_SPACE);
        key("tab", KeyInput.KEY_TAB);
        key("backspace", KeyInput.KEY_BACK);
        key("delete", KeyInput.KEY_DELETE);
        key("insert", KeyInput.KEY_INSERT);
        key("home", KeyInput.KEY_HOME);
        key("end", KeyInput.KEY_END);
        key("pageup", KeyInput.KEY_PGUP);
        key("pagedown", KeyInput.KEY_PGDN);
        key("left", KeyInput.KEY_LEFT);
        key("right", KeyInput.KEY_RIGHT);
        key("up", KeyInput.KEY_UP);
        key("down", KeyInput.KEY_DOWN);
        key("minus", KeyInput.KEY_MINUS);
        key("plus", KeyInput.KEY_EQUALS);
        key("comma", KeyInput.KEY_COMMA);
        key("period", KeyInput.KEY_PERIOD);
        key("slash", KeyInput.KEY_SLASH);
    }

    private final int keyCode;
    private final int modifiers;

    /**
     * Creates a key stroke.
     *
     * @param keyCode the key, one of the constants of {@link KeyInput}
     * @param modifiers the modifiers of {@link KeyEvent}, added together
     */
    public KeyStroke(int keyCode, int modifiers) {
        this.keyCode = keyCode;
        this.modifiers = modifiers;
    }

    private static void letters(String letters, int first) {
        for (int i = 0; i < letters.length(); i++) {
            key(letters.substring(i, i + 1), first + i);
        }
    }

    private static void key(String name, int code) {
        KEYS.put(name, code);
        NAMES.put(code, name);
    }

    /**
     * Reads a key stroke, such as "ctrl+shift+s", "F5" or "delete".
     *
     * @param text the text
     * @return the key stroke
     * @throws IllegalArgumentException if a name is unknown
     */
    public static KeyStroke parse(String text) {
        int modifiers = 0;
        int code = -1;
        for (String part : text.toLowerCase(Locale.ROOT).split("\\+")) {
            switch (part.trim()) {
                case "ctrl":
                    modifiers |= KeyEvent.CTRL;
                    break;
                case "shift":
                    modifiers |= KeyEvent.SHIFT;
                    break;
                case "alt":
                    modifiers |= KeyEvent.ALT;
                    break;
                case "meta":
                case "cmd":
                    modifiers |= KeyEvent.META;
                    break;
                default:
                    Integer key = KEYS.get(part.trim());
                    if (key == null || code >= 0) {
                        throw new IllegalArgumentException("Not a key stroke: \"" + text + "\"");
                    }
                    code = key;
                    break;
            }
        }
        if (code < 0) {
            throw new IllegalArgumentException("Not a key stroke: \"" + text + "\"");
        }
        return new KeyStroke(code, modifiers);
    }

    /**
     * Checks a key event. On a Mac, the command key also counts as control.
     *
     * @param event the event
     * @return true if the event is this key stroke
     */
    public boolean matches(KeyEvent event) {
        int held = event.getModifiers();
        return event.getKeyCode() == keyCode && (held == modifiers
                || (modifiers & KeyEvent.CTRL) != 0
                && (held & ~KeyEvent.META | KeyEvent.CTRL) == modifiers && (held & KeyEvent.META) != 0);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof KeyStroke && ((KeyStroke) other).keyCode == keyCode
                && ((KeyStroke) other).modifiers == modifiers;
    }

    @Override
    public int hashCode() {
        return keyCode * 16 + modifiers;
    }

    /**
     * Returns the text that menus show.
     *
     * @return for example "Ctrl+S"
     */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append((modifiers & KeyEvent.CTRL) != 0 ? "Ctrl+" : "");
        sb.append((modifiers & KeyEvent.ALT) != 0 ? "Alt+" : "");
        sb.append((modifiers & KeyEvent.SHIFT) != 0 ? "Shift+" : "");
        sb.append((modifiers & KeyEvent.META) != 0 ? "Cmd+" : "");
        String name = NAMES.getOrDefault(keyCode, "?");
        return sb.append(name.substring(0, 1).toUpperCase(Locale.ROOT)).append(name.substring(1)).toString();
    }
}
