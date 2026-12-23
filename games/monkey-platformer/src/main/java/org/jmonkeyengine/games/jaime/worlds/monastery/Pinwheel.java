package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** Turns while there is wind, which shows whether a ribbon is close enough to something. Marker "pinwheel". */
final class Pinwheel extends Entity {

    private static final float REACH = 2.2f;

    private final MonasteryRules rules;
    private final Vector3f at;
    private final Spatial model;
    private final Wind.Flow flow = new Wind.Flow();
    private boolean blown;
    private float speed;
    private float angle;

    Pinwheel(Session session, MonasteryRules rules, Level.Marker marker) {
        this.rules = rules;
        at = marker.position().clone();
        model = Looks.model(session, "Pinwheel");
        node.attachChild(model);
        node.setLocalTranslation(at);
        node.setLocalRotation(marker.rotation());
    }

    @Override
    public void step(Session session, float dt) {
        boolean before = blown;
        blown = rules.getWind().find(at, REACH, 0, flow);
        if (blown && !before) {
            session.getSounds().play(Sounds.Id.MANGO, at, .5f, .1f);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        speed += ((blown ? 15 : .4f) - speed) * (1 - (float) Math.exp(-(blown ? 5 : .8f) * tpf));
        angle = (angle + speed * tpf) % FastMath.TWO_PI;
        model.setLocalRotation(new Quaternion().fromAngleAxis(angle, Vector3f.UNIT_Z));
    }
}
