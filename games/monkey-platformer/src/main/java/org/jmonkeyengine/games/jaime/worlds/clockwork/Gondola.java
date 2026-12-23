package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A seat of the big wheel, which carries whoever stands on it. The marker is at the axle and looks along it.
 * Extras: radius; phase from 0 to 1; period; drop, how far below the rim the seat hangs.
 */
final class Gondola extends Machine {

    private final float radius;
    private final float phase;
    private final float period;
    private final float drop;
    private float time;

    Gondola(Session session, Level.Marker m) {
        super(session, m);
        radius = m.number("radius", 7);
        phase = m.number("phase", 0);
        period = m.number("period", Tape.SECONDS);
        drop = m.number("drop", 0);
        place(0);
        beginStep();
    }

    private void place(float dt) {
        float a = FastMath.TWO_PI * (time / period + phase);
        Vector3f rim = homeTurn.mult(new Vector3f(FastMath.cos(a) * radius, 0, 0));
        moveTo(home.add(rim).addLocal(0, FastMath.sin(a) * radius - drop, 0), homeTurn, dt);
    }

    @Override
    void run(Session session, CarnivalRules rules, float dt) {
        time += dt;
        place(dt);
    }
}
