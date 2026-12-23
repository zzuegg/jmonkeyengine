package monkeykart.app;

import static com.jme3.input.JoystickButton.BUTTON_XBOX_A;
import static com.jme3.input.JoystickButton.BUTTON_XBOX_B;
import static com.jme3.input.JoystickButton.BUTTON_XBOX_DPAD_DOWN;
import static com.jme3.input.JoystickButton.BUTTON_XBOX_DPAD_LEFT;
import static com.jme3.input.JoystickButton.BUTTON_XBOX_DPAD_RIGHT;
import static com.jme3.input.JoystickButton.BUTTON_XBOX_DPAD_UP;
import static com.jme3.input.JoystickButton.BUTTON_XBOX_LB;
import static com.jme3.input.JoystickButton.BUTTON_XBOX_RB;
import static com.jme3.input.JoystickButton.BUTTON_XBOX_START;
import static com.jme3.input.JoystickButton.BUTTON_XBOX_X;
import static com.jme3.input.JoystickButton.BUTTON_XBOX_Y;

import com.jme3.input.JoystickAxis;
import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.jmonkeyengine.games.shared.controls.Bindings;
import org.jmonkeyengine.games.shared.controls.Press;

/** What a player can do in a race. */
public enum KartAction {
    STEER_LEFT, STEER_RIGHT, ACCELERATE, BRAKE, DRIFT, ITEM, ABILITY, LOOK_BACK, PAUSE;

    /** What goes on after a menu if it is still held. */
    static final Set<KartAction> GOING = EnumSet.of(STEER_LEFT, STEER_RIGHT, ACCELERATE, BRAKE);

    /** What moves in the menus and chooses there. */
    private static final Set<Press> MENU = Set.of(Press.key(KeyInput.KEY_LEFT), Press.key(KeyInput.KEY_RIGHT),
            Press.key(KeyInput.KEY_UP), Press.key(KeyInput.KEY_DOWN), Press.key(KeyInput.KEY_RETURN),
            Press.key(KeyInput.KEY_SPACE), Press.key(KeyInput.KEY_TAB), Press.key(KeyInput.KEY_NUMPADENTER),
            Press.mouse(MouseInput.BUTTON_LEFT), Press.button(BUTTON_XBOX_A), Press.button(BUTTON_XBOX_B),
            Press.button(BUTTON_XBOX_LB), Press.button(BUTTON_XBOX_RB), Press.button(BUTTON_XBOX_DPAD_LEFT),
            Press.button(BUTTON_XBOX_DPAD_RIGHT), Press.button(BUTTON_XBOX_DPAD_UP), Press.button(BUTTON_XBOX_DPAD_DOWN));

    /** @return whether what pauses the race may also end the pause, because it means nothing else in the menu */
    public static boolean canEndPause(Bindings<KartAction> bindings) {
        return Stream.of(false, true).flatMap(isGamepad -> bindings.get(PAUSE, isGamepad).stream())
                .noneMatch(press -> press.device() == Press.Device.AXIS || MENU.contains(press));
    }

    /** @return the keys and buttons that everything has at first */
    public static Bindings<KartAction> bindings() {
        String stick = JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_X;
        // F9 writes a report about the speed.
        return new Bindings<>(KartAction.class, Press.key(KeyInput.KEY_ESCAPE), Press.key(KeyInput.KEY_F9),
                Press.button(BUTTON_XBOX_START))
                .add(STEER_LEFT, "Steer left", keys(KeyInput.KEY_LEFT, KeyInput.KEY_A),
                        List.of(Press.axis(stick, false), Press.button(BUTTON_XBOX_DPAD_LEFT)))
                .add(STEER_RIGHT, "Steer right", keys(KeyInput.KEY_RIGHT, KeyInput.KEY_D),
                        List.of(Press.axis(stick, true), Press.button(BUTTON_XBOX_DPAD_RIGHT)))
                .add(ACCELERATE, "Accelerate", keys(KeyInput.KEY_UP, KeyInput.KEY_W),
                        List.of(Press.button(BUTTON_XBOX_A), Press.axis(JoystickAxis.AXIS_XBOX_RIGHT_TRIGGER, true)))
                .add(BRAKE, "Brake, reverse", keys(KeyInput.KEY_DOWN, KeyInput.KEY_S),
                        List.of(Press.button(BUTTON_XBOX_B), Press.axis(JoystickAxis.AXIS_XBOX_LEFT_TRIGGER, true)))
                .add(DRIFT, "Hop, hold to drift", keys(KeyInput.KEY_SPACE, KeyInput.KEY_LSHIFT),
                        List.of(Press.button(BUTTON_XBOX_RB)))
                .add(ITEM, "Use item", keys(KeyInput.KEY_E, KeyInput.KEY_RETURN), List.of(Press.button(BUTTON_XBOX_LB)))
                .add(ABILITY, "Use ability", keys(KeyInput.KEY_F, KeyInput.KEY_RSHIFT), List.of(Press.button(BUTTON_XBOX_X)))
                .add(LOOK_BACK, "Look back, throw back", keys(KeyInput.KEY_Q, KeyInput.KEY_C),
                        List.of(Press.button(BUTTON_XBOX_Y)))
                .add(PAUSE, "Pause", keys(KeyInput.KEY_P), List.of());
    }

    private static List<Press> keys(int... codes) {
        List<Press> keys = new ArrayList<>();
        for (int code : codes) {
            keys.add(Press.key(code));
        }
        return keys;
    }
}
