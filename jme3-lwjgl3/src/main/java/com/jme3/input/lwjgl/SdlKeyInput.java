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
package com.jme3.input.lwjgl;

import com.jme3.input.KeyInput;
import com.jme3.input.RawInputListener;
import com.jme3.input.event.InputEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.TextEditingEvent;
import com.jme3.input.event.TextInputEvent;
import com.jme3.math.Vector2f;
import com.jme3.system.lwjgl.LwjglWindow;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.lwjgl.sdl.SDL_Event;
import org.lwjgl.sdl.SDL_KeyboardEvent;
import org.lwjgl.sdl.SDL_Rect;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.sdl.SDLClipboard.*;
import static org.lwjgl.sdl.SDLError.*;
import static org.lwjgl.sdl.SDLKeyboard.*;
import static org.lwjgl.sdl.SDLScancode.*;
import static org.lwjgl.sdl.SDLEvents.*;
import static org.lwjgl.sdl.SDLTimer.*;

/**
 * SDL implementation of {@link KeyInput}.
 */
public class SdlKeyInput implements KeyInput, SdlEventListener {

    private static final Logger LOGGER = Logger.getLogger(SdlKeyInput.class.getName());

    private final Queue<InputEvent> keyInputEvents = new ArrayDeque<>();
    private final LwjglWindow context;

    private RawInputListener listener;
    private boolean initialized;
    private boolean textInputActive;
    private int[] textInputArea;

    public SdlKeyInput(final LwjglWindow context) {
        this.context = context;
    }

    @Override
    public void initialize() {
        if (!context.isRenderable()) {
            return;
        }
        initialized = true;
        LOGGER.fine("SDL keyboard created.");
    }

    public void resetContext() {
        if (!context.isRenderable()) {
            return;
        }
        // Text input belongs to a window.
        if (textInputActive) {
            startTextInput();
        }
    }

    @Override
    public void onSDLEvent(SDL_Event event) {
        final int type = event.type();
        if (type == SDL_EVENT_KEY_DOWN || type == SDL_EVENT_KEY_UP) {
            final SDL_KeyboardEvent key = event.key();
            if (key.windowID() != context.getWindowId()) {
                return;
            }

            final int jmeKey = SdlKeyMap.toJmeKeyCode(key.scancode());
            final char keyChar = SdlKeyMap.getKeyChar(key.scancode(), key.mod());
            final KeyInputEvent keyEvent = new KeyInputEvent(jmeKey, keyChar, key.down(), key.repeat());
            keyEvent.setTime(key.timestamp());
            keyInputEvents.add(keyEvent);
        } else if (type == SDL_EVENT_TEXT_INPUT) {
            if (event.text().windowID() == context.getWindowId()) {
                addTextEvent(new TextInputEvent(event.text().textString()), event.text().timestamp());
            }
        } else if (type == SDL_EVENT_TEXT_EDITING) {
            if (event.edit().windowID() == context.getWindowId()) {
                addTextEvent(createEditingEvent(event.edit().textString(), event.edit().start(),
                        event.edit().length()), event.edit().timestamp());
            }
        }
    }

    private void addTextEvent(InputEvent event, long time) {
        event.setTime(time);
        keyInputEvents.add(event);
    }

    /**
     * SDL counts code points, but the positions in a string are chars. They are
     * negative if they aren't known.
     */
    private static TextEditingEvent createEditingEvent(String text, int start, int length) {
        int numCodePoints = text.codePointCount(0, text.length());
        int first = start < 0 ? numCodePoints : Math.min(start, numCodePoints);
        int last = Math.min(first + Math.max(length, 0), numCodePoints);
        int firstChar = text.offsetByCodePoints(0, first);
        return new TextEditingEvent(text, firstChar, text.offsetByCodePoints(0, last) - firstChar);
    }

    @Override
    public boolean startTextInput() {
        textInputActive = true;
        if (context.isRenderable()) {
            if (!SDL_StartTextInput(context.getWindowHandle())) {
                LOGGER.log(Level.WARNING, "Can't start text input: {0}", SDL_GetError());
            }
            updateTextInputArea();
        }
        return true;
    }

    @Override
    public void stopTextInput() {
        textInputActive = false;
        textInputArea = null;
        if (context.isRenderable()) {
            SDL_StopTextInput(context.getWindowHandle());
        }
    }

    @Override
    public void setTextInputArea(int x, int y, int width, int height, int caretOffset) {
        textInputArea = new int[]{x, y, width, height, caretOffset};
        if (textInputActive && context.isRenderable()) {
            updateTextInputArea();
        }
    }

    private void updateTextInputArea() {
        if (textInputArea == null) {
            return;
        }

        // From pixels with the origin at the bottom to window coordinates with the origin at the top.
        Vector2f scale = context.getMouseInputScale(null);
        int top = context.getSettings().getHeight() - textInputArea[1] - textInputArea[3];
        try (MemoryStack stack = MemoryStack.stackPush()) {
            SDL_Rect.Buffer area = SDL_Rect.calloc(1, stack);
            area.x(Math.round(textInputArea[0] / scale.x));
            area.y(Math.round(top / scale.y));
            area.w(Math.round(textInputArea[2] / scale.x));
            area.h(Math.round(textInputArea[3] / scale.y));
            SDL_SetTextInputArea(context.getWindowHandle(), area, Math.round(textInputArea[4] / scale.x));
        }
    }

    @Override
    public String getClipboardText() {
        String text = SDL_GetClipboardText();
        return text == null ? "" : text;
    }

    @Override
    public boolean setClipboardText(String text) {
        return SDL_SetClipboardText(text);
    }

    @Override
    public String getKeyName(int jmeKey) {
        int sdlScancode = SdlKeyMap.fromJmeKeyCode(jmeKey);
        if (sdlScancode == SDL_SCANCODE_UNKNOWN) {
            return null;
        }
        return SDL_GetScancodeName(sdlScancode);
    }

    public int getKeyCount() {
        return SDL_SCANCODE_COUNT;
    }

    @Override
    public void update() {
        if (!context.isRenderable() || listener == null) {
            return;
        }
        while (!keyInputEvents.isEmpty()) {
            InputEvent event = keyInputEvents.poll();
            if (event instanceof KeyInputEvent) {
                listener.onKeyEvent((KeyInputEvent) event);
            } else if (event instanceof TextInputEvent) {
                listener.onTextInput((TextInputEvent) event);
            } else {
                listener.onTextEditing((TextEditingEvent) event);
            }
        }
    }

    @Override
    public void destroy() {
        keyInputEvents.clear();
        initialized = false;
        LOGGER.fine("SDL keyboard destroyed.");
    }

    @Override
    public boolean isInitialized() {
        return initialized;
    }

    @Override
    public void setInputListener(RawInputListener listener) {
        this.listener = listener;
    }

    @Override
    public long getInputTimeNanos() {
        return SDL_GetTicksNS();
    }
}
