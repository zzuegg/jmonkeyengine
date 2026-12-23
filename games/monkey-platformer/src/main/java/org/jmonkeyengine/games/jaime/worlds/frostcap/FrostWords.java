package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.Arrays;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/**
 * What scripts for this world can say in addition. "scoop" makes a snowball, "drop" puts it down. "push x z" rolls the
 * nearest ball to a place, and "push x z 1.2" stops as soon as the ball is that big.
 * "grow 1.2 x0 z0 x1 z1" rolls it round and round in a rectangle until it is that big. "mount" gets on top of the ball,
 * "ride x z" rolls it from there, and "off x z" jumps off. "throw Kind" hits the nearest imp or porcupine with a small
 * ball. "stack" puts the ball in his hands onto the big one, "up x z" lets the snow monkey throw him to a place, and
 * "rise y x z" waits in the steam until he is so high and leaves it. "until thing" waits until a quest is
 * done, "race" goes down the mountain against Dash ("race slow" without the
 * stripes, "race hop" over every ball, "race bump" into every ball), "melt .8" until the ball is that small, and "hunt thing" rolls the ball over imps until the quest is done.
 */
final class FrostWords {

    private final FrostRules rules;
    private String[] word;
    private int steps;
    private boolean flew;
    private Snowball ball;
    private float angle;                                        // of "grow"
    private float turned;

    FrostWords(FrostRules rules) {
        this.rules = rules;
    }

    static float patience(String word) {
        return switch (word) {
            case "push", "until", "hunt" -> 30;
            case "race" -> 45;
            case "grow" -> 60;
            case "ride" -> 16;
            default -> 12;
        };
    }

    boolean follow(Session session, String[] w, InputFrame in) {
        PlayerBody body = session.getPlayer();
        if (!Arrays.equals(w, word)) {
            word = w.clone();
            steps = 0;
            flew = false;
            turned = 0;
            ball = nearest(body);
        }
        int n = steps++;
        boolean done = switch (w[0]) {
            case "scoop", "drop" -> {
                in.interact = n == 1;
                yield n > 8;
            }
            case "push" -> push(session, w, in);
            case "grow" -> grow(session, w, in);
            case "mount" -> mount(session, in);
            case "ride" -> {
                yield !ball.isRidden() || Script.steer(session, in, f(w, 1), f(w, 2), 1) && (w.length < 4 || ball.getVelocity().length() < f(w, 3));
            }
            case "off" -> {
                in.jump = n == 0;
                in.jumpHeld = true;
                Script.steer(session, in, f(w, 1), f(w, 2), 1);
                yield n > 5 && body.isGrounded();
            }
            case "throw" -> {
                Vector3f at = w[1].equals("Porcupine") ? rules.getPorcupines().get(0).getPlace() : imp(body.getPosition()).getPlace();
                Script.steer(session, in, at.x, at.z, n < 20 ? .3f : .05f);
                in.attack = n == 24;
                yield n > 60;
            }
            case "stack" -> {
                Vector3f b = ball.getPosition();
                float gap = flat(b, body.getPosition()) - ball.getRadius();
                if (gap > .8f) {
                    Script.steer(session, in, b.x, b.z, .5f);
                    steps = 1;
                }
                in.interact = n == 6;
                yield n > 14;
            }
            case "up" -> {
                in.interact = n == 2;
                if (body.getVelocity().y > 12) {
                    flew = true;
                }
                if (flew) {
                    in.jumpHeld = true;
                    // straight up first, so that he passes the edge
                    if (body.getVelocity().y < 8) {
                        Script.steer(session, in, f(w, 1), f(w, 2), 1);
                    }
                }
                yield flew && body.isGrounded();
            }
            case "rise" -> {
                if (body.getPosition().y >= f(w, 1)) {
                    flew = true;
                }
                if (flew) {
                    Script.steer(session, in, f(w, 2), f(w, 3), 1);
                }
                yield flew && body.isGrounded();
            }
            case "melt" -> ball == null || ball.isRemoved() || ball.getRadius() <= f(w, 1);
            case "hunt" -> {
                FrostImp prey = imp(ball == null ? body.getPosition() : ball.getPosition());
                if (prey != null && !session.getQuests().isComplete(w[1])) {
                    push(session, new String[] {"push", String.valueOf(prey.getPlace().x), String.valueOf(prey.getPlace().z)}, in);
                }
                yield session.getQuests().isComplete(w[1]);
            }
            case "race" -> {
                TrayRace race = rules.getRace();
                boolean over = race.isOver() && n > 120;
                if (!over) {
                    race.play(session, in, w.length < 2 ? "" : w[1]);
                }
                yield over;
            }
            case "until" -> session.getQuests().isComplete(w[1]);
            default -> throw new IllegalArgumentException(String.join(" ", w));
        };
        if (done) {
            word = null;
        }
        return done;
    }

    private FrostImp imp(Vector3f to) {
        FrostImp best = null;
        for (FrostImp i : rules.getImps()) {
            if (i.isFree() && (best == null || i.getPlace().distance(to) < best.getPlace().distance(to))) {
                best = i;
            }
        }
        return best;
    }

    private Snowball nearest(PlayerBody body) {
        Snowball best = null;
        for (Snowball b : rules.getBalls()) {
            if (b != rules.getHeld() && b.getOwner() == null && b.getState() == Snowball.State.FREE
                    && (best == null || gap(b, body) < gap(best, body))) {
                best = b;
            }
        }
        return best;
    }

    private static float gap(Snowball b, PlayerBody body) {
        return b.getPosition().distance(body.getPosition()) - b.getRadius();
    }

    private static float flat(Vector3f a, Vector3f b) {
        return FastMath.sqrt((a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z));
    }

    private boolean push(Session session, String[] w, InputFrame in) {
        if (ball == null || ball.isRemoved() || ball.getState() != Snowball.State.FREE) {
            return true;                                       // it broke, or it sits in a hole
        }
        Vector3f p = session.getPlayer().getPosition();
        Vector3f b = ball.getPosition();
        Vector3f to = new Vector3f(f(w, 1) - b.x, 0, f(w, 2) - b.z);
        float far = to.length();
        boolean past = far < 1.6f && ball.getVelocity().dot(to) < 0;
        if (far < .5f || past || w.length > 3 && ball.getRadius() >= f(w, 3)) {
            return true;
        }
        to.divideLocal(far);
        float px = b.x - p.x;
        float pz = b.z - p.z;
        float d = Math.max(.01f, FastMath.sqrt(px * px + pz * pz));
        float behind = (px * to.x + pz * to.z) / d;
        if (ball.isPushed() || behind > .75f) {
            // turns with the ball, and aims a bit past the place, so that small errors do not grow
            float now = FastMath.atan2(px, pz);
            float turn = FastMath.normalize(FastMath.atan2(to.x, to.z) - now, -FastMath.PI, FastMath.PI);
            now += FastMath.clamp(turn * 1.8f, -1.3f, 1.3f);
            steer(session, in, FastMath.sin(now), FastMath.cos(now), 1);
        } else {
            // walks around it to its other side
            float side = px * to.z - pz * to.x > 0 ? 1 : -1;
            if (steps % 240 > 170) {
                steer(session, in, px, pz, 1);                 // it is stuck at a wall: the tail gets it out
                in.attack = steps % 240 == 225;
                return false;
            }
            float tight = FastMath.clamp((d - ball.getRadius() - 1.0f) * 1.6f, -1, 1);
            steer(session, in, -pz / d * -side + px / d * tight, px / d * -side + pz / d * tight, 1);
        }
        return false;
    }

    /** Goes round and round in a rectangle, along a narrower way in every other round. */
    private boolean grow(Session session, String[] w, InputFrame in) {
        if (ball == null || ball.isRemoved() || ball.getRadius() >= f(w, 1)) {
            return true;
        }
        float mx = (f(w, 2) + f(w, 4)) / 2;
        float mz = (f(w, 3) + f(w, 5)) / 2;
        float hx = Math.abs(f(w, 4) - f(w, 2)) / 2;
        float hz = Math.abs(f(w, 5) - f(w, 3)) / 2;
        Vector3f b = ball.getPosition();
        float now = FastMath.atan2((b.x - mx) / hx, (b.z - mz) / hz);
        turned += Math.abs(FastMath.normalize(now - angle, -FastMath.PI, FastMath.PI));
        angle = now;
        float narrow = 1 - .3f * ((int) (turned / FastMath.TWO_PI) % 3);
        push(session, new String[] {"push", String.valueOf(mx + hx * narrow * FastMath.sin(now + .7f)),
            String.valueOf(mz + hz * narrow * FastMath.cos(now + .7f))}, in);
        return false;
    }

    private boolean mount(Session session, InputFrame in) {
        PlayerBody body = session.getPlayer();
        if (ball.isRidden()) {
            return true;
        }
        in.jump = ball.isPushed();
        steer(session, in, ball.getPosition().x - body.getPosition().x, ball.getPosition().z - body.getPosition().z, 1);
        return false;
    }

    private static void steer(Session session, InputFrame in, float x, float z, float effort) {
        float yaw = session.getCameraYaw();
        float d = Math.max(.01f, FastMath.sqrt(x * x + z * z));
        in.moveY = (x * FastMath.sin(yaw) + z * FastMath.cos(yaw)) / d * effort;
        in.moveX = (z * FastMath.sin(yaw) - x * FastMath.cos(yaw)) / d * effort;
    }

    private static float f(String[] w, int i) {
        return Float.parseFloat(w[i]);
    }
}
