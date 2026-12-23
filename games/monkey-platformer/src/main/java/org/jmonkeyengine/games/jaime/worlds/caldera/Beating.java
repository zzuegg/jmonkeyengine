package org.jmonkeyengine.games.jaime.worlds.caldera;

import org.jmonkeyengine.games.jaime.Session;

/** Something that follows the heart. */
interface Beating {

    /** One simulation step of the heart, before Jaime moves, so that the ground is where he expects it. */
    void beat(Session session, Heart heart);
}
