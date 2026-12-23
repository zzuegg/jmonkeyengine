package org.jmonkeyengine.games.shared.controls;

import com.jme3.input.Joystick;
import com.jme3.input.JoystickButton;
import com.jme3.input.JoystickConnectionListener;
import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Tells a game what its player does, with the keys and buttons of {@link Bindings}. Keyboard, mouse and all gamepads work
 * at the same time.
 *
 * <p>It always knows what is held, also while a menu is open, so that whoever holds the gas while a race loads drives off
 * at the start. For that it must hear about everything before the menus: add it with addRawInputListener and a priority
 * above UiState, and with addJoystickConnectionListener. Call {@link #settle} when a menu closes.
 *
 * @param <A> what the player can do
 */
public final class PlayerControls<A extends Enum<A>> extends RawInputListenerAdapter implements JoystickConnectionListener {

    /** A stick or trigger counts as a button from here on, and stops to do so a bit before. */
    private static final float PUSHED = 0.5f;
    private static final float LET_GO = 0.35f;
    /** Nobody moves a mouse by less on purpose. */
    private static final int MOUSE_MOVED = 3;
    /** The keyboard and mouse, next to the numbers of gamepads. */
    private static final int DESK = -1;

    private final Bindings<A> bindings;
    private final Set<A> pressed;
    /** What is down on each device. */
    private final Map<Integer, Set<Press>> down = new HashMap<>();
    /** What is still down from a menu, and does nothing until it is pressed again. */
    private final Map<Integer, Set<Press>> settled = new HashMap<>();
    /** Where the sticks and triggers of each gamepad are. */
    private final Map<Integer, Map<String, Float>> axes = new HashMap<>();
    private Joystick lastPad;
    private boolean isGamepad;

    public PlayerControls(Class<A> actions, Bindings<A> bindings) {
        this.bindings = Objects.requireNonNull(bindings);
        pressed = EnumSet.noneOf(actions);
    }

    public Bindings<A> bindings() {
        return bindings;
    }

    // ---------------------------------------------------------------- what the player does

    /** @return whether a key or button for this is down, or a stick or trigger is pushed */
    public boolean isHeld(A action) {
        return isHeld(action, true);
    }

    /** @return the same without sticks and triggers, for games that use {@link #axis} for those */
    public boolean isButtonHeld(A action) {
        return isHeld(action, false);
    }

    private boolean isHeld(A action, boolean withAxes) {
        for (int device = 0; device < 2; device++) {
            for (int place = 0; place < Bindings.PLACES; place++) {
                Press press = bindings.get(action, device == 1, place);
                if (press == null || press.device() == Press.Device.AXIS && !withAxes) {
                    continue;
                }
                for (Map.Entry<Integer, Set<Press>> each : down.entrySet()) {
                    if (each.getValue().contains(press) && !isSettled(each.getKey(), press)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** @return how far a stick or trigger for this is moved, from 0 to 1, on the gamepad where it is furthest */
    public float axis(A action) {
        float furthest = 0f;
        for (int place = 0; place < Bindings.PLACES; place++) {
            Press press = bindings.get(action, true, place);
            if (press == null || press.device() != Press.Device.AXIS) {
                continue;
            }
            for (Map<String, Float> pad : axes.values()) {
                float value = pad.getOrDefault(press.logicalId(), 0f);
                furthest = Math.max(furthest, press.isPositive() ? value : -value);
            }
        }
        return Math.min(1f, furthest);
    }

    /** @return whether this was pressed since the last time that somebody asked */
    public boolean take(A action) {
        return pressed.remove(action);
    }

    /**
     * Call this when a menu closes: what was pressed there is forgotten, and what is still down does nothing until it is
     * pressed again.
     *
     * @param going what goes on if it is held, such as walking or the gas
     */
    public void settle(Set<A> going) {
        pressed.clear();
        settled.clear();
        down.forEach((device, presses) -> {
            Set<Press> resting = new HashSet<>(presses);
            resting.removeIf(press -> {
                A action = bindings.find(press);
                return action != null && going.contains(action);
            });
            settled.put(device, resting);
        });
    }

    /** Lets go of everything, for example when the window has lost the keyboard. */
    public void clear() {
        pressed.clear();
        down.clear();
        settled.clear();
        axes.clear();
    }

    // ---------------------------------------------------------------- how to call it

    /** @return whether the player used a gamepad last */
    public boolean isGamepad() {
        return isGamepad;
    }

    /** Tells which one the player is likely to use, before anything is pressed. */
    public void setGamepad(boolean isGamepad) {
        this.isGamepad = isGamepad;
    }

    /** @return the name of a key or button, as it is on the player's own gamepad if possible */
    public String nameOf(Press press) {
        JoystickButton button = press.device() == Press.Device.BUTTON && lastPad != null
                ? lastPad.getButton(press.logicalId()) : null;
        return press.name(button == null ? null : button.getName());
    }

    /**
     * Returns what the player has to press for an action, for hints on the screen.
     *
     * @param otherwise what to say if the player has given it no key or button
     */
    public String nameOf(A action, String otherwise) {
        for (Press press : bindings.get(action, isGamepad)) {
            return nameOf(press);
        }
        return otherwise;
    }

    // ---------------------------------------------------------------- events

    /** @return where a stick or trigger of a gamepad is */
    float position(int pad, String axis) {
        return axes.getOrDefault(pad, Map.of()).getOrDefault(axis, 0f);
    }

    /** Lets the names on the screen follow the gamepad that was just used. */
    void use(Joystick pad) {
        lastPad = pad;
        isGamepad = true;
    }

    private boolean isSettled(int device, Press press) {
        return settled.getOrDefault(device, Set.of()).contains(press);
    }

    private void change(int device, Press press, boolean isDown) {
        if (!isDown) {
            down.getOrDefault(device, new HashSet<>()).remove(press);
            settled.getOrDefault(device, new HashSet<>()).remove(press);
        } else if (down.computeIfAbsent(device, key -> new HashSet<>()).add(press)) {
            A action = bindings.find(press);
            if (action != null) {
                pressed.add(action);
            }
        }
    }

    @Override
    public void onKeyEvent(KeyInputEvent event) {
        if (!event.isRepeating()) {
            isGamepad &= !event.isPressed();
            change(DESK, Press.key(event.getKeyCode()), event.isPressed());
        }
    }

    @Override
    public void onMouseButtonEvent(MouseButtonEvent event) {
        isGamepad &= !event.isPressed();
        change(DESK, Press.mouse(event.getButtonIndex()), event.isPressed());
    }

    @Override
    public void onMouseMotionEvent(MouseMotionEvent event) {
        isGamepad &= Math.abs(event.getDX()) + Math.abs(event.getDY()) <= MOUSE_MOVED;
    }

    @Override
    public void onJoyButtonEvent(JoyButtonEvent event) {
        Press press = Press.of(event.getButton());
        if (press == null) {
            return;
        }
        if (press.device() == Press.Device.AXIS) {
            move(event.getButton().getJoystick(), press.logicalId(), event.isPressed() ? 1f : 0f);
            return;
        }
        if (event.isPressed()) {
            use(event.getButton().getJoystick());
        }
        change(event.getJoyIndex(), press, event.isPressed());
    }

    @Override
    public void onJoyAxisEvent(JoyAxisEvent event) {
        if (!Press.isDouble(event.getAxis())) {
            move(event.getAxis().getJoystick(), event.getAxis().getLogicalId(), event.getValue());
        }
    }

    private void move(Joystick joystick, String axis, float value) {
        int pad = joystick.getJoyId();
        axes.computeIfAbsent(pad, key -> new HashMap<>()).put(axis, value);
        for (int side = -1; side <= 1; side += 2) {
            Press press = Press.axis(axis, side > 0);
            boolean wasDown = down.getOrDefault(pad, Set.of()).contains(press);
            boolean isDown = side * value > (wasDown ? LET_GO : PUSHED);
            if (isDown && !wasDown) {
                use(joystick);
            }
            change(pad, press, isDown);
        }
    }

    @Override
    public void onConnected(Joystick joystick) {
        // Tells about itself when something moves.
    }

    @Override
    public void onDisconnected(Joystick joystick) {
        // It does not tell that its buttons are free.
        down.remove(joystick.getJoyId());
        settled.remove(joystick.getJoyId());
        axes.remove(joystick.getJoyId());
        if (lastPad == joystick) {
            lastPad = null;
            isGamepad = false;
        }
    }
}
