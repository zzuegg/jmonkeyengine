package org.jmonkeyengine.games.shared.controls;

import com.jme3.input.Joystick;
import com.jme3.input.JoystickAxis;
import com.jme3.input.JoystickButton;
import com.jme3.input.KeyInput;
import com.jme3.input.KeyNames;
import com.jme3.input.MouseInput;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Something that a player can press: a key, a button of the mouse or a gamepad, or one direction of a stick or trigger.
 * Gamepad buttons go by their logical names, so they mean the same place on every gamepad that the engine knows.
 */
public final class Press {

    /** What it belongs to. */
    public enum Device { KEY, MOUSE, BUTTON, AXIS }

    private static final Map<String, String> BUTTONS = Map.ofEntries(
            Map.entry(JoystickButton.BUTTON_XBOX_A, "A"), Map.entry(JoystickButton.BUTTON_XBOX_B, "B"),
            Map.entry(JoystickButton.BUTTON_XBOX_X, "X"), Map.entry(JoystickButton.BUTTON_XBOX_Y, "Y"),
            Map.entry(JoystickButton.BUTTON_XBOX_LB, "Left shoulder"),
            Map.entry(JoystickButton.BUTTON_XBOX_RB, "Right shoulder"),
            Map.entry(JoystickButton.BUTTON_XBOX_LT, "Left trigger"),
            Map.entry(JoystickButton.BUTTON_XBOX_RT, "Right trigger"),
            Map.entry(JoystickButton.BUTTON_XBOX_BACK, "Back"), Map.entry(JoystickButton.BUTTON_XBOX_START, "Start"),
            Map.entry(JoystickButton.BUTTON_XBOX_L3, "Left stick in"),
            Map.entry(JoystickButton.BUTTON_XBOX_R3, "Right stick in"),
            Map.entry(JoystickButton.BUTTON_XBOX_DPAD_UP, "Pad up"),
            Map.entry(JoystickButton.BUTTON_XBOX_DPAD_DOWN, "Pad down"),
            Map.entry(JoystickButton.BUTTON_XBOX_DPAD_LEFT, "Pad left"),
            Map.entry(JoystickButton.BUTTON_XBOX_DPAD_RIGHT, "Pad right"));
    /** Those whose place is easier to recognize than what the maker calls them. */
    private static final Map<String, String> AXES = Map.ofEntries(
            Map.entry(JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_X + "-", "Left stick left"),
            Map.entry(JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_X + "+", "Left stick right"),
            Map.entry(JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_Y + "-", "Left stick up"),
            Map.entry(JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_Y + "+", "Left stick down"),
            Map.entry(JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_X + "-", "Right stick left"),
            Map.entry(JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_X + "+", "Right stick right"),
            Map.entry(JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_Y + "-", "Right stick up"),
            Map.entry(JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_Y + "+", "Right stick down"),
            Map.entry(JoystickAxis.AXIS_XBOX_LEFT_TRIGGER + "+", "Left trigger"),
            Map.entry(JoystickAxis.AXIS_XBOX_RIGHT_TRIGGER + "+", "Right trigger"),
            Map.entry(JoystickAxis.POV_X + "-", "Pad left"), Map.entry(JoystickAxis.POV_X + "+", "Pad right"),
            Map.entry(JoystickAxis.POV_Y + "-", "Pad down"), Map.entry(JoystickAxis.POV_Y + "+", "Pad up"));

    /** The engine calls them only "Left" and so on. */
    private static final Map<Integer, String> ARROWS = Map.of(KeyInput.KEY_LEFT, "Left arrow",
            KeyInput.KEY_RIGHT, "Right arrow", KeyInput.KEY_UP, "Up arrow", KeyInput.KEY_DOWN, "Down arrow");

    private final Device device;
    private final String id;

    private Press(Device device, String id) {
        this.device = device;
        this.id = id;
    }

    /** @param code one of the numbers in KeyInput */
    public static Press key(int code) {
        return new Press(Device.KEY, Integer.toString(code));
    }

    /** @param button one of the numbers in MouseInput */
    public static Press mouse(int button) {
        return new Press(Device.MOUSE, Integer.toString(button));
    }

    /** @param logicalId one of the names in JoystickButton */
    public static Press button(String logicalId) {
        return new Press(Device.BUTTON, Objects.requireNonNull(logicalId));
    }

    /** @param logicalId one of the names in JoystickAxis */
    public static Press axis(String logicalId, boolean isPositive) {
        return new Press(Device.AXIS, logicalId + (isPositive ? "+" : "-"));
    }

    /**
     * Finds out what a button is. The engine reports a trigger of a gamepad as an axis and as a button, but it must not
     * do two things at once, so here it is always the axis.
     *
     * @return the button or trigger, or null if an axis reports the same
     */
    static Press of(JoystickButton button) {
        String id = button.getLogicalId();
        boolean isLeft = JoystickButton.BUTTON_XBOX_LT.equals(id);
        if (isNumber(button.getName()) || !isLeft && !JoystickButton.BUTTON_XBOX_RT.equals(id)) {
            return button(id);
        }
        String axis = isLeft ? JoystickAxis.AXIS_XBOX_LEFT_TRIGGER : JoystickAxis.AXIS_XBOX_RIGHT_TRIGGER;
        return button.getJoystick().getAxis(axis) == null ? axis(axis, true) : null;
    }

    /** @return whether buttons report the same, as those of a directional pad do */
    static boolean isDouble(JoystickAxis axis) {
        boolean isPad = JoystickAxis.POV_X.equals(axis.getLogicalId()) || JoystickAxis.POV_Y.equals(axis.getLogicalId());
        JoystickButton up = isPad ? axis.getJoystick().getButton(JoystickButton.BUTTON_XBOX_DPAD_UP) : null;
        return up != null && !isNumber(up.getName());
    }

    /** @return whether the engine knows where the buttons and sticks of a gamepad are, or only their numbers */
    static boolean isKnown(Joystick joystick) {
        for (JoystickButton button : joystick.getButtons()) {
            if (isNumber(button.getName())) {
                return false;
            }
        }
        return true;
    }

    /** @return whether this is a trigger, which rests at an end of its way and not in the middle like a stick */
    boolean isTrigger() {
        String axis = logicalId();
        return device == Device.AXIS
                && (JoystickAxis.AXIS_XBOX_LEFT_TRIGGER.equals(axis) || JoystickAxis.AXIS_XBOX_RIGHT_TRIGGER.equals(axis));
    }

    /** @return whether the engine has no name for a button, because it does not know this gamepad */
    private static boolean isNumber(String label) {
        return !label.isEmpty() && label.chars().allMatch(c -> c >= '0' && c <= '9');
    }

    /** @return what toString has written, or null if it is nothing that can be pressed */
    static Press parse(String text) {
        int space = text.indexOf(' ');
        if (space < 1 || space == text.length() - 1) {
            return null;
        }
        String id = text.substring(space + 1);
        try {
            Device device = Device.valueOf(text.substring(0, space).toUpperCase(Locale.ROOT));
            switch (device) {
                case KEY:
                    int code = Integer.parseInt(id);
                    return code > KeyInput.KEY_UNKNOWN && code <= KeyInput.KEY_LAST ? key(code) : null;
                case MOUSE:
                    int button = Integer.parseInt(id);
                    return button >= 0 ? mouse(button) : null;
                case AXIS:
                    return id.length() > 1 && (id.endsWith("+") || id.endsWith("-")) ? new Press(device, id) : null;
                default:
                    return button(id);
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public Device device() {
        return device;
    }

    public boolean isGamepad() {
        return device == Device.BUTTON || device == Device.AXIS;
    }

    /** @return the logical name of the button or axis */
    String logicalId() {
        return device == Device.AXIS ? id.substring(0, id.length() - 1) : id;
    }

    boolean isPositive() {
        return id.endsWith("+");
    }

    /** @param label what is printed on the button of the gamepad that is used, or null if that is not known */
    String name(String label) {
        switch (device) {
            case KEY:
                int code = Integer.parseInt(id);
                String key = ARROWS.getOrDefault(code, code < 256 ? KeyNames.getName(code) : null);
                return key == null ? "Key " + code : key;
            case MOUSE:
                int button = Integer.parseInt(id);
                return button == MouseInput.BUTTON_LEFT ? "Left click" : button == MouseInput.BUTTON_RIGHT ? "Right click"
                        : button == MouseInput.BUTTON_MIDDLE ? "Middle click" : "Mouse button " + (button + 1);
            case AXIS:
                String direction = AXES.get(id);
                String number = isNumber(logicalId()) ? next(logicalId()) : logicalId();
                return direction == null ? "Axis " + number + (isPositive() ? " +" : " −") : direction;
            default:
                String known = BUTTONS.get(id);
                if (label == null || label.isBlank()) {
                    return known == null ? "Button " + id : known;
                } else if (isNumber(label)) {
                    // Only a number, so the engine does not know this gamepad and the places may differ.
                    return "Button " + next(label);
                } else if (label.length() > 1 && known != null && known.length() > 1) {
                    // For example D-PAD UP, which is longer and no better.
                    return known;
                }
                return label.charAt(0) + label.substring(1).toLowerCase(Locale.ROOT);
        }
    }

    /** People count from one. */
    private static String next(String number) {
        return number.length() > 6 ? number : Integer.toString(Integer.parseInt(number) + 1);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Press && ((Press) other).device == device && ((Press) other).id.equals(id);
    }

    @Override
    public int hashCode() {
        return device.hashCode() * 31 + id.hashCode();
    }

    /** @return a text to save, such as "key 57" */
    @Override
    public String toString() {
        return device.name().toLowerCase(Locale.ROOT) + " " + id;
    }
}
