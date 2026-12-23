package monkeykart.app;

import com.jme3.input.Joystick;
import com.jme3.input.JoystickConnectionListener;
import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Knows which keys and buttons are held now, and where the sticks and triggers are, so that whoever holds the gas while a race loads drives off at the
 * start. It must hear about them before the menus take them.
 */
public class HeldControls extends RawInputListenerAdapter implements JoystickConnectionListener {

    private final Set<Integer> keys = new HashSet<>();
    private final Set<String> buttons = new HashSet<>();
    /** For each stick or trigger its position on each gamepad. */
    private final Map<String, Map<Integer, Float>> axes = new HashMap<>();

    @Override
    public void onKeyEvent(KeyInputEvent event) {
        if (event.isReleased()) {
            keys.remove(event.getKeyCode());
        } else {
            keys.add(event.getKeyCode());
        }
    }

    @Override
    public void onJoyButtonEvent(JoyButtonEvent event) {
        String button = event.getButton().getLogicalId();
        if (event.isPressed()) {
            buttons.add(button);
        } else {
            buttons.remove(button);
        }
    }

    @Override
    public void onJoyAxisEvent(JoyAxisEvent event) {
        axes.computeIfAbsent(event.getAxis().getLogicalId(), id -> new HashMap<>())
                .put(event.getJoyIndex(), event.getValue());
    }

    @Override
    public void onConnected(Joystick joystick) {
        // Tells about itself when something moves.
    }

    @Override
    public void onDisconnected(Joystick joystick) {
        // It does not tell that its buttons are free. Whoever uses another gamepad has to press again.
        buttons.clear();
        axes.clear();
    }

    /** @return where a stick or trigger is, from -1 to 1, on the gamepad on which it is moved furthest */
    float axis(String axis) {
        float furthest = 0f;
        for (float value : axes.getOrDefault(axis, Map.of()).values()) {
            furthest = Math.abs(value) > Math.abs(furthest) ? value : furthest;
        }
        return furthest;
    }

    /** Forgets everything, when the window has lost the keyboard. */
    public void clear() {
        keys.clear();
        buttons.clear();
        axes.clear();
    }

    /** @return the codes of the keys that are down */
    Set<Integer> keys() {
        return Collections.unmodifiableSet(keys);
    }

    /** @return the logical names of the gamepad buttons that are down */
    Set<String> buttons() {
        return Collections.unmodifiableSet(buttons);
    }
}
