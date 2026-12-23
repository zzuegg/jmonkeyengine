package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.Level;

/** A lid of hard bark that Jaime can't break at any size. The beak of the owl can. Extra: radius. */
final class Lid extends Mover {

    private final float radius;
    private boolean broken;

    Lid(Session session, Level.Marker m) {
        super(session, m.node());
        radius = m.number("radius", .8f);
    }

    @Override
    void run(Session session, float dt) {
        // it only lies there
    }

    boolean isUnder(Vector3f p) {
        return !broken && p.subtract(place()).setY(0).length() < radius && Math.abs(p.y - place().y) < .8f;
    }

    void smash(Session session) {
        broken = true;
        solid().setEnabled(false);
        body().setCullHint(Spatial.CullHint.Always);
        session.getSounds().play(Sounds.Id.POUND_HIT, place());
        session.getEffects().dust(place(), 24, 3, new ColorRGBA(.6f, .45f, .3f, 1));
        CanopyRules.celebrate(session, place());
    }

    boolean isBroken() {
        return broken;
    }
}
