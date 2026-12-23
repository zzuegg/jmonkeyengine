package org.jmonkeyengine.games.jaime;

import com.jme3.math.FastMath;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/**
 * Plays instead of a person: goes through a list of places and moves, separated by semicolons. Used to film the game
 * and to test levels.
 */
public final class Script implements Consumer<InputFrame> {
    private final String[] plan;
    private int at;
    private float wait;
    private float time;
    private int presses;
    private final Supplier<PlayerBody> player;
    private final DoubleSupplier cameraYaw;

    /** @param cameraYaw where the camera looks, because the stick is relative to it */
    public Script(String plan, Supplier<PlayerBody> player, DoubleSupplier cameraYaw) {
        this.player = player;
        this.cameraYaw = cameraYaw;
        this.plan = plan.trim().split("\\s*;\\s*");
    }

    @Override
    public void accept(InputFrame in) {
        in.clear();
        PlayerBody body = player.get();
        wait += Session.STEP;
        time += Session.STEP;
        if (at >= plan.length) {
            return;
        }
        String[] w = plan[at].split("\\s+");
        boolean done = switch (w[0]) {
            case "wait" -> wait >= f(w, 1);
            case "beat" -> {                                     // beat period moment: waits for a moment that comes again and again
                float late = (time - f(w, 2)) % f(w, 1);
                yield late >= 0 && late < Session.STEP * 1.5f;
            }
            case "go" -> go(in, body, f(w, 1), f(w, 2), 1);
            case "walk" -> go(in, body, f(w, 1), f(w, 2), .35f);
            case "jump", "hop" -> {                              // jump x z: jumps towards a place until he lands
                in.jump = presses == 0;
                in.jumpHeld = w[0].equals("jump");
                presses++;
                go(in, body, f(w, 1), f(w, 2), 1);
                yield presses > 5 && body.isGrounded();
            }
            case "long" -> {
                in.crouchHeld = presses < 4;
                in.jump = presses == 1;
                presses++;
                go(in, body, f(w, 1), f(w, 2), 1);
                yield presses > 5 && body.isGrounded();
            }
            case "flip" -> {
                in.crouchHeld = presses < 12;
                in.jump = presses == 10;
                in.jumpHeld = true;
                presses++;
                if (presses > 14) {
                    go(in, body, f(w, 1), f(w, 2), 1);
                }
                yield presses > 14 && body.isGrounded();
            }
            case "back" -> {                                     // like flip, but turns his back to the place first
                in.crouchHeld = presses < 42;
                in.jump = presses == 40;
                in.jumpHeld = true;
                go(in, body, f(w, 1), f(w, 2), 1);
                if (presses++ < 40) {
                    in.moveX = -in.moveX;
                    in.moveY = -in.moveY;
                }
                yield presses > 44 && body.isGrounded();
            }
            case "pound" -> {
                in.jump = presses == 0;
                in.jumpHeld = true;
                in.crouch = presses == 16;
                presses++;
                yield presses > 60 && body.getMove() == Move.GROUND;
            }
            case "hit" -> {
                in.attack = presses == 0;
                presses++;
                yield presses > 28;
            }
            case "use" -> {
                in.interact = presses++ == 0;
                yield presses > 3;
            }
            case "ride" -> {                                     // ride x z: waits to be thrown, then steers towards a place
                if (presses > 0 || body.getVelocity().y > 15) {
                    presses++;
                    go(in, body, f(w, 1), f(w, 2), 1);
                }
                yield presses > 5 && body.isGrounded();
            }
            case "vine" -> {                                     // vine x z height: jumps at a vine and climbs it
                if (body.getMove() == Move.CLIMB) {
                    in.moveY = 1;
                    yield body.getPosition().y >= f(w, 3);
                }
                in.jump = body.isGrounded() && presses++ > 3;
                in.jumpHeld = true;
                go(in, body, f(w, 1), f(w, 2), 1);
                yield false;
            }
            default -> throw new IllegalArgumentException(plan[at]);
        };
        if (done || wait > 14) {
            if (!done) {
                System.out.println("Gave up on \"" + plan[at] + "\" at " + body.getPosition());
            }
            at++;
            wait = 0;
            presses = 0;
        }
    }

    /** True when there is nothing left to do. */
    public boolean isDone() {
        return at >= plan.length;
    }

    private float f(String[] w, int i) {
        return Float.parseFloat(w[i]);
    }

    private boolean go(InputFrame in, PlayerBody body, float x, float z, float effort) {
        float dx = x - body.getPosition().x;
        float dz = z - body.getPosition().z;
        float d = FastMath.sqrt(dx * dx + dz * dz);
        if (d < .35f) {
            return true;
        }
        float yaw = (float) cameraYaw.getAsDouble();
        float sin = FastMath.sin(yaw);
        float cos = FastMath.cos(yaw);
        effort = Math.min(effort, .25f + d * .5f);
        in.moveY = (dx * sin + dz * cos) / d * effort;
        in.moveX = (-dx * cos + dz * sin) / d * effort;
        return false;
    }
}
