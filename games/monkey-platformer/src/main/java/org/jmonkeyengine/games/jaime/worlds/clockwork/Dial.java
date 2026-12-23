package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.shape.Cylinder;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * The second hand of the giant watch goes around once in the length of a tape. A pin in the color of each double
 * stands on the dial where the hand points when that double begins again.
 */
final class Dial extends Entity {

    private static final float PINS = 23.4f;

    private final Spatial hand;
    private final Vector3f middle;
    private final Geometry[] pins = new Geometry[CarnivalRules.MOST_DOUBLES];
    private float time;

    Dial(Session session, Level.Marker m) {
        hand = m.node();
        middle = m.position().clone();
        for (int i = 0; i < pins.length; i++) {
            pins[i] = new Geometry("Pin", new Cylinder(2, 20, .34f, .10f, true));
            Material paint = session.getAssets().loadMaterial("Materials/Carnival/Red.j3m").clone();
            pins[i].setMaterial(paint);
            pins[i].setLocalRotation(new Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_X));
            pins[i].setShadowMode(ShadowMode.CastAndReceive);
            pins[i].setCullHint(CullHint.Always);
            node.attachChild(pins[i]);
        }
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
    }

    /** Where the hand points at some time. Noon is at -Z, and it goes clockwise. */
    private static float yaw(float time) {
        return FastMath.PI - FastMath.TWO_PI * (time / Tape.SECONDS % 1);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        hand.setLocalRotation(new Quaternion().fromAngleAxis(yaw(time - (1 - alpha) * Session.STEP) - FastMath.PI, Vector3f.UNIT_Y));
    }

    void show(List<WindUpDouble> doubles) {
        for (int i = 0; i < pins.length; i++) {
            if (i >= doubles.size()) {
                pins[i].setCullHint(CullHint.Always);
                continue;
            }
            float yaw = yaw(time - doubles.get(i).getTime() + Tape.SECONDS);
            pins[i].setCullHint(CullHint.Inherit);
            pins[i].setLocalTranslation(middle.add(FastMath.sin(yaw) * PINS, 0, FastMath.cos(yaw) * PINS));
            pins[i].getMaterial().setColor("BaseColor", doubles.get(i).getColor());
        }
    }
}
