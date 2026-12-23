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
package com.jme3.input;

import com.jme3.cursors.plugins.JmeCursor;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.JoyAxisTrigger;
import com.jme3.input.controls.JoyButtonTrigger;
import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.NavigationEvent;
import com.jme3.input.event.TextInputEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Queue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests the events that {@link InputManager} derives for user interfaces.
 */
public class InputEventsTest {

    private static final long MS = 1_000_000L;

    private final Queue<Runnable> keyQueue = new ArrayDeque<>();
    private final Queue<Runnable> mouseQueue = new ArrayDeque<>();
    private final List<String> received = new ArrayList<>();
    private final MouseInput mouse = mock(MouseInput.class);
    private long now = 1000 * MS;
    private InputManager inputManager;

    @BeforeEach
    public void setUp() {
        inputManager = new InputManager(new DummyMouseInput() {
            @Override
            public void update() {
                run(mouseQueue);
            }

            @Override
            public void setNativeCursor(JmeCursor cursor) {
                mouse.setNativeCursor(cursor);
            }

            @Override
            public boolean setCursorShape(CursorShape shape) {
                return mouse.setCursorShape(shape);
            }
        }, new DummyKeyInput() {
            @Override
            public void update() {
                run(keyQueue);
            }

            @Override
            public long getInputTimeNanos() {
                return now;
            }
        }, null, null);
        inputManager.update(0.01f);
    }

    private static void run(Queue<Runnable> queue) {
        while (!queue.isEmpty()) {
            queue.remove().run();
        }
    }

    // --- Modifiers ---

    @Test
    public void eventsKnowTheModifiersOfTheirTime() {
        inputManager.addRawInputListener(new RawInputListenerAdapter() {
            @Override
            public void onMouseButtonEvent(MouseButtonEvent evt) {
                received.add((evt.isPressed() ? "+" : "-") + evt.getModifiers());
            }
        });

        // Shift is held from 2 to 6 ms within a single frame.
        key(KeyInput.KEY_LSHIFT, '\0', true, 2);
        key(KeyInput.KEY_LSHIFT, '\0', false, 6);
        click(1, true);
        click(3, false);
        click(5, true);
        click(7, false);
        frame(10);

        assertEquals(Arrays.asList("+0", "-1", "+1", "-0"), received);
    }

    @Test
    public void eitherSideOfAModifierCounts() {
        List<Integer> modifiers = new ArrayList<>();
        inputManager.addRawInputListener(new RawInputListenerAdapter() {
            @Override
            public void onKeyEvent(KeyInputEvent evt) {
                modifiers.add(evt.getModifiers());
            }
        });

        key(KeyInput.KEY_LCONTROL, '\0', true, 1);
        key(KeyInput.KEY_RCONTROL, '\0', true, 2);
        key(KeyInput.KEY_LMENU, '\0', true, 3);
        frame(10);
        key(KeyInput.KEY_LCONTROL, '\0', false, 1);
        key(KeyInput.KEY_RCONTROL, '\0', false, 2);
        frame(10);

        int both = KeyModifiers.CTRL | KeyModifiers.ALT;
        assertEquals(Arrays.asList(KeyModifiers.CTRL, KeyModifiers.CTRL, both, both, KeyModifiers.ALT), modifiers);
    }

    @Test
    public void modifiersAreForgottenOnlyByAReset() {
        inputManager.addRawInputListener(new RawInputListenerAdapter() {
            @Override
            public void onMouseButtonEvent(MouseButtonEvent evt) {
                received.add("" + evt.getModifiers());
            }
        });
        key(KeyInput.KEY_LMENU, '\0', true, 1);
        frame(10);

        inputManager.clearMappings();
        click(1, true);
        frame(10);
        inputManager.reset();
        click(1, false);
        frame(10);

        assertEquals(Arrays.asList("" + KeyModifiers.ALT, "0"), received);
    }

    // --- Priorities ---

    @Test
    public void listenersAreCalledByPriority() {
        inputManager.addRawInputListener(recordKeys("game", false));
        inputManager.addRawInputListener(recordKeys("ui", true), 10);
        inputManager.addRawInputListener(recordKeys("debug", false), 20);
        inputManager.addRawInputListener(recordKeys("debug2", false), 20);

        key(KeyInput.KEY_W, 'w', true, 1);
        frame(10);

        assertEquals(Arrays.asList("debug", "debug2", "ui"), received);
    }

    @Test
    public void listenersCanBeRemovedWithAnyPriority() {
        RawInputListener listener = recordKeys("ui", false);
        inputManager.addRawInputListener(listener, 10);
        inputManager.removeRawInputListener(listener);

        key(KeyInput.KEY_W, 'w', true, 1);
        frame(10);

        assertEquals(Collections.emptyList(), received);
    }

    private RawInputListener recordKeys(String name, boolean consume) {
        return new RawInputListenerAdapter() {
            @Override
            public void onKeyEvent(KeyInputEvent evt) {
                received.add(name);
                if (consume) {
                    evt.setConsumed();
                }
            }
        };
    }

    // --- Text ---

    @Test
    public void textComesFromTheKeysIfThereIsNoOtherWay() {
        inputManager.addRawInputListener(new RawInputListenerAdapter() {
            @Override
            public void onTextInput(TextInputEvent evt) {
                received.add(evt.getText());
            }
        });

        type(KeyInput.KEY_X, 'x');
        inputManager.startTextInput();
        type(KeyInput.KEY_A, 'a');
        type(KeyInput.KEY_RETURN, '\r');
        type(KeyInput.KEY_F1, '\0');
        type(KeyInput.KEY_F2, (char) 0xFFFF);
        key(KeyInput.KEY_LCONTROL, '\0', true, 1);
        type(KeyInput.KEY_C, 'c');
        key(KeyInput.KEY_LCONTROL, '\0', false, 1);
        key(KeyInput.KEY_LMENU, '\0', true, 1);
        type(KeyInput.KEY_F, 'f');
        key(KeyInput.KEY_LMENU, '\0', false, 1);
        // AltGr
        key(KeyInput.KEY_RMENU, '\0', true, 1);
        type(KeyInput.KEY_Q, '@');
        inputManager.stopTextInput();
        type(KeyInput.KEY_Y, 'y');

        assertEquals(Arrays.asList("a", "@"), received);
    }

    @Test
    public void clipboardWorksWithinTheApplicationIfThereIsNoOther() {
        assertEquals("", inputManager.getClipboardText());
        inputManager.setClipboardText("copied");
        assertEquals("copied", inputManager.getClipboardText());
        inputManager.setClipboardText(null);
        assertEquals("", inputManager.getClipboardText());
    }

    // --- Cursor ---

    @Test
    public void defaultShapeReturnsToTheCursorOfTheApplication() {
        JmeCursor first = new JmeCursor();
        JmeCursor second = new JmeCursor();
        when(mouse.setCursorShape(CursorShape.TEXT)).thenReturn(true);
        clearInvocations(mouse);
        inputManager.setMouseCursor(first);
        inputManager.setCursorShape(CursorShape.TEXT);
        inputManager.setCursorShape(CursorShape.TEXT);
        inputManager.setMouseCursor(second);
        inputManager.setCursorShape(CursorShape.DEFAULT);

        InOrder order = inOrder(mouse);
        order.verify(mouse).setNativeCursor(first);
        order.verify(mouse).setCursorShape(CursorShape.TEXT);
        order.verify(mouse).setNativeCursor(second);
        order.verifyNoMoreInteractions();
    }

    @Test
    public void unsupportedShapeKeepsTheCursorOfTheApplication() {
        JmeCursor cursor = new JmeCursor();
        inputManager.setCursorShape(CursorShape.TEXT);
        inputManager.setMouseCursor(cursor);

        verify(mouse).setNativeCursor(cursor);
    }

    // --- Navigation ---

    @Test
    public void navigationIsOffByDefault() {
        recordNavigation(false);
        button(JoystickButton.BUTTON_XBOX_A, true);
        frame(10);

        assertEquals(Collections.emptyList(), received);
    }

    @Test
    public void gamepadButtonsNavigate() {
        inputManager.setNavigationEventsEnabled(true);
        recordNavigation(false);
        for (String id : new String[]{JoystickButton.BUTTON_XBOX_A, JoystickButton.BUTTON_XBOX_B,
            JoystickButton.BUTTON_XBOX_LB, JoystickButton.BUTTON_XBOX_RB, JoystickButton.BUTTON_XBOX_DPAD_LEFT}) {
            button(id, true);
            frame(10);
        }
        button(JoystickButton.BUTTON_XBOX_A, false);
        frame(10);

        assertEquals(Arrays.asList("ACCEPT+", "CANCEL+", "PREVIOUS+", "NEXT+", "LEFT+", "ACCEPT-"), received);
    }

    @Test
    public void heldDirectionsRepeat() {
        inputManager.setNavigationEventsEnabled(true);
        recordNavigation(false);
        button(JoystickButton.BUTTON_XBOX_A, true);
        button(JoystickButton.BUTTON_XBOX_DPAD_DOWN, true);
        frame(10);
        received.clear();

        frame(350);
        assertEquals(Collections.emptyList(), received);
        frame(100);
        frame(100);
        button(JoystickButton.BUTTON_XBOX_DPAD_DOWN, false);
        frame(100);
        frame(100);

        assertEquals(Arrays.asList("DOWN*", "DOWN*", "DOWN-"), received);
    }

    @Test
    public void stickMovesOnlyInItsMainDirection() {
        inputManager.setNavigationEventsEnabled(true);
        recordNavigation(false);

        axis(JoystickAxis.Y_AXIS, -0.4f);
        frame(1);
        axis(JoystickAxis.Y_AXIS, -0.9f);
        axis(JoystickAxis.X_AXIS, 0.6f);
        frame(1);
        axis(JoystickAxis.Y_AXIS, -0.4f); // Not far enough back to end it on its own.
        axis(JoystickAxis.X_AXIS, 0.3f);
        frame(1);
        axis(JoystickAxis.X_AXIS, 1f);
        frame(1);
        axis(JoystickAxis.X_AXIS, 0f);
        axis(JoystickAxis.Y_AXIS, 0f);
        frame(1);

        assertEquals(Arrays.asList("UP+", "UP-", "RIGHT+", "RIGHT-"), received);
    }

    @Test
    public void directionHeldTwiceIsReportedOnce() {
        inputManager.setNavigationEventsEnabled(true);
        recordNavigation(false);

        // The D-pad is reported as buttons and as axes.
        button(JoystickButton.BUTTON_XBOX_DPAD_UP, true);
        axis(JoystickAxis.POV_Y, 1f);
        frame(1);
        button(JoystickButton.BUTTON_XBOX_DPAD_UP, false);
        frame(1);
        axis(JoystickAxis.POV_Y, 0f);
        frame(1);

        assertEquals(Arrays.asList("UP+", "UP-"), received);
    }

    @Test
    public void consumedNavigationDoesNotReachTheGame() {
        inputManager.setNavigationEventsEnabled(true);
        recordNavigation(true);
        List<String> actions = new ArrayList<>();
        inputManager.addMapping("Jump", new JoyButtonTrigger(0, 2));
        inputManager.addMapping("Back", new JoyAxisTrigger(0, 1, false));
        inputManager.addMapping("Pad", new JoyAxisTrigger(0, 4, false));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            actions.add(name + (pressed ? "+" : "-"));
        }, "Jump", "Back", "Pad");

        button(JoystickButton.BUTTON_XBOX_A, true);
        axis(JoystickAxis.Y_AXIS, 0.8f);
        frame(10);
        // The stick is never still, but that causes no other navigation event.
        axis(JoystickAxis.Y_AXIS, 0.85f);
        frame(10);
        axis(JoystickAxis.Y_AXIS, 0f);
        frame(10);
        axis(JoystickAxis.Y_AXIS, 0.8f);
        frame(10);
        // It returns over several frames.
        axis(JoystickAxis.Y_AXIS, 0.3f);
        frame(10);
        axis(JoystickAxis.Y_AXIS, 0.2f);
        frame(10);
        axis(JoystickAxis.Y_AXIS, 0f);
        frame(10);
        button(JoystickButton.BUTTON_XBOX_DPAD_UP, true);
        axis(JoystickAxis.POV_Y, 1f);
        frame(10);
        button(JoystickButton.BUTTON_XBOX_DPAD_UP, false);
        axis(JoystickAxis.POV_Y, 0f);
        frame(10);
        button(JoystickButton.BUTTON_XBOX_A, false);
        frame(10);
        // Within a single frame.
        button(JoystickButton.BUTTON_XBOX_A, true);
        button(JoystickButton.BUTTON_XBOX_A, false);
        frame(10);

        assertEquals(Collections.emptyList(), actions);

        // Then it belongs to the game again.
        inputManager.clearRawInputListeners();
        axis(JoystickAxis.Y_AXIS, 0.2f);
        frame(10);
        assertEquals(Arrays.asList("Back+"), actions);
    }

    @Test
    public void consumingListenerGetsEveryDirection() {
        inputManager.setNavigationEventsEnabled(true);
        recordNavigation(true);

        axis(JoystickAxis.Y_AXIS, -1f);
        frame(10);
        axis(JoystickAxis.Y_AXIS, 0f);
        axis(JoystickAxis.X_AXIS, 1f);
        frame(10);

        assertEquals(Arrays.asList("UP+", "UP-", "RIGHT+"), received);
    }

    @Test
    public void menuTakesOverAHeldStick() {
        inputManager.setNavigationEventsEnabled(true);
        List<String> actions = new ArrayList<>();
        inputManager.addMapping("Back", new JoyAxisTrigger(0, 1, false));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> actions.add(name + (pressed ? "+" : "-")),
                "Back");

        axis(JoystickAxis.Y_AXIS, 1f);
        frame(10);
        recordNavigation(true);
        frame(500);
        axis(JoystickAxis.Y_AXIS, 0.9f);
        frame(10);

        assertEquals(Arrays.asList("DOWN*"), received);
        assertEquals(Arrays.asList("Back+", "Back-"), actions);
    }

    @Test
    public void buttonThatClosesAMenuStaysHiddenFromTheGame() {
        inputManager.setNavigationEventsEnabled(true);
        List<String> actions = new ArrayList<>();
        inputManager.addMapping("Shoot", new JoyButtonTrigger(0, 1));
        inputManager.addMapping("Back", new JoyAxisTrigger(0, 1, false));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> actions.add(name + (pressed ? "+" : "-")),
                "Shoot", "Back");
        inputManager.addRawInputListener(new RawInputListenerAdapter() {
            @Override
            public void onNavigation(NavigationEvent evt) {
                evt.setConsumed();
                if (evt.getAction() == NavigationEvent.Action.CANCEL) {
                    inputManager.setNavigationEventsEnabled(false);
                }
            }
        });

        axis(JoystickAxis.Y_AXIS, 1f);
        frame(10);
        button(JoystickButton.BUTTON_XBOX_B, true);
        frame(10);
        axis(JoystickAxis.Y_AXIS, 0.9f);
        frame(10);
        axis(JoystickAxis.Y_AXIS, 0f);
        button(JoystickButton.BUTTON_XBOX_B, false);
        frame(10);
        assertEquals(Collections.emptyList(), actions);

        axis(JoystickAxis.Y_AXIS, 1f);
        button(JoystickButton.BUTTON_XBOX_B, true);
        frame(10);
        assertEquals(Arrays.asList("Back+", "Shoot+"), actions);
    }

    @Test
    public void mappingsMayEndTheNavigationWhenAMenuTakesOver() {
        inputManager.setNavigationEventsEnabled(true);
        inputManager.addMapping("Back", new JoyAxisTrigger(0, 1, false));
        inputManager.addMapping("Up", new JoyButtonTrigger(0, 12));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            if (!pressed) {
                inputManager.reset();
            }
        }, "Back", "Up");
        axis(JoystickAxis.Y_AXIS, 1f);
        button(JoystickButton.BUTTON_XBOX_DPAD_UP, true);
        frame(10);
        recordNavigation(true);

        frame(500);
        frame(10);

        assertEquals(Arrays.asList("UP*", "DOWN*", "UP-", "DOWN-"), received);
    }

    @Test
    public void listenerCanConsumeTheJoystickEventsToo() {
        inputManager.setNavigationEventsEnabled(true);
        inputManager.addRawInputListener(new RawInputListenerAdapter() {
            @Override
            public void onJoyButtonEvent(JoyButtonEvent evt) {
                evt.setConsumed();
            }

            @Override
            public void onNavigation(NavigationEvent evt) {
                received.add(evt.getAction() + " " + evt.getModifiers());
            }
        });

        key(KeyInput.KEY_LSHIFT, '\0', true, 1);
        frame(10);
        button(JoystickButton.BUTTON_XBOX_DPAD_UP, true);
        frame(10);
        frame(500);

        assertEquals(Arrays.asList("UP 1", "UP 1"), received);
    }

    @Test
    public void resetEndsTheNavigation() {
        inputManager.setNavigationEventsEnabled(true);
        recordNavigation(false);
        button(JoystickButton.BUTTON_XBOX_A, true);
        frame(10);

        inputManager.reset();
        frame(10);
        button(JoystickButton.BUTTON_XBOX_A, false);
        frame(10);

        assertEquals(Arrays.asList("ACCEPT+", "ACCEPT-"), received);
    }

    @Test
    public void navigationNobodyConsumesReachesTheGame() {
        inputManager.setNavigationEventsEnabled(true);
        recordNavigation(false);
        List<String> actions = new ArrayList<>();
        inputManager.addMapping("Jump", new JoyButtonTrigger(0, 2));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> actions.add(name + pressed), "Jump");

        button(JoystickButton.BUTTON_XBOX_A, true);
        frame(10);
        button(JoystickButton.BUTTON_XBOX_A, false);
        frame(10);

        assertEquals(Arrays.asList("Jumptrue", "Jumpfalse"), actions);
    }

    @Test
    public void disconnectedGamepadEndsTheNavigation() {
        inputManager.setNavigationEventsEnabled(true);
        recordNavigation(false);
        button(JoystickButton.BUTTON_XBOX_DPAD_UP, true);
        frame(10);

        inputManager.fireJoystickDisconnectedEvent(joystick);
        frame(10);
        frame(1000);

        assertEquals(Arrays.asList("UP+", "UP-"), received);
    }

    private void recordNavigation(boolean consume) {
        inputManager.addRawInputListener(new RawInputListenerAdapter() {
            @Override
            public void onNavigation(NavigationEvent evt) {
                received.add(evt.getAction() + (evt.isRepeating() ? "*" : evt.isPressed() ? "+" : "-"));
                if (consume) {
                    evt.setConsumed();
                }
            }
        });
    }

    // --- Input ---

    private final Joystick joystick = mock(Joystick.class);

    private void button(String id, boolean pressed) {
        JoystickButton button = new DefaultJoystickButton(inputManager, joystick, Integer.parseInt(id), id, id);
        keyQueue.add(() -> inputManager.onJoyButtonEvent(new JoyButtonEvent(button, pressed)));
    }

    private void axis(String id, float value) {
        int index = Arrays.asList(JoystickAxis.X_AXIS, JoystickAxis.Y_AXIS, "", JoystickAxis.POV_X,
                JoystickAxis.POV_Y).indexOf(id);
        when(joystick.getJoyId()).thenReturn(0);
        JoystickAxis axis = new DefaultJoystickAxis(inputManager, joystick, index, id, id, true, false, 0f);
        keyQueue.add(() -> inputManager.onJoyAxisEvent(new JoyAxisEvent(axis, value)));
    }

    /** Queues a key event at the given time in the next frame, in milliseconds. */
    private void key(int code, char character, boolean pressed, int time) {
        KeyInputEvent evt = new KeyInputEvent(code, character, pressed, false);
        evt.setTime(now + time * MS);
        keyQueue.add(() -> inputManager.onKeyEvent(evt));
    }

    private void type(int code, char character) {
        key(code, character, true, 1);
        key(code, character, false, 2);
        frame(10);
    }

    private void click(int time, boolean pressed) {
        MouseButtonEvent evt = new MouseButtonEvent(0, pressed, 0, 0);
        evt.setTime(now + time * MS);
        mouseQueue.add(() -> inputManager.onMouseButtonEvent(evt));
    }

    private void frame(int ms) {
        now += ms * MS;
        inputManager.update(ms / 1000f);
    }
}
