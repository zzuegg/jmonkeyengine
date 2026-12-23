package org.jmonkeyengine.games.jaime.input;

import com.jme3.input.JoystickAxis;
import com.jme3.input.JoystickButton;
import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import com.jme3.input.RawInputListener;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.input.event.TouchEvent;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Reads keyboard, mouse and gamepad at the same time and turns them into actions. The last device that was
 * used is remembered, so that the screen can show the right button names.
 */
public final class Controls implements RawInputListener {

    /** Everything a button can do. */
    public enum Action { UP, DOWN, LEFT, RIGHT, JUMP, ATTACK, CROUCH, INTERACT, ABILITY, NEXT_MASK, PREVIOUS_MASK, CENTER, ZOOM, PAUSE, CONFIRM, BACK }

    /** Smaller values of a stick are only noise. */
    public static final float DEAD_ZONE = .22f;
    /** Nobody moves a mouse by less on purpose. */
    public static final int MOUSE_MOVED = 3;
    private static final float MOUSE_SPEED = .0022f;
    private static final float STICK_SPEED = 2.9f;

    private final Map<String, Set<Action>> bindings = new HashMap<>();
    private final Map<Action, Set<String>> down = new EnumMap<>(Action.class);
    private final Set<Action> pressed = EnumSet.noneOf(Action.class);
    private float leftX;
    private float leftY;
    private float rightX;
    private float rightY;
    private float mouseX;
    private float mouseY;
    private float wheel;
    private boolean gamepad;
    private float sensitivity = 1;
    private boolean invertY;

    public Controls() {
        for (Action a : Action.values()) {
            down.put(a, new java.util.HashSet<>());
        }
        key(KeyInput.KEY_W, Action.UP);
        key(KeyInput.KEY_UP, Action.UP);
        key(KeyInput.KEY_S, Action.DOWN);
        key(KeyInput.KEY_DOWN, Action.DOWN);
        key(KeyInput.KEY_A, Action.LEFT);
        key(KeyInput.KEY_LEFT, Action.LEFT);
        key(KeyInput.KEY_D, Action.RIGHT);
        key(KeyInput.KEY_RIGHT, Action.RIGHT);
        key(KeyInput.KEY_SPACE, Action.JUMP, Action.CONFIRM);
        key(KeyInput.KEY_J, Action.ATTACK);
        key(KeyInput.KEY_LSHIFT, Action.CROUCH);
        key(KeyInput.KEY_K, Action.CROUCH);
        key(KeyInput.KEY_E, Action.INTERACT);
        key(KeyInput.KEY_F, Action.ABILITY);
        key(KeyInput.KEY_TAB, Action.NEXT_MASK);
        key(KeyInput.KEY_RETURN, Action.CONFIRM);
        key(KeyInput.KEY_Q, Action.CENTER);
        key(KeyInput.KEY_ESCAPE, Action.PAUSE, Action.BACK);
        bind("mouse " + MouseInput.BUTTON_LEFT, Action.ATTACK);
        bind("mouse " + MouseInput.BUTTON_RIGHT, Action.ABILITY);
        bind("pad " + JoystickButton.BUTTON_XBOX_A, Action.JUMP, Action.CONFIRM);
        bind("pad " + JoystickButton.BUTTON_XBOX_X, Action.ATTACK);
        bind("pad " + JoystickButton.BUTTON_XBOX_B, Action.INTERACT, Action.BACK);
        bind("pad " + JoystickButton.BUTTON_XBOX_Y, Action.ABILITY);
        bind("pad " + JoystickButton.BUTTON_XBOX_LT, Action.CROUCH);
        bind("pad " + JoystickButton.BUTTON_XBOX_RT, Action.CROUCH);
        bind("pad " + JoystickButton.BUTTON_XBOX_LB, Action.PREVIOUS_MASK);
        bind("pad " + JoystickButton.BUTTON_XBOX_RB, Action.NEXT_MASK);
        bind("pad " + JoystickButton.BUTTON_XBOX_R3, Action.CENTER);
        bind("pad " + JoystickButton.BUTTON_XBOX_L3, Action.ZOOM);
        bind("pad " + JoystickButton.BUTTON_XBOX_START, Action.PAUSE);
        bind("pad " + JoystickButton.BUTTON_XBOX_DPAD_UP, Action.UP);
        bind("pad " + JoystickButton.BUTTON_XBOX_DPAD_DOWN, Action.DOWN);
        bind("pad " + JoystickButton.BUTTON_XBOX_DPAD_LEFT, Action.LEFT);
        bind("pad " + JoystickButton.BUTTON_XBOX_DPAD_RIGHT, Action.RIGHT);
    }

    private void key(int code, Action... actions) {
        bind("key " + code, actions);
    }

    public void bind(String button, Action... actions) {
        bindings.put(button, EnumSet.of(actions[0], actions));
    }

    /** Writes the state for one simulation step. Presses are reported to one step only. */
    public void read(InputFrame out) {
        out.clear();
        float x = leftX + (held(Action.RIGHT) ? 1 : 0) - (held(Action.LEFT) ? 1 : 0);
        float y = leftY + (held(Action.UP) ? 1 : 0) - (held(Action.DOWN) ? 1 : 0);
        float len = (float) Math.sqrt(x * x + y * y);
        if (len > 1) {
            x /= len;
            y /= len;
        }
        out.moveX = x;
        out.moveY = y;
        out.jump = pressed.remove(Action.JUMP);
        out.attack = pressed.remove(Action.ATTACK);
        out.crouch = pressed.remove(Action.CROUCH);
        out.interact = pressed.remove(Action.INTERACT);
        out.ability = pressed.remove(Action.ABILITY);
        out.nextMask = (pressed.remove(Action.NEXT_MASK) ? 1 : 0) - (pressed.remove(Action.PREVIOUS_MASK) ? 1 : 0);
        out.jumpHeld = held(Action.JUMP);
        out.crouchHeld = held(Action.CROUCH);
        out.abilityHeld = held(Action.ABILITY);
    }

    public boolean held(Action action) {
        return !down.get(action).isEmpty();
    }

    /** True once for every press. */
    public boolean take(Action action) {
        return pressed.remove(action);
    }

    /** Forgets presses and mouse movement, for example those made in a menu. */
    public void flush() {
        pressed.clear();
        mouseX = mouseY = wheel = 0;
    }

    /** Lets go of everything. The menu takes events, so this may never hear that a button or stick came back. */
    public void reset() {
        flush();
        down.values().forEach(Set::clear);
        leftX = leftY = rightX = rightY = 0;
    }

    /** How far the camera should turn in this frame, in radians. */
    public float takeLookX(float tpf) {
        float v = -(mouseX * MOUSE_SPEED + curve(rightX) * STICK_SPEED * tpf) * sensitivity;
        mouseX = 0;
        return v;
    }

    public float takeLookY(float tpf) {
        float v = (-mouseY * MOUSE_SPEED - curve(rightY) * STICK_SPEED * .7f * tpf) * sensitivity * (invertY ? -1 : 1);
        mouseY = 0;
        return v;
    }

    public float takeZoom() {
        float v = -wheel / 120f;
        wheel = 0;
        return v;
    }

    private static float curve(float v) {
        return v * Math.abs(v);
    }

    /** Tells what the player holds, for events that a menu keeps for itself and for a gamepad that is plugged in. */
    public void setGamepad(boolean gamepad) {
        this.gamepad = gamepad;
    }

    public boolean isGamepad() {
        return gamepad;
    }

    public void setSensitivity(float sensitivity) {
        this.sensitivity = sensitivity;
    }

    public void setInvertY(boolean invertY) {
        this.invertY = invertY;
    }

    private void button(String name, boolean isDown) {
        for (Action a : bindings.getOrDefault(name, Set.of())) {
            if (isDown) {
                if (down.get(a).add(name)) {
                    pressed.add(a);
                }
            } else {
                down.get(a).remove(name);
            }
        }
    }

    @Override
    public void onJoyAxisEvent(JoyAxisEvent evt) {
        String axis = evt.getAxis().getLogicalId();
        float v = evt.getValue();
        float live = Math.abs(v) < DEAD_ZONE ? 0 : Math.signum(v) * (Math.abs(v) - DEAD_ZONE) / (1 - DEAD_ZONE);
        gamepad |= live != 0;
        switch (axis) {
            case JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_X -> leftX = live;
            case JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_Y -> leftY = -live;
            case JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_X -> rightX = live;
            case JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_Y -> rightY = -live;
            case JoystickAxis.AXIS_XBOX_LEFT_TRIGGER, JoystickAxis.AXIS_XBOX_RIGHT_TRIGGER -> {
                bindings.putIfAbsent("pad " + axis, EnumSet.of(Action.CROUCH));
                button("pad " + axis, v > .4f);
            }
            default -> {
            }
        }
    }

    @Override
    public void onJoyButtonEvent(JoyButtonEvent evt) {
        gamepad = true;
        button("pad " + evt.getButton().getLogicalId(), evt.isPressed());
    }

    @Override
    public void onMouseMotionEvent(MouseMotionEvent evt) {
        mouseX += evt.getDX();
        mouseY += evt.getDY();
        wheel += evt.getDeltaWheel();
        if (Math.abs(evt.getDX()) + Math.abs(evt.getDY()) > MOUSE_MOVED) {
            gamepad = false;
        }
    }

    @Override
    public void onMouseButtonEvent(MouseButtonEvent evt) {
        button("mouse " + evt.getButtonIndex(), evt.isPressed());
    }

    @Override
    public void onKeyEvent(KeyInputEvent evt) {
        if (!evt.isRepeating()) {
            gamepad = false;
            button("key " + evt.getKeyCode(), evt.isPressed());
        }
    }

    @Override
    public void onTouchEvent(TouchEvent evt) {
        // not used on desktop
    }

    @Override
    public void beginInput() {
        // events arrive one by one
    }

    @Override
    public void endInput() {
        // events arrive one by one
    }
}
