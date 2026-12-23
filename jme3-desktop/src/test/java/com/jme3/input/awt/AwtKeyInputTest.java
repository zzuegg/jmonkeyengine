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
package com.jme3.input.awt;

import com.jme3.input.KeyInput;
import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.event.KeyInputEvent;
import java.awt.Component;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class AwtKeyInputTest {

    // Works without a screen, in contrast to a canvas.
    private final Component component = new Component() {
    };
    private final AwtKeyInput keyInput = new AwtKeyInput();
    private final List<String> received = new ArrayList<>();

    @BeforeEach
    public void setUp() {
        keyInput.setInputSource(component);
        keyInput.setInputListener(new RawInputListenerAdapter() {
            @Override
            public void onKeyEvent(KeyInputEvent evt) {
                received.add(evt.getKeyCode() + (evt.isRepeating() ? "*" : evt.isPressed() ? "+" : "-"));
            }
        });
    }

    @Test
    public void heldKeysRepeat() {
        press(KeyEvent.VK_A, 'a');
        press(KeyEvent.VK_A, 'a');
        keyInput.update();

        assertEquals(Arrays.asList(KeyInput.KEY_A + "+", KeyInput.KEY_A + "*"), received);
    }

    @Test
    public void commandKeyIsNotCtrl() {
        press(KeyEvent.VK_META, KeyEvent.CHAR_UNDEFINED);
        keyInput.update();

        assertEquals(Arrays.asList(KeyInput.KEY_LMETA + "+"), received);
    }

    @Test
    public void keysAreReleasedWhenTheFocusIsLost() {
        press(KeyEvent.VK_ALT, KeyEvent.CHAR_UNDEFINED);
        for (FocusListener listener : component.getFocusListeners()) {
            listener.focusLost(new FocusEvent(component, FocusEvent.FOCUS_LOST));
        }
        press(KeyEvent.VK_ALT, KeyEvent.CHAR_UNDEFINED);
        keyInput.update();

        String alt = String.valueOf(KeyInput.KEY_LMENU);
        assertEquals(Arrays.asList(alt + "+", alt + "-", alt + "+"), received);
    }

    private void press(int code, char character) {
        keyInput.keyPressed(new KeyEvent(component, KeyEvent.KEY_PRESSED, 0, 0, code, character));
    }
}
