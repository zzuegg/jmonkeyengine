package monkeykart.app;

import com.jme3.input.InputManager;
import com.jme3.input.Joystick;
import com.jme3.input.JoystickAxis;
import com.jme3.input.JoystickButton;
import com.jme3.input.JoystickConnectionListener;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.AnalogListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.math.FastMath;
import monkeykart.race.KartInput;

/** Reads the keyboard and any game controller for one player. */
final class PlayerInput implements ActionListener, AnalogListener, JoystickConnectionListener {

    /** What each control does, the keys for it and the buttons of a gamepad, to show to players. */
    static final String[][] CONTROLS = {
        {"", "Keyboard", "Gamepad"},
        {"Steer", "Arrows or A, D", "Left stick or pad"},
        {"Accelerate", "Up or W", "A or right trigger"},
        {"Brake, reverse", "Down or S", "B or left trigger"},
        {"Hop, hold to drift", "Space or Shift", "Right shoulder"},
        {"Use item", "E, Ctrl or Enter", "Left shoulder"},
        {"Use ability", "F or right Shift", "X"},
        {"Look back, throw items back", "Q or C", "Y"},
        {"Pause", "P or Escape", "Start"},
    };

    private static final String PREFIX = "Kart.";
    private static final String LEFT = PREFIX + "Left";
    private static final String RIGHT = PREFIX + "Right";
    private static final String GAS = PREFIX + "Gas";
    private static final String BRAKE = PREFIX + "Brake";
    private static final String DRIFT = PREFIX + "Drift";
    private static final String ITEM = PREFIX + "Item";
    private static final String ABILITY = PREFIX + "Ability";
    private static final String BACK = PREFIX + "Back";
    private static final String STICK_LEFT = PREFIX + "StickLeft";
    private static final String STICK_RIGHT = PREFIX + "StickRight";
    private static final String TRIGGER_GAS = PREFIX + "TriggerGas";
    private static final String TRIGGER_BRAKE = PREFIX + "TriggerBrake";
    private static final String UNUSED = PREFIX + "Unused";
    private static final String[] ALL = {LEFT, RIGHT, GAS, BRAKE, DRIFT, ITEM, ABILITY, BACK, STICK_LEFT, STICK_RIGHT,
        TRIGGER_GAS, TRIGGER_BRAKE, UNUSED};
    private static final float DEAD_ZONE = 0.12f;
    /** Keys are on or off, so the wheel turns towards them at this rate per second. */
    private static final float KEY_TURN_RATE = 7f;

    private final InputManager input;
    private boolean left;
    private boolean right;
    private boolean gas;
    private boolean brake;
    private boolean drift;
    private boolean back;
    private boolean itemPressed;
    private boolean abilityPressed;
    private float keySteer;
    /** Analog values are only reported while they are not zero, so they are collected per frame. */
    private float stick;
    private float triggerGas;
    private float triggerBrake;

    /** @param held what is held already, which does not have to be pressed again */
    PlayerInput(InputManager input, HeldControls held) {
        this.input = input;
        key(LEFT, KeyInput.KEY_LEFT, KeyInput.KEY_A);
        key(RIGHT, KeyInput.KEY_RIGHT, KeyInput.KEY_D);
        key(GAS, KeyInput.KEY_UP, KeyInput.KEY_W);
        key(BRAKE, KeyInput.KEY_DOWN, KeyInput.KEY_S);
        key(DRIFT, KeyInput.KEY_SPACE, KeyInput.KEY_LSHIFT);
        key(ITEM, KeyInput.KEY_E, KeyInput.KEY_LCONTROL, KeyInput.KEY_RETURN);
        key(ABILITY, KeyInput.KEY_F, KeyInput.KEY_RSHIFT);
        key(BACK, KeyInput.KEY_Q, KeyInput.KEY_C);
        Joystick[] joysticks = input.getJoysticks();
        if (joysticks != null) {
            for (Joystick joystick : joysticks) {
                onConnected(joystick);
            }
        }
        input.addJoystickConnectionListener(this);
        input.addListener(this, ALL);
        left = isHeld(held, JoystickButton.BUTTON_XBOX_DPAD_LEFT, KeyInput.KEY_LEFT, KeyInput.KEY_A);
        right = isHeld(held, JoystickButton.BUTTON_XBOX_DPAD_RIGHT, KeyInput.KEY_RIGHT, KeyInput.KEY_D);
        gas = isHeld(held, JoystickButton.BUTTON_XBOX_A, KeyInput.KEY_UP, KeyInput.KEY_W);
        brake = isHeld(held, JoystickButton.BUTTON_XBOX_B, KeyInput.KEY_DOWN, KeyInput.KEY_S);
    }

    private static boolean isHeld(HeldControls held, String button, int... keys) {
        for (int key : keys) {
            if (held.keys().contains(key)) {
                return true;
            }
        }
        return held.buttons().contains(button);
    }

    private void key(String action, int... keys) {
        for (int key : keys) {
            input.addMapping(action, new KeyTrigger(key));
        }
    }

    @Override
    public void onConnected(Joystick joystick) {
        JoystickAxis steer = joystick.getAxis(JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_X);
        if (steer != null) {
            steer.assignAxis(STICK_RIGHT, STICK_LEFT);
        }
        JoystickAxis gasTrigger = joystick.getAxis(JoystickAxis.AXIS_XBOX_RIGHT_TRIGGER);
        if (gasTrigger != null) {
            gasTrigger.assignAxis(TRIGGER_GAS, UNUSED);
        }
        JoystickAxis brakeTrigger = joystick.getAxis(JoystickAxis.AXIS_XBOX_LEFT_TRIGGER);
        if (brakeTrigger != null) {
            brakeTrigger.assignAxis(TRIGGER_BRAKE, UNUSED);
        }
        button(joystick, JoystickButton.BUTTON_XBOX_A, GAS);
        button(joystick, JoystickButton.BUTTON_XBOX_B, BRAKE);
        button(joystick, JoystickButton.BUTTON_XBOX_RB, DRIFT);
        button(joystick, JoystickButton.BUTTON_XBOX_LB, ITEM);
        button(joystick, JoystickButton.BUTTON_XBOX_X, ABILITY);
        button(joystick, JoystickButton.BUTTON_XBOX_Y, BACK);
        button(joystick, JoystickButton.BUTTON_XBOX_DPAD_LEFT, LEFT);
        button(joystick, JoystickButton.BUTTON_XBOX_DPAD_RIGHT, RIGHT);
    }

    private static void button(Joystick joystick, String logicalId, String action) {
        JoystickButton button = joystick.getButton(logicalId);
        if (button != null) {
            button.assignButton(action);
        }
    }

    @Override
    public void onDisconnected(Joystick joystick) {
        release();
    }

    /** Forgets everything that is held, for when a controller is gone. */
    void release() {
        left = false;
        right = false;
        gas = false;
        brake = false;
        drift = false;
        back = false;
        itemPressed = false;
        abilityPressed = false;
        keySteer = 0f;
    }

    /** Forgets what happened while the game was paused. Keys and buttons stay held. */
    void resume() {
        itemPressed = false;
        abilityPressed = false;
        stick = 0f;
        triggerGas = 0f;
        triggerBrake = 0f;
    }

    void dispose() {
        input.removeJoystickConnectionListener(this);
        input.removeListener(this);
        for (String name : ALL) {
            if (input.hasMapping(name)) {
                input.deleteMapping(name);
            }
        }
    }

    @Override
    public void onAction(String name, boolean pressed, float tpf) {
        switch (name) {
            case LEFT:
                left = pressed;
                break;
            case RIGHT:
                right = pressed;
                break;
            case GAS:
                gas = pressed;
                break;
            case BRAKE:
                brake = pressed;
                break;
            case DRIFT:
                drift = pressed;
                break;
            case BACK:
                back = pressed;
                break;
            case ABILITY:
                abilityPressed |= pressed;
                break;
            case ITEM:
                itemPressed |= pressed;
                break;
            default:
                break;
        }
    }

    @Override
    public void onAnalog(String name, float value, float tpf) {
        if (tpf <= 0f) {
            return;
        }
        float amount = value / tpf;
        switch (name) {
            case STICK_LEFT:
                stick -= amount;
                break;
            case STICK_RIGHT:
                stick += amount;
                break;
            case TRIGGER_GAS:
                triggerGas = amount;
                break;
            case TRIGGER_BRAKE:
                triggerBrake = amount;
                break;
            default:
                break;
        }
    }

    /** Hands this frame's controls to a kart. */
    void apply(KartInput controls, float tpf) {
        float wanted = (right ? 1f : 0f) - (left ? 1f : 0f);
        float change = KEY_TURN_RATE * tpf * (wanted * keySteer < 0f || wanted == 0f ? 2f : 1f);
        keySteer += FastMath.clamp(wanted - keySteer, -change, change);
        float strength = Math.abs(stick);
        float steer = keySteer;
        if (strength > DEAD_ZONE) {
            float curved = FastMath.pow(Math.min(1f, (strength - DEAD_ZONE) / (0.95f - DEAD_ZONE)), 1.4f);
            steer = Math.signum(stick) * curved;
        }
        controls.steer = FastMath.clamp(steer, -1f, 1f);
        controls.throttle = Math.max(gas ? 1f : 0f, Math.min(1f, triggerGas));
        controls.brake = Math.max(brake ? 1f : 0f, Math.min(1f, triggerBrake));
        controls.drift = drift;
        controls.lookBack = back;
        // Kept until the race has taken a step with it.
        controls.useItem |= itemPressed;
        controls.useAbility |= abilityPressed;
        itemPressed = false;
        abilityPressed = false;
        stick = 0f;
        triggerGas = 0f;
        triggerBrake = 0f;
    }
}
