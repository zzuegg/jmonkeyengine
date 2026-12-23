package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/** A heavy crate that floats to the nearest working magnet, carries who stands on it, and otherwise goes home. */
public final class MetalCrate extends Entity {

    private static final float SPEED = 4;
    private static final float GAP = 1.5f;                      // from the magnet to the middle of the crate

    private final Vector3f home;
    private final Vector3f place;
    private final Vector3f previous;
    private final Quaternion rotation;
    private final CollisionMesh collision;
    private float speed;
    private boolean pulled;

    public MetalCrate(Session session, Level.Marker marker) {
        home = marker.position();
        place = home.clone();
        previous = home.clone();
        rotation = new Quaternion().fromAngleAxis(marker.yaw(), Vector3f.UNIT_Y);
        Spatial model = session.getAssets().loadModel("Models/MetalCrate/MetalCrate.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        node.updateGeometricState();
        collision = CollisionMesh.of(node, Matrix4f.IDENTITY);
        collision.moveTo(place, rotation, 0);
        session.getLevel().getWorld().add(collision);
        node.setLocalTranslation(place);
        node.setLocalRotation(rotation);
    }

    @Override
    public void step(Session session, float dt) {
        Vector3f goal = home;
        float nearest = Scrap.PULL;
        for (Entity e : session.getEntities()) {
            if (e instanceof Scrap s && s.getGadget() == Scrap.Gadget.MAGNET && s.getPosition().distance(home) < nearest) {
                nearest = s.getPosition().distance(home);
                goal = s.getUp().mult(GAP).addLocal(s.getPosition());
            }
        }
        boolean pull = goal != home;
        if (pull != pulled) {
            pulled = pull;
            speed = 0;
            session.getSounds().pitch(Sounds.Id.BONK, place, pull ? 1.5f : .8f);
        }
        previous.set(place);
        Vector3f d = goal.subtract(place);
        float distance = d.length();
        // starts slowly and brakes before it arrives, so that he can stay on top
        speed = Math.min(Math.min(speed + 5 * dt, SPEED), FastMath.sqrt(2 * 6 * distance) + .02f);
        if (distance <= speed * dt) {
            place.set(goal);
        } else {
            place.addLocal(d.multLocal(speed * dt / distance));
        }
        collision.moveTo(place, rotation, dt);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(previous, place, alpha));
    }
}
