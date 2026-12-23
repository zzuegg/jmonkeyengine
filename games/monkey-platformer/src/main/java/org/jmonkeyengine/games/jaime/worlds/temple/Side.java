package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.Vector3f;
import java.util.Locale;

/** A face of a hall that water can lie against. */
enum Side {
    DOWN(1, false), UP(1, true), WEST(0, false), EAST(0, true), SOUTH(2, false), NORTH(2, true);

    /** 0 for x, 1 for y, 2 for z. */
    final int axis;
    /** True for the face at the larger coordinate. */
    final boolean far;
    /** From the face into the hall, so from the bed of the water to its surface. */
    final Vector3f out = new Vector3f();

    Side(int axis, boolean far) {
        this.axis = axis;
        this.far = far;
        out.set(axis, far ? -1 : 1);
    }

    static Side of(String name) {
        return valueOf(name.trim().toUpperCase(Locale.ROOT));
    }
}
