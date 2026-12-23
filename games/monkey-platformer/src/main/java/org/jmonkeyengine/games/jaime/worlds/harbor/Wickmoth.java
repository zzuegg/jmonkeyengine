package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A moth as big as a monkey that loves lanterns too much. It sits down on one and covers its light, so that the fog comes
 * back. It means no harm, but it only leaves when it is hit, drummed at, or when somebody takes the lantern away.
 */
final class Wickmoth extends Entity {

    private static final float SEES = 16;
    private static final float SPEED = 3.4f;
    private static final float SCARED = 9;
    private static final float HIT_REACH = 1.7f;

    private final HarborRules rules;
    private final Vector3f home;
    private final Vector3f position;
    private final Vector3f previous;
    private final Vector3f velocity = new Vector3f();
    private final Spatial[] wings = new Spatial[2];
    private HarborLantern seat;
    private float scared;
    private float time;
    private float yaw;

    Wickmoth(Session session, Level.Marker marker, HarborRules rules) {
        this.rules = rules;
        home = marker.position().clone();
        position = home.clone();
        previous = home.clone();
        time = home.x;
        // a stand-in until the model is there
        ColorRGBA fur = new ColorRGBA(.45f, .36f, .28f, 1);
        part(session, node, new Geometry("Body", new Sphere(10, 14, .24f)), fur);
        for (int i = 0; i < 2; i++) {
            Node hinge = new Node("Wing");
            Geometry wing = new Geometry("Wing", new Box(.42f, .02f, .34f));
            wing.setLocalTranslation(i == 0 ? .42f : -.42f, 0, 0);
            part(session, hinge, wing, new ColorRGBA(.62f, .50f, .38f, 1));
            node.attachChild(hinge);
            wings[i] = hinge;
        }
    }

    private static void part(Session session, Node to, Geometry g, ColorRGBA color) {
        Material m = new Material(session.getAssets(), "Common/MatDefs/Light/PBRLighting.j3md");
        m.setColor("BaseColor", color);
        m.setFloat("Metallic", 0);
        m.setFloat("Roughness", .9f);
        g.setMaterial(m);
        g.setShadowMode(ShadowMode.CastAndReceive);
        to.attachChild(g);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        scared -= dt;
        previous.set(position);
        if (seat != null && seat.getMoth() != this) {
            seat = null;
        }
        if (seat != null) {
            position.interpolateLocal(seat.getPosition().add(0, .95f, 0), Math.min(1, 8 * dt));
            velocity.set(0, 0, 0);
            return;
        }
        HarborLantern goal = scared > 0 ? null : rules.nearestLantern(position, SEES);
        Vector3f to = goal != null ? goal.getPosition().add(0, 1, 0)
                : home.add(FastMath.sin(time * .7f) * 2, .4f * FastMath.sin(time * 1.9f), FastMath.cos(time * .6f) * 2);
        Vector3f way = to.subtract(position);
        float far = way.length();
        if (goal != null && far < .3f) {
            seat = goal;
            seat.setMoth(this);
            session.getSounds().pitch(Sounds.Id.SPIN, position, .5f);
            return;
        }
        if (far > .01f) {
            way.multLocal(Math.min(scared > SCARED - 1 ? SPEED * 2 : SPEED, far * 2) / far);
        }
        // moths never fly straight
        way.addLocal(FastMath.sin(time * 5.3f) * .9f, FastMath.sin(time * 7.1f) * .7f, FastMath.cos(time * 4.7f) * .9f);
        velocity.interpolateLocal(way, Math.min(1, 4 * dt));
        position.addLocal(velocity.mult(dt));
        yaw += FastMath.normalize(FastMath.atan2(velocity.x, velocity.z) - yaw, -FastMath.PI, FastMath.PI) * Math.min(1, 4 * dt);
    }

    /** He hits around himself. */
    void struck(Session session, Vector3f from) {
        if (seat != null && from.distance(seat.getPosition()) < HIT_REACH) {
            scare(session, from);
        }
    }

    void scare(Session session, Vector3f from) {
        if (seat != null) {
            HarborLantern was = seat;
            seat = null;
            was.setMoth(null);
        }
        scared = SCARED;
        velocity.set(position).subtractLocal(from).setY(1.5f).normalizeLocal().multLocal(6);
        session.getSounds().pitch(Sounds.Id.SPIN, position, 1.5f);
        session.getEffects().dust(position, 10, 1.6f, new ColorRGBA(.9f, .8f, .5f, .8f));
    }

    boolean isSitting() {
        return seat != null;
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (seat != null && from.distance(position) < radius) {
            scare(session, from);
        }
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        scare(session, position.subtract(push));
        return true;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(previous, position, alpha));
        node.setLocalRotation(new Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y));
        // folded over the light while it sits
        float beat = seat != null ? -.75f + .06f * FastMath.sin(time * 2) : .75f * FastMath.sin(time * 15);
        wings[0].setLocalRotation(new Quaternion().fromAngleAxis(beat, Vector3f.UNIT_Z));
        wings[1].setLocalRotation(new Quaternion().fromAngleAxis(-beat, Vector3f.UNIT_Z));
    }
}
