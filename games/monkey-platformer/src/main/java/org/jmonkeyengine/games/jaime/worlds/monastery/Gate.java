package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** An old gate that only a goat with the wind behind it can break. The marker "oldgate" is the gate: "group". */
final class Gate extends Entity {

    private final Vector3f at;
    private final Solid solid;
    private final String group;
    private final float width;

    Gate(Session session, Level.Marker marker) {
        at = marker.position().clone();
        group = marker.text("group", "gate");
        width = marker.number("width", 1.5f);
        session.getQuests().add(group, false);
        Spatial model = marker.node();
        solid = new Solid(session, model);
    }

    /** True if something at this place touches it. */
    boolean isTouched(Vector3f p, float reach) {
        float along = Math.max(-width, Math.min(width, p.x - at.x));
        float alongZ = Math.max(-width, Math.min(width, p.z - at.z));
        float dx = p.x - at.x - along;
        float dz = p.z - at.z - alongZ;
        return dx * dx + dz * dz < reach * reach && Math.abs(p.y - at.y) < 3;
    }

    void smash(Session session) {
        solid.remove(session);
        for (int i = 0; i < 4; i++) {
            Vector3f p = at.add((i - 1.5f) * width * .5f, .6f + .5f * i, 0);
            session.getEffects().dust(p, 10, 3, new ColorRGBA(.55f, .38f, .28f, .9f));
            session.getEffects().sparks(p, 6, 5, new ColorRGBA(1, .7f, .4f, 1));
        }
        session.getSounds().pitch(Sounds.Id.POUND_HIT, at, .7f);
        session.getQuests().advance(group, 0);
        remove();
    }

    @Override
    public void step(Session session, float dt) {
        // waits for the goat
    }
}
