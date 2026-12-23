package org.jmonkeyengine.games.jaime;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Plays instead of a person: goes through a list of places and moves, separated by semicolons. Works with and without
 * graphics, so films and tests can share a plan.
 */
public final class Script {

    private final String[] plan;
    private int at;
    private float wait;
    private int presses;
    private boolean failed;

    /** @param plan for example "go 0 6; jump 4 8; wait .5" */
    public Script(String plan) {
        this.plan = plan.trim().split("\\s*;\\s*");
    }

    /** Fills in what the player does in the next step. */
    public void play(Session session, InputFrame in) {
        in.clear();
        PlayerBody body = session.getPlayer();
        wait += Session.STEP;
        if (at >= plan.length) {
            return;
        }
        String[] w = plan[at].split("\\s+");
        boolean done = switch (w[0]) {
            case "wait" -> wait >= f(w, 1);
            case "go" -> steer(session, in, f(w, 1), f(w, 2), 1);
            case "walk" -> steer(session, in, f(w, 1), f(w, 2), .35f);
            case "jump", "hop" -> {                              // jump x z: jumps towards a place until he lands
                in.jump = presses == 0;
                in.jumpHeld = w[0].equals("jump");
                presses++;
                steer(session, in, f(w, 1), f(w, 2), 1);
                yield presses > 5 && body.isGrounded();
            }
            case "long" -> {
                in.crouchHeld = presses < 4;
                in.jump = presses == 1;
                presses++;
                steer(session, in, f(w, 1), f(w, 2), 1);
                yield presses > 5 && body.isGrounded();
            }
            case "flip" -> {
                in.crouchHeld = presses < 12;
                in.jump = presses == 10;
                in.jumpHeld = true;
                presses++;
                if (presses > 14) {
                    steer(session, in, f(w, 1), f(w, 2), 1);
                }
                yield presses > 14 && body.isGrounded();
            }
            case "fly" -> {                                      // fly turn dive seconds, flapping when slow
                in.moveX = f(w, 1);
                in.moveY = f(w, 2);
                in.jump = body.getVelocity().length() < 7;
                yield wait >= f(w, 3) || body.isGrounded();
            }
            case "flyto" -> {                                    // flyto x y z
                Vector3f d = new Vector3f(f(w, 1), f(w, 2), f(w, 3)).subtractLocal(body.getPosition());
                float flat = FastMath.sqrt(d.x * d.x + d.z * d.z);
                float turn = FastMath.normalize(FastMath.atan2(d.x, d.z) - body.getFacing(), -FastMath.PI, FastMath.PI);
                in.moveX = FastMath.clamp(-turn * 2.5f, -1, 1);
                in.moveY = FastMath.clamp(-FastMath.atan2(d.y, flat) * 1.6f, -1, 1);
                in.jump = body.getVelocity().length() < 7;
                yield flat < 1 || body.isGrounded();
            }
            case "at" -> {                                       // at x y z: puts him somewhere
                body.place(new Vector3f(f(w, 1), f(w, 2), f(w, 3)), body.getFacing());
                yield true;
            }
            case "rings" -> {                                    // rings group: flies through all rings of a group in order
                body.wear(Ability.LANTERN_WINGS);
                Level.Marker next = null;
                for (Level.Marker m : session.getLevel().getMarkers()) {
                    if (m.kind().equals("ring") && m.text("group", "").equals(w[1])
                            && (int) m.number("order", 0) == session.getQuests().getDone(w[1]) + 1) {
                        next = m;
                    }
                }
                if (next == null) {
                    yield true;
                }
                wait = 0;
                Vector3f d = next.position().subtract(body.getPosition()).subtractLocal(0, .5f, 0);
                float turn = FastMath.normalize(FastMath.atan2(d.x, d.z) - body.getFacing(), -FastMath.PI, FastMath.PI);
                float climb = FastMath.atan2(d.y, FastMath.sqrt(d.x * d.x + d.z * d.z));
                in.moveX = FastMath.clamp(-turn * 2.5f, -1, 1);
                in.moveY = FastMath.clamp((-.09f - climb) / .9f, -1, 1);
                in.jump = presses++ % 30 == 29 && body.getGlow() > .15f && body.getVelocity().length() < 11 && climb > -.12f;
                in.jump |= body.isGrounded() && session.getOffer() != null;      // starts in a glow flower
                yield body.isGrounded() && presses > 90;
            }
            case "chase" -> {                                    // chase Kind: runs after the nearest one and hits it
                Entity prey = null;
                for (Entity e : session.getEntities()) {
                    if (e.getClass().getSimpleName().equals(w[1]) && (prey == null || distance(e, body) < distance(prey, body))) {
                        prey = e;
                    }
                }
                if (prey == null) {
                    yield true;
                }
                Vector3f there = prey.getNode().getLocalTranslation();
                steer(session, in, there.x, there.z, 1);
                in.attack = distance(prey, body) < 1.6f && presses++ % 20 == 0;
                yield false;
            }
            case "drum" -> {
                if (presses == 0) {
                    body.wear(Ability.CHEST_DRUM);
                }
                in.ability = presses++ == 1;
                yield presses > 60;
            }
            case "swing" -> {                                    // swing x z: catches a hook and jumps off towards a place
                body.wear(Ability.TAIL_HOOK);
                if (body.getMove() == Move.HOOKED) {
                    steer(session, in, f(w, 1), f(w, 2), 1);
                    float dx = f(w, 1) - body.getPosition().x;
                    float dz = f(w, 2) - body.getPosition().z;
                    Vector3f v = body.getVelocity();
                    in.jump = body.getMoveTime() > .5f && v.y > 2.5f && v.x * dx + v.z * dz > 0;
                    yield in.jump;
                }
                steer(session, in, f(w, 1), f(w, 2), 1);
                in.ability = presses++ % 4 == 1;
                yield false;
            }
            case "wear" -> {                                     // wear ABILITY
                body.wear(Ability.valueOf(w[1]));
                yield true;
            }
            case "press" -> {                                    // press: uses the ability once
                in.ability = presses == 0;
                yield presses++ > 45;
            }
            case "hold" -> {                                     // hold x z seconds: uses the ability while moving
                in.ability = presses++ == 0;
                in.abilityHeld = true;
                yield steer(session, in, f(w, 1), f(w, 2), 1) || wait >= f(w, 3);
            }
            case "hover" -> {                                    // hover x z: jumps and keeps the button down
                in.jump = presses++ == 0;
                in.jumpHeld = true;
                steer(session, in, f(w, 1), f(w, 2), 1);
                yield presses > 5 && body.isGrounded();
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
                in.interact = presses == 0;
                yield presses++ > 10;
            }
            case "vine" -> {                                     // vine x z height: jumps at a vine and climbs it
                if (body.getMove() == Move.CLIMB) {
                    in.moveY = 1;
                    yield body.getPosition().y >= f(w, 3);
                }
                in.jump = body.isGrounded() && presses++ > 3;
                in.jumpHeld = true;
                steer(session, in, f(w, 1), f(w, 2), 1);
                yield false;
            }
            default -> session.getRules().follow(session, w, in);
        };
        if (done || wait > session.getRules().patience(w[0])) {
            if (!done) {
                failed = true;
                System.out.println("Gave up on \"" + plan[at] + "\" at " + body.getPosition());
            }
            at++;
            wait = 0;
            presses = 0;
        }
    }

    private float distance(Entity e, PlayerBody body) {
        return e.getNode().getLocalTranslation().distance(body.getPosition());
    }

    private float f(String[] w, int i) {
        return Float.parseFloat(w[i]);
    }

    /** Holds the stick towards a place, less when he is close. Returns true, and does nothing, once he is there. */
    public static boolean steer(Session session, InputFrame in, float x, float z, float effort) {
        PlayerBody body = session.getPlayer();
        float yaw = session.getCameraYaw();
        float dx = x - body.getPosition().x;
        float dz = z - body.getPosition().z;
        float d = FastMath.sqrt(dx * dx + dz * dz);
        if (d < .35f) {
            return true;
        }
        float sin = FastMath.sin(yaw);
        float cos = FastMath.cos(yaw);
        effort = Math.min(effort, .25f + d * .5f);
        in.moveY = (dx * sin + dz * cos) / d * effort;
        in.moveX = (-dx * cos + dz * sin) / d * effort;
        return false;
    }

    /** True after the last step of the plan. */
    public boolean isDone() {
        return at >= plan.length;
    }

    /** True if a step took too long and was given up. */
    public boolean hasFailed() {
        return failed;
    }
}
