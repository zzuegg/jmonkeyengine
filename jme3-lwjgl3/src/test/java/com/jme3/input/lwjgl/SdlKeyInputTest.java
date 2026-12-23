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

import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.TextEditingEvent;
import com.jme3.input.event.TextInputEvent;
import com.jme3.math.Vector2f;
import com.jme3.system.AppSettings;
import com.jme3.system.lwjgl.LwjglWindow;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.lwjgl.sdl.SDLKeyboard;
import org.lwjgl.sdl.SDLScancode;
import org.lwjgl.sdl.SDL_Event;
import org.lwjgl.sdl.SDL_Rect;
import org.lwjgl.system.MemoryStack;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.lwjgl.sdl.SDLEvents.SDL_EVENT_KEY_DOWN;
import static org.lwjgl.sdl.SDLEvents.SDL_EVENT_TEXT_EDITING;
import static org.lwjgl.sdl.SDLEvents.SDL_EVENT_TEXT_INPUT;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

public class SdlKeyInputTest {

    // A character that needs two chars in a string.
    private static final String EMOJI = new String(Character.toChars(0x1F412));

    private final LwjglWindow context = mock(LwjglWindow.class);
    private final SdlKeyInput keyInput = new SdlKeyInput(context);

    public SdlKeyInputTest() {
        AppSettings settings = new AppSettings(false);
        settings.setResolution(800, 600);
        when(context.isRenderable()).thenReturn(true);
        when(context.getWindowHandle()).thenReturn(42L);
        when(context.getWindowId()).thenReturn(7);
        when(context.getSettings()).thenReturn(settings);
        when(context.getMouseInputScale(any())).thenReturn(new Vector2f(2f, 2f));
    }

    @Test
    public void keysAndTextArriveInOrder() {
        List<String> received = new ArrayList<>();
        keyInput.setInputListener(new RawInputListenerAdapter() {
            @Override
            public void onKeyEvent(KeyInputEvent evt) {
                received.add("key");
            }

            @Override
            public void onTextInput(TextInputEvent evt) {
                received.add(evt.getText());
            }

            @Override
            public void onTextEditing(TextEditingEvent evt) {
                received.add(evt.getText() + "|" + evt.getStart() + "|" + evt.getLength());
            }
        });

        try (MockedStatic<SDLKeyboard> keyboard = mockStatic(SDLKeyboard.class);
             MemoryStack stack = MemoryStack.stackPush()) {
            SDL_Event event = SDL_Event.calloc(stack);
            event.type(SDL_EVENT_KEY_DOWN);
            event.key().windowID(7).scancode(SDLScancode.SDL_SCANCODE_A).down(true);
            keyInput.onSDLEvent(event);
            sendText(stack, EMOJI + "\u00e9");
            // Positions count characters, not chars.
            sendEditing(stack, EMOJI + "ab", 1, 1);
            sendEditing(stack, EMOJI + "ab", -1, -1);
            sendEditing(stack, "", 0, 0);
            keyInput.update();
        }

        assertEquals(Arrays.asList("key", EMOJI + "\u00e9", EMOJI + "ab|2|1", EMOJI + "ab|4|0", "|0|0"), received);
    }

    @Test
    public void textAreaIsConvertedToWindowCoordinates() {
        List<Integer> area = new ArrayList<>();
        try (MockedStatic<SDLKeyboard> keyboard = mockStatic(SDLKeyboard.class)) {
            keyboard.when(() -> SDLKeyboard.SDL_StartTextInput(42L)).thenReturn(true);
            keyboard.when(() -> SDLKeyboard.SDL_SetTextInputArea(anyLong(), any(), anyInt()))
                    .thenAnswer(invocation -> {
                        SDL_Rect.Buffer rect = invocation.getArgument(1);
                        area.addAll(Arrays.asList(rect.x(), rect.y(), rect.w(), rect.h(), invocation.getArgument(2)));
                        return true;
                    });

            keyInput.setTextInputArea(100, 50, 200, 40, 20);
            assertEquals(new ArrayList<>(), area);
            keyInput.startTextInput();
        }

        assertEquals(Arrays.asList(50, 255, 100, 20, 10), area);
    }

    @Test
    public void textInputContinuesInANewWindow() {
        try (MockedStatic<SDLKeyboard> keyboard = mockStatic(SDLKeyboard.class)) {
            keyboard.when(() -> SDLKeyboard.SDL_StartTextInput(anyLong())).thenReturn(true);
            keyInput.resetContext();
            keyInput.startTextInput();
            keyInput.resetContext();
            keyInput.stopTextInput();
            keyInput.resetContext();

            keyboard.verify(() -> SDLKeyboard.SDL_StartTextInput(42L), times(2));
        }
    }

    private void sendText(MemoryStack stack, String text) {
        SDL_Event event = SDL_Event.calloc(stack);
        event.type(SDL_EVENT_TEXT_INPUT);
        event.text().windowID(7).text(stack.UTF8(text));
        keyInput.onSDLEvent(event);
    }

    private void sendEditing(MemoryStack stack, String text, int start, int length) {
        SDL_Event event = SDL_Event.calloc(stack);
        event.type(SDL_EVENT_TEXT_EDITING);
        event.edit().windowID(7).text(stack.UTF8(text)).start(start).length(length);
        keyInput.onSDLEvent(event);
    }
}
