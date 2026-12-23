package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A bell that hangs in the wind. All bells of a group have to ring in the same stroke. Marker "windbell": "group",
 * "note" (semitones above the lowest one).
 */
final class Bell extends Entity {

    private static final float REACH = 2.6f;
    private static final ColorRGBA GOLD = new ColorRGBA(1, .8f, .35f, 1);

    private final MonasteryRules rules;
    private final Vector3f at;
    private final String group;
    private final float pitch;
    private final Spatial model;
    private final Quaternion q = new Quaternion();
    private final Wind.Flow flow = new Wind.Flow();
    private final Vector3f blown = new Vector3f();
    private Stroke stroke;
    private float swing;
    private float time;
    private float again;

    Bell(Session session, MonasteryRules rules, Level.Marker marker) {
        this.rules = rules;
        at = marker.position().clone();
        group = marker.text("group", "bells");
        pitch = (float) Math.pow(2, marker.number("note", 0) / 12);
        if (!rules.hasBells(group)) {
            session.getQuests().add(group, false);
        }
        rules.addBell(this);
        model = Looks.model(session, "Bell");
        node.attachChild(model);
        node.setLocalTranslation(at);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        again -= dt;
        if (session.getQuests().isComplete(group)) {
            if (again < 0 && swing > .02f) {
                again = .9f + pitch * .3f;
                session.getSounds().pitch(Sounds.Id.CHIME, at, pitch);
            }
            return;
        }
        if (!rules.getWind().find(at, REACH, 0, flow)) {
            stroke = null;
            return;
        }
        blown.set(flow.direction);
        if (stroke != flow.stroke) {
            stroke = flow.stroke;
            swing = 1;
            session.getSounds().pitch(Sounds.Id.CHIME, at, pitch);
            session.getEffects().sparks(at, 14, 3, GOLD);
            int ringing = rules.countRinging(group, stroke);
            if (ringing == rules.countBells(group)) {
                session.getQuests().advance(group, 0);
                rules.ringAll(session, group);
            }
        }
        swing = Math.max(swing, .45f);
    }

    /** All of them rang together. */
    void rejoice(Session session) {
        swing = 1.4f;
        again = .2f + pitch * .25f;
        session.getEffects().sparks(at, 30, 5, GOLD);
    }

    String getGroup() {
        return group;
    }

    /** The stroke that makes it ring now, or null. */
    Stroke getStroke() {
        return stroke;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        boolean done = session.getQuests().isComplete(group);
        swing *= (float) Math.exp(-(done ? .25f : .9f) * tpf);
        float angle = swing * .7f * FastMath.sin(time * 5.2f) + .02f * FastMath.sin(time * 1.3f);
        q.fromAngles(blown.z * angle, 0, -blown.x * angle);
        model.setLocalRotation(q);
        Looks.glow(model, done ? 1 : stroke != null ? .7f + .3f * FastMath.sin(time * 6) : 0);
    }
}
