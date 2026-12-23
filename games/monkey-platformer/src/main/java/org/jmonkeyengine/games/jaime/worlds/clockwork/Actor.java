package org.jmonkeyengine.games.jaime.worlds.clockwork;

/** Somebody who can work the machines: Jaime himself, or one of his doubles. */
interface Actor {

    /** What he does in this step. */
    Moment now();

    boolean isDouble();
}
