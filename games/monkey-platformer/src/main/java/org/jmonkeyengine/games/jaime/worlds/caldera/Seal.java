package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/** A cracked pillar that only a racing metronome golem can break. Marker "seal": "group", "order". */
final class Seal extends Entity {

    private final Vector3f at;
    private final Spatial model;
    private final CollisionMesh collision;
    private final String group;

    Seal(Session session, Level.Marker marker) {
        at = marker.position().clone();
        model = marker.node();
        group = marker.text("group", "golem");
        session.getQuests().add(group, false);
        collision = Gate.solid(session, model, at);
    }

    Vector3f getPlace() {
        return at;
    }

    void smash(Session session) {
        session.getLevel().getWorld().remove(collision);
        model.removeFromParent();
        for (int i = 0; i < 4; i++) {
            Vector3f p = at.add(0, .6f + i, 0);
            session.getEffects().dust(p, 14, 3, new ColorRGBA(.22f, .22f, .26f, .9f));
            session.getEffects().sparks(p, 8, 5, new ColorRGBA(1, .5f, .1f, 1));
        }
        session.getSounds().pitch(Sounds.Id.POUND_HIT, at, .6f);
        session.dropMangoes(at.add(0, 1, 0), 3);
        session.getQuests().advance(group, 0);
        remove();
    }

    @Override
    public void step(Session session, float dt) {
        // waits for the golem
    }
}
