package org.jmonkeyengine.games.jaime.worlds.clockwork;

import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.world.Level;

/** Opens while its signal is given, and falls shut soon after. Extras: signal, rise, seconds. */
final class Door extends Machine {

    private final String signal;
    private final float rise;
    private final float seconds;
    private float open;

    Door(Session session, Level.Marker m) {
        super(session, m);
        signal = m.text("signal", "");
        rise = m.number("rise", 2.6f);
        seconds = m.number("seconds", .4f);
    }

    @Override
    void run(Session session, CarnivalRules rules, float dt) {
        open = Math.max(0, Math.min(1, open + (rules.isGiven(signal) ? dt : -dt) / seconds));
        moveTo(home.add(0, rise * open * open * (3 - 2 * open), 0), homeTurn, dt);
    }
}
