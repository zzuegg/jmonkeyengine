package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;

/** Something solid that moves without turning, and is shown between two steps. */
final class Solid {

    final Vector3f position = new Vector3f();
    private final Vector3f before = new Vector3f();
    private final Vector3f origin;
    private final Spatial model;
    private final CollisionMesh mesh;

    /** @param model hangs somewhere in the scene, at its first place; it is not part of the fixed scenery */
    Solid(Session session, Spatial model) {
        this.model = model;
        model.setUserData("collide", true);
        position.set(model.getWorldTranslation());
        before.set(position);
        origin = position.subtract(model.getLocalTranslation());
        Matrix4f toMesh = new Matrix4f();
        toMesh.setTranslation(position.negate());
        mesh = CollisionMesh.of(model, toMesh);
        mesh.moveTo(position, Quaternion.IDENTITY, 0);
        session.getLevel().getWorld().add(mesh);
    }

    /** Takes over the position. Call it once in every step, also when it has not moved. */
    void step(float dt) {
        mesh.moveTo(position, Quaternion.IDENTITY, dt);
    }

    /** Remembers where it was. Call it at the start of every step. */
    void begin() {
        before.set(position);
    }

    void show(float alpha) {
        model.setLocalTranslation(new Vector3f().interpolateLocal(before, position, alpha).subtractLocal(origin));
    }

    boolean carries(PlayerBody player) {
        return player.getGround() == mesh;
    }

    void setEnabled(boolean enabled) {
        mesh.setEnabled(enabled);
    }

    void remove(Session session) {
        session.getLevel().getWorld().remove(mesh);
        model.removeFromParent();
    }
}
