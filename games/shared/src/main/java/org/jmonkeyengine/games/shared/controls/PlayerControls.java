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
    /** Below this a trigger or a stick is free, because few of them rest exactly at zero. */
    private static final float TRIGGER_REST = 0.05f;
    private static final float STICK_REST = 0.15f;
    /** How far an axis of an unknown gamepad has to move before it counts. */
    private static final float AWAKE = 0.3f;
    /** Nobody moves a mouse by less on purpose. */
    private static final int MOUSE_MOVED = 3;
    /** The keyboard and mouse, next to the numbers of gamepads. */
    public static final int DESK = -1;

    private final Bindings<A> bindings;
    private final Set<A> pressed;
    /** What is down on each device. */
    private final Map<Integer, Set<Press>> down = new HashMap<>();
    /** What is still down from a menu, and does nothing until it is pressed again. */
    private final Map<Integer, Set<Press>> settled = new HashMap<>();
    /** Where the sticks and triggers of each gamepad are. */
    private final Map<Integer, Map<String, Float>> axes = new HashMap<>();
    /**
     * Where the axes of gamepads that the engine does not know rest, until they move. Some triggers and pedals rest at one
     * end, which must not count as pushed.
     */
    private final Map<Integer, Map<String, Float>> asleep = new HashMap<>();
    /** The only device that counts, or null for all. */
    private Integer own;
    private Joystick lastPad;
    private boolean isGamepad;

    public PlayerControls(Class<A> actions, Bindings<A> bindings) {
        this.bindings = Objects.requireNonNull(bindings);
        pressed = EnumSet.noneOf(actions);
    }

    /**
     * Listens to one device alone, for several players on one computer.
     *
     * @param device {@link #DESK} for keyboard and mouse, or the number of a gamepad
     */
    public void hearOnly(int device) {
        clear();
        asleep.clear();
        own = device;
        lastPad = null;
        isGamepad = device != DESK;
    }

    private boolean isDeaf(int device) {
        return own != null && own != device;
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

    /**
     * Returns how much of something the player wants, such as gas: all of it with a key or button, or as far as a stick or
     * trigger is moved.
     *
     * @return from 0 to 1
     */
    public float value(A action) {
        if (isButtonHeld(action)) {
            return 1f;
        }
        float most = 0f;
        for (int place = 0; place < Bindings.PLACES; place++) {
            Press press = bindings.get(action, true, place);
            float rest = press != null && press.isTrigger() ? TRIGGER_REST : STICK_REST;
            most = Math.max(most, (axis(press) - rest) / (1f - rest));
        }
        return most;
    }

    /**
     * Returns how far a stick or trigger for this is moved, on the gamepad where it is furthest, for games that treat the
     * middle themselves. Unlike the others it does not know about {@link #settle}.
     *
     * @return from 0 to 1, and 0 for keys and buttons
     */
    public float axis(A action) {
        float furthest = 0f;
        for (int place = 0; place < Bindings.PLACES; place++) {
            furthest = Math.max(furthest, axis(bindings.get(action, true, place)));
        }
        return furthest;
    }

    private float axis(Press press) {
        float furthest = 0f;
        if (press != null && press.device() == Press.Device.AXIS) {
            for (Map<String, Float> pad : axes.values()) {
                float value = pad.getOrDefault(press.logicalId(), 0f);
                furthest = Math.max(furthest, press.isPositive() ? value : -value);
            }
        }
        return Math.min(1f, furthest);
    }

    /**
     * Tells about a press once. It waits until somebody asks, so call {@link #settle} after a scene in which nobody does.
     *
     * @return whether this was pressed since the last time, even if it is free again
     */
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

    /** Shows the names of a gamepad from the start if one is connected that the engine knows. */
    public void expect(Joystick... connected) {
        for (Joystick joystick : connected) {
            if (Press.isKnown(joystick)) {
                use(joystick);
                return;
            }
        }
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
        Float rest = asleep.getOrDefault(pad, Map.of()).get(axis);
        return rest != null && !rest.isNaN() ? rest : axes.getOrDefault(pad, Map.of()).getOrDefault(axis, 0f);
    }

    /** @return whether an axis has only told where it rests */
    private boolean isAsleep(Joystick joystick, String axis, float value) {
        if (Press.isKnown(joystick)) {
            return false;
        }
        Map<String, Float> rests = asleep.computeIfAbsent(joystick.getJoyId(), key -> new HashMap<>());
        float rest = rests.computeIfAbsent(axis, key -> value);
        if (Math.abs(value - rest) > AWAKE) {
            // Never again, and this compares as false with everything.
            rests.put(axis, Float.NaN);
            return false;
        }
        return !Float.isNaN(rest);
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
        if (!event.isRepeating() && !isDeaf(DESK)) {
            isGamepad &= !event.isPressed();
            change(DESK, Press.key(event.getKeyCode()), event.isPressed());
        }
    }

    @Override
    public void onMouseButtonEvent(MouseButtonEvent event) {
        if (isDeaf(DESK)) {
            return;
        }
        isGamepad &= !event.isPressed();
        change(DESK, Press.mouse(event.getButtonIndex()), event.isPressed());
    }

    @Override
    public void onMouseMotionEvent(MouseMotionEvent event) {
        isGamepad &= isDeaf(DESK) || Math.abs(event.getDX()) + Math.abs(event.getDY()) <= MOUSE_MOVED;
    }

    @Override
    public void onJoyButtonEvent(JoyButtonEvent event) {
        Press press = Press.of(event.getButton());
        if (press == null || isDeaf(event.getJoyIndex())) {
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
        if (isDeaf(joystick.getJoyId()) || isAsleep(joystick, axis, value)) {
            return;
        }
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
        asleep.remove(joystick.getJoyId());
        if (lastPad == joystick) {
            lastPad = null;
            isGamepad = own != null;
        }
    }
}
