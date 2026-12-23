package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** Something that turns evenly and that nobody can touch. Extras: period, negative to turn the other way. */
final class Turning extends Entity {

    private final Spatial body;
    private final Quaternion home;
    private final Vector3f axis;
    private final float period;
    private float time;

    /** @param axis in the coordinates of the marker */
    Turning(Level.Marker m, Vector3f axis) {
        body = m.node();
        home = m.rotation().clone();
        this.axis = axis;
        period = m.number("period", Tape.SECONDS);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float angle = FastMath.TWO_PI * ((time - (1 - alpha) * Session.STEP) / period % 1);
        body.setLocalRotation(home.mult(new Quaternion().fromAngleAxis(angle, axis)));
    }
}
