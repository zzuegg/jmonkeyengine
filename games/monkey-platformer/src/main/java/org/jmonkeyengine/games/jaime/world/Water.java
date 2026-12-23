package org.jmonkeyengine.games.jaime.world;

import com.jme3.math.Vector3f;

/**
 * A body of water that Jaime can swim in, apart from the sea. It may lie against a wall or hang from a ceiling, and it
 * can move. World rules add theirs to {@link Level#getWaters()}.
 */
public interface Water {

    /** True if a point is in the water. */
    boolean contains(Vector3f point);

    /** The direction from its bed to its surface at a point; up for a pond, down for water on a ceiling. A unit vector. */
    Vector3f getOut(Vector3f point);

    /** How far a point is below the surface, measured against {@link #getOut}. */
    float getDepth(Vector3f point);

    /** How deep the water is from its surface to its bed. */
    float getThickness();

    /** Moves a point that is about to leave through a side back into the water. The surface and the bed are no sides. */
    void hold(Vector3f point);

    /** How the water itself moves at a point. */
    void getFlow(Vector3f point, Vector3f store);

    /** True while it carries everything along to another place, so that nobody can swim. */
    boolean isRushing();
}
