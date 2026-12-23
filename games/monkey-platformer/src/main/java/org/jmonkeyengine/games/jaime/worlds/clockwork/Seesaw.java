package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A springboard for two. A pound on the raised end throws whoever stands on the low end over it, along the +Z of
 * the marker. It always swings back, so a double finds it the way Jaime did. Extras: up and out, the speeds.
 */
final class Seesaw extends Machine {

    private static final float TILT = 12 * FastMath.DEG_TO_RAD;

    private final float up;
    private final float out;
    private float since = 9;

    Seesaw(Session session, Level.Marker m) {
        super(session, m);
        up = m.number("up", 20);
        out = m.number("out", 7);
        tilt(TILT, 0);
    }

    private void tilt(float angle, float dt) {
        moveTo(home, homeTurn.mult(new Quaternion().fromAngleAxis(-angle, Vector3f.UNIT_X)), dt);
    }

    @Override
    void run(Session session, CarnivalRules rules, float dt) {
        since += dt;
        if (since > .8f) {
            for (Actor a : rules.getActors()) {
                Vector3f p = local(a.now().position());
                if (a.now().pounds() && p.z > .4f && on(p)) {
                    since = 0;
                    launch(session);
                    break;
                }
            }
        }
        float back = FastMath.clamp((since - .5f) / .5f, 0, 1);
        float down = FastMath.clamp(since / .12f, 0, 1);
        tilt(TILT * (1 - 2 * down * (1 - back * back * (3 - 2 * back))), dt);
    }

    private void launch(Session session) {
        PlayerBody jaime = session.getPlayer();
        session.getSounds().pitch(Sounds.Id.BONK, home, .7f);
        Vector3f p = local(jaime.getPosition());
        if (session.isPlaying() && jaime.isGrounded() && p.z < -.4f && on(p)) {
            jaime.bounce(true);
            Vector3f v = homeTurn.mult(new Vector3f(0, up, out));
            jaime.getVelocity().set(v);
            session.getSounds().play(Sounds.Id.BIG_JUMP, home);
            session.getEffects().ring(jaime.getPosition(), 2, new ColorRGBA(1, .85f, .4f, .8f));
        }
    }

    private Vector3f local(Vector3f p) {
        return homeTurn.inverse().mult(p.subtract(home));
    }

    private static boolean on(Vector3f p) {
        return Math.abs(p.x) < 1.1f && Math.abs(p.z) < 3 && Math.abs(p.y) < 1.4f;
    }
}
