package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A pad that rings a bell when it is pounded. When every pad with the same signal rang at almost the same time,
 * the signal stays on for good. Extras: signal, pitch, radius.
 */
final class Striker extends Machine {

    static final float TOGETHER = 1;

    private final String signal;
    private final float pitch;
    private final float radius;
    private float since = 99;

    Striker(Session session, Level.Marker m) {
        super(session, m);
        signal = m.text("signal", "");
        pitch = m.number("pitch", 1);
        radius = m.number("radius", 1.1f);
    }

    String getSignal() {
        return signal;
    }

    /** True for a moment after it was struck. */
    boolean isRinging() {
        return since < TOGETHER;
    }

    @Override
    void run(Session session, CarnivalRules rules, float dt) {
        since += dt;
        for (Actor a : rules.getActors()) {
            Vector3f p = a.now().position();
            float dx = p.x - home.x;
            float dz = p.z - home.z;
            if (a.now().pounds() && dx * dx + dz * dz < radius * radius && Math.abs(p.y - home.y) < .5f) {
                since = 0;
                session.getSounds().pitch(Sounds.Id.CHECKPOINT, home, pitch);
                session.getEffects().ring(home, 3, new ColorRGBA(1, .8f, .3f, .9f));
                rules.struck(signal);
            }
        }
        moveTo(home.add(0, -.12f * Math.max(0, 1 - since * 4), 0), homeTurn, dt);
    }
}
