package monkeykart.app;

import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Knows which keys and buttons are held now, so that whoever holds the gas while a race loads drives off at the
 * start. It must hear about them before the menus take them.
 */
public class HeldControls extends RawInputListenerAdapter {

    private final Set<Integer> keys = new HashSet<>();
    private final Set<String> buttons = new HashSet<>();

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

    /** Forgets everything, when a gamepad is gone or the window has lost the keyboard. */
    public void clear() {
        keys.clear();
        buttons.clear();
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
