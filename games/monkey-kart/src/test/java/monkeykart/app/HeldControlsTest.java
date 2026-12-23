package monkeykart.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.Joystick;
import com.jme3.input.JoystickAxis;
import com.jme3.input.KeyInput;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.KeyInputEvent;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;

public class HeldControlsTest {

    private static final String TRIGGER = JoystickAxis.AXIS_XBOX_RIGHT_TRIGGER;

    private final HeldControls held = new HeldControls();

    private static <T> T fake(Class<T> type, Object answer) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getLogicalId":
                    return TRIGGER;
                case "getJoyId":
                case "getJoystick":
                    return answer;
                default:
                    throw new UnsupportedOperationException(method.getName());
            }
        }));
    }

    private void pull(int gamepad, float value) {
        held.onJoyAxisEvent(new JoyAxisEvent(fake(JoystickAxis.class, fake(Joystick.class, gamepad)), value));
    }

    @Test
    public void aTriggerStaysPulledUntilItMoves() {
        pull(0, 0.8f);
        assertEquals(0.8f, held.axis(TRIGGER), 0f);
        // Another gamepad that lies on the table does not let go of it.
        pull(1, 0.01f);
        assertEquals(0.8f, held.axis(TRIGGER), 0f);
        pull(0, 0f);
        assertEquals(0.01f, held.axis(TRIGGER), 0f);
        assertEquals(0f, held.axis(JoystickAxis.AXIS_XBOX_LEFT_TRIGGER), 0f);
    }

    @Test
    public void aLostGamepadLetsGo() {
        pull(0, 1f);
        held.onKeyEvent(new KeyInputEvent(KeyInput.KEY_W, 'w', true, false));
        held.onDisconnected(null);
        assertEquals(0f, held.axis(TRIGGER), 0f);
        assertTrue(held.keys().contains(KeyInput.KEY_W));
        held.clear();
        assertFalse(held.keys().contains(KeyInput.KEY_W));
    }
}
