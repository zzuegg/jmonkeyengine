package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.world.Hook;
import org.jmonkeyengine.games.jaime.world.Level;

/** A caster that flies in circles or back and forth, and whoever stands on its shadow comes along. */
final class Kite {

    private static final float ROPE = 1.8f;

    private final Spatial model;
    private final Caster caster;
    private final Vector3f rest;
    private final float x;
    private final float y;
    private final float z;
    private final float circle;
    private final float period;
    private float time;
    private Hook hook;
    private final Vector3f previous = new Vector3f();

    /** "period" seconds for a round; "circle" is its radius, or "x", "y" and "z" the way there and back. */
    Kite(Level.Marker m, Caster caster) {
        this.caster = caster;
        model = m.node();
        rest = model.getLocalTranslation().clone();
        x = m.number("x", 0);
        y = m.number("y", 0);
        z = m.number("z", 0);
        circle = m.number("circle", 0);
        period = m.number("period", 12);
        time = m.number("phase", 0) * period;
        step(0);
        previous.set(caster.getOffset());
    }

    /** Lets the Tail Hook hold on to the end of its rope. */
    Hook addHook(float reach) {
        hook = new Hook(new Vector3f(rest.x, rest.y - ROPE, rest.z).addLocal(caster.getOffset()), reach);
        return hook;
    }

    static boolean isOne(Level.Marker m) {
        return m.number("circle", 0) != 0 || m.number("period", 0) != 0;
    }

    void step(float dt) {
        time += dt;
        previous.set(caster.getOffset());
        float a = time / period * FastMath.TWO_PI;
        float there = .5f - .5f * FastMath.cos(a);
        caster.getOffset().set(x * there + circle * FastMath.sin(a), y * there, z * there + circle * FastMath.cos(a));
        if (hook != null) {
            hook.position.set(rest.x, rest.y - ROPE, rest.z).addLocal(caster.getOffset());
        }
    }

    void show(float alpha) {
        model.setLocalTranslation(new Vector3f().interpolateLocal(previous, caster.getOffset(), alpha).addLocal(rest));
        if (circle != 0) {
            // it leans into the turn; the proxy keeps level, so the lean stays small
            model.setLocalRotation(new Quaternion().fromAngles(0, (time + alpha * Session.STEP) / period * FastMath.TWO_PI, 0));
        }
    }

    Caster getCaster() {
        return caster;
    }
}
