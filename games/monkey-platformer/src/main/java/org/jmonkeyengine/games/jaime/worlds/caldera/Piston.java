package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A basalt column that moves in the first half of a beat, at an even speed. Jumping off while it rises adds its
 * speed to the jump, and at a racing heart it is twice as fast. Columns that move sideways work as drawers.
 *
 * <p>Marker "piston": x, y, z are the way it moves, "pattern" says where it is on each beat.
 */
final class Piston extends Entity implements Beating {

    private final Spatial model;
    private final Pattern pattern;
    private final Vector3f start;
    private final Vector3f way;
    private final Vector3f offset;
    private final CollisionMesh collision;
    private final Vector3f before = new Vector3f();
    private final Vector3f now = new Vector3f();
    private final boolean rises;
    private float tremble;
    private float heat;

    Piston(Session session, Level.Marker marker) {
        model = marker.node();
        pattern = new Pattern(marker.text("pattern", "01"));
        start = marker.position().clone();
        way = new Vector3f(marker.number("x", 0), marker.number("y", 0), marker.number("z", 0));
        rises = way.y > 0;
        offset = model.getLocalTranslation().subtract(start);
        model.setUserData("collide", true);                    // it was kept out of the fixed scenery
        collision = CollisionMesh.of(model, new Matrix4f(1, 0, 0, -start.x, 0, 1, 0, -start.y, 0, 0, 1, -start.z, 0, 0, 0, 1));
        now.set(start);
        collision.moveTo(now, Quaternion.IDENTITY, 0);
        session.getLevel().getWorld().add(collision);
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry g && Looks.VEIN.equals(g.getMaterial().getName())) {
                Material own = g.getMaterial().clone();        // its edge says when this one moves
                own.setName("Edge of a piston");
                g.setMaterial(own);
            }
        });
    }

    @Override
    public void beat(Session session, Heart heart) {
        float from = pattern.at(heart.getBeat() - 1);
        float to = pattern.at(heart.getBeat());
        before.set(now);
        now.set(way).multLocal(from + (to - from) * Math.min(1, heart.getPhase() * 2)).addLocal(start);
        collision.moveTo(now, Quaternion.IDENTITY, Session.STEP);
        // it shivers before it moves
        tremble = pattern.changesAfter(heart.getBeat()) ? Math.max(0, heart.getPhase() * 2 - 1) : 0;
        boolean soon = pattern.at(heart.getBeat() + 1) > to;
        heat = soon ? .3f + 2.4f * heart.getPhase() * heart.getPhase() : to > from ? 2.7f * (1 - heart.getPhase()) + .3f : .25f;
        if (heart.isBeat() && rises && to > from && session.getPlayer().getPosition().distanceSquared(now) < 900) {
            session.getSounds().play(Sounds.Id.POUND_HIT, now, .25f, .03f);
            session.getEffects().dust(now, 3, 1, new ColorRGBA(.5f, .42f, .38f, .5f));
        }
    }

    @Override
    public void step(Session session, float dt) {
        // moves with the heart, before Jaime does
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        Vector3f p = new Vector3f().interpolateLocal(before, now, alpha).addLocal(offset);
        p.x += tremble * .025f * FastMath.sin(session.getTime() * 90);
        model.setLocalTranslation(p);
        Looks.heat(model, heat);
    }
}
