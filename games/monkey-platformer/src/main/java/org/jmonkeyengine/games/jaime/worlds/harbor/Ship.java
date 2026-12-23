package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.World;

/** The boat to Big Pinch's beach. It rocks at its berth until enough lanterns are home. */
final class Ship extends Entity {

    private static final int LANTERNS = 12;
    private static final float NEAR = 4.2f;

    private final Spatial model;
    private final Vector3f at;
    private final String level;

    Ship(Level.Marker marker) {
        model = marker.node();
        at = marker.position().clone();
        level = marker.text("world", "BigPinch");
    }

    @Override
    public void step(Session session, float dt) {
        Vector3f p = session.getPlayer().getPosition();
        if (session.isPlaying() && FastMath.sqr(p.x - at.x) + FastMath.sqr(p.z - at.z) < NEAR * NEAR) {
            World world = World.of(level);
            if (session.getGame().getLanternCount() < LANTERNS) {
                session.offer("The boat needs " + LANTERNS + " lanterns", null);
            } else if (world == null || !world.isAvailable(session.getAssets())) {
                session.offer("The tide is still too low", null);
            } else if (session.getPlayer().isGrounded()) {
                session.offer("Sail to " + world.getTitle(), () -> session.travel(world));
            }
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        model.setLocalTranslation(at.x, at.y + .04f * FastMath.sin(session.getTime() * .9f), at.z);
    }
}
