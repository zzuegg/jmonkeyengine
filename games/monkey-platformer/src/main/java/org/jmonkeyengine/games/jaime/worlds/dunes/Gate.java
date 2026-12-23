package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/** A slab that sinks into the ground when its group is done. Its node in the level is what it looks like. */
final class Gate extends Entity {

    private final DunesRules rules;
    private final String group;
    private final float height;
    private final Spatial model;
    private final Vector3f rest;
    private final CollisionMesh solid;
    private float down;

    Gate(DunesRules rules, Session session, Level.Marker m) {
        this.rules = rules;
        group = m.text("group", "eyes");
        height = m.number("height", 4);
        model = m.node();
        rest = model.getLocalTranslation().clone();
        model.setUserData("collide", true);                      // it is not part of the fixed scenery, but solid
        solid = CollisionMesh.of(model, Matrix4f.IDENTITY);
        session.getLevel().getWorld().add(solid);
    }

    @Override
    public void step(Session session, float dt) {
        if (down >= height || !rules.isOpen(group)) {
            solid.getVelocity().set(0, 0, 0);
            return;
        }
        if (down == 0) {
            session.getSounds().play(Sounds.Id.POUND_HIT, rest, .6f, .05f);
        }
        down = Math.min(height, down + 2.4f * dt);
        solid.moveTo(new Vector3f(0, -down, 0), Quaternion.IDENTITY, dt);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        model.setLocalTranslation(rest.x, rest.y - down, rest.z);
    }
}
