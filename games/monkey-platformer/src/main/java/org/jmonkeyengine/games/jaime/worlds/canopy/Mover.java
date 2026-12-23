package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;

/** Something solid that moves. It runs before Jaime does, so that he stands on it firmly. */
abstract class Mover extends Entity {

    private final Spatial body;
    private final CollisionMesh solid;
    private final Vector3f parentOffset;
    private final Vector3f before = new Vector3f();
    private final Vector3f now = new Vector3f();
    private final Quaternion turnBefore = new Quaternion();
    private final Quaternion turnNow = new Quaternion();

    /** @param body what is drawn and solid, already in the scene; the level must have left it out with "collide" = false */
    Mover(Session session, Spatial body) {
        this.body = body;
        body.setUserData("collide", true);
        solid = CollisionMesh.of(body, body.getLocalToWorldMatrix(new Matrix4f()).invert());
        parentOffset = body.getWorldTranslation().subtract(body.getLocalTranslation());
        now.set(body.getWorldTranslation());
        turnNow.set(body.getWorldRotation());
        before.set(now);
        turnBefore.set(turnNow);
        solid.moveTo(now, turnNow, 0);
        session.getLevel().getWorld().add(solid);
    }

    /** One simulation step, before Jaime moves. */
    abstract void run(Session session, float dt);

    final void moveTo(Vector3f place, Quaternion turn, float dt) {
        before.set(now);
        turnBefore.set(turnNow);
        now.set(place);
        turnNow.set(turn);
        solid.moveTo(now, turnNow, dt);
    }

    final Vector3f place() {
        return now;
    }

    final Quaternion turn() {
        return turnNow;
    }

    final CollisionMesh solid() {
        return solid;
    }

    final Spatial body() {
        return body;
    }

    @Override
    public Vector3f getMiddle() {
        return now;
    }

    @Override
    public void step(Session session, float dt) {
        // see run
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        body.setLocalTranslation(new Vector3f().interpolateLocal(before, now, alpha).subtractLocal(parentOffset));
        body.setLocalRotation(new Quaternion().slerp(turnBefore, turnNow, alpha));
    }
}
