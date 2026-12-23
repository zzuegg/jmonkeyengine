package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * An island that has sunk into the clouds. A whirl of wind around it lifts it, higher with every turn, and at the top it
 * stays. The marker "sleeper" is the island at its low place: "group", "rise", "radius" of the whirl, "turns".
 */
final class Sleeper extends Entity {

    private static final float SPEED = 7;
    private static final float ABOVE = 16;                      // how far over the top of its way wind still counts

    private final MonasteryRules rules;
    private final Vector3f low;
    private final Solid solid;
    private final String group;
    private final float rise;
    private final float radius;
    private final float turns;
    private boolean awake;
    private float height;
    private float share;

    Sleeper(Session session, MonasteryRules rules, Level.Marker marker) {
        this.rules = rules;
        Spatial model = marker.node();
        low = marker.position().clone();
        group = marker.text("group", "sleeper");
        rise = marker.number("rise", 12);
        radius = marker.number("radius", 14);
        turns = marker.number("turns", 2);
        session.getQuests().add(group, false);
        solid = new Solid(session, model);
    }

    @Override
    public void step(Session session, float dt) {
        solid.begin();
        share = awake ? 1 : Math.min(1, rules.getWind().turns(low, radius, -4, rise + ABOVE) / turns);
        float wanted = rise * share;
        // up quickly, down slowly
        height += FastMath.clamp(wanted - height, -1.5f * dt, SPEED * dt);
        solid.position.set(low).addLocal(0, height, 0);
        solid.step(dt);
        if (share > .05f && !awake && session.random() < .5f) {
            float a = session.random() * FastMath.TWO_PI;
            session.getEffects().dust(solid.position.add(FastMath.sin(a) * radius * .6f, -1, FastMath.cos(a) * radius * .6f), 2, 1.5f,
                    new ColorRGBA(1, 1, 1, .6f));
        }
        if (!awake && height > rise - .05f) {
            awake = true;
            session.getQuests().advance(group, 0);
            session.getSounds().play(Sounds.Id.LANTERN, solid.position);
            session.getEffects().ring(solid.position.add(0, .3f, 0), radius, 1.2f, new ColorRGBA(1, .9f, .6f, .9f));
        }
    }

    /** How far it has woken up, from 0 to 1. */
    float getShare() {
        return share;
    }

    boolean isAwake() {
        return awake;
    }

    @Override
    public Vector3f getMiddle() {
        return solid.position;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        solid.show(alpha);
    }
}
