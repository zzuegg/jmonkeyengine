package org.jmonkeyengine.games.jaime.world;

import com.jme3.math.Vector3f;

/** A place that the Tail Hook can hold on to. It may move. */
public final class Hook {

    public final Vector3f position;
    /** From how far it can be caught. */
    public final float reach;

    public Hook(Vector3f position, float reach) {
        this.position = position;
        this.reach = reach;
    }
}
