package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A small thundercloud that goes where the wind goes. Its rain would wash away the raked garden, but is badly needed
 * elsewhere. Markers: "storm" with a "group", "garden" with a "radius" that it must not touch, and "basin", where it
 * should rain.
 */
final class Storm extends Entity {

    private static final float REACH = 4;
    private static final float SPEED = 7;
    private static final float PATIENCE = 12;
    private static final float WARNING = .9f;
    private static final float STRIKE = 2.4f;                   // how close lightning is dangerous
    private static final float ARRIVED = 4.5f;
    private static final ColorRGBA RAIN = new ColorRGBA(.55f, .75f, 1, .7f);
    private static final ColorRGBA LIGHTNING = new ColorRGBA(.8f, .85f, 1, 1);

    private final MonasteryRules rules;
    private final Vector3f home;
    private final Vector3f position;
    private final Vector3f before;
    private final Vector3f velocity = new Vector3f();
    private final Vector3f want = new Vector3f();
    private final String group;
    private final List<Level.Marker> gardens = new ArrayList<>();
    private final Vector3f basin;
    private final Spatial model;
    private final Wind.Flow flow = new Wind.Flow();
    private float calm;
    private float strike = 3;
    private float raining;
    private boolean done;
    private float flash;

    Storm(Session session, MonasteryRules rules, Level.Marker marker) {
        this.rules = rules;
        home = marker.position().clone();
        position = home.clone();
        before = home.clone();
        group = marker.text("group", "storm");
        session.getQuests().add(group, false);
        Vector3f goal = null;
        for (Level.Marker m : session.getLevel().getMarkers()) {
            if (m.kind().equals("garden")) {
                gardens.add(m);
            } else if (m.kind().equals("basin")) {
                goal = m.position().clone();
            }
        }
        if (goal == null) {
            throw new IllegalStateException("The storm has no basin");
        }
        basin = goal;
        model = Looks.model(session, "Storm");
        node.attachChild(model);
        node.setLocalTranslation(position);
    }

    @Override
    public void step(Session session, float dt) {
        before.set(position);
        want.set(0, 0, 0);
        if (done) {
            want.set(basin.x - position.x, 0, basin.z - position.z);
            rain(session);
            raining += dt;
            if (raining > 5) {
                session.getEffects().dust(position, 20, 2, new ColorRGBA(1, 1, 1, .8f));
                remove();
                return;
            }
        } else if (raining > 0) {                              // washes the garden away, and has to start again
            raining -= dt;
            rain(session);
            if (raining <= 0) {
                session.getEffects().dust(position, 30, 3, new ColorRGBA(.7f, .72f, .8f, .8f));
                position.set(home);
                before.set(home);
                velocity.set(0, 0, 0);
            }
        } else if (rules.getWind().find(position, REACH, .5f, flow)) {
            calm = 0;
            want.set(flow.middle).subtractLocal(position).multLocal(1.5f)
                    .addLocal(flow.direction.x * SPEED, flow.direction.y * SPEED, flow.direction.z * SPEED);
        } else {
            calm += dt;
            if (calm > PATIENCE) {
                want.set(home).subtractLocal(position);
                float far = want.length();
                want.multLocal(far < .01f ? 0 : Math.min(2.5f, far) / far);
            }
        }
        velocity.interpolateLocal(want, Math.min(1, 2 * dt));
        position.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
        if (!done && raining <= 0) {
            thunder(session, dt);
            look(session);
        }
    }

    private void look(Session session) {
        if (far(basin) < ARRIVED) {
            done = true;
            raining = .01f;
            session.getQuests().advance(group, 0);
            session.getSounds().play(Sounds.Id.SPLASH, basin);
            return;
        }
        for (Level.Marker garden : gardens) {
            if (far(garden.position()) < garden.number("radius", 7)) {
                raining = 2.2f;
                session.getSounds().pitch(Sounds.Id.POUND_HIT, position, .6f);
                session.hint("The garden must stay dry!");
                return;
            }
        }
    }

    private float far(Vector3f p) {
        float x = p.x - position.x;
        float z = p.z - position.z;
        return FastMath.sqrt(x * x + z * z);
    }

    private void rain(Session session) {
        for (int i = 0; i < 2; i++) {
            Vector3f p = position.add(session.random() * 4 - 2, -.8f, session.random() * 4 - 2);
            session.getEffects().dust(p, 2, -7, RAIN);
        }
    }

    /** Strikes whoever is right below or beside it, after a warning. */
    private void thunder(Session session, float dt) {
        float earlier = strike;
        strike -= dt;
        Vector3f p = session.getPlayer().getPosition();
        float away = far(p);
        if (earlier > WARNING && strike <= WARNING && away < 30) {
            session.getSounds().pitch(Sounds.Id.SIZZLE, position, 1.6f);
        }
        if (strike > 0) {
            return;
        }
        strike = 3.2f;
        flash = 1;
        session.getEffects().sparks(position.add(0, -.6f, 0), 26, -9, LIGHTNING);
        if (away < 60) {
            session.getSounds().pitch(Sounds.Id.POUND_HIT, position, 1.5f);
        }
        if (away < STRIKE && p.y < position.y + 2.5f && p.y > position.y - 12 && session.isPlaying()) {
            session.getPlayer().hurt(position);
        }
    }

    boolean isDone() {
        return done;
    }

    @Override
    public Vector3f getMiddle() {
        return position;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(before, position, alpha));
        flash *= (float) Math.exp(-6 * tpf);
        float tremble = strike < WARNING && !done ? .06f * FastMath.sin(strike * 60) : 0;
        model.setLocalScale(1 + tremble);
        Looks.glow(model, Math.max(flash, strike < WARNING && !done ? .4f : 0));
    }
}
