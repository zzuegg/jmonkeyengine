package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** A ring of little mushrooms, the only place where Jaime can shrink. Extra: radius. */
final class MushroomRing extends Entity {

    private static final ColorRGBA SPORES = new ColorRGBA(.6f, 1, .75f, .9f);

    private final Vector3f at;
    private final float radius;

    MushroomRing(Level.Marker m) {
        at = m.position();
        radius = m.number("radius", 1);
    }

    boolean isInside(Vector3f p) {
        return FastMath.sqr(p.x - at.x) + FastMath.sqr(p.z - at.z) < radius * radius && p.y > at.y - .3f && p.y < at.y + 1.5f;
    }

    @Override
    public void step(Session session, float dt) {
        // it only grows there
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        if (FastMath.nextRandomFloat() < tpf * 3 && session.getPlayer().getPosition().distance(at) < 25) {
            float a = FastMath.nextRandomFloat() * FastMath.TWO_PI;
            session.getEffects().sparks(at.add(FastMath.sin(a) * radius, .2f, FastMath.cos(a) * radius), 1, .6f, SPORES);
        }
    }
}
