package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A paper boat on the clouds. It has no sail and no crew that is awake, so it goes where the wind goes, and Jaime can
 * ride on it. Marker "boat": "group", a "dock" of the same group is where it belongs.
 */
final class Boat extends Entity {

    private static final float REACH = 3.2f;
    private static final float SPEED = 6.5f;
    private static final float KEEL = 1.2f;                     // the wind blows into it above the deck
    private static final float RADIUS = 1.5f;
    private static final float PATIENCE = 14;

    private final MonasteryRules rules;
    private final String group;
    private final Vector3f home;
    private final Solid solid;
    private final Vector3f velocity = new Vector3f();
    private final Vector3f want = new Vector3f();
    private final Vector3f sail = new Vector3f();
    private final Wind.Flow flow = new Wind.Flow();
    private Vector3f dock;
    private boolean moored;
    private float calm;
    private float time;

    Boat(Session session, MonasteryRules rules, Level.Marker marker) {
        this.rules = rules;
        group = marker.text("group", "ferry");
        home = marker.position().clone();
        session.getQuests().add(group, false);
        Node model = Looks.model(session, "Boat");
        node.attachChild(model);
        node.setLocalTranslation(home);
        node.updateGeometricState();
        solid = new Solid(session, node);
        for (Level.Marker m : session.getLevel().getMarkers()) {
            if (m.kind().equals("dock") && m.text("group", "ferry").equals(group)) {
                dock = m.position().clone();
            }
        }
        if (dock == null) {
            throw new IllegalStateException("The boat " + group + " has no dock");
        }
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        solid.begin();
        want.set(0, 0, 0);
        Vector3f p = solid.position;
        sail.set(p).addLocal(0, KEEL, 0);
        if (moored) {
            want.set(dock).subtractLocal(p).multLocal(3);
        } else if (rules.getWind().find(sail, REACH, .5f, flow)) {
            calm = 0;
            want.set(flow.middle).subtractLocal(sail).multLocal(2).addLocal(flow.direction.x * SPEED, flow.direction.y * SPEED, flow.direction.z * SPEED);
            if (session.random() < .3f) {
                session.getEffects().dust(p.add(0, -.3f, 0), 1, .6f, new ColorRGBA(1, 1, 1, .5f));
            }
        } else {
            calm += dt;
            if (calm > PATIENCE && !solid.carries(session.getPlayer())) {
                want.set(home).subtractLocal(p);
                float far = want.length();
                want.multLocal(far < .01f ? 0 : Math.min(3, far) / far);
            }
        }
        velocity.interpolateLocal(want, Math.min(1, 2.5f * dt));
        p.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
        keepClear(session, p);
        solid.step(dt);
        if (!moored && p.distance(dock) < 3.2f) {
            moored = true;
            session.getQuests().advance(group, 0);
            session.getSounds().play(Sounds.Id.CHECKPOINT, dock);
            session.getEffects().sparks(p.add(0, 1.5f, 0), 24, 4, new ColorRGBA(1, .8f, .35f, 1));
        }
    }

    private void keepClear(Session session, Vector3f p) {
        CollisionWorld.Hit hit = session.getHit();
        solid.setEnabled(false);
        if (session.getLevel().getWorld().sphere(sail.set(p).addLocal(0, .3f, 0), RADIUS, null, hit)) {
            p.addLocal(hit.normal.x * hit.distance, hit.normal.y * hit.distance, hit.normal.z * hit.distance);
            float into = velocity.dot(hit.normal);
            if (into < 0) {
                velocity.addLocal(hit.normal.x * -into, hit.normal.y * -into, hit.normal.z * -into);
            }
        }
        solid.setEnabled(true);
    }

    boolean isMoored() {
        return moored;
    }

    @Override
    public Vector3f getMiddle() {
        return solid.position;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        solid.show(alpha);
        // only what is seen rocks; what he stands on stays level
        node.getChild(0).setLocalRotation(new com.jme3.math.Quaternion().fromAngles(
                .03f * FastMath.sin(time * 1.1f) + velocity.z * .01f, 0, .04f * FastMath.sin(time * .9f) - velocity.x * .01f));
    }
}
