package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.world.Water;

/** A big drop of water that hangs in the air and never falls. Marker "drop", its middle: "radius". */
final class Drop extends Entity implements Water {

    private static final float REFRESH = .8f;

    private final Vector3f home;
    private final Vector3f at;
    private final Vector3f previous;
    private final float radius;
    private final float phase;
    private final WaterShape shape;
    private float time;
    private float wobble;

    Drop(Session session, Level.Marker m) {
        home = m.position().clone();
        at = home.clone();
        previous = home.clone();
        radius = m.number("radius", 2);
        phase = home.x + home.z;
        shape = WaterShape.ball(session, radius);
        node.setLocalTranslation(home);
        session.getLevel().getWaters().add(this);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        previous.set(at);
        at.y = home.y + .35f * FastMath.sin(time * .9f + phase);
        wobble *= 1 - 1.5f * dt;
        if (session.getPlayer().getWater() == this) {
            if (session.getPlayer().getMoveTime() < .05f) {
                wobble = 1;
            }
            session.getPlayer().addGlow(REFRESH * dt);         // so that every drop is a new start for the balloon
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        shape.place(new Vector3f().interpolateLocal(previous, at, alpha), wobble);
    }

    @Override
    public boolean contains(Vector3f p) {
        return p.distanceSquared(at) < radius * radius;
    }

    @Override
    public Vector3f getOut(Vector3f p) {
        return Vector3f.UNIT_Y;
    }

    @Override
    public float getDepth(Vector3f p) {
        float flat = Math.min(radius, FastMath.sqrt((p.x - at.x) * (p.x - at.x) + (p.z - at.z) * (p.z - at.z)));
        return at.y + FastMath.sqrt(radius * radius - flat * flat) - p.y;
    }

    @Override
    public float getThickness() {
        return radius * 1.4f;
    }

    @Override
    public void hold(Vector3f p) {
        float dx = p.x - at.x;
        float dz = p.z - at.z;
        float d = FastMath.sqrt(dx * dx + dz * dz);
        float most = radius * .72f;
        if (d > most) {
            p.x = at.x + dx * most / d;
            p.z = at.z + dz * most / d;
        }
    }

    @Override
    public void getFlow(Vector3f p, Vector3f store) {
        store.set(at).subtractLocal(previous).divideLocal(Session.STEP);
    }

    @Override
    public boolean isRushing() {
        return false;
    }
}
