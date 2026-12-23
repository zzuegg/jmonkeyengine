package org.jmonkeyengine.games.jaime.worlds.mangocove;

import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;

/** The first island, where crab shells are bowled, stacked and ridden. */
public final class MangoCoveRules extends WorldRules {

    @Override
    public Entity create(Session session, Level.Marker marker) {
        return switch (marker.kind()) {
            case "bell" -> new Bell(session, marker);
            case "tower" -> new ShellTower(session, marker);
            case "bowler" -> new BowlerCrab(session, marker);
            case "magpie" -> new MagpieCrab(session, marker);
            default -> null;
        };
    }
}
