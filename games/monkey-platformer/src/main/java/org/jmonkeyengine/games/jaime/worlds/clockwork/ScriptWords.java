package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.FastMath;
import java.util.Arrays;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/**
 * What scripts for this world can say in addition: "beat period moment" waits for a moment that comes again and again,
 * "back x z" turns his back to a place and flips there, and "ride x z" waits to be thrown and then steers.
 */
final class ScriptWords {

    private String[] word;
    private int steps;
    private boolean flew;

    boolean follow(Session session, String[] w, InputFrame in) {
        PlayerBody body = session.getPlayer();
        if (!Arrays.equals(w, word)) {
            word = w;
            steps = 0;
        }
        int n = steps++;
        boolean done;
        switch (w[0]) {
            case "beat" -> {
                float late = (session.getTime() - Float.parseFloat(w[2])) % Float.parseFloat(w[1]);
                done = late >= 0 && late < Session.STEP * 1.5f;
            }
            case "back" -> {
                in.crouchHeld = n < 42;
                in.jump = n == 40;
                in.jumpHeld = true;
                steer(session, w, in, n < 40 ? -1 : 1);
                done = n > 44 && body.isGrounded();
            }
            case "ride" -> {
                boolean flying = body.getVelocity().y > 15 || !body.isGrounded();
                if (flying) {
                    steer(session, w, in, 1);
                    flew = true;
                }
                done = flew && body.isGrounded();
            }
            default -> throw new IllegalArgumentException(String.join(" ", w));
        }
        if (done) {
            word = null;
            flew = false;
        }
        return done;
    }

    private void steer(Session session, String[] w, InputFrame in, float sign) {
        PlayerBody body = session.getPlayer();
        float yaw = session.getCameraYaw();
        float dx = Float.parseFloat(w[1]) - body.getPosition().x;
        float dz = Float.parseFloat(w[2]) - body.getPosition().z;
        float d = FastMath.sqrt(dx * dx + dz * dz);
        if (d > .35f) {
            float effort = sign * Math.min(1, .25f + d * .5f) / d;
            float sin = FastMath.sin(yaw);
            float cos = FastMath.cos(yaw);
            in.moveY = (dx * sin + dz * cos) * effort;
            in.moveX = (dz * sin - dx * cos) * effort;
        }
    }
}
