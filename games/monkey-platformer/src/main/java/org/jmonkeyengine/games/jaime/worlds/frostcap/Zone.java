package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A box in which there is no snow on the ground, and in which snow may melt.
 *
 * <p>Marker "bare" or "warm" in the middle of the box: its size "x", "y" and "z", and for a warm one the "heat", which
 * is how much a ball's radius shrinks per second.
 */
record Zone(Vector3f middle, float x, float y, float z, float heat) {

    static Zone of(Level.Marker m) {
        return new Zone(m.position(), m.number("x", 4) / 2, m.number("y", 4) / 2, m.number("z", 4) / 2,
                m.kind().equals("warm") ? m.number("heat", .15f) : 0);
    }

    boolean contains(Vector3f p) {
        return Math.abs(p.x - middle.x) <= x && Math.abs(p.y - middle.y) <= y && Math.abs(p.z - middle.z) <= z;
    }
}
