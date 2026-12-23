package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A moving part of the carnival. Machines run before Jaime does, so that he stands on them firmly. The node of
 * the marker holds what is drawn and what is solid, and needs the extra "collide" = false because it moves.
 */
abstract class Machine extends Entity {

    protected final Spatial body;
    protected final Vector3f home;
    protected final Quaternion homeTurn;
    private final CollisionMesh solid;
    private final Vector3f before = new Vector3f();
    private final Vector3f now = new Vector3f();
    private final Quaternion turnBefore = new Quaternion();
    private final Quaternion turnNow = new Quaternion();

    Machine(Session session, Level.Marker marker) {
        body = marker.node();
        home = marker.position().clone();
        homeTurn = marker.rotation().clone();
        now.set(home);
        turnNow.set(homeTurn);
        body.setUserData("collide", true);
        Matrix4f toMesh = body.getLocalToWorldMatrix(new Matrix4f()).invert();
        solid = CollisionMesh.of(body, toMesh);
        solid.moveTo(home, homeTurn, 0);
        session.getLevel().getWorld().add(solid);
    }

    /** One simulation step, before Jaime moves. */
    abstract void run(Session session, CarnivalRules rules, float dt);

    protected final void moveTo(Vector3f place, Quaternion turn, float dt) {
        now.set(place);
        turnNow.set(turn);
        solid.moveTo(place, turn, dt);
    }

    protected final Vector3f place() {
        return now;
    }

    /** Remembers the last step for drawing. Called before run. */
    final void beginStep() {
        before.set(now);
        turnBefore.set(turnNow);
    }

    @Override
    public final void step(Session session, float dt) {
        // see run
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        body.setLocalTranslation(new Vector3f().interpolateLocal(before, now, alpha));
        body.setLocalRotation(new Quaternion().slerp(turnBefore, turnNow, alpha));
    }
}
