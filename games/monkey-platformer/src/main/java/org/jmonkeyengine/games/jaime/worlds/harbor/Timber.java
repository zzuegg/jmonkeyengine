package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/** One plank of a pier. It sleeps deep below, comes up in the light and sinks again a moment after the light is gone. */
final class Timber extends Entity {

    private static final float DEEP = 4.2f;
    private static final float STAYS = .45f;

    private final LightField field;
    private final Vector3f awake;
    private final Vector3f position;
    private final Vector3f previous;
    private final CollisionMesh collision;
    private final float lean;
    private float up;
    private float before;
    private float dark = STAYS;
    private boolean risen;
    private boolean started;

    Timber(Session session, Level.Marker marker, LightField field) {
        this.field = field;
        awake = marker.position().clone();
        position = awake.add(0, -DEEP, 0);
        previous = position.clone();
        lean = FastMath.sin(awake.x * 7 + awake.z * 13);
        Spatial model = marker.node();
        Matrix4f toMesh = new Matrix4f();
        toMesh.setTranslation(awake.negate());
        model.setUserData("collide", true);                     // only the fixed scenery had to leave it out
        collision = CollisionMesh.of(model, toMesh);
        collision.moveTo(position, Quaternion.IDENTITY, 0);
        session.getLevel().getWorld().add(collision);
        model.removeFromParent();
        model.setLocalTranslation(Vector3f.ZERO);
        node.attachChild(model);
    }

    @Override
    public void step(Session session, float dt) {
        dark = field.isLit(awake) ? 0 : dark + dt;
        if (!started) {                                        // what was awake when he left is awake when he comes back
            started = true;
            up = dark == 0 ? 1 : 0;
            risen = up == 1;
        }
        before = up;
        up = FastMath.clamp(up + (dark < STAYS ? 2.6f : -1.5f) * dt, 0, 1);
        previous.set(position);
        // rises a little too high at the end and settles
        float t = up * up * (3 - 2 * up);
        position.y = awake.y - DEEP * (1 - t) + .12f * FastMath.sin(t * FastMath.PI);
        collision.moveTo(position, Quaternion.IDENTITY, dt);
        collision.setEnabled(up > .3f);                        // nobody walks on sleeping timber
        if (up == 1 && !risen) {
            session.getSounds().play(Sounds.Id.LAND, awake, .35f, .2f);
        }
        risen = up == 1;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setCullHint(up == 0 && before == 0 ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
        node.setLocalTranslation(new Vector3f().interpolateLocal(previous, position, alpha));
        float tilt = 1 - FastMath.interpolateLinear(alpha, before, up);
        node.setLocalRotation(new Quaternion().fromAngles(lean * .5f * tilt, 0, (1 - lean) * .4f * tilt));
    }
}
