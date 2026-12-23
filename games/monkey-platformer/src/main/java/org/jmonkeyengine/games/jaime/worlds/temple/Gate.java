package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/** What is below the marker "gate" moves by "x", "y", "z" once its "group" is done. */
final class Gate extends Entity {

    private static final float SECONDS = 1.6f;

    private final Vector3f home;
    private final Vector3f way;
    private final String group;
    private final CollisionMesh collision;
    private float open;
    private float before;

    Gate(Session session, Level.Marker m) {
        home = m.position().clone();
        way = new Vector3f(m.number("x", 0), m.number("y", 4), m.number("z", 0));
        group = m.text("group", "gate");
        Node there = (Node) m.node();
        Matrix4f toMesh = new Matrix4f();
        toMesh.setTranslation(home.negate());
        there.setUserData("collide", true);
        collision = CollisionMesh.of(there, toMesh);
        there.setUserData("collide", false);
        collision.moveTo(home, Quaternion.IDENTITY, 0);
        session.getLevel().getWorld().add(collision);
        while (there.getQuantity() > 0) {
            node.attachChild(there.getChild(0));
        }
        node.setLocalTranslation(home);
        node.setLocalRotation(m.rotation());
    }

    @Override
    public void step(Session session, float dt) {
        before = open;
        if (open < 1 && session.getQuests().isComplete(group)) {
            if (open == 0) {
                session.getSounds().pitch(Sounds.Id.SKID, home, .5f);
            }
            open = Math.min(1, open + dt / SECONDS);
            collision.moveTo(home.add(way.mult(ease(open))), Quaternion.IDENTITY, dt);
        }
    }

    private static float ease(float t) {
        return t * t * (3 - 2 * t);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(home.add(way.mult(ease(before + (open - before) * alpha))));
    }
}
