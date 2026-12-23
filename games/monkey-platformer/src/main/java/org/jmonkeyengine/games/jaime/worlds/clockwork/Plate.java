package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.Level;

/** A floor plate that gives its signal for as long as somebody stands on it. Extras: signal, radius. */
final class Plate extends Machine {

    private static final float TRAVEL = .10f;

    private final String signal;
    private final float radius;
    private float down;
    private boolean pressed;

    Plate(Session session, Level.Marker m) {
        super(session, m);
        signal = m.text("signal", "");
        radius = m.number("radius", 1);
    }

    @Override
    void run(Session session, CarnivalRules rules, float dt) {
        boolean stood = false;
        for (Actor a : rules.getActors()) {
            Vector3f p = a.now().position();
            float dx = p.x - home.x;
            float dz = p.z - home.z;
            stood |= a.now().grounded() && dx * dx + dz * dz < radius * radius && Math.abs(p.y - home.y) < .35f;
        }
        if (stood != pressed) {
            pressed = stood;
            session.getSounds().pitch(Sounds.Id.MENU, home, stood ? 1.2f : .8f);
        }
        if (stood) {
            rules.signal(signal);
        }
        down += Math.max(-dt * 1.2f, Math.min(dt * 1.2f, (stood ? TRAVEL : 0) - down));
        moveTo(home.add(0, -down, 0), homeTurn, dt);
    }
}
