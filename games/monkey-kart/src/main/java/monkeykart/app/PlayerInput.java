package monkeykart.app;

import com.jme3.math.FastMath;
import monkeykart.race.KartInput;
import org.jmonkeyengine.games.shared.controls.PlayerControls;

/** Turns what a player holds and presses into the controls of a kart. */
final class PlayerInput {

    private static final float DEAD_ZONE = 0.12f;
    /** Triggers do not always come back to zero. */
    private static final float TRIGGER_REST = 0.05f;
    /** Keys are on or off, so the wheel turns towards them at this rate per second. */
    private static final float KEY_TURN_RATE = 7f;

    private final PlayerControls<KartAction> controls;
    private float keySteer;

    PlayerInput(PlayerControls<KartAction> controls) {
        this.controls = controls;
        resume();
    }

    /** Forgets what happened in a menu. Whoever holds the gas or steers goes on with it. */
    void resume() {
        controls.settle(KartAction.GOING);
    }

    private float pedal(KartAction action) {
        float value = controls.axis(action);
        return controls.isButtonHeld(action) ? 1f : value > TRIGGER_REST ? value : 0f;
    }

    private float held(KartAction action) {
        return controls.isButtonHeld(action) ? 1f : 0f;
    }

    /** Hands this frame's controls to a kart. */
    void apply(KartInput kart, float tpf) {
        float wanted = held(KartAction.STEER_RIGHT) - held(KartAction.STEER_LEFT);
        float change = KEY_TURN_RATE * tpf * (wanted * keySteer < 0f || wanted == 0f ? 2f : 1f);
        keySteer += FastMath.clamp(wanted - keySteer, -change, change);
        float stick = controls.axis(KartAction.STEER_RIGHT) - controls.axis(KartAction.STEER_LEFT);
        float strength = Math.abs(stick);
        float steer = keySteer;
        if (strength > DEAD_ZONE) {
            float curved = FastMath.pow(Math.min(1f, (strength - DEAD_ZONE) / (0.95f - DEAD_ZONE)), 1.4f);
            steer = Math.signum(stick) * curved;
        }
        kart.steer = FastMath.clamp(steer, -1f, 1f);
        kart.throttle = pedal(KartAction.ACCELERATE);
        kart.brake = pedal(KartAction.BRAKE);
        kart.drift = controls.isHeld(KartAction.DRIFT);
        kart.lookBack = controls.isHeld(KartAction.LOOK_BACK);
        // Kept until the race has taken a step with it.
        kart.useItem |= controls.take(KartAction.ITEM);
        kart.useAbility |= controls.take(KartAction.ABILITY);
    }
}
