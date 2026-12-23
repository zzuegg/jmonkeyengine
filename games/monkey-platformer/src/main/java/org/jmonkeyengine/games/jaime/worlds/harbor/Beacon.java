package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.light.PointLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** The old lantern on the square. It never went out, so there is always a place to come back to. */
final class Beacon extends Entity {

    private static final ColorRGBA FIRE = new ColorRGBA(70, 38, 15, 1);

    private final PointLight light;

    Beacon(Session session, Level.Marker marker, LightField field) {
        float reach = marker.number("reach", 15);
        Vector3f at = marker.position().add(0, marker.number("height", 4), 0);
        field.add(at, reach).reach = reach;
        light = new PointLight(at, FIRE, reach * 1.6f);
        session.getScene().addLight(light);
    }

    @Override
    public void step(Session session, float dt) {
        // it only burns
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float t = session.getTime();
        light.setColor(FIRE.mult(1 + .04f * FastMath.sin(t * 5.1f) + .03f * FastMath.sin(t * 13)));
    }
}
