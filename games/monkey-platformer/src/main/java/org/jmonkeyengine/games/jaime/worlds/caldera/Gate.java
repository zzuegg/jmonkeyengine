package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/** Bars that sink into the ground when a riddle is solved. Marker "gate": "group", "y" (how far it moves). */
final class Gate extends Entity {

    private static final float SPEED = 1.6f;

    private final Vector3f at;
    private final Spatial model;
    private final CollisionMesh collision;
    private final String group;
    private final float way;
    private float moved;
    private float before;

    Gate(Session session, Level.Marker marker) {
        at = marker.position().clone();
        model = marker.node();
        group = marker.text("group", "plates");
        way = marker.number("y", -3);
        session.getQuests().add(group, false);
        collision = solid(session, model, at);
    }

    /** The shape of a model that the scenery left out, because it moves. */
    static CollisionMesh solid(Session session, Spatial model, Vector3f at) {
        model.setUserData("collide", true);
        Matrix4f toMesh = new Matrix4f();
        toMesh.setTranslation(at.negate());
        CollisionMesh mesh = CollisionMesh.of(model, toMesh);
        mesh.moveTo(at, Quaternion.IDENTITY, 0);
        session.getLevel().getWorld().add(mesh);
        return mesh;
    }

    @Override
    public void step(Session session, float dt) {
        before = moved;
        if (session.getQuests().isComplete(group) && moved < Math.abs(way)) {
            if (moved == 0) {
                session.getSounds().pitch(Sounds.Id.POUND_HIT, at, .7f);
            }
            moved = Math.min(Math.abs(way), moved + SPEED * dt);
            collision.moveTo(at.add(0, Math.signum(way) * moved, 0), Quaternion.IDENTITY, dt);
            if (session.random() < .3f) {
                session.getEffects().dust(at, 2, 1.5f, new ColorRGBA(.45f, .4f, .4f, .6f));
            }
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        model.setLocalTranslation(at.x, at.y + Math.signum(way) * (before + (moved - before) * alpha), at.z);
    }
}
