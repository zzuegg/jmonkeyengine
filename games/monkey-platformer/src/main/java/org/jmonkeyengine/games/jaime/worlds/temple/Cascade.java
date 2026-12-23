package org.jmonkeyengine.games.jaime.worlds.temple;

import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** Mist and roar where a waterfall meets the stone. Marker "spray": "width". */
final class Cascade extends Entity {

    Cascade(Session session, Level.Marker marker) {
        session.getEffects().mist(marker.position(), marker.number("width", 2) / 2);
        session.getSounds().loop("waterfall", marker.position().add(0, 3, 0), .4f, 5);
    }

    @Override
    public void step(Session session, float dt) {
        // only to be seen and heard
    }
}
