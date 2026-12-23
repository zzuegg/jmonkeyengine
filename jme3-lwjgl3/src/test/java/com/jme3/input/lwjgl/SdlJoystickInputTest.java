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

import com.jme3.input.InputManager;
import com.jme3.input.JoyInput;
import com.jme3.input.Joystick;
import com.jme3.input.JoystickAxis;
import com.jme3.input.JoystickButton;
import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.system.AppSettings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.sdl.SDL_Event;
import org.lwjgl.sdl.SDL_VirtualJoystickDesc;
import org.lwjgl.system.MemoryStack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.sdl.SDLEvents.SDL_PollEvent;
import static org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_AXIS_COUNT;
import static org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_AXIS_LEFT_TRIGGER;
import static org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_COUNT;
import static org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_DPAD_DOWN;
import static org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_DPAD_UP;
import static org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_SOUTH;
import static org.lwjgl.sdl.SDLInit.SDL_INIT_EVENTS;
import static org.lwjgl.sdl.SDLInit.SDL_INIT_JOYSTICK;
import static org.lwjgl.sdl.SDLInit.SDL_InitSubSystem;
import static org.lwjgl.sdl.SDLInit.SDL_QuitSubSystem;
import static org.lwjgl.sdl.SDLJoystick.SDL_AttachVirtualJoystick;
import static org.lwjgl.sdl.SDLJoystick.SDL_CloseJoystick;
import static org.lwjgl.sdl.SDLJoystick.SDL_DetachVirtualJoystick;
import static org.lwjgl.sdl.SDLJoystick.SDL_HAT_LEFTUP;
import static org.lwjgl.sdl.SDLJoystick.SDL_JOYSTICK_TYPE_GAMEPAD;
import static org.lwjgl.sdl.SDLJoystick.SDL_JOYSTICK_TYPE_UNKNOWN;
import static org.lwjgl.sdl.SDLJoystick.SDL_OpenJoystick;
import static org.lwjgl.sdl.SDLJoystick.SDL_SetJoystickVirtualAxis;
import static org.lwjgl.sdl.SDLJoystick.SDL_SetJoystickVirtualButton;
import static org.lwjgl.sdl.SDLJoystick.SDL_SetJoystickVirtualHat;
import static org.lwjgl.sdl.SDLJoystick.SDL_UpdateJoysticks;

/**
 * Tests {@link SdlJoystickInput} with the virtual devices of SDL.
 */
public class SdlJoystickInputTest {

    private final List<String> received = new ArrayList<>();
    private final List<Integer> attached = new ArrayList<>();
    private SdlJoystickInput joyInput;
    private InputManager inputManager;

    @BeforeEach
    public void setUp() {
        assertTrue(SDL_InitSubSystem(SDL_INIT_JOYSTICK | SDL_INIT_EVENTS));
    }

    @AfterEach
    public void tearDown() {
        for (int device : attached) {
            SDL_DetachVirtualJoystick(device);
        }
        joyInput.destroy();
        SDL_QuitSubSystem(SDL_INIT_JOYSTICK | SDL_INIT_EVENTS);
    }

    @Test
    public void joystickListFollowsPluggingAndUnplugging() {
        int first = attachGamepad();
        start();
        assertEquals(1, inputManager.getJoysticks().length);

        attachGamepad();
        frame();
        assertEquals(2, inputManager.getJoysticks().length);

        detach(first);
        frame();
        assertEquals(1, inputManager.getJoysticks().length);
    }

    @Test
    public void joystickGetsItsIdBackAfterReconnecting() {
        int first = attachGamepad();
        attachGamepad();
        start();

        detach(first);
        frame();
        long device = open(attachGamepad());
        frame();
        received.clear();
        SDL_SetJoystickVirtualButton(device, SDL_GAMEPAD_BUTTON_SOUTH, true);
        frame();
        SDL_CloseJoystick(device);

        assertEquals(Arrays.asList(0, 1), connectedIds());
        assertEquals(Collections.singletonList("0:" + JoystickButton.BUTTON_XBOX_A + "+"), received);
    }

    @Test
    public void onScreenJoystickNeverSharesItsId() {
        AppSettings settings = new AppSettings(true);
        settings.setUseJoysticks(true);
        settings.setVirtualJoystick(AppSettings.VIRTUAL_JOYSTICK_ENABLED);
        attachGamepad();
        start(settings);

        attachGamepad();
        frame();

        assertEquals(Arrays.asList(0, 1, 2), connectedIds());
    }

    @Test
    public void triggersAlsoActAsButtons() {
        long device = open(attachGamepad());
        start();
        Joystick joystick = inputManager.getJoysticks()[0];
        assertNotNull(joystick.getButton(JoystickButton.BUTTON_XBOX_LT));
        assertNotNull(joystick.getButton(JoystickButton.BUTTON_XBOX_RT));

        SDL_SetJoystickVirtualAxis(device, SDL_GAMEPAD_AXIS_LEFT_TRIGGER, Short.MAX_VALUE);
        frame();
        SDL_SetJoystickVirtualAxis(device, SDL_GAMEPAD_AXIS_LEFT_TRIGGER, Short.MIN_VALUE);
        frame();
        SDL_CloseJoystick(device);

        assertTrue(received.contains("0:" + JoystickButton.BUTTON_XBOX_LT + "+"), received.toString());
        assertEquals("0:" + JoystickButton.BUTTON_XBOX_LT + "-", received.get(received.size() - 1));
    }

    @Test
    public void tapWithinOneFrameIsReported() {
        long device = open(attachGamepad());
        start();

        SDL_SetJoystickVirtualButton(device, SDL_GAMEPAD_BUTTON_SOUTH, true);
        SDL_UpdateJoysticks();
        SDL_SetJoystickVirtualButton(device, SDL_GAMEPAD_BUTTON_SOUTH, false);
        frame();
        SDL_CloseJoystick(device);

        String id = "0:" + JoystickButton.BUTTON_XBOX_A;
        assertEquals(Arrays.asList(id + "+", id + "-"), received);
    }

    @Test
    public void directionalPadDrivesBothPovAxes() {
        long device = open(attachGamepad());
        start();

        SDL_SetJoystickVirtualButton(device, SDL_GAMEPAD_BUTTON_DPAD_UP, true);
        frame();
        assertTrue(received.contains("0:pov_y=1.0"), received.toString());

        SDL_SetJoystickVirtualButton(device, SDL_GAMEPAD_BUTTON_DPAD_UP, false);
        SDL_SetJoystickVirtualButton(device, SDL_GAMEPAD_BUTTON_DPAD_DOWN, true);
        frame();
        assertTrue(received.contains("0:pov_y=-1.0"), received.toString());
        SDL_CloseJoystick(device);

        // Used to fail, because there was no vertical POV axis.
        inputManager.getJoysticks()[0].assignAxis("Up", "Down", JoyInput.AXIS_POV_Y);
    }

    @Test
    public void hatOfRawJoystickDrivesThePovAxes() {
        AppSettings settings = new AppSettings(true);
        settings.setJoysticksMapper(AppSettings.JOYSTICKS_RAW_MAPPER);
        long device = open(attach(SDL_JOYSTICK_TYPE_UNKNOWN, 2, 4, 1));
        start(settings);
        Joystick joystick = inputManager.getJoysticks()[0];
        assertEquals(JoystickAxis.POV_X, joystick.getPovXAxis().getLogicalId());

        SDL_SetJoystickVirtualHat(device, 0, (byte) SDL_HAT_LEFTUP);
        frame();
        SDL_CloseJoystick(device);

        assertTrue(received.contains("0:pov_x=-1.0"), received.toString());
        assertTrue(received.contains("0:pov_y=1.0"), received.toString());
    }

    @Test
    public void rawJoystickWithoutHatHasIdlePovAxes() {
        AppSettings settings = new AppSettings(true);
        settings.setJoysticksMapper(AppSettings.JOYSTICKS_RAW_MAPPER);
        attach(SDL_JOYSTICK_TYPE_UNKNOWN, 2, 4, 0);
        start(settings);

        Joystick joystick = inputManager.getJoysticks()[0];
        joystick.assignAxis("Right", "Left", JoyInput.AXIS_POV_X);
        joystick.assignAxis("Up", "Down", JoyInput.AXIS_POV_Y);
        frame();

        assertEquals(Collections.emptyList(), received);
    }

    private void start() {
        start(new AppSettings(true));
    }

    private void start(AppSettings settings) {
        joyInput = new SdlJoystickInput(settings);
        joyInput.initialize();
        DummyMouseInput mouse = new DummyMouseInput();
        mouse.initialize();
        DummyKeyInput keys = new DummyKeyInput();
        keys.initialize();
        inputManager = new InputManager(mouse, keys, joyInput, null);
        inputManager.addRawInputListener(new RawInputListenerAdapter() {
            @Override
            public void onJoyButtonEvent(JoyButtonEvent evt) {
                received.add(evt.getJoyIndex() + ":" + evt.getButton().getLogicalId()
                        + (evt.isPressed() ? "+" : "-"));
            }

            @Override
            public void onJoyAxisEvent(JoyAxisEvent evt) {
                received.add(evt.getJoyIndex() + ":" + evt.getAxis().getLogicalId() + "=" + evt.getValue());
            }
        });
        // The first frame reports where all axes are.
        frame();
        frame();
        received.clear();
    }

    /** Does what a window does once per frame. */
    private void frame() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            SDL_Event event = SDL_Event.malloc(stack);
            while (SDL_PollEvent(event)) {
                joyInput.onSDLEvent(event);
            }
        }
        inputManager.update(0.01f);
    }

    private List<Integer> connectedIds() {
        List<Integer> ids = new ArrayList<>();
        for (Joystick joystick : inputManager.getJoysticks()) {
            ids.add(joystick.getJoyId());
        }
        return ids;
    }

    private int attachGamepad() {
        return attach(SDL_JOYSTICK_TYPE_GAMEPAD, SDL_GAMEPAD_AXIS_COUNT, SDL_GAMEPAD_BUTTON_COUNT, 0);
    }

    private int attach(int type, int numAxes, int numButtons, int numHats) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            SDL_VirtualJoystickDesc desc = SDL_VirtualJoystickDesc.calloc(stack)
                    .version(SDL_VirtualJoystickDesc.SIZEOF)
                    .type((short) type)
                    .naxes((short) numAxes)
                    .nbuttons((short) numButtons)
                    .nhats((short) numHats)
                    .name(stack.UTF8("Test device"));
            int device = SDL_AttachVirtualJoystick(desc);
            assertTrue(device != 0);
            attached.add(device);
            return device;
        }
    }

    private void detach(int device) {
        SDL_DetachVirtualJoystick(device);
        attached.remove((Integer) device);
    }

    private static long open(int device) {
        long joystick = SDL_OpenJoystick(device);
        assertTrue(joystick != 0L);
        return joystick;
    }
}
