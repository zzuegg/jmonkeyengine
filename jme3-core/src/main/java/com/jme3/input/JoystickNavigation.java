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

import com.jme3.input.event.InputEvent;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.NavigationEvent;
import com.jme3.input.event.NavigationEvent.Action;
import com.jme3.system.JmeSystem;
import com.jme3.system.Platform;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Derives {@link NavigationEvent}s from the events of joysticks.
 */
class JoystickNavigation {

    private static final long REPEAT_DELAY = 400_000_000L;
    private static final long REPEAT_INTERVAL = 100_000_000L;
    // Different limits, so that a stick near one of them doesn't flicker.
    private static final float PRESS_LIMIT = 0.5f;
    private static final float RELEASE_LIMIT = 0.35f;

    // The parts of a joystick that can hold an action besides its buttons.
    private static final int STICK = -1;
    private static final int POV = -2;

    private final List<InputEvent> queue;
    private boolean enabled;
    // The action that each button or stick holds.
    private final Map<Long, Action> sources = new HashMap<>();
    private final Map<Long, Stick> sticks = new HashMap<>();
    private final EnumMap<Action, Held> held = new EnumMap<>(Action.class);
    // The buttons and sticks that are used for a user interface until they are
    // let go, because somebody consumed what they caused.
    private final Set<Long> taken = new HashSet<>();
    private final Set<Long> releasedButtons = new HashSet<>();
    private final List<Press> pressesOfThisFrame = new ArrayList<>();

    private static class Stick {

        private float x;
        private float y;
        private float deadZone;
        // The axes, or -1 as long as they didn't move.
        private int xIndex = -1;
        private int yIndex = -1;
        // The events of this frame.
        private final List<InputEvent> events = new ArrayList<>();
    }

    private static class Press {

        private final NavigationEvent event;
        // Which button or stick caused it, or null if it is repeated.
        private final Long key;

        Press(NavigationEvent event, Long key) {
            this.event = event;
            this.key = key;
        }
    }

    private static class Held {

        private int numSources;
        private long nextRepeat;
        // Whether a listener consumed the press or a repeated one.
        private boolean taken;
    }

    /**
     * @param queue where to add the events
     */
    JoystickNavigation(List<InputEvent> queue) {
        this.queue = queue;
    }

    void onButton(JoyButtonEvent evt, long now) {
        long key = key(evt.getJoyIndex(), evt.getButtonIndex());
        if (evt.isPressed()) {
            releasedButtons.remove(key);
        } else {
            releasedButtons.add(key);
        }

        Action action = getAction(evt.getButton().getLogicalId());
        if (enabled && action != null) {
            setAction(key, evt.isPressed() ? action : null, now, evt);
        }
    }

    boolean isEnabled() {
        return enabled;
    }

    void setEnabled(boolean enabled, long now) {
        if (this.enabled != enabled) {
            this.enabled = enabled;
            // What is taken remains so, or the game would react to the button
            // that closed a menu.
            endActions(now);
        }
    }

    /**
     * Returns whether it needs to know the events of the joysticks.
     */
    boolean isActive() {
        return enabled || !taken.isEmpty();
    }

    private static Action getAction(String button) {
        if (button == null) {
            return null;
        }
        switch (button) {
            case JoystickButton.BUTTON_XBOX_A:
                return Action.ACCEPT;
            case JoystickButton.BUTTON_XBOX_B:
                return Action.CANCEL;
            case JoystickButton.BUTTON_XBOX_LB:
                return Action.PREVIOUS;
            case JoystickButton.BUTTON_XBOX_RB:
                return Action.NEXT;
            case JoystickButton.BUTTON_XBOX_DPAD_UP:
            case "KEYCODE_DPAD_UP": // Android
                return Action.UP;
            case JoystickButton.BUTTON_XBOX_DPAD_DOWN:
            case "KEYCODE_DPAD_DOWN":
                return Action.DOWN;
            case JoystickButton.BUTTON_XBOX_DPAD_LEFT:
            case "KEYCODE_DPAD_LEFT":
                return Action.LEFT;
            case JoystickButton.BUTTON_XBOX_DPAD_RIGHT:
            case "KEYCODE_DPAD_RIGHT":
                return Action.RIGHT;
            default:
                return null;
        }
    }

    void onAxis(JoyAxisEvent evt, float globalDeadZone) {
        int part = getPart(evt);
        if (part == 0) {
            return;
        }

        long key = key(evt.getJoyIndex(), part);
        Stick stick = sticks.computeIfAbsent(key, k -> new Stick());
        String axis = evt.getAxis().getLogicalId();
        boolean horizontal = JoystickAxis.X_AXIS.equals(axis) || JoystickAxis.POV_X.equals(axis);
        if (horizontal) {
            stick.x = evt.getValue();
            stick.xIndex = evt.getAxisIndex();
        } else {
            stick.y = isUpPositive(part) ? evt.getValue() : -evt.getValue();
            stick.yIndex = evt.getAxisIndex();
        }
        stick.deadZone = Math.max(globalDeadZone, evt.getAxis().getDeadZone());
        stick.events.add(evt);
    }

    private static boolean isUpPositive(int part) {
        // Android doesn't convert the direction of the D-pad, and games rely on it.
        return part == POV && JmeSystem.getPlatform().getOs() != Platform.Os.Android;
    }

    /**
     * Returns STICK, POV, or 0 if the axis isn't used for navigation.
     */
    private static int getPart(JoyAxisEvent evt) {
        String axis = evt.getAxis().getLogicalId();
        if (JoystickAxis.X_AXIS.equals(axis) || JoystickAxis.Y_AXIS.equals(axis)) {
            return STICK;
        } else if (JoystickAxis.POV_X.equals(axis) || JoystickAxis.POV_Y.equals(axis)) {
            return POV;
        }
        return 0;
    }

    private static Action getDirection(float x, float y, Action current) {
        // Between two directions the current one stays.
        boolean wasHorizontal = current == Action.LEFT || current == Action.RIGHT;
        float horizontal = Math.abs(x) * (wasHorizontal ? 1.2f : 1f);
        float vertical = Math.abs(y) * (current != null && !wasHorizontal ? 1.2f : 1f);
        Action direction;
        if (horizontal > vertical) {
            direction = x < 0 ? Action.LEFT : Action.RIGHT;
        } else {
            direction = y < 0 ? Action.DOWN : Action.UP;
        }

        float value = Math.max(Math.abs(x), Math.abs(y));
        return value > (direction == current ? RELEASE_LIMIT : PRESS_LIMIT) ? direction : null;
    }

    private void setAction(long key, Action action, long now, InputEvent... causes) {
        Action previous = action == null ? sources.remove(key) : sources.put(key, action);
        if (previous == action) {
            return;
        }

        if (previous != null) {
            release(previous, now, causes);
        }
        if (action != null) {
            Held state = held.get(action);
            if (state == null) {
                state = new Held();
                state.nextRepeat = now + REPEAT_DELAY;
                held.put(action, state);
                addPress(new NavigationEvent(action, true, causes), key, now, causes);
            }
            state.numSources++;
        }
    }

    private void release(Action action, long now, InputEvent... causes) {
        Held state = held.get(action);
        state.numSources--;
        if (state.numSources == 0) {
            held.remove(action);
            add(new NavigationEvent(action, false, causes), now, causes);
        }
    }

    private void addPress(NavigationEvent evt, Long key, long now, InputEvent... causes) {
        pressesOfThisFrame.add(new Press(evt, key));
        add(evt, now, causes);
    }

    /**
     * Queues an event before the ones that cause it, so that a listener can
     * use the first and consume all others.
     */
    private void add(NavigationEvent evt, long now, InputEvent... causes) {
        evt.setTime(now);
        int index = -1;
        if (causes.length > 0) {
            evt.setModifiers(causes[0].getModifiers());
            index = queue.indexOf(causes[0]);
        }
        queue.add(index < 0 ? queue.size() : index, evt);
    }

    /**
     * Has to be called when all events of a frame arrived.
     */
    void update(long now, int modifiers) {
        // Only now, because in between one axis is new and the other one old.
        for (Map.Entry<Long, Stick> entry : sticks.entrySet()) {
            Stick stick = entry.getValue();
            if (enabled && !stick.events.isEmpty()) {
                Action direction = getDirection(stick.x, stick.y, sources.get(entry.getKey()));
                setAction(entry.getKey(), direction, now, stick.events.toArray(new InputEvent[0]));
            }
            stick.events.clear();
        }

        for (Map.Entry<Action, Held> entry : held.entrySet()) {
            Action action = entry.getKey();
            Held state = entry.getValue();
            if (now >= state.nextRepeat && action != Action.ACCEPT && action != Action.CANCEL) {
                // Only one per frame, or slow frames would make the focus jump.
                state.nextRepeat = now + REPEAT_INTERVAL;
                NavigationEvent repeated = new NavigationEvent(action, true);
                addPress(repeated, null, now);
                repeated.setModifiers(modifiers);
            }
        }
    }

    /**
     * Finds out which buttons and sticks belong to a user interface now. Has to
     * be called after the listeners got the events of this frame, and before the
     * events are marked as processed.
     *
     * @param inputManager ends the mappings that they hold, for example if a
     * menu was opened while a stick is held
     */
    void checkConsumed(InputManager inputManager) {
        List<Long> newlyTaken = new ArrayList<>();
        for (Press press : pressesOfThisFrame) {
            if (press.event.isConsumed()) {
                Held state = held.get(press.event.getAction());
                if (state != null) {
                    state.taken = true;
                }
                if (press.key != null && taken.add(press.key)) {
                    // It may have been released already.
                    newlyTaken.add(press.key);
                }
            }
        }
        pressesOfThisFrame.clear();

        for (Map.Entry<Long, Action> entry : sources.entrySet()) {
            if (held.get(entry.getValue()).taken && taken.add(entry.getKey())) {
                newlyTaken.add(entry.getKey());
            }
        }

        // This calls listeners, which may change all of the above.
        for (long key : newlyTaken) {
            releaseMappings(key, inputManager);
        }
    }

    private void releaseMappings(long key, InputManager inputManager) {
        int joyId = (int) (key >> 32);
        Stick stick = sticks.get(key);
        if (stick == null) {
            inputManager.releaseJoyButton(joyId, (int) key);
        } else {
            if (stick.xIndex >= 0) {
                inputManager.releaseJoyAxis(joyId, stick.xIndex);
            }
            if (stick.yIndex >= 0) {
                inputManager.releaseJoyAxis(joyId, stick.yIndex);
            }
        }
    }

    /**
     * Returns true if the event belongs to a button or stick that is used for a
     * user interface. Then the event isn't meant for the game either, although
     * it doesn't cause a navigation event.
     */
    boolean isTaken(InputEvent evt) {
        if (taken.isEmpty()) {
            return false;
        } else if (evt instanceof JoyAxisEvent) {
            int part = getPart((JoyAxisEvent) evt);
            return part != 0 && taken.contains(key(((JoyAxisEvent) evt).getJoyIndex(), part));
        } else if (evt instanceof JoyButtonEvent) {
            JoyButtonEvent button = (JoyButtonEvent) evt;
            return taken.contains(key(button.getJoyIndex(), button.getButtonIndex()));
        }
        return false;
    }

    /**
     * Gives the buttons and sticks back that were let go. Has to be called at
     * the end of a frame.
     */
    void endFrame() {
        taken.removeIf(key -> {
            Stick stick = sticks.get(key);
            return stick == null ? releasedButtons.contains(key)
                    : Math.max(Math.abs(stick.x), Math.abs(stick.y)) <= stick.deadZone;
        });
        releasedButtons.clear();
    }

    /**
     * Forgets everything that is held.
     */
    void reset(long now) {
        endActions(now);
        sticks.clear();
        taken.clear();
        pressesOfThisFrame.clear();
    }

    private void endActions(long now) {
        for (Action action : held.keySet()) {
            add(new NavigationEvent(action, false), now);
        }
        sources.clear();
        held.clear();
    }

    void releaseJoystick(int joyId, long now) {
        sticks.keySet().removeIf(key -> key >> 32 == joyId);
        taken.removeIf(key -> key >> 32 == joyId);
        for (Iterator<Map.Entry<Long, Action>> it = sources.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Long, Action> entry = it.next();
            if (entry.getKey() >> 32 == joyId) {
                it.remove();
                release(entry.getValue(), now);
            }
        }
    }

    private static long key(int joyId, int part) {
        return (long) joyId << 32 | part & 0xffffffffL;
    }
}
