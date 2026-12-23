package org.jmonkeyengine.games.jaime.input;

import com.jme3.input.InputManager;
import com.jme3.input.Joystick;
import com.jme3.input.JoystickAxis;
import com.jme3.input.JoystickButton;
import com.jme3.input.JoystickConnectionListener;
import com.jme3.input.KeyInput;
import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseMotionEvent;
import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jmonkeyengine.games.shared.controls.Bindings;
import org.jmonkeyengine.games.shared.controls.PlayerControls;
import org.jmonkeyengine.games.shared.controls.Press;

/**
 * What the player does, with keyboard, mouse and gamepads at the same time. Players choose the keys and buttons themselves,
 * see {@link Action}. The camera turns with the mouse and with the stick that Jaime does not run with.
 *
 * <p>It hears everything before the menus, so call {@link #flush} for each picture with a menu, and {@link #settle} when
 * one closes.
 */
public final class Controls {

    /** Smaller values of a stick are only noise. */
    private static final float DEAD_ZONE = .22f;
    private static final float MOUSE_SPEED = .0022f;
    private static final float STICK_SPEED = 2.9f;
    private static final Action[] MOVES = {Action.UP, Action.LEFT, Action.DOWN, Action.RIGHT};

    private final PlayerControls<Action> player = new PlayerControls<>(Action.class, Action.bindings());
    private final Camera camera = new Camera();
    private float mouseX;
    private float mouseY;
    private float wheel;
    private boolean pause;
    private float sensitivity = 1;
    private boolean invertY;

    /** Hears what belongs to the camera, and what pauses the game. */
    private final class Camera extends RawInputListenerAdapter implements JoystickConnectionListener {
        /** Left stick and right stick, x and y. */
        private final float[] sticks = new float[4];

        @Override
        public void onMouseMotionEvent(MouseMotionEvent evt) {
            mouseX += evt.getDX();
            mouseY += evt.getDY();
            wheel += evt.getDeltaWheel();
        }

        @Override
        public void onJoyAxisEvent(JoyAxisEvent evt) {
            int stick = switch (evt.getAxis().getLogicalId()) {
                case JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_X -> 0;
                case JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_Y -> 1;
                case JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_X -> 2;
                case JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_Y -> 3;
                default -> -1;
            };
            if (stick >= 0) {
                sticks[stick] = evt.getValue();
            }
        }

        @Override
        public void onKeyEvent(KeyInputEvent evt) {
            pause |= evt.getKeyCode() == KeyInput.KEY_ESCAPE && evt.isPressed() && !evt.isRepeating();
        }

        @Override
        public void onJoyButtonEvent(JoyButtonEvent evt) {
            pause |= JoystickButton.BUTTON_XBOX_START.equals(evt.getButton().getLogicalId()) && evt.isPressed();
        }

        @Override
        public void onConnected(Joystick joystick) {
            // tells about itself when something moves
        }

        @Override
        public void onDisconnected(Joystick joystick) {
            Arrays.fill(sticks, 0);                            // it does not tell that they are free
        }

        /** What a stick does for the camera: nothing in a direction that does something else. */
        private float look(int axis) {
            float value = sticks[axis + (isLookingLeft() ? 0 : 2)];
            String name = isLookingLeft() ? axis == 0 ? JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_X : JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_Y
                    : axis == 0 ? JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_X : JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_Y;
            float live = live(value);
            return player.bindings().find(Press.axis(name, value > 0)) == null ? live * Math.abs(live) : 0;
        }
    }

    /**
     * Begins to listen.
     *
     * @param priority above that of the menus
     */
    public void listen(InputManager input, int priority) {
        input.addRawInputListener(player, priority);
        input.addRawInputListener(camera, priority);
        input.addJoystickConnectionListener(player);
        input.addJoystickConnectionListener(camera);
        if (input.getJoysticks() != null) {
            player.expect(input.getJoysticks());
        }
    }

    public void ignore(InputManager input) {
        input.removeRawInputListener(player);
        input.removeRawInputListener(camera);
        input.removeJoystickConnectionListener(player);
        input.removeJoystickConnectionListener(camera);
    }

    /** For the page that changes keys and buttons. */
    public PlayerControls<Action> getPlayer() {
        return player;
    }

    public Bindings<Action> getBindings() {
        return player.bindings();
    }

    /** Writes the state for one simulation step. Presses are reported to one step only. */
    public void read(InputFrame out) {
        out.clear();
        float x = move(Action.RIGHT) - move(Action.LEFT);
        float y = move(Action.UP) - move(Action.DOWN);
        float len = (float) Math.sqrt(x * x + y * y);
        if (len > 1) {
            x /= len;
            y /= len;
        }
        out.moveX = x;
        out.moveY = y;
        out.jump = take(Action.JUMP);
        out.attack = take(Action.ATTACK);
        out.crouch = take(Action.CROUCH);
        out.interact = take(Action.INTERACT);
        out.ability = take(Action.ABILITY);
        out.nextMask = (take(Action.NEXT_MASK) ? 1 : 0) - (take(Action.PREVIOUS_MASK) ? 1 : 0);
        out.jumpHeld = player.isHeld(Action.JUMP);
        out.crouchHeld = player.isHeld(Action.CROUCH);
        out.abilityHeld = player.isHeld(Action.ABILITY);
    }

    private float move(Action direction) {
        return player.isButtonHeld(direction) ? 1 : live(player.axis(direction));
    }

    private static float live(float v) {
        return Math.abs(v) < DEAD_ZONE ? 0 : Math.signum(v) * (Math.min(1, Math.abs(v)) - DEAD_ZONE) / (1 - DEAD_ZONE);
    }

    /** Whether a stick, key or button for running is held, also while a menu is open. */
    public boolean isRunning() {
        return Stream.of(MOVES).anyMatch(a -> move(a) > 0);
    }

    /** True once for every press. */
    public boolean take(Action action) {
        return player.take(action);
    }

    /** True once after Escape or Start. */
    public boolean takePause() {
        boolean now = pause;
        pause = false;
        return now;
    }

    /** Forgets presses and mouse movement, for example those made in a menu. */
    public void flush() {
        for (Action action : Action.values()) {
            player.take(action);
        }
        mouseX = mouseY = wheel = 0;
        pause = false;
    }

    /** Goes on after a menu: whoever still runs runs on, everything else has to be pressed again. */
    public void settle() {
        flush();
        player.settle(Action.GOING);
    }

    /** How far the camera should turn in this frame, in radians. */
    public float takeLookX(float tpf) {
        float v = -(mouseX * MOUSE_SPEED + camera.look(0) * STICK_SPEED * tpf) * sensitivity;
        mouseX = 0;
        return v;
    }

    public float takeLookY(float tpf) {
        float v = (-mouseY * MOUSE_SPEED + camera.look(1) * STICK_SPEED * .7f * tpf) * sensitivity * (invertY ? -1 : 1);
        mouseY = 0;
        return v;
    }

    public float takeZoom() {
        float v = -wheel / 120f;
        wheel = 0;
        return v;
    }

    public void setSensitivity(float sensitivity) {
        this.sensitivity = sensitivity;
    }

    public void setInvertY(boolean invertY) {
        this.invertY = invertY;
    }

    // ------------------------------------------------------------- names

    /** Whether the player used a gamepad last. */
    public boolean isGamepad() {
        return player.isGamepad();
    }

    /** What to press for something, on the device that the player holds. */
    public String nameOf(Action action) {
        return player.nameOf(action, "[" + getBindings().label(action) + "]");
    }

    /** Puts the player's own keys and buttons into a text, for {move}, {look}, {jump}, {whip}, {pound}, {use} and {ability}. */
    public String explain(String text) {
        return text.replace("{move}", nameOfMoves()).replace("{look}", nameOfLook()).replace("{jump}", nameOf(Action.JUMP))
                .replace("{whip}", nameOf(Action.ATTACK)).replace("{pound}", nameOf(Action.CROUCH)).replace("{use}", nameOf(Action.INTERACT))
                .replace("{ability}", nameOf(Action.ABILITY));
    }

    private String nameOfMoves() {
        if (isGamepad() && isMovingWith(JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_X, JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_Y)) {
            return "Left stick";
        }
        if (isGamepad() && isMovingWith(JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_X, JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_Y)) {
            return "Right stick";
        }
        return Stream.of(MOVES).map(this::nameOf).collect(Collectors.joining(", "));
    }

    /** What turns the camera, on the device that the player holds. */
    public String nameOfLook() {
        return isGamepad() ? (isLookingLeft() ? "left" : "right") + " stick" : "mouse";
    }

    private boolean isMovingWith(String x, String y) {
        Bindings<Action> bindings = getBindings();
        return bindings.find(Press.axis(y, false)) == Action.UP && bindings.find(Press.axis(y, true)) == Action.DOWN
                && bindings.find(Press.axis(x, false)) == Action.LEFT && bindings.find(Press.axis(x, true)) == Action.RIGHT;
    }

    /** Whoever runs with the right stick looks around with the left one. */
    private boolean isLookingLeft() {
        return isMovingWith(JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_X, JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_Y);
    }
}
