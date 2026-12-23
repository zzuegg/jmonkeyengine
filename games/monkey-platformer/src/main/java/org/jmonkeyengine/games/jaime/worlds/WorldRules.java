package org.jmonkeyengine.games.jaime.worlds;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * What is special about one world. Every world has its own package below this one, so that worlds can be
 * built at the same time without editing each other's files.
 */
public class WorldRules {

    /** For levels without anything special. */
    public static final WorldRules NONE = new WorldRules();

    /** Finds the rules of a level by its name. */
    public static WorldRules of(String level) {
        return switch (level) {
            default -> NONE;
        };
    }

    /**
     * Makes the entity for a kind of marker that the game itself does not know.
     *
     * @return the entity, or null if this world does not know it either
     */
    public Entity create(Session session, Level.Marker marker) {
        return null;
    }

    /** Called once, after everything in the level was made. */
    public void start(Session session) {
        // nothing special
    }

    /** One simulation step, before Jaime and the entities move. */
    public void step(Session session, float dt) {
        // nothing special
    }

    /** The Chest Drum was played. */
    public void drummed(Session session, Vector3f from, float radius) {
        // nothing special
    }

    /** Called once per picture. */
    public void show(Session session, float alpha, float tpf) {
        // nothing special
    }
}
