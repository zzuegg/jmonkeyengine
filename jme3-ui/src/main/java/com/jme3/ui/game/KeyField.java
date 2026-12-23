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
package com.jme3.ui.game;

import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.KeyNames;
import com.jme3.input.MouseInput;
import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.controls.JoyAxisTrigger;
import com.jme3.input.controls.JoyButtonTrigger;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.input.controls.MouseAxisTrigger;
import com.jme3.input.controls.MouseButtonTrigger;
import com.jme3.input.controls.Trigger;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.ui.Narrator;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.ValueElement;
import java.util.Objects;

/**
 * Lets the user choose a key, a mouse button, the wheel, or a button or stick of
 * a gamepad for something in the game. After a click it waits for what the user
 * presses. Escape keeps the old one, and the delete key clears it. Style sheets
 * call it "key-field", with the state "listening" while it waits.
 *
 * <pre>field.onChange(trigger -&gt; {
 *     inputManager.deleteMapping("Jump");
 *     inputManager.addMapping("Jump", trigger);
 *     inputManager.addListener(this, "Jump");
 * });</pre>
 */
public class KeyField extends ValueElement<Trigger> {

    /** Before the user interface, which would use the keys itself. */
    private static final int PRIORITY = 1000;
    private static final float PUSHED = 0.6f;

    private final InputManager manager;
    private final Label text = new Label("");
    private final Listener listener = new Listener();
    private boolean navigationBefore;
    private boolean listening;

    /** Takes the next input of any device. */
    private final class Listener extends RawInputListenerAdapter {
        @Override
        public void onKeyEvent(KeyInputEvent evt) {
            evt.setConsumed();
            if (!evt.isPressed() || evt.isRepeating()) {
                return;
            }
            switch (evt.getKeyCode()) {
                case KeyInput.KEY_ESCAPE:
                    stop();
                    break;
                case KeyInput.KEY_DELETE:
                case KeyInput.KEY_BACK:
                    take(null);
                    break;
                case KeyInput.KEY_UNKNOWN:
                    break;
                default:
                    take(new KeyTrigger(evt.getKeyCode()));
                    break;
            }
        }

        @Override
        public void onMouseButtonEvent(MouseButtonEvent evt) {
            evt.setConsumed();
            if (evt.isPressed()) {
                take(new MouseButtonTrigger(evt.getButtonIndex()));
            }
        }

        @Override
        public void onMouseMotionEvent(MouseMotionEvent evt) {
            if (evt.getScrollY() != 0) {
                evt.setConsumed();
                take(new MouseAxisTrigger(MouseInput.AXIS_WHEEL, evt.getScrollY() < 0));
            }
        }

        @Override
        public void onJoyButtonEvent(JoyButtonEvent evt) {
            evt.setConsumed();
            if (evt.isPressed()) {
                take(new JoyButtonTrigger(evt.getJoyIndex(), evt.getButtonIndex()));
            }
        }

        @Override
        public void onJoyAxisEvent(JoyAxisEvent evt) {
            evt.setConsumed();
            if (Math.abs(evt.getValue()) > PUSHED) {
                take(new JoyAxisTrigger(evt.getJoyIndex(), evt.getAxisIndex(), evt.getValue() < 0));
            }
        }
    }

    /**
     * Creates a field.
     *
     * @param manager the input of the application
     * @param trigger the first value, or null for none
     */
    public KeyField(InputManager manager, Trigger trigger) {
        super("key-field", trigger);
        this.manager = Objects.requireNonNull(manager);
        add(text);
        getInteraction().setFocusable(true);
        onClick(e -> {
            e.consume();
            listen();
        });
        onValueChanged();
    }

    /**
     * Returns a name of a key or button for the user, such as "Space" or "Left
     * mouse button".
     *
     * @param trigger the key or button, or null for none
     * @return the name
     */
    public static String nameOf(Trigger trigger) {
        if (trigger == null) {
            return "None";
        }
        if (trigger instanceof KeyTrigger) {
            String name = KeyNames.getName(((KeyTrigger) trigger).getKeyCode());
            return name == null ? "Key " + ((KeyTrigger) trigger).getKeyCode() : name;
        }
        if (trigger instanceof MouseButtonTrigger) {
            int button = ((MouseButtonTrigger) trigger).getMouseButton();
            return button == MouseInput.BUTTON_LEFT ? "Left mouse button"
                    : button == MouseInput.BUTTON_RIGHT ? "Right mouse button"
                    : button == MouseInput.BUTTON_MIDDLE ? "Middle mouse button" : "Mouse button " + (button + 1);
        }
        if (trigger instanceof MouseAxisTrigger && ((MouseAxisTrigger) trigger).getMouseAxis() == MouseInput.AXIS_WHEEL) {
            return ((MouseAxisTrigger) trigger).isNegative() ? "Wheel down" : "Wheel up";
        }
        if (trigger instanceof JoyButtonTrigger) {
            return "Gamepad button " + (((JoyButtonTrigger) trigger).getAxisId() + 1);
        }
        if (trigger instanceof JoyAxisTrigger) {
            JoyAxisTrigger axis = (JoyAxisTrigger) trigger;
            return "Gamepad axis " + (axis.getAxisId() + 1) + (axis.isNegative() ? " −" : " +");
        }
        return trigger.getName();
    }

    /**
     * Starts to wait for a key or button, as a click does.
     */
    public void listen() {
        if (!listening && getRoot() != null) {
            listening = true;
            setState("listening", true);
            // Otherwise the button of a gamepad would press this field again.
            navigationBefore = manager.isNavigationEventsEnabled();
            manager.setNavigationEventsEnabled(false);
            manager.addRawInputListener(listener, PRIORITY);
            onValueChanged();
        }
    }

    private void stop() {
        if (listening) {
            listening = false;
            setState("listening", false);
            manager.removeRawInputListener(listener);
            manager.setNavigationEventsEnabled(navigationBefore);
            onValueChanged();
        }
    }

    private void take(Trigger trigger) {
        stop();
        edit(trigger);
    }

    @Override
    protected Trigger accept(Trigger next) {
        // Triggers do not say when they are equal.
        Trigger old = getValue();
        return next != null && old != null && next.getClass() == old.getClass()
                && next.triggerHashCode() == old.triggerHashCode() ? old : next;
    }

    @Override
    protected String getSpokenValue(Narrator narrator) {
        return nameOf(getValue());
    }

    @Override
    protected void onValueChanged() {
        text.setText(listening ? "Press a key…" : isMixed() ? "—" : nameOf(getValue()));
        setState("empty", getValue() == null);
    }

    @Override
    protected void onDetached() {
        stop();
        super.onDetached();
    }
}
