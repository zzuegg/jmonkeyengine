package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;

/**
 * The coconut crab. Wanders around its home; when it sees Jaime it jumps in surprise, then rushes at him.
 * Jumping on it or whipping it beats it.
 */
public final class Crab extends Entity {

    private enum Mood { WANDER, STARTLED, RUSH, TIRED, BEATEN }

    private static final float SIGHT = 7;
    private static final float SIZE = .45f;

    private final Vector3f home;
    private final float range;
    private final Vector3f position;
    private final Vector3f previous = new Vector3f();
    private final Vector3f velocity = new Vector3f();
    private float facing;
    private float goalX;
    private float goalZ;
    private Mood mood = Mood.WANDER;
    private float moodTime;
    private float walked;
    private boolean squashed;
    private Vector3f beatenAt;

    private final Spatial body;
    private final Spatial[] legs = new Spatial[6];
    private final Spatial[] claws = new Spatial[2];
    private final Spatial[] jaws = new Spatial[2];
    private final Spatial[] eyes = new Spatial[2];
    private final Vector3f bodyRest;
    private final Quaternion q = new Quaternion();

    public Crab(Session session, Vector3f at, float range) {
        home = at.clone();
        position = at.clone();
        previous.set(at);
        this.range = range;
        Node model = (Node) session.getAssets().loadModel("Models/Creatures/Crab/Crab.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        body = model.getChild("Body");
        bodyRest = body.getLocalTranslation().clone();
        for (int s = 0; s < 2; s++) {
            String side = s == 0 ? "L" : "R";
            claws[s] = model.getChild("Claw" + side);
            jaws[s] = model.getChild("Claw" + side + "Jaw");
            eyes[s] = model.getChild("Eye" + side);
            for (int i = 0; i < 3; i++) {
                legs[s * 3 + i] = model.getChild("Leg" + side + i);
            }
        }
        facing = session.random() * FastMath.TWO_PI;
        chooseGoal(session);
    }

    private void chooseGoal(Session session) {
        float a = session.random() * FastMath.TWO_PI;
        float r = range * FastMath.sqrt(session.random());
        goalX = home.x + FastMath.sin(a) * r;
        goalZ = home.z + FastMath.cos(a) * r;
    }

    private void set(Mood next) {
        mood = next;
        moodTime = 0;
    }

    @Override
    public void step(Session session, float dt) {
        previous.set(position);
        moodTime += dt;
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        float dx = p.x - position.x;
        float dz = p.z - position.z;
        float dy = p.y - position.y;
        float distance = FastMath.sqrt(dx * dx + dz * dz);
        float speed = 0;
        switch (mood) {
            case BEATEN -> {
                velocity.y -= 26 * dt;
                position.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
                if (moodTime > (squashed ? .45f : .8f)) {
                    session.getEffects().dust(position.add(0, .3f, 0), 10, 1.6f, new ColorRGBA(.95f, .9f, .8f, .9f));
                    // the crab itself falls out of the world, but not what it leaves
                    session.dropMangoes(beatenAt.add(0, .5f, 0), 3);
                    session.add(new Shell(session, beatenAt.add(0, .1f, 0), false));
                    remove();
                }
                return;
            }
            case WANDER -> {
                speed = moodTime < 1.2f ? 0 : 1.1f;
                if (turnTo(goalX - position.x, goalZ - position.z, 2.5f, dt) && speed > 0
                        && FastMath.sqr(goalX - position.x) + FastMath.sqr(goalZ - position.z) < .2f || moodTime > 7) {
                    chooseGoal(session);
                    set(Mood.WANDER);
                }
                if (distance < SIGHT && Math.abs(dy) < 2.5f && player.getHealth() > 0
                        && FastMath.sin(facing) * dx + FastMath.cos(facing) * dz > distance * -.2f) {
                    set(Mood.STARTLED);
                    velocity.y = 4.5f;
                    session.getSounds().play(Sounds.Id.CRAB, position);
                }
            }
            case STARTLED -> {
                turnTo(dx, dz, 12, dt);
                if (moodTime > .55f) {
                    set(Mood.RUSH);
                }
            }
            case RUSH -> {
                speed = 5.4f;
                turnTo(dx, dz, 2.2f, dt);
                boolean lost = FastMath.sqr(position.x - home.x) + FastMath.sqr(position.z - home.z) > FastMath.sqr(range + 6);
                if (moodTime > 2.4f || lost) {
                    set(Mood.TIRED);
                }
            }
            case TIRED -> {
                if (moodTime > 1.6f) {
                    goalX = home.x;
                    goalZ = home.z;
                    set(Mood.WANDER);
                    moodTime = 1.2f;
                }
            }
        }
        velocity.x = FastMath.sin(facing) * speed;
        velocity.z = FastMath.cos(facing) * speed;
        walked += speed * dt;
        move(session, dt);
        touch(session, player, distance, dy);
    }

    /** Turns towards a direction; true when it faces it. */
    private boolean turnTo(float x, float z, float rate, float dt) {
        float diff = FastMath.normalize(FastMath.atan2(x, z) - facing, -FastMath.PI, FastMath.PI);
        facing += FastMath.clamp(diff, -rate * dt, rate * dt);
        return Math.abs(diff) < .5f;
    }

    private void move(Session session, float dt) {
        velocity.y -= 24 * dt;
        CollisionWorld world = session.getLevel().getWorld();
        CollisionWorld.Hit hit = session.getHit();
        float oldX = position.x;
        float oldZ = position.z;
        position.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
        Vector3f c = position.add(0, .75f, 0);
        if (world.sphere(c, SIZE, n -> n.y < .6f && n.y > -.5f, hit)) {
            position.addLocal(hit.normal.x * hit.distance, 0, hit.normal.z * hit.distance);
            if (mood == Mood.RUSH) {
                set(Mood.TIRED);
            }
        }
        boolean floor = world.ray(position.add(0, .7f, 0), new Vector3f(0, -1, 0), velocity.y > 0 ? .7f : 1.1f, hit) && hit.normal.y > .6f;
        if (floor) {
            position.y += .7f - hit.distance;
            velocity.y = 0;
        } else if (velocity.y <= 0 && velocity.y > -3) {
            // does not walk off edges
            position.x = oldX;
            position.z = oldZ;
            position.y = previous.y;
            velocity.y = 0;
            if (mood == Mood.WANDER) {
                chooseGoal(session);
            } else if (mood == Mood.RUSH) {
                set(Mood.TIRED);
            }
        }
        if (position.y < session.getLevel().getKillHeight()) {
            remove();
        }
    }

    private void touch(Session session, PlayerBody player, float distance, float dy) {
        float reach = SIZE + (player.isAttacking() ? .85f : .32f);
        if (!session.isPlaying() || distance > reach || dy < -1.1f || dy > .95f) {
            return;
        }
        Vector3f p = player.getPosition();
        if (player.getVelocity().y < -1 && dy > .25f) {
            squashed = true;
            beat(session);
            velocity.set(0, 0, 0);
            if (!player.isAttacking()) {
                player.bounce(session.isJumpHeld());
            }
        } else if (player.isAttacking()) {
            float len = Math.max(.1f, distance);
            beat(session);
            velocity.set((position.x - p.x) / len * 9, 8, (position.z - p.z) / len * 9);
        } else if (player.hurt(position)) {
            set(Mood.TIRED);
        }
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (mood != Mood.BEATEN && position.distance(from) < radius) {
            set(Mood.TIRED);
        }
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (mood == Mood.BEATEN) {
            return false;
        }
        beat(session);
        velocity.set(push);
        return true;
    }

    private void beat(Session session) {
        set(Mood.BEATEN);
        beatenAt = position.clone();
        session.getEffects().sparks(position.add(0, .6f, 0), 10, 4, new ColorRGBA(1, .9f, .5f, 1));
        session.getSounds().play(Sounds.Id.BONK, position);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(previous, position, alpha));
        node.setLocalRotation(q.fromAngleAxis(facing, Vector3f.UNIT_Y));
        float t = session.getTime();
        boolean angry = mood == Mood.RUSH || mood == Mood.STARTLED;
        float pace = walked * (mood == Mood.RUSH ? 5 : 9);
        for (int i = 0; i < 6; i++) {
            float ph = pace + i * 2.1f;
            float side = i < 3 ? 1 : -1;
            legs[i].setLocalRotation(new Quaternion().fromAngles(0, .35f * FastMath.sin(ph), side * .28f * Math.max(0, FastMath.cos(ph))));
        }
        float bob = mood == Mood.TIRED ? .02f * FastMath.sin(t * 9) - .06f : .025f * FastMath.sin(pace * 2);
        body.setLocalTranslation(bodyRest.x, bodyRest.y + bob, bodyRest.z);
        body.setLocalRotation(new Quaternion().fromAngles(mood == Mood.RUSH ? -.16f : 0, 0, .06f * FastMath.sin(pace)));
        for (int s = 0; s < 2; s++) {
            float side = s == 0 ? 1 : -1;
            float raise = angry ? -.75f + .2f * FastMath.sin(t * 14 + s) : mood == Mood.TIRED ? .25f : -.1f + .07f * FastMath.sin(t * 2 + s);
            claws[s].setLocalRotation(new Quaternion().fromAngles(raise, side * -.25f, 0));
            float snap = angry ? .35f + .35f * FastMath.sin(t * 22 + s * 2) : .12f;
            jaws[s].setLocalRotation(new Quaternion().fromAngles(snap, 0, 0));
            eyes[s].setLocalRotation(new Quaternion().fromAngles(.08f * FastMath.sin(t * 1.7f + s), 0,
                    side * (mood == Mood.TIRED ? -.35f : -.05f + .06f * FastMath.sin(t * 2.3f + s))));
        }
        if (mood == Mood.BEATEN) {
            if (squashed) {
                float k = FastMath.clamp(moodTime / .08f, 0, 1);
                node.setLocalScale(1 + .35f * k, 1 - .72f * k, 1 + .35f * k);
            } else {
                node.rotate(-moodTime * 13, 0, 0);
            }
        }
    }
}
