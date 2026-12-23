package org.jmonkeyengine.games.jaime.input;

import static com.jme3.input.JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_X;
import static com.jme3.input.JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_Y;
import static com.jme3.input.JoystickAxis.AXIS_XBOX_LEFT_TRIGGER;
import static com.jme3.input.JoystickAxis.AXIS_XBOX_RIGHT_TRIGGER;

import com.jme3.input.JoystickButton;
import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.jmonkeyengine.games.shared.controls.Bindings;
import org.jmonkeyengine.games.shared.controls.Press;

/** Everything that players can give another key or button. */
public enum Action {
    UP, DOWN, LEFT, RIGHT, JUMP, ATTACK, ABILITY, CROUCH, INTERACT, NEXT_MASK, PREVIOUS_MASK, CENTER, ZOOM;

    /** What goes on after a menu if it is still held. */
    static final Set<Action> GOING = EnumSet.of(UP, DOWN, LEFT, RIGHT);

    /** The keys and buttons that everything has at first. Escape and Start pause, and F9 writes a report about the speed. */
    public static Bindings<Action> bindings() {
        return new Bindings<>(Action.class, Press.key(KeyInput.KEY_ESCAPE), Press.key(KeyInput.KEY_F9),
                Press.button(JoystickButton.BUTTON_XBOX_START))
                .add(UP, "Run away from the camera", List.of(Press.key(KeyInput.KEY_W), Press.key(KeyInput.KEY_UP)),
                        List.of(Press.axis(AXIS_XBOX_LEFT_THUMB_STICK_Y, false), Press.button(JoystickButton.BUTTON_XBOX_DPAD_UP)))
                .add(DOWN, "Run to the camera", List.of(Press.key(KeyInput.KEY_S), Press.key(KeyInput.KEY_DOWN)),
                        List.of(Press.axis(AXIS_XBOX_LEFT_THUMB_STICK_Y, true), Press.button(JoystickButton.BUTTON_XBOX_DPAD_DOWN)))
                .add(LEFT, "Run left", List.of(Press.key(KeyInput.KEY_A), Press.key(KeyInput.KEY_LEFT)),
                        List.of(Press.axis(AXIS_XBOX_LEFT_THUMB_STICK_X, false), Press.button(JoystickButton.BUTTON_XBOX_DPAD_LEFT)))
                .add(RIGHT, "Run right", List.of(Press.key(KeyInput.KEY_D), Press.key(KeyInput.KEY_RIGHT)),
                        List.of(Press.axis(AXIS_XBOX_LEFT_THUMB_STICK_X, true), Press.button(JoystickButton.BUTTON_XBOX_DPAD_RIGHT)))
                .add(JUMP, "Jump", List.of(Press.key(KeyInput.KEY_SPACE)), List.of(Press.button(JoystickButton.BUTTON_XBOX_A)))
                .add(ATTACK, "Hit, throw", List.of(Press.mouse(MouseInput.BUTTON_LEFT), Press.key(KeyInput.KEY_J)),
                        List.of(Press.button(JoystickButton.BUTTON_XBOX_X)))
                .add(ABILITY, "Ability of the mask", List.of(Press.key(KeyInput.KEY_F), Press.mouse(MouseInput.BUTTON_RIGHT)),
                        List.of(Press.button(JoystickButton.BUTTON_XBOX_Y)))
                .add(CROUCH, "Crouch; in the air: pound", List.of(Press.key(KeyInput.KEY_LSHIFT), Press.key(KeyInput.KEY_K)),
                        List.of(Press.axis(AXIS_XBOX_LEFT_TRIGGER, true), Press.axis(AXIS_XBOX_RIGHT_TRIGGER, true)))
                .add(INTERACT, "Pick up, use, talk", List.of(Press.key(KeyInput.KEY_E)), List.of(Press.button(JoystickButton.BUTTON_XBOX_B)))
                .add(NEXT_MASK, "Next mask", List.of(Press.key(KeyInput.KEY_TAB)), List.of(Press.button(JoystickButton.BUTTON_XBOX_RB)))
                .add(PREVIOUS_MASK, "Previous mask", List.of(Press.key(KeyInput.KEY_R)), List.of(Press.button(JoystickButton.BUTTON_XBOX_LB)))
                .add(CENTER, "Camera behind Jaime", List.of(Press.key(KeyInput.KEY_Q)), List.of(Press.button(JoystickButton.BUTTON_XBOX_R3)))
                .add(ZOOM, "Camera closer, farther", List.of(Press.key(KeyInput.KEY_C)), List.of(Press.button(JoystickButton.BUTTON_XBOX_L3)));
    }
}
