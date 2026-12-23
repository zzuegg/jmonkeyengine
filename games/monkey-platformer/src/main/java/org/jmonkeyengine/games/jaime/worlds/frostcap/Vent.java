package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Torus;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.caldera.Jet;

/**
 * A hole that blows steam. All holes with the same "pipe" share their pressure: when a snowball plugs one, the others
 * blow higher. A ball that is smaller than the hole is spat out, and the steam melts a plug slowly until it is.
 *
 * <p>Marker "vent": "radius" of the hole, "pipe", "height" of its jet when nothing is plugged, "heat" for the plug.
 */
final class Vent extends Entity {

    private static final float LIFT = 12;
    private static final ColorRGBA STEAM = new ColorRGBA(1, 1, 1, .5f);

    private final Vector3f at;
    private final float hole;
    private final String pipe;
    private final float height;
    private final float heat;
    private final Jet steam;
    private Snowball plug;
    private float jet;
    private float wanted;
    private float puff;
    private boolean blowing;

    Vent(Session session, FrostRules rules, Level.Marker m) {
        at = m.position().clone();
        hole = m.number("radius", .7f);
        pipe = m.text("pipe", "vent");
        height = m.number("height", 1.5f);
        heat = m.number("heat", .006f);
        jet = height;
        Geometry rim = new Geometry("Rim", Shapes.open(new Torus(28, 10, .13f, hole + .07f)));
        rim.setMaterial(session.getAssets().loadMaterial("Materials/Frost/Sinter.j3m"));
        rim.setShadowMode(ShadowMode.CastAndReceive);
        Geometry throat = Shapes.of(session, "Throat", new Cylinder(2, 24, hole, .01f, true), new ColorRGBA(.03f, .035f, .045f, 1));
        throat.rotate(FastMath.HALF_PI, 0, 0);
        throat.setLocalTranslation(0, .03f, 0);
        throat.setShadowMode(ShadowMode.Receive);
        node.attachChild(throat);
        rim.rotate(FastMath.HALF_PI, 0, 0);
        node.attachChild(rim);
        steam = new Jet(session.getAssets(), hole * .85f, hole * 1.5f, .5f, new ColorRGBA(.92f, .96f, 1, .42f), new ColorRGBA(1, 1, 1, .6f));
        node.attachChild(steam.getNode());
        node.setLocalTranslation(at);
    }

    String getPipe() {
        return pipe;
    }

    boolean isPlugged() {
        return plug != null;
    }

    Vector3f getPlace() {
        return at;
    }

    float getHole() {
        return hole;
    }

    /** How high it blows now. */
    float getJet() {
        return plug == null ? jet : 0;
    }

    /** Shares the pressure of the pipe with the holes that are open. */
    void measure(List<Vent> all) {
        float total = 0;
        float open = 0;
        for (Vent v : all) {
            if (v.pipe.equals(pipe)) {
                total += v.height;
                open += v.isPlugged() ? 0 : v.height;
            }
        }
        // squared, so that each plug counts more than the one before
        float share = open == 0 ? 0 : total / open;
        wanted = height * share * FastMath.sqrt(share);
    }

    @Override
    public void step(Session session, float dt) {
        if (plug != null) {
            if (plug.isRemoved()) {
                plug = null;
            } else {
                plug.shrink(session, heat * dt);
                float r = plug.getRadius();
                if (plug.isRemoved() || r < hole) {
                    Snowball out = plug;
                    plug = null;
                    if (!out.isRemoved()) {
                        spit(session, out);
                    }
                } else {
                    // it sits in the hole as deep as it fits, and trembles
                    float tremble = .015f * FastMath.sin(session.getTime() * 50) * (r < hole * 1.1f ? 2 : 1);
                    plug.moveStuck(at.add(0, FastMath.sqrt(Math.max(0, r * r - hole * hole)) + tremble, 0));
                }
            }
        }
        jet += FastMath.clamp(wanted - jet, -9 * dt, 6 * dt);
        PlayerBody player = session.getPlayer();
        Vector3f d = player.getPosition().subtract(at);
        boolean inside = plug == null && d.x * d.x + d.z * d.z < (hole + .25f) * (hole + .25f) && d.y > -.5f && d.y < jet;
        if (inside && session.isPlaying()) {
            // gentle at the top, so that he hovers there
            player.blow(Vector3f.UNIT_Y, LIFT * Math.min(1, .55f + (jet - d.y) * .25f));
            if (session.getInput().moveX == 0 && session.getInput().moveY == 0) {
                float calm = Math.max(0, 1 - 5 * dt);          // the jet keeps him in its middle
                player.getVelocity().x = player.getVelocity().x * calm - d.x * 9 * dt;
                player.getVelocity().z = player.getVelocity().z * calm - d.z * 9 * dt;
            }
            if (!blowing) {
                session.getSounds().play(Sounds.Id.GEYSER, at, .5f, .1f);
            }
        }
        blowing = inside;
    }

    /** Pulls in what is big enough to plug it, and spits out what is not. */
    void touch(Session session, Snowball ball, float dt) {
        Vector3f p = ball.getPosition();
        float dx = at.x - p.x;
        float dz = at.z - p.z;
        float away = FastMath.sqrt(dx * dx + dz * dz);
        float bottom = p.y - ball.getRadius() - at.y;
        if (plug != null || ball.getState() != Snowball.State.FREE || away > hole + .5f || bottom > .6f || bottom < -1.5f) {
            return;
        }
        float speed = ball.getVelocity().length();
        if (ball.getRadius() < hole) {
            if (away < hole) {
                spit(session, ball);
            }
        } else if (away < .3f && speed < 9) {
            plug = ball;
            ball.stick(at.add(0, FastMath.sqrt(Math.max(0, ball.getRadius() * ball.getRadius() - hole * hole)), 0));
            session.getSounds().pitch(Sounds.Id.POUND_HIT, at, .8f);
            session.getEffects().dust(at, 14, 2, STEAM);
            session.getEffects().ring(at, hole * 3, new ColorRGBA(1, 1, 1, .8f));
        } else if (away > .01f) {
            // the edge of the hole guides it to the middle, unless it is too fast
            float pull = speed < 9 ? 26 : 5;
            ball.getVelocity().addLocal(dx / away * pull * dt, 0, dz / away * pull * dt);
            float calm = Math.max(0, 1 - 4 * dt);
            ball.getVelocity().x *= calm;
            ball.getVelocity().z *= calm;
        }
    }

    private void spit(Session session, Snowball ball) {
        float a = session.random() * FastMath.TWO_PI;
        ball.loosen(new Vector3f(FastMath.sin(a) * 3.5f, 11, FastMath.cos(a) * 3.5f));
        ball.getPosition().y = Math.max(ball.getPosition().y, at.y + ball.getRadius() + .1f);
        session.getSounds().play(Sounds.Id.GEYSER, at, .8f, .1f);
        session.getEffects().dust(at, 14, 5, STEAM);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        steam.show(plug == null ? jet + .6f : .1f, 1, plug == null ? 1 : 0);
        puff += tpf * (plug == null ? 10 + jet * 2.4f : 3);
        while (puff > 1) {
            puff--;
            float a = FastMath.nextRandomFloat() * FastMath.TWO_PI;
            float r = plug == null ? hole * .6f * FastMath.nextRandomFloat() : hole;
            float y = plug == null ? jet * FastMath.nextRandomFloat() : .05f;
            session.getEffects().dust(at.add(FastMath.sin(a) * r, y, FastMath.cos(a) * r), 1, 2, STEAM);
        }
    }
}
