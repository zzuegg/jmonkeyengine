package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/** The words that scripts use in Canopy City, for films and tests. */
final class CanopyWords {

    private final CanopyRules rules;
    private float stroll;                                      // how far the stick is tilted
    private int still;                                         // steps in which he could not move

    CanopyWords(CanopyRules rules) {
        this.rules = rules;
    }

    boolean follow(Session session, String[] w, InputFrame in) {
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        switch (w[0]) {
            case "shrink", "grow" -> {
                boolean done = player.isTiny() == w[0].equals("shrink");
                player.wear(Ability.ACORN_COPTER);
                in.ability = !done;
                return done;
            }
            case "tiny" -> {                                   // tiny x z: like go, and hovers over gaps
                in.jumpHeld = true;
                return Script.steer(session, in, f(w, 1), f(w, 2), 1) || at(p, f(w, 1), f(w, 2)) < .1f;
            }
            case "near" -> {                                   // near x z: like go, but exactly
                in.jumpHeld = true;
                return near(session, in, f(w, 1), f(w, 2)) < .06f;
            }
            case "leap" -> {                                   // leap x z: jumps and hovers exactly there
                in.jump = still++ == 0;
                in.jumpHeld = true;
                near(session, in, f(w, 1), f(w, 2));
                boolean done = still > 8 && player.isGrounded();
                still = done ? 0 : still;
                return done;
            }
            case "hoist" -> {                                  // hoist y: from hook to hook, until he hangs above y
                if (player.getMove() == Move.HOOKED) {
                    float dx = player.getHook().position.x - p.x;
                    float dz = player.getHook().position.z - p.z;
                    in.jump = player.getMoveTime() > .8f && dx * dx + dz * dz < .09f;
                    return player.getHook().position.y > f(w, 1);
                }
                in.ability = still++ % 4 == 1;
                return false;
            }
            case "push" -> {                                   // push x z: goes there until something stops him
                Script.steer(session, in, f(w, 1), f(w, 2), 1);
                still = player.horizontalSpeed() < .1f ? still + 1 : 0;
                boolean stuck = still > 30;
                still = stuck ? 0 : still;
                return stuck;
            }
            case "bait" -> {                                   // stands still until an owl can't turn any more
                return rules.getOwls().stream().anyMatch(Owl::isLocked);
            }
            case "board" -> {                                  // jumps on the nearest ant
                return board(session, in);
            }
            case "ride" -> {                                   // ride z: stays on the ant until there
                board(session, in);
                return Math.abs(p.z - f(w, 1)) < .05f;
            }
            case "carried" -> {                                // carried x z: stays on the ant until there
                board(session, in);
                return at(p, f(w, 1), f(w, 2)) < .15f;
            }
            case "stroll" -> {                                 // stroll x z: walks slowly and steadily
                stroll += (.42f - stroll) * .05f;
                float d = near(session, in, f(w, 1), f(w, 2));
                float share = stroll / Math.max(stroll, FastMath.sqrt(in.moveX * in.moveX + in.moveY * in.moveY));
                in.moveX *= share;
                in.moveY *= share;
                return d < .1f;
            }
            case "carry" -> {                                  // picks up a drop of dew
                stroll = 0;
                in.interact = true;
                return rules.getDrops().stream().anyMatch(CarriedDrop::isCarried);
            }
            case "bees" -> {                                   // bees x z: waits until they are there
                return rules.getSwarms().stream().anyMatch(b -> at(b.getMiddle(), f(w, 1), f(w, 2)) < 1.3f);
            }
            case "bounce" -> {                                 // bounce x z x z: from a drop of dew to a place
                if (still == 0) {
                    near(session, in, f(w, 1), f(w, 2));
                    in.jump = player.isGrounded() && at(p, f(w, 1), f(w, 2)) < .5f;
                    in.jumpHeld = player.getVelocity().y > 0;
                    still = player.toOwnSpeed(player.getVelocity().y) > 14 ? 1 : 0;
                    return false;
                }
                in.jumpHeld = true;
                near(session, in, f(w, 3), f(w, 4));
                boolean done = still++ > 8 && player.isGrounded();
                still = done ? 0 : still;
                return done;
            }
            case "over" -> {                                   // jumps straight up from an ant and lands on it again
                in.jump = onAnt(player) && still == 0;
                in.jumpHeld = player.getVelocity().y > 0;
                Vector3f ahead = ant(p, onAnt(player));
                near(session, in, ahead.x, ahead.z);
                still++;
                boolean done = still > 8 && player.isGrounded();
                still = done ? 0 : still;
                return done;
            }
            case "knight" -> {                                 // knight x z y: tips the soldier over and gets up to a place
                return knight(session, in, new Vector3f(f(w, 1), f(w, 3), f(w, 2)));
            }
            default -> throw new IllegalArgumentException(String.join(" ", w));
        }
    }

    private static float f(String[] w, int i) {
        return Float.parseFloat(w[i]);
    }

    private static float at(Vector3f p, float x, float z) {
        return FastMath.sqrt(FastMath.sqr(p.x - x) + FastMath.sqr(p.z - z));
    }

    /** Steers to a place that is close on his own scale. Returns how far it still is. */
    private static float near(Session session, InputFrame in, float x, float z) {
        Vector3f p = session.getPlayer().getPosition();
        float d = at(p, x, z);
        if (d > .02f) {
            // brakes in time, because he keeps his speed in the air
            Vector3f v = session.getPlayer().getVelocity();
            Vector3f push = new Vector3f((x - p.x) * 8 - v.x * 1.6f, 0, (z - p.z) * 8 - v.z * 1.6f);
            float length = push.length();
            push.multLocal(Math.min(1, length) / Math.max(length, .01f));
            float yaw = session.getCameraYaw();
            in.moveY = push.x * FastMath.sin(yaw) + push.z * FastMath.cos(yaw);
            in.moveX = -push.x * FastMath.cos(yaw) + push.z * FastMath.sin(yaw);
        }
        return d;
    }

    private static boolean onAnt(PlayerBody player) {
        return player.isGrounded() && player.getGround().getVelocity().lengthSquared() > 0;
    }

    private Vector3f ant(Vector3f p, boolean standing) {
        Vector3f ant = null;
        for (AntTrail trail : rules.getTrails()) {
            // on the ant he moves with it, but from the ground or the air he has to aim ahead of it
            for (Vector3f a : trail.getPlaces(standing ? 0 : .2f)) {
                ant = ant == null || a.distanceSquared(p) < ant.distanceSquared(p) ? a : ant;
            }
        }
        return ant;
    }

    /** Gets on the nearest ant, and stays in the middle of its back. */
    private boolean board(Session session, InputFrame in) {
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        Vector3f ant = ant(p, onAnt(player));
        near(session, in, ant.x, ant.z);
        if (onAnt(player)) {
            return true;
        }
        in.jump = player.isGrounded() && at(p, ant.x, ant.z) < .5f;
        in.jumpHeld = !player.isGrounded() && player.getVelocity().y > 0;
        return false;
    }

    private boolean knight(Session session, InputFrame in, Vector3f goal) {
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        Soldier soldier = rules.getSoldiers().get(0);
        Vector3f s = soldier.getPosition();
        float flat = at(p, s.x, s.z);
        boolean high = p.y - s.y > .5f || player.getVelocity().y > 3;
        if (soldier.isFlipped()) {
            if (p.y > goal.y - .4f && player.getVelocity().y > -2 && p.y > s.y + 1.2f) {
                in.jumpHeld = true;
                near(session, in, goal.x, goal.z);
            } else {
                near(session, in, s.x, s.z);
                in.jump = player.isGrounded() && flat < .45f;
                in.jumpHeld = player.getVelocity().y > 0;
            }
        } else if (high && flat < 1.4f) {
            near(session, in, s.x, s.z);
        } else {
            DewDrop best = rules.getDew().stream().min((a, b) -> Float.compare(a.getMiddle().distance(p), b.getMiddle().distance(p))).orElseThrow();
            near(session, in, best.getMiddle().x, best.getMiddle().z);
            in.jump = player.isGrounded() && at(p, best.getMiddle().x, best.getMiddle().z) < .5f;
            in.jumpHeld = player.getVelocity().y > 0;
        }
        return player.isGrounded() && p.y > goal.y - .1f;
    }
}
