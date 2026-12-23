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

import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.AnalogListener;
import com.jme3.input.controls.JoyAxisTrigger;
import com.jme3.input.controls.JoyButtonTrigger;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.input.controls.MouseAxisTrigger;
import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.jme3.input.event.InputEvent;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseMotionEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Queue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests how {@link InputManager} turns raw events into actions and analogs.
 */
public class InputManagerTest {

    private static final long MS = 1_000_000L;
    private static final float TOLERANCE = 1e-5f;

    private final ScriptedKeyInput keys = new ScriptedKeyInput();
    private final ScriptedJoyInput joy = new ScriptedJoyInput();
    private final List<String> actions = new ArrayList<>();
    private final Queue<MouseMotionEvent> wheelEvents = new ArrayDeque<>();
    private InputManager inputManager;
    private TestJoystick stick;
    private float analogSum;
    private final ActionListener recordAction =
            (name, pressed, tpf) -> actions.add(name + (pressed ? "+" : "-"));
    private final AnalogListener recordAnalog = (name, value, tpf) -> analogSum += value;

    @BeforeEach
    public void setUp() {
        MouseInput mouse = new DummyMouseInput() {
            @Override
            public void update() {
                while (!wheelEvents.isEmpty()) {
                    inputManager.onMouseMotionEvent(wheelEvents.remove());
                }
            }
        };
        mouse.initialize();
        keys.initialize();
        inputManager = new InputManager(mouse, keys, joy, null);
        stick = new TestJoystick(inputManager, joy, 0);
        // Leave the clock at a non-zero time, as in a running application.
        keys.now = 1000 * MS;
        inputManager.update(0.01f);
    }

    @Test
    public void axisAnalogIsNotCountedTwiceWhileTheStickMoves() {
        inputManager.addMapping("Move", new JoyAxisTrigger(0, 0, false));
        inputManager.addListener(recordAnalog, "Move");

        for (int i = 0; i < 10; i++) {
            axis(0.5f + i * 0.01f);
            frame(10);
        }

        // Sum of value * tpf over the ten frames.
        assertEquals(10 * 0.01f * 0.545f, analogSum, TOLERANCE);
    }

    @Test
    public void slowScrollingCausesActions() {
        inputManager.addMapping("Scroll", new MouseAxisTrigger(MouseInput.AXIS_WHEEL, false));
        inputManager.addListener(recordAction, "Scroll");
        inputManager.addListener(recordAnalog, "Scroll");

        for (int i = 0; i < 4; i++) {
            wheelEvents.add(new MouseMotionEvent(0, 0, 0, 0, 0, 3));
        }
        frame(10);

        assertEquals(Arrays.asList("Scroll+", "Scroll+"), actions);
        assertEquals(0.12f, analogSum, TOLERANCE);
    }

    @Test
    public void axisHeldStillKeepsReporting() {
        inputManager.addMapping("Move", new JoyAxisTrigger(0, 0, false));
        inputManager.addListener(recordAnalog, "Move");

        axis(1f);
        frame(10);
        frame(10);
        frame(10);

        assertEquals(0.03f, analogSum, TOLERANCE);
    }

    @Test
    public void axisTappedWithinOneFrameIsReportedOnce() {
        inputManager.addMapping("Move", new JoyAxisTrigger(0, 0, false));
        inputManager.addListener(recordAnalog, "Move");

        axis(1f);
        axis(0f);
        frame(10);
        frame(10);

        assertEquals(0.01f, analogSum, TOLERANCE);
    }

    @Test
    public void axisPressedExactlyAtTheDeadZoneIsReleased() {
        inputManager.setAxisDeadZone(0.5f);
        inputManager.addMapping("Move", new JoyAxisTrigger(0, 0, false));
        inputManager.addListener(recordAction, "Move");

        axis(0.5f);
        frame(10);
        axis(0f);
        frame(10);

        assertEquals(Arrays.asList("Move+", "Move-"), actions);
    }

    @Test
    public void axisIsReleasedAfterTheDeadZoneGrows() {
        inputManager.addMapping("Move", new JoyAxisTrigger(0, 0, false));
        inputManager.addListener(recordAction, "Move");

        axis(0.3f);
        frame(10);
        inputManager.setAxisDeadZone(0.5f);
        axis(0f);
        frame(10);

        assertEquals(Arrays.asList("Move+", "Move-"), actions);
    }

    @Test
    public void axisFlippedThroughCenterSwitchesDirection() {
        inputManager.addMapping("Right", new JoyAxisTrigger(0, 0, false));
        inputManager.addMapping("Left", new JoyAxisTrigger(0, 0, true));
        inputManager.addListener(recordAction, "Left", "Right");

        axis(1f);
        frame(10);
        axis(-1f);
        frame(10);
        axis(0f);
        frame(10);

        assertEquals(Arrays.asList("Right+", "Right-", "Left+", "Left-"), actions);
    }

    @Test
    public void heldKeyAddsUpToTheTimeItWasHeldAtAnyFrameRate() {
        inputManager.addMapping("Walk", new KeyTrigger(KeyInput.KEY_W));
        inputManager.addListener(recordAnalog, "Walk");

        for (int frameMs : new int[]{4, 10, 20, 40}) {
            analogSum = 0;
            // Pressed a quarter into one frame, released three quarters into a later one.
            keyAt(frameMs * MS / 4, true);
            frame(frameMs);
            frame(frameMs);
            keyAt(3 * frameMs * MS / 4, false);
            frame(frameMs);
            frame(frameMs);

            assertEquals(2.5f * frameMs / 1000f, analogSum, TOLERANCE, frameMs + " ms frames");
        }
    }

    @Test
    public void eventsWithoutTimeCountFromPollToPoll() {
        inputManager.addMapping("Fire", new JoyButtonTrigger(0, 0));
        inputManager.addListener(recordAnalog, "Fire");

        joy.queue.add(new JoyButtonEvent(stick.button, true));
        frame(10);
        frame(10);
        frame(10);
        joy.queue.add(new JoyButtonEvent(stick.button, false));
        frame(10);
        frame(10);

        assertEquals(0.03f, analogSum, TOLERANCE);
    }

    @Test
    public void consumedKeyReleaseStillReleasesTheMapping() {
        inputManager.addMapping("Walk", new KeyTrigger(KeyInput.KEY_W));
        inputManager.addListener(recordAction, "Walk");
        inputManager.addListener(recordAnalog, "Walk");
        keyAt(0, true);
        frame(10);

        ConsumeAll ui = new ConsumeAll();
        inputManager.addRawInputListener(ui);
        keyAt(0, false);
        frame(10);
        analogSum = 0;
        frame(10);

        assertEquals(Arrays.asList("Walk+", "Walk-"), actions);
        assertEquals(0f, analogSum, TOLERANCE);
    }

    @Test
    public void consumedKeyPressAndReleaseStayHidden() {
        inputManager.addMapping("Walk", new KeyTrigger(KeyInput.KEY_W));
        inputManager.addListener(recordAction, "Walk");
        inputManager.addRawInputListener(new ConsumeAll());

        keyAt(0, true);
        frame(10);
        keyAt(0, false);
        frame(10);

        assertEquals(Collections.emptyList(), actions);
    }

    @Test
    public void consumedAxisEventReturnsTheMappingToNeutral() {
        inputManager.addMapping("Move", new JoyAxisTrigger(0, 0, false));
        inputManager.addListener(recordAction, "Move");
        inputManager.addListener(recordAnalog, "Move");
        axis(1f);
        frame(10);

        inputManager.addRawInputListener(new ConsumeAll());
        axis(0.9f);
        frame(10);
        analogSum = 0;
        frame(10);

        assertEquals(Arrays.asList("Move+", "Move-"), actions);
        assertEquals(0f, analogSum, TOLERANCE);
    }

    @Test
    public void disconnectedJoystickReleasesWhatItHeld() {
        inputManager.addMapping("Move", new JoyAxisTrigger(0, 0, false));
        inputManager.addMapping("Fire", new JoyButtonTrigger(0, 0));
        inputManager.addMapping("Other", new JoyButtonTrigger(1, 0));
        inputManager.addListener(recordAction, "Move", "Fire", "Other");
        inputManager.addListener(recordAnalog, "Move", "Fire");
        TestJoystick other = new TestJoystick(inputManager, joy, 1);

        axis(1f);
        joy.queue.add(new JoyButtonEvent(stick.button, true));
        joy.queue.add(new JoyButtonEvent(other.button, true));
        frame(10);
        inputManager.fireJoystickDisconnectedEvent(stick);
        analogSum = 0;
        frame(10);

        Collections.sort(actions);
        assertEquals(Arrays.asList("Fire+", "Fire-", "Move+", "Move-", "Other+"), actions);
        assertEquals(0f, analogSum, TOLERANCE);
    }

    @Test
    public void listenersMayRemoveMappingsWhileBeingCalled() {
        KeyTrigger w = new KeyTrigger(KeyInput.KEY_W);
        String[] names = {"A", "B", "C", "D"};
        for (String name : names) {
            inputManager.addMapping(name, w);
        }
        inputManager.addListener(recordAction, names);
        // Invoked first, because the latest listener runs first.
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            for (String other : names) {
                if (inputManager.hasMapping(other)) {
                    inputManager.deleteMapping(other);
                }
            }
        }, "D");

        keyAt(0, true);
        frame(10);

        assertEquals(Collections.emptyList(), actions, "deleted mappings must stay silent");
    }

    @Test
    public void analogListenersMayRemoveMappingsWhileBeingCalled() {
        // Triggers in different buckets, so that iteration spans several of them.
        int[] codes = {KeyInput.KEY_1, KeyInput.KEY_W, KeyInput.KEY_F1, KeyInput.KEY_UP};
        for (int code : codes) {
            inputManager.addMapping("K" + code, new KeyTrigger(code));
            inputManager.addListener((AnalogListener) (name, value, tpf) -> {
                actions.add(name);
                inputManager.clearMappings();
            }, "K" + code);
            keyAt(0, true, code);
        }

        frame(10);
        frame(10);

        assertEquals(1, actions.size(), actions.toString());
    }

    @Test
    public void joystickListenersMayRemoveThemselves() {
        List<String> calls = new ArrayList<>();
        JoystickConnectionListener once = new JoystickConnectionListener() {
            @Override
            public void onConnected(Joystick joystick) {
                calls.add("once");
                inputManager.removeJoystickConnectionListener(this);
            }

            @Override
            public void onDisconnected(Joystick joystick) {
            }
        };
        inputManager.addJoystickConnectionListener(once);
        inputManager.addJoystickConnectionListener(new JoystickConnectionListener() {
            @Override
            public void onConnected(Joystick joystick) {
                calls.add("always");
            }

            @Override
            public void onDisconnected(Joystick joystick) {
            }
        });

        inputManager.fireJoystickConnectedEvent(stick);
        inputManager.fireJoystickConnectedEvent(stick);

        assertEquals(Arrays.asList("once", "always", "always"), calls);
        assertTrue(inputManager.getJoysticks() != null);
    }

    private void axis(float value) {
        joy.queue.add(new JoyAxisEvent(stick.axis, value, value));
    }

    /** Queues a key event the given time after the previous frame. */
    private void keyAt(long offset, boolean pressed) {
        keyAt(offset, pressed, KeyInput.KEY_W);
    }

    private void keyAt(long offset, boolean pressed, int code) {
        KeyInputEvent evt = new KeyInputEvent(code, 'w', pressed, false);
        evt.setTime(keys.now + offset);
        keys.queue.add(evt);
    }

    private void frame(int ms) {
        keys.now += ms * MS;
        inputManager.update(ms / 1000f);
    }

    private static class ConsumeAll extends RawInputListenerAdapter {

        @Override
        public void onKeyEvent(KeyInputEvent evt) {
            evt.setConsumed();
        }

        @Override
        public void onJoyAxisEvent(JoyAxisEvent evt) {
            evt.setConsumed();
        }
    }

    private static class ScriptedKeyInput extends DummyKeyInput {

        private final Queue<KeyInputEvent> queue = new ArrayDeque<>();
        private RawInputListener listener;
        private long now;

        @Override
        public void setInputListener(RawInputListener listener) {
            this.listener = listener;
        }

        @Override
        public void update() {
            while (!queue.isEmpty()) {
                listener.onKeyEvent(queue.remove());
            }
        }

        @Override
        public long getInputTimeNanos() {
            return now;
        }
    }

    private static class ScriptedJoyInput implements JoyInput {

        private final Queue<InputEvent> queue = new ArrayDeque<>();
        private RawInputListener listener;

        @Override
        public void setJoyRumble(int joyId, float amountHigh, float amountLow, float duration) {
        }

        @Override
        public Joystick[] loadJoysticks(InputManager inputManager) {
            return new Joystick[0];
        }

        @Override
        public void initialize() {
        }

        @Override
        public void update() {
            while (!queue.isEmpty()) {
                InputEvent evt = queue.remove();
                if (evt instanceof JoyAxisEvent) {
                    listener.onJoyAxisEvent((JoyAxisEvent) evt);
                } else {
                    listener.onJoyButtonEvent((JoyButtonEvent) evt);
                }
            }
        }

        @Override
        public void destroy() {
        }

        @Override
        public boolean isInitialized() {
            return true;
        }

        @Override
        public void setInputListener(RawInputListener listener) {
            this.listener = listener;
        }

        @Override
        public long getInputTimeNanos() {
            return 0;
        }
    }

    private static class TestJoystick extends AbstractJoystick {

        private final JoystickAxis axis;
        private final JoystickButton button;

        TestJoystick(InputManager inputManager, JoyInput joyInput, int joyId) {
            super(inputManager, joyInput, joyId, "Test " + joyId);
            axis = new DefaultJoystickAxis(inputManager, this, 0, "X", "x", true, false, 0f);
            button = new DefaultJoystickButton(inputManager, this, 0, "A", "a");
            addAxis(axis);
            addButton(button);
        }

        @Override
        public JoystickAxis getXAxis() {
            return axis;
        }

        @Override
        public JoystickAxis getYAxis() {
            return null;
        }

        @Override
        public JoystickAxis getPovXAxis() {
            return null;
        }

        @Override
        public JoystickAxis getPovYAxis() {
            return null;
        }

        @Override
        public int getXAxisIndex() {
            return 0;
        }

        @Override
        public int getYAxisIndex() {
            return 1;
        }
    }
}
