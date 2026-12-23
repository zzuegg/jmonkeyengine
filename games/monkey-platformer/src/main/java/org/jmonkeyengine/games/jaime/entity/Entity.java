package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.jmonkeyengine.games.jaime.Session;

/** Something that lives in a level. Steps with the simulation and is shown between two steps. */
public abstract class Entity {

    protected final Node node = new Node(getClass().getSimpleName());
    private boolean removed;

    /** One simulation step. */
    public abstract void step(Session session, float dt);

    /** Called once per picture. */
    public void show(Session session, float alpha, float tpf) {
        // most things have nothing extra to show
    }

    /** The Chest Drum was played nearby. */
    public void drummed(Session session, Vector3f from, float radius) {
        // most things do not care
    }

    public void remove() {
        removed = true;
        node.removeFromParent();
    }

    public boolean isRemoved() {
        return removed;
    }

    public Node getNode() {
        return node;
    }
}
