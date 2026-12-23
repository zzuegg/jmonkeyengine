package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.Arrays;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/**
 * What scripts for this world can say in addition:
 * "rise x z" runs to a glow flower, jumps in it and waits until the wings are open, "paint x y z" flies there, "whirl x z
 * radius y turns" flies around a place, "furl" folds the wings and drops, "fold" folds them and stays on the wind, "land"
 * waits for the ground, "rest" for a full glow, "catch x z" jumps into the wind, "surf x y z" stays on it until he is close
 * to a place, "leap x z" jumps off, and "found" waits until a cloud has been found so often. "seek" flies to where the
 * cloud child is.
 */
final class ScriptWords {

    private final MonasteryRules rules;
    private String[] word;
    private int steps;
    private float turned;
    private float before;
    private float sinceFlap;

    ScriptWords(MonasteryRules rules) {
        this.rules = rules;
    }

    float patience(String word) {
        return switch (word) {
            case "whirl", "seek", "surf", "wait" -> 40;
            default -> 12;
        };
    }

    boolean follow(Session session, String[] w, InputFrame in) {
        PlayerBody body = session.getPlayer();
        if (!Arrays.equals(w, word)) {
            word = w.clone();
            steps = 0;
            turned = 0;
        }
        int n = steps++;
        boolean done = switch (w[0]) {
            case "rise" -> {
                if (body.isGrounded()) {
                    Script.steer(session, in, f(w, 1), f(w, 2), .6f);
                    in.jump = session.getOffer() != null;      // he stands in the flower
                }
                yield body.getMove() == Move.WINGS;
            }
            case "paint" -> {
                Vector3f to = new Vector3f(f(w, 1), f(w, 2), f(w, 3)).subtractLocal(body.getPosition());
                fly(body, in, to);
                yield to.length() < 2 || body.getMove() != Move.WINGS && n > 5;
            }
            case "whirl" -> whirl(body, w, in, n);
            case "seek" -> {
                CloudChild child = (CloudChild) session.getEntities().stream().filter(e -> e instanceof CloudChild).findFirst().orElse(null);
                int round = child == null ? 99 : child.getRound();
                if (child != null) {
                    fly(body, in, child.getMiddle().subtract(body.getPosition()));
                }
                yield round > f(w, 1);
            }
            case "furl" -> {
                in.crouch = n == 0;
                yield body.getMove() != Move.WINGS;
            }
            case "fold" -> {
                in.ability = n == 0;
                yield body.getMove() == Move.WIND;
            }
            case "land" -> body.isGrounded();
            case "rest" -> body.getGlow() > .98f;
            case "catch" -> {
                in.jump = body.isGrounded() && n % 40 == 0;
                in.jumpHeld = true;
                Script.steer(session, in, f(w, 1), f(w, 2), 1);
                yield body.getMove() == Move.WIND;
            }
            case "surf" -> {
                Vector3f to = new Vector3f(f(w, 1), f(w, 2), f(w, 3)).subtractLocal(body.getPosition());
                yield body.getMove() == Move.WIND && to.length() < (w.length > 4 ? f(w, 4) : 2);
            }
            case "leap" -> {
                in.jump = n == 0;
                in.jumpHeld = true;
                Script.steer(session, in, f(w, 1), f(w, 2), 1);
                yield n > 5 && body.isGrounded();
            }
            default -> throw new IllegalArgumentException(String.join(" ", w));
        };
        if (done) {
            word = null;
        }
        return done;
    }

    private boolean whirl(PlayerBody body, String[] w, InputFrame in, int n) {
        float x = body.getPosition().x - f(w, 1);
        float z = body.getPosition().z - f(w, 2);
        float angle = FastMath.atan2(x, z);
        if (n > 0) {
            turned += FastMath.normalize(angle - before, -FastMath.PI, FastMath.PI);
        }
        before = angle;
        float radius = f(w, 3);
        float ahead = angle + .6f;
        Vector3f to = new Vector3f(f(w, 1) + FastMath.sin(ahead) * radius, f(w, 4), f(w, 2) + FastMath.cos(ahead) * radius);
        fly(body, in, to.subtractLocal(body.getPosition()));
        return turned > f(w, 5) * FastMath.TWO_PI || body.getMove() != Move.WINGS && n > 5;
    }

    /** Aims like a careful player, and flaps when it is slow or too low. */
    private void fly(PlayerBody body, InputFrame in, Vector3f to) {
        sinceFlap += Session.STEP;
        if (body.getMove() != Move.WINGS) {
            return;
        }
        float turn = FastMath.normalize(FastMath.atan2(to.x, to.z) - body.getFacing(), -FastMath.PI, FastMath.PI);
        float climb = FastMath.atan2(to.y, FastMath.sqrt(to.x * to.x + to.z * to.z));
        in.moveX = FastMath.clamp(-turn * 2.5f, -1, 1);
        in.moveY = FastMath.clamp((-.09f - climb) / .9f, -1, 1);
        if (sinceFlap > .55f && (climb > .08f && to.y > .6f || body.getVelocity().length() < 7) && body.getGlow() > .12f) {
            in.jump = true;
            sinceFlap = 0;
        }
    }

    private static float f(String[] w, int i) {
        return Float.parseFloat(w[i]);
    }
}
