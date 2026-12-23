package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;

/**
 * The shell that a coconut crab leaves behind. Jaime can carry it, put it down, stack it, bowl it at things, and ride
 * it while it slides. It floats, and skims over water.
 */
public final class Shell extends Entity {

    private enum State { REST, HELD, CARRIED, SLIDE }

    public static final float HEIGHT = .42f;
    private static final float HELD_HEIGHT = 1.18f;
    private static final float RADIUS = .40f;
    private static final float REACH = 1.45f;                  // how high he can put it
    private static final float BOWL_SPEED = 13;
    private static final float RIDE_SPEED = 11;
    private static final Vector3f DOWN = new Vector3f(0, -1, 0);

    private final Vector3f home;
    private final boolean returns;
    private final Vector3f position;
    private final Vector3f previous;
    private final Vector3f velocity = new Vector3f();
    private final CollisionMesh collision;
    private final Vector3f carriedTo = new Vector3f();
    private State state = State.REST;
    private float turn;
    private float spin;
    private float time;
    private float idle;
    private Entity ignored;                                     // what it hit last
    private float ignoredTime;

    /** @param returns true for one that belongs to the level: it comes back when it gets lost */
    public Shell(Session session, Vector3f at, boolean returns) {
        home = at.clone();
        position = at.clone();
        previous = at.clone();
        this.returns = returns;
        Spatial model = session.getAssets().loadModel("Models/Shell/Shell.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        node.updateGeometricState();
        collision = CollisionMesh.of(((com.jme3.scene.Node) model).getChild("Solid"), Matrix4f.IDENTITY);
        ((com.jme3.scene.Node) model).getChild("Solid").removeFromParent();
        collision.moveTo(position, Quaternion.IDENTITY, 0);
        session.getLevel().getWorld().add(collision);
        node.setLocalTranslation(at);
    }

    /** True if he could pick it up from where he stands. */
    public boolean isInReach(PlayerBody player) {
        Vector3f p = player.getPosition();
        float dx = position.x - p.x;
        float dz = position.z - p.z;
        float dy = position.y - p.y;
        return state != State.HELD && state != State.CARRIED && dx * dx + dz * dz < 1.35f && dy > -.35f && dy < 1.1f;
    }

    public void pickUp(Session session) {
        state = State.HELD;
        collision.setEnabled(false);
        velocity.set(0, 0, 0);
        session.getSounds().pitch(Sounds.Id.LAND, position, 1.3f);
    }

    /** Lets it slide away in the direction he looks. */
    public void bowl(Session session) {
        PlayerBody player = session.getPlayer();
        float sin = FastMath.sin(player.getFacing());
        float cos = FastMath.cos(player.getFacing());
        release(session, .75f, .5f);
        state = State.SLIDE;
        velocity.set(sin * BOWL_SPEED, player.isGrounded() ? 0 : 2, cos * BOWL_SPEED);
        session.getSounds().pitch(Sounds.Id.SPIN, position, .8f);
    }

    /** Puts it down in front of him, on top of whatever is there. In the air he drops it under his feet. */
    public void putDown(Session session, boolean hop) {
        PlayerBody player = session.getPlayer();
        release(session, player.isGrounded() ? .85f : 0, REACH);
        if (hop && !player.isGrounded() && player.getVelocity().y < 0) {
            player.bounce(false);                              // a small extra hop, so that he lands on it
        }
        state = State.REST;
        velocity.set(0, 0, 0);
        session.getSounds().play(Sounds.Id.LAND, position);
    }

    /** @param over how high something ahead of him must be to count as a wall; he puts it on top of lower things */
    private void release(Session session, float ahead, float over) {
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        float x = p.x + FastMath.sin(player.getFacing()) * ahead;
        float z = p.z + FastMath.cos(player.getFacing()) * ahead;
        CollisionWorld.Hit hit = session.getHit();
        CollisionWorld world = session.getLevel().getWorld();
        Vector3f way = new Vector3f(x - p.x, 0, z - p.z);
        if (ahead > 0 && world.ray(p.add(0, over, 0), way.normalizeLocal(), ahead + RADIUS, hit)) {
            x = p.x;                                           // a wall is in the way
            z = p.z;
        }
        float from = player.isGrounded() ? REACH : .3f;
        float y = player.isGrounded() ? p.y : p.y - HEIGHT;
        if (world.ray(new Vector3f(x, p.y + from, z), DOWN, from + 1.2f, hit)) {
            float floor = p.y + from - hit.distance;
            y = player.isGrounded() ? floor : Math.max(y, floor);  // in the air it only must not end up in the ground
        }
        position.set(x, y, z);
        previous.set(position);
        collision.moveTo(position, Quaternion.IDENTITY, 0);
        collision.setEnabled(true);
        idle = 0;
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        ignoredTime -= dt;
        previous.set(position);
        PlayerBody player = session.getPlayer();
        if (state == State.HELD) {
            Vector3f p = player.getPosition();
            position.set(p.x, p.y + HELD_HEIGHT, p.z);
            turn = player.getFacing();
            return;
        }
        if (state == State.CARRIED) {
            position.set(carriedTo);
            return;
        }
        CollisionWorld world = session.getLevel().getWorld();
        CollisionWorld.Hit hit = session.getHit();
        collision.setEnabled(false);                           // it does not stand on itself
        boolean ridden = isRidden(player);
        if (state == State.SLIDE) {
            slide(session, player, ridden, dt);
        }
        velocity.y -= 26 * dt;
        position.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
        if (state == State.SLIDE && world.sphere(position.add(0, RADIUS + .12f, 0), RADIUS, n -> n.y < .5f && n.y > -.5f, hit)) {
            position.addLocal(hit.normal.x * hit.distance, 0, hit.normal.z * hit.distance);
            float len = Math.max(.01f, FastMath.sqrt(hit.normal.x * hit.normal.x + hit.normal.z * hit.normal.z));
            float nx = hit.normal.x / len;
            float nz = hit.normal.z / len;
            float into = velocity.x * nx + velocity.z * nz;
            if (into < -.5f) {
                velocity.x -= nx * into * 1.9f;
                velocity.z -= nz * into * 1.9f;
                session.getSounds().play(Sounds.Id.BONK, position, .7f, .1f);
                session.getEffects().sparks(position.add(-nx * RADIUS, .2f, -nz * RADIUS), 6, 3, new ColorRGBA(1, .9f, .6f, 1));
            }
        }
        float sea = session.getLevel().getSeaLevel() - .16f;
        if (velocity.y <= 0 && world.ray(position.add(0, .45f, 0), DOWN, .5f - velocity.y * dt, hit) && hit.normal.y > .4f) {
            position.y += .45f - hit.distance;
            if (state == State.REST) {
                position.x += hit.mesh.getVelocity().x * dt;   // travels with a platform, or with the shell below it
                position.z += hit.mesh.getVelocity().z * dt;
            }
            // slopes push it
            velocity.x += hit.normal.x * 14 * dt * (state == State.SLIDE ? 1 : 0);
            velocity.z += hit.normal.z * 14 * dt * (state == State.SLIDE ? 1 : 0);
            velocity.y = 0;
        } else if (position.y < sea) {
            position.y = Math.min(sea, position.y + 3 * dt);
            velocity.y = Math.max(velocity.y, 0);
            if (state == State.SLIDE && FastMath.nextRandomFloat() < dt * 20) {
                session.getEffects().dust(position.add(0, .15f, 0), 1, 1.2f, new ColorRGBA(.85f, .95f, 1, .7f));
            }
        }
        collision.moveTo(position, Quaternion.IDENTITY, dt);
        collision.setEnabled(true);
        boolean near = player.getPosition().distanceSquared(position) < 900;   // he may still need it where it is
        idle = state == State.REST && !ridden && !near ? idle + dt : 0;
        boolean lost = position.y < session.getLevel().getKillHeight() || idle > 60 && !position.equals(home);
        if (lost && returns) {
            position.set(home);
            previous.set(home);
            velocity.set(0, 0, 0);
            state = State.REST;
        } else if (lost) {
            remove();
            session.getLevel().getWorld().remove(collision);
        }
    }

    /** True while he stands on it. */
    public boolean isRidden(PlayerBody player) {
        return player.isGrounded() && player.getGround() == collision;
    }

    private void slide(Session session, PlayerBody player, boolean ridden, float dt) {
        float speed = FastMath.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
        if (ridden) {
            // he steers with the stick, and pushes with a foot now and then
            InputFrame in = session.getInput();
            float yaw = session.getCameraYaw();
            float x = in.moveY * FastMath.sin(yaw) - in.moveX * FastMath.cos(yaw);
            float z = in.moveY * FastMath.cos(yaw) + in.moveX * FastMath.sin(yaw);
            if (x * x + z * z > .1f) {
                velocity.x += x * 16 * dt;
                velocity.z += z * 16 * dt;
                float now = FastMath.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
                float limit = Math.max(RIDE_SPEED, speed);
                if (now > limit) {
                    velocity.x *= limit / now;
                    velocity.z *= limit / now;
                }
            }
        }
        float slower = Math.max(0, 1 - (ridden ? .12f : .22f) * dt);
        velocity.x *= slower;
        velocity.z *= slower;
        spin += speed * dt * (ridden ? .6f : 2.2f);
        if (speed < 1.6f) {
            state = State.REST;
            velocity.x = velocity.z = 0;
            return;
        }
        for (Entity e : session.getEntities()) {
            if (e != this && !e.isRemoved() && (e != ignored || ignoredTime <= 0)) {
                Vector3f m = e.getMiddle();
                float dx = m.x - position.x;
                float dz = m.z - position.z;
                if (dx * dx + dz * dz < 1.1f && m.y > position.y - .8f && m.y < position.y + 1.4f
                        && e.hit(session, new Vector3f(velocity.x * .6f, 7, velocity.z * .6f))) {
                    ignored = e;
                    ignoredTime = .5f;
                }
            }
        }
    }

    /** Someone else than Jaime holds it, and says in every step where. It is free again after {@link #push}. */
    public void carry(Vector3f to) {
        state = State.CARRIED;
        carriedTo.set(to);
        collision.setEnabled(false);
        velocity.set(0, 0, 0);
        idle = 0;
    }

    /** Starts to slide under his feet when he runs onto it or dives. */
    public void push(Vector3f way, float speed) {
        if (state != State.HELD) {
            state = State.SLIDE;
            velocity.set(way.x * speed, 0, way.z * speed);
        }
    }

    public boolean isSliding() {
        return state == State.SLIDE;
    }

    /** True while Jaime or someone else has it in his hands. */
    public boolean isHeld() {
        return state == State.HELD || state == State.CARRIED;
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (isHeld()) {
            return false;
        }
        state = State.SLIDE;                                   // one shell passes its speed on to the next
        velocity.set(push.x * 1.5f, 1, push.z * 1.5f);
        session.getSounds().play(Sounds.Id.BONK, position);
        return true;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        if (state == State.HELD) {
            // stays with the picture of him, not with the simulation
            node.setLocalTranslation(session.getView().getNode().getLocalTranslation().add(0, HELD_HEIGHT, 0));
        } else {
            node.setLocalTranslation(new Vector3f().interpolateLocal(previous, position, alpha));
        }
        float wobble = state == State.SLIDE ? .06f * FastMath.sin(time * 23) : 0;
        node.setLocalRotation(new Quaternion().fromAngles(wobble, turn + spin, wobble));
    }

    public Vector3f getVelocity() {
        return velocity;
    }

    public Vector3f getPosition() {
        return position;
    }

    /** What he does with a shell in this step: pick up, put down, bowl, or jump onto it. Returns the one he holds. */
    public static Shell handle(Session session, Shell held, InputFrame in) {
        PlayerBody player = session.getPlayer();
        if (held != null) {
            Move move = player.getMove();
            if (!session.isPlaying() || move == Move.HURT || move == Move.SWIM || move == Move.FLOAT || move == Move.CLIMB || in.ability || in.crouch && !player.isGrounded()) {
                held.putDown(session, false);
                return null;
            }
            if (in.attack) {
                in.attack = false;
                held.bowl(session);
                return null;
            }
            if (in.interact) {
                in.interact = false;
                held.putDown(session, true);
                return null;
            }
            in.crouch = in.crouchHeld = false;
            return held;
        }
        if (in.interact && session.isPlaying() && player.isGrounded()) {
            Shell best = null;
            for (Entity e : session.getEntities()) {
                // the highest one first, so that a stack is taken down from the top
                if (e instanceof Shell s && !s.isRemoved() && s.isInReach(player) && s.collision != player.getGround()
                        && (best == null || s.position.y > best.position.y)) {
                    best = s;
                }
            }
            if (best != null) {
                in.interact = false;
                best.pickUp(session);
                return best;
            }
        }
        if (in.attack && player.isGrounded()) {
            for (Entity e : session.getEntities()) {
                if (e instanceof Shell s && s.collision == player.getGround() && !s.isSliding()) {
                    in.attack = false;                         // on top of one, he kicks off and rides
                    s.push(new Vector3f(FastMath.sin(player.getFacing()), 0, FastMath.cos(player.getFacing())), 9);
                    session.getSounds().play(Sounds.Id.SKID, s.position);
                }
            }
        }
        return null;
    }
}
