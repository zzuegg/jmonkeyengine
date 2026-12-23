package org.jmonkeyengine.games.jaime.worlds.circus;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;

/**
 * Shoots a striped ball every few seconds. Balls fall through hats like everybody else, so whoever turns the right hats
 * sends them wherever he wants, for example against a cage.
 */
final class Cannon extends Entity {

    static final float SPEED = 12;
    static final float GRAVITY = 12;
    private static final float RADIUS = .42f;
    private static final float LIFE = 7;
    private static final ColorRGBA SMOKE = new ColorRGBA(.9f, .88f, .85f, .7f);
    private static final ColorRGBA STARS = new ColorRGBA(1, .8f, .5f, 1);

    private static final class Ball {
        final Vector3f position = new Vector3f();
        final Vector3f before = new Vector3f();
        final Vector3f velocity = new Vector3f();
        final Node node = new Node("Ball");
        float age;
    }

    private final Vector3f muzzle;
    private final Vector3f way;
    private final float every;
    private final List<Ball> balls = new ArrayList<>();
    private float time;
    private float recoil = 9;

    /** The marker is the middle of the muzzle, and looks where the cannon shoots. */
    Cannon(Session session, Level.Marker m) {
        muzzle = m.position().clone();
        way = new Vector3f(FastMath.sin(m.yaw()), 0, FastMath.cos(m.yaw()));
        every = m.number("every", 2.4f);
        Spatial model = new LevelLoader(session.getAssets()).loadModel("Models/Circus/Cannon.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        node.setLocalTranslation(muzzle);
        node.setLocalRotation(new Quaternion().fromAngleAxis(m.yaw(), Vector3f.UNIT_Y));
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        recoil += dt;
        if (time > every && muzzle.distance(session.getPlayer().getPosition()) < 45) {
            time = 0;
            recoil = 0;
            Ball ball = new Ball();
            ball.position.set(muzzle);
            ball.before.set(muzzle);
            ball.velocity.set(way).multLocal(SPEED);
            Spatial model = new LevelLoader(session.getAssets()).loadModel("Models/Circus/Ball.gltf");
            model.setShadowMode(ShadowMode.Cast);
            ball.node.attachChild(model);
            ball.node.setLocalScale(RADIUS / .5f);
            session.getScene().attachChild(ball.node);
            balls.add(ball);
            session.getEffects().dust(muzzle, 12, 2, SMOKE);
            session.getSounds().pitch(Sounds.Id.GEYSER, muzzle, 1.4f);
        }
        balls.removeIf(ball -> {
            boolean gone = fly(session, ball, dt);
            if (gone) {
                ball.node.removeFromParent();
            }
            return gone;
        });
    }

    private boolean fly(Session session, Ball ball, float dt) {
        ball.age += dt;
        ball.before.set(ball.position);
        ball.velocity.y -= GRAVITY * dt;
        ball.position.addLocal(ball.velocity.mult(dt));
        CircusRules rules = (CircusRules) session.getRules();
        for (Hat hat : rules.getHats()) {
            Hat out = hat.isInside(ball.position, ball.velocity) ? rules.getHat(hat.getTo()) : null;
            if (out != null) {
                hat.pop();
                out.pop();
                ball.velocity.set(out.getDirection()).multLocal(Math.max(SPEED, ball.velocity.length()));
                ball.position.set(out.getOpening()).addLocal(out.getDirection().mult(.3f));
                ball.before.set(ball.position);
                session.getSounds().play(Sounds.Id.SPIN, ball.position, .4f, .1f);
                break;
            }
        }
        for (Cage cage : rules.getCages()) {
            if (cage.isHitBy(ball.position)) {
                cage.open(session);
                session.getEffects().sparks(ball.position, 20, 5, STARS);
                return true;
            }
        }
        Vector3f chest = session.getPlayer().getPosition().add(0, .6f, 0);
        if (session.isPlaying() && ball.age > .15f && chest.distance(ball.position) < RADIUS + .4f && session.getPlayer().hurt(ball.position)) {
            return true;
        }
        return ball.age > LIFE;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(muzzle.subtract(way.mult(.5f * (float) Math.exp(-6 * recoil) * Math.min(1, recoil * 30))));
        for (Ball ball : balls) {
            ball.node.setLocalTranslation(new Vector3f().interpolateLocal(ball.before, ball.position, alpha));
            ball.node.setLocalRotation(new Quaternion().fromAngles(ball.age * 5, ball.age * 2, 0));
        }
    }
}
