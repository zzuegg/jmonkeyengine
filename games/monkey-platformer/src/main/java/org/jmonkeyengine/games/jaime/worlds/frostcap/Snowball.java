package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.asset.AssetManager;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamTexture;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Texture;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;

/**
 * A snowball. It grows while it rolls over fresh snow and shrinks where it is warm. Its size is real: it fits through a
 * gap or it does not. Jaime carries a small one, pushes any, and runs on top of those that are big enough.
 */
final class Snowball extends Entity {

    /** What moves it. */
    enum State { FREE, HELD, STUCK }

    static final float NEW = .35f;
    static final float CARRY = .52f;                           // the biggest that he can lift
    static final float SMALLEST = .22f;
    static final float LARGEST = 2.2f;
    static final ColorRGBA POWDER = new ColorRGBA(.93f, .97f, 1, .9f);

    private static final float HELD_HEIGHT = 1.12f;
    private static final float GRAVITY = 26;
    private static final float TOP_SPEED = 17;
    private static final float TRACK = .6f;                    // half the width of its track, as a share of the radius
    private static final float PACK = .0112f;                  // how much a square metre of snow adds to a ball of 1 m
    private static final float RIDE_SPEED = 8;
    private static final float THROW = 14;
    private static final float MESH_STEP = .02f;
    private static final CollisionWorld.ContactFilter ANY = n -> true;

    private final FrostRules rules;
    private final Vector3f position;
    private final Vector3f previous;
    private final Vector3f velocity = new Vector3f();
    private final Vector3f groundNormal = new Vector3f(0, 1, 0);
    private final Vector3f heading = new Vector3f();            // from Jaime to the ball while he pushes
    private final Quaternion rotation = new Quaternion();
    private final Quaternion shownRotation = new Quaternion();
    private final Quaternion turned = new Quaternion();
    private final Geometry model;
    private CollisionMesh collision;
    private float meshRadius;
    private float radius;
    private float shownRadius;
    private float hidden;
    private State state = State.FREE;
    private boolean grounded;
    private boolean afloat;
    private CollisionMesh ground;
    private boolean pushed;
    private boolean ridden;
    private boolean thrown;
    private float climb = -1;                                   // how far he got on his way up, from 0 to 1
    private float rolled;                                       // since the last sound
    private float kicked;
    private float crumbles = Float.POSITIVE_INFINITY;           // seconds until it falls apart by itself
    private FrostImp owner;
    private final List<Stowaway> stowaways = new ArrayList<>();

    /** Somebody who was rolled up, and sticks out of the ball until it is small again. */
    private record Stowaway(FrostImp imp, Vector3f side) {
    }

    Snowball(Session session, FrostRules rules, Vector3f middle, float radius) {
        this.rules = rules;
        this.radius = radius;
        shownRadius = radius;
        position = middle.clone();
        previous = middle.clone();
        model = new Geometry("Snowball", new Sphere(24, 32, 1));
        model.setMaterial(material(session.getAssets()));
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        node.setLocalTranslation(position);
        fitCollision(session.getLevel().getWorld());
    }

    /** Packed snow for a ball of radius 1. */
    static Material material(AssetManager assets) {
        Material m = assets.loadMaterial("Materials/Frost/Snowball.j3m");
        for (MatParam p : m.getParams()) {
            if (p instanceof MatParamTexture t) {
                t.getTextureValue().setMinFilter(Texture.MinFilter.Trilinear);
                t.getTextureValue().setAnisotropicFilter(8);
            }
        }
        return m;
    }

    /** The solid part follows the size in small steps, because its triangles cannot be scaled. */
    private void fitCollision(CollisionWorld world) {
        if (collision != null && Math.abs(meshRadius - radius) < MESH_STEP) {
            return;
        }
        boolean stands = rules.isStandingOn(this);
        if (collision != null) {
            world.remove(collision);
        }
        meshRadius = radius;
        CollisionMesh next = new CollisionMesh(Ball.triangles(radius));
        next.moveTo(position, Quaternion.IDENTITY, 0);
        next.setEnabled(state != State.HELD);
        world.add(next);
        collision = next;
        if (stands) {
            ridden = true;                                      // he still stands on the mesh that was just replaced
        }
    }

    // --- one step --------------------------------------------------------------------------------------

    /** Moves the ball. Runs after Jaime moved. */
    @Override
    public void step(Session session, float dt) {
        previous.set(position);
        turned.set(rotation);
        kicked -= dt;
        crumbles = ridden || pushed || state != State.FREE ? Float.POSITIVE_INFINITY : crumbles - dt;
        if (crumbles <= 0) {
            burst(session);
            return;
        }
        PlayerBody player = session.getPlayer();
        if (state == State.HELD) {
            position.set(player.getPosition()).addLocal(0, HELD_HEIGHT + radius, 0);
            melt(session, rules.getHeat(position), dt);
            return;
        }
        if (state == State.STUCK) {
            settle(session, dt);
            return;
        }
        boolean onTop = isGround(player.getGround()) || ridden && player.isGrounded() && isUnder(player);
        ridden = onTop && session.isPlaying();
        collision.setEnabled(false);                            // it does not bump into itself
        afloat = rules.isAfloat(this);
        if (ridden) {
            drive(session, wish(session), RIDE_SPEED * (afloat ? .7f : 1), 13 / (.7f + radius), dt);
        }
        pushed = !ridden && push(session, player, dt);
        kick(session, player);
        roll(session, dt);
        rules.touch(session, this, dt);
        if (isRemoved()) {
            return;
        }
        if (state == State.FREE) {
            melt(session, rules.getHeat(position.add(0, .1f - radius, 0)) + (afloat ? rules.getSeething(position) : 0), dt);
        }
        if (isRemoved()) {
            return;
        }
        settle(session, dt);
        if (ridden) {
            carry(session, player, dt);
        } else if (climb >= 0) {
            climb(session, player, dt);
            collision.setEnabled(climb < 0);
        } else if (pushed) {
            follow(player, dt);
        }
    }

    /** Puts the solid part where the ball is now. */
    private void settle(Session session, float dt) {
        fitCollision(session.getLevel().getWorld());
        if (ridden) {
            collision.moveTo(position, Quaternion.IDENTITY, 0);
            collision.moveTo(position, Quaternion.IDENTITY, dt); // it carries him itself, see carry()
        } else {
            collision.moveTo(position, Quaternion.IDENTITY, dt);
        }
        collision.setEnabled(climb < 0);
    }

    /** While he pushes it, a jump takes him on top. */
    void startClimb(Session session) {
        climb = 0;
        pushed = false;
        session.getPlayer().throwAt(new Vector3f(0, 5, 0));
    }

    /** Runs up its back side in a moment, and does not lose the ball that rolls on below him. */
    private void climb(Session session, PlayerBody player, float dt) {
        climb += dt / (.22f + .16f * radius);
        if (player.getMove() == Move.HURT || !session.isPlaying()) {
            climb = -1;
            return;
        }
        float t = Math.min(1, climb);
        float a = FastMath.HALF_PI * t * (2 - t);
        float from = reach();
        Vector3f p = player.getPosition();
        float up = 2 * radius * FastMath.sin(a) + .12f * FastMath.sin(t * FastMath.PI);
        p.set(position.x - heading.x * from * FastMath.cos(a), position.y - radius + up, position.z - heading.z * from * FastMath.cos(a));
        player.getVelocity().set(velocity.x, 0, velocity.z);
        if (climb >= 1) {
            climb = -1;
            p.y += .03f;
            player.getVelocity().set(velocity.x, -1, velocity.z);
        }
    }

    /** Where the player wants to go, in the world. Its length is at most 1. */
    private static Vector3f wish(Session session) {
        InputFrame in = session.getInput();
        float sin = FastMath.sin(session.getCameraYaw());
        float cos = FastMath.cos(session.getCameraYaw());
        Vector3f w = new Vector3f(in.moveY * sin - in.moveX * cos, 0, in.moveY * cos + in.moveX * sin);
        return w.length() > 1 ? w.normalizeLocal() : w;
    }

    /** Speeds up in a direction, but never slows down a ball that is faster on its own. */
    private void drive(Session session, Vector3f wish, float top, float force, float dt) {
        float effort = wish.length();
        if (effort < .1f || !grounded && !afloat) {
            return;
        }
        Vector3f way = wish.divide(effort);
        float along = velocity.x * way.x + velocity.z * way.z;
        float sx = velocity.x - way.x * along;
        float sz = velocity.z - way.z * along;
        float straighten = Math.min(1, 2.4f / (.6f + radius) * dt);
        velocity.x -= sx * straighten;
        velocity.z -= sz * straighten;
        if (along < top * effort) {
            float more = Math.min(top * effort - along, force * (along < 0 ? 1.8f : 1) * dt);
            velocity.x += way.x * more;
            velocity.z += way.z * more;
        }
    }

    private float reach() {
        float reach = 0;
        for (float height : new float[] {.50f, .88f}) {
            float up = radius - height;
            float all = radius + .28f;
            reach = Math.max(reach, FastMath.sqrt(Math.max(0, all * all - up * up)));
        }
        return Math.max(reach, .3f);
    }

    /** He leans against it. The heavier it is, the slower it starts and turns. */
    private boolean push(Session session, PlayerBody player, float dt) {
        if (climb >= 0 || !player.isGrounded() || !session.isPlaying() || kicked > 0 || player.getMove() != Move.GROUND) {
            return false;
        }
        Vector3f p = player.getPosition();
        Vector3f d = new Vector3f(position.x - p.x, 0, position.z - p.z);
        float distance = d.length();
        float low = position.y - radius;
        if (distance < .05f || distance > reach() + (pushed ? .35f : .12f) || p.y > position.y + radius * .5f || p.y < low - .7f) {
            return false;
        }
        Vector3f wish = wish(session);
        float effort = wish.length();
        d.divideLocal(distance);
        if (effort < .1f || d.dot(wish) / effort < (pushed ? -.25f : .4f)) {
            return false;
        }
        if (!pushed) {
            heading.set(d);
        }
        float now = FastMath.atan2(heading.x, heading.z);
        float turn = FastMath.normalize(FastMath.atan2(wish.x, wish.z) - now, -FastMath.PI, FastMath.PI);
        float most = 3.4f / (.55f + radius) * dt;
        now += FastMath.clamp(turn, -most, most);
        heading.set(FastMath.sin(now), 0, FastMath.cos(now));
        drive(session, heading.mult(effort), 6.9f - 1.25f * radius, 13 / (.5f + radius), dt);
        return true;
    }

    /** Keeps him right behind the ball that he pushes, unless it runs away from him downhill. */
    private void follow(PlayerBody player, float dt) {
        float speed = velocity.x * heading.x + velocity.z * heading.z;
        if (speed > PlayerBody.RUN_SPEED) {
            pushed = false;
            return;
        }
        Vector3f p = player.getPosition();
        float reach = reach() + .01f;
        float k = Math.min(1, 14 * dt);
        p.x += (position.x - heading.x * reach - p.x) * k;
        p.z += (position.z - heading.z * reach - p.z) * k;
        player.getVelocity().x = velocity.x;
        player.getVelocity().z = velocity.z;
    }

    /** Keeps him on top while he runs there. */
    private void carry(Session session, PlayerBody player, float dt) {
        Vector3f p = player.getPosition();
        float keep = (float) Math.exp(-9 * dt);
        float dx = (p.x - previous.x) * keep;
        float dz = (p.z - previous.z) * keep;
        float up = FastMath.sqrt(Math.max(.01f, radius * radius - dx * dx - dz * dz));
        Vector3f to = new Vector3f(position.x + dx, position.y + up, position.z + dz);
        CollisionWorld.Hit hit = session.getHit();
        collision.setEnabled(false);
        boolean blocked = session.getLevel().getWorld().sphere(to.add(0, .75f, 0), .26f, ANY, hit) && hit.distance > .06f;
        collision.setEnabled(true);
        if (blocked) {
            ridden = false;                                     // something at the height of his head brushes him off
            Vector3f n = hit.normal;
            player.getVelocity().set(n.x * 4, 3, n.z * 4);
            p.addLocal(n.x * .3f, 0, n.z * .3f);
            return;
        }
        p.set(to);
        player.getVelocity().x = velocity.x;
        player.getVelocity().z = velocity.z;
    }

    /** The tail whip bats it away, and a pound from above breaks it. */
    private void kick(Session session, PlayerBody player) {
        if (kicked > 0 || !session.isPlaying()) {
            return;
        }
        if (ridden && player.getMove() == Move.POUND_LAND) {
            burst(session);
            return;
        }
        Move move = player.getMove();
        if (ridden || move != Move.SPIN && move != Move.AIR_SPIN && move != Move.DIVE && move != Move.SLIDE && move != Move.RUSH) {
            return;
        }
        Vector3f d = position.subtract(player.getPosition().add(0, .5f, 0));
        if (d.length() < radius + .75f) {
            d.setY(0).normalizeLocal();
            float speed = 9 / (.6f + radius);
            CollisionWorld.Hit hit = session.getHit();
            if (session.getLevel().getWorld().ray(position, d, radius + .5f, hit) && Math.abs(hit.normal.y) < .5f) {
                // a wall is behind it: it comes back, past him on the side where he does not stand
                Vector3f n = hit.normal.setY(0).normalizeLocal();
                Vector3f along = new Vector3f(n.z, 0, -n.x);
                d.set(along.multLocal(along.dot(d) >= 0 ? .9f : -.9f)).addLocal(n).normalizeLocal();
                speed = 7;
            }
            velocity.addLocal(d.x * speed, grounded ? 1.5f : 0, d.z * speed);
            kicked = .5f;
            session.getSounds().play(Sounds.Id.LAND, position);
            session.getEffects().dust(position, 5, 1.4f, POWDER);
        }
    }

    private void roll(Session session, float dt) {
        CollisionWorld world = session.getLevel().getWorld();
        CollisionWorld.Hit hit = session.getHit();
        velocity.y -= GRAVITY * dt;
        if (afloat) {
            float under = rules.getWaterDepth(position) + radius * .15f; // how far its middle is below where it floats
            velocity.y += (GRAVITY + under * 40 - velocity.y * 7) * dt;
            float drag = Math.max(0, 1 - .5f * dt);
            velocity.x *= drag;
            velocity.z *= drag;
        }
        float speed = velocity.length();
        if (speed > TOP_SPEED + 10) {
            velocity.multLocal((TOP_SPEED + 10) / speed);
        }
        boolean flew = !grounded;
        float falling = velocity.y;
        int parts = Math.max(1, (int) Math.ceil(speed * dt / (.3f * radius)));
        grounded = false;
        for (int i = 0; i < parts; i++) {
            Vector3f before = position.clone();
            position.addLocal(velocity.x * dt / parts, velocity.y * dt / parts, velocity.z * dt / parts);
            if (!pushOut(session, world, hit)) {                // too big for the gap
                position.set(before);
                velocity.multLocal(.2f);
                break;
            }
            if (isRemoved() || state != State.FREE) {
                return;
            }
        }
        float flat = FastMath.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
        if (grounded) {
            if (flew && falling < -4) {
                session.getSounds().pitch(Sounds.Id.LAND, position, pitch());
                session.getEffects().dust(position.add(0, -radius, 0), 4 + (int) (8 * radius), 1.6f, POWDER);
            }
            float brake = (ridden || pushed ? .25f : isStopped(session) ? 14 : 2.4f) * dt + flat * .06f * dt;
            float k = flat < brake ? 0 : 1 - brake / flat;
            if (groundNormal.y > .995f || flat > .3f) {
                velocity.x *= k;
                velocity.z *= k;
            }
            if (flat > TOP_SPEED) {
                velocity.x *= TOP_SPEED / flat;
                velocity.z *= TOP_SPEED / flat;
            }
            grow(session, flat * dt);
        }
        spin(dt);
        rolled += grounded ? flat * dt : 0;
        if (rolled > 1.1f * radius + .5f) {
            rolled = 0;
            session.getSounds().pitch(Sounds.Id.SNOW, position, pitch());
        }
    }

    /** True if he stands next to it without pushing: then he stops it with his hands. */
    private boolean isStopped(Session session) {
        Vector3f p = session.getPlayer().getPosition();
        float dx = position.x - p.x;
        float dz = position.z - p.z;
        float reach = reach() + 1;
        return owner == null && kicked <= 0 && session.getPlayer().isGrounded() && dx * dx + dz * dz < reach * reach
                && Math.abs(p.y - position.y + radius) < .8f && wish(session).length() < .3f;
    }

    /** A big one sounds deeper. */
    private float pitch() {
        return FastMath.clamp(1.7f - .55f * radius, .5f, 1.6f);
    }

    /** Leaves everything it touches. Returns false if there is no room for it. */
    private boolean pushOut(Session session, CollisionWorld world, CollisionWorld.Hit hit) {
        for (int i = 0; i < 10; i++) {
            if (!world.sphere(position, radius, ANY, hit) || hit.distance < 1e-4f) {
                return true;
            }
            Vector3f n = hit.normal.clone();
            float into = velocity.dot(n);
            if (rules.bump(session, this, hit.mesh, n, -into)) {
                if (isRemoved()) {
                    return true;
                }
                continue;                                       // it broke through
            }
            position.addLocal(n.x * hit.distance, n.y * hit.distance, n.z * hit.distance);
            if (n.y > .55f) {
                grounded = true;
                ground = hit.mesh;
                groundNormal.set(n);
            }
            if (into < 0) {
                boolean wall = n.y < .55f;
                float back = wall && into < -3 ? 1.25f : 1;
                velocity.subtractLocal(n.x * into * back, n.y * into * back, n.z * into * back);
                if (wall && into < -4) {
                    session.getSounds().pitch(Sounds.Id.LAND, position, pitch());
                    session.getEffects().dust(position.subtract(n.mult(radius)), 6, 1.5f, POWDER);
                }
                if (thrown && into < -7) {
                    burst(session);
                    return true;
                }
            }
        }
        return !world.sphere(position, radius, ANY, hit) || hit.distance < .035f;
    }

    private void grow(Session session, float way) {
        if (way <= 0 || !rules.isSnow(position.add(0, -radius, 0), groundNormal, ground)) {
            return;
        }
        float area = rules.getCover().take(position.x, position.z, Math.max(.3f, TRACK * radius));
        rules.track(position.x, position.y - radius, position.z, Math.max(.3f, TRACK * radius));
        if (radius < LARGEST) {
            radius = Math.min(LARGEST, radius + area * PACK / (radius * radius));
        }
    }

    /** Shrinks by a speed in metres per second. */
    private void melt(Session session, float speed, float dt) {
        if (speed <= 0) {
            return;
        }
        shrink(session, speed * dt);
        if (session.random(speed * 40 * dt)) {
            session.getEffects().dust(position.add(0, radius * .6f, 0), 1, .9f, new ColorRGBA(1, 1, 1, .35f));
        }
    }

    void shrink(Session session, float by) {
        radius -= by;
        if (radius < SMALLEST) {
            burst(session);
        }
        for (int i = stowaways.size() - 1; i >= 0; i--) {
            if (radius < .55f) {
                stowaways.remove(i).imp().shakeOff(session, position);
            }
        }
    }

    private void spin(float dt) {
        Vector3f axis = groundNormal.cross(velocity);
        float speed = axis.length();
        if (speed > .01f) {
            rotation.set(new Quaternion().fromAngleAxis(speed * dt / radius, axis.divideLocal(speed)).multLocal(rotation));
            rotation.normalizeLocal();
        }
    }

    // --- what others do with it --------------------------------------------------------------------------

    /** Falls apart. */
    void burst(Session session) {
        if (isRemoved()) {
            return;
        }
        session.getSounds().pitch(Sounds.Id.POUND_HIT, position, 1.5f);
        session.getEffects().dust(position, 8 + (int) (14 * radius), 2 + radius, POWDER);
        discard(session);
    }

    void discard(Session session) {
        stowaways.forEach(s -> s.imp().shakeOff(session, position));
        stowaways.clear();
        session.getLevel().getWorld().remove(collision);
        rules.forget(this);
        remove();
    }

    void pickUp(Session session) {
        state = State.HELD;
        velocity.set(0, 0, 0);
        collision.setEnabled(false);
        ridden = false;
        pushed = false;
        session.getSounds().pitch(Sounds.Id.LAND, position, 1.5f);
    }

    /** Leaves his hands. @param speed how fast it flies away; 0 to put it down */
    void letGo(Session session, float speed) {
        PlayerBody player = session.getPlayer();
        float sin = FastMath.sin(player.getFacing());
        float cos = FastMath.cos(player.getFacing());
        Vector3f p = player.getPosition();
        CollisionWorld.Hit hit = session.getHit();
        float ahead = speed > 0 ? .5f : .3f + radius + .05f;
        if (session.getLevel().getWorld().ray(p.add(0, .7f, 0), new Vector3f(sin, 0, cos), ahead + radius, hit)) {
            ahead = Math.max(0, hit.distance - radius - .02f);
        }
        state = State.FREE;
        thrown = speed > 0;
        kicked = .4f;
        position.set(p).addLocal(sin * ahead, speed > 0 ? 1.0f : radius + .3f, cos * ahead);
        previous.set(position);
        velocity.set(sin * speed, speed > 0 ? 3.2f : 0, cos * speed);
        if (speed > 0) {
            velocity.addLocal(player.getVelocity().x * .3f, 0, player.getVelocity().z * .3f);
        }
        session.getSounds().pitch(speed > 0 ? Sounds.Id.SPIN : Sounds.Id.LAND, position, 1.2f);
    }

    void throwAway(Session session) {
        letGo(session, THROW);
    }

    /** Holds it at a place, for example in a steam hole or as the body of a snow monkey. */
    void stick(Vector3f at) {
        state = State.STUCK;
        velocity.set(0, 0, 0);
        position.set(at);
        pushed = false;
        thrown = false;
    }

    void moveStuck(Vector3f at) {
        position.set(at);
    }

    void loosen(Vector3f speed) {
        state = State.FREE;
        velocity.set(speed);
    }

    /** Swallows a smaller one, and whoever pushed that. */
    void swallow(Session session, Snowball other) {
        radius = Math.min(LARGEST, (float) Math.cbrt(radius * radius * radius + other.radius * other.radius * other.radius));
        for (Stowaway s : other.stowaways) {
            s.imp().moveInto(this);
            stowaways.add(s);
        }
        other.stowaways.clear();
        session.getSounds().pitch(Sounds.Id.POUND_HIT, position, pitch());
        session.getEffects().dust(other.position, 16, 2.4f, POWDER);
        FrostImp imp = other.owner;
        other.discard(session);
        if (imp != null) {
            rollUp(session, imp);
        }
    }

    /** From now on he sticks out of the ball. */
    void rollUp(Session session, FrostImp imp) {
        Vector3f side = imp.getMiddle().subtract(position).normalizeLocal();
        stowaways.add(new Stowaway(imp, rotation.inverse().mult(side)));
        imp.rolledUp(session, this);
    }

    /** Where a rolled up imp is and how it lies, in the picture. */
    void showStowaway(FrostImp imp, com.jme3.scene.Node who) {
        for (Stowaway s : stowaways) {
            if (s.imp() == imp) {
                Vector3f out = shownRotation.mult(s.side());
                who.setLocalTranslation(node.getLocalTranslation().add(out.mult(shownRadius - .35f)));
                Quaternion up = new Quaternion();
                Vector3f side = Math.abs(out.y) > .9f ? Vector3f.UNIT_X : Vector3f.UNIT_Y;
                Vector3f left = side.cross(out).normalizeLocal();
                up.fromAxes(left, out, left.cross(out));
                who.setLocalRotation(up);
            }
        }
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (state != State.FREE) {
            return false;
        }
        velocity.addLocal(push.x / (.5f + radius), 1, push.z / (.5f + radius));
        return true;
    }

    // --- the picture -------------------------------------------------------------------------------------

    @Override
    public void show(Session session, float alpha, float tpf) {
        shownRadius += (radius - shownRadius) * (1 - (float) Math.exp(-16 * tpf));
        if (state == State.HELD) {
            node.setLocalTranslation(session.getView().getNode().getLocalTranslation().add(0, HELD_HEIGHT + radius, 0));
        } else {
            node.setLocalTranslation(new Vector3f().interpolateLocal(previous, position, alpha));
        }
        shownRotation.slerp(turned, rotation, alpha);
        model.setLocalRotation(shownRotation);
        model.setLocalScale(shownRadius);
        model.getMaterial().setFloat("Radius", shownRadius);
        // a ball between him and the camera is seen through
        float wanted = state != State.FREE || ridden ? 0 : cover(session);
        hidden += (wanted - hidden) * (1 - (float) Math.exp(-9 * tpf));
        model.getMaterial().setFloat("Hidden", hidden < .02f ? 0 : hidden);
        model.getMaterial().setVector3("Behind", session.getView().getNode().getLocalTranslation().add(0, .6f, 0));
    }

    /** How much of Jaime it hides from the camera. */
    private float cover(Session session) {
        Vector3f eye = session.getCamera().getLocation();
        Vector3f to = session.getView().getNode().getLocalTranslation().add(0, .6f, 0).subtractLocal(eye);
        float far = to.length();
        to.divideLocal(Math.max(.01f, far));
        Vector3f d = node.getLocalTranslation().subtract(eye);
        float along = d.dot(to);
        if (along > far - .2f || along < 0) {
            return 0;
        }
        float beside = d.subtractLocal(to.multLocal(along)).length();
        return .85f * FastMath.clamp((shownRadius + .15f - beside) / .5f, 0, 1);
    }

    // --- access ------------------------------------------------------------------------------------------

    boolean isGround(CollisionMesh mesh) {
        return mesh != null && mesh == collision;
    }

    private boolean isUnder(PlayerBody player) {
        Vector3f p = player.getPosition();
        float dx = p.x - position.x;
        float dz = p.z - position.z;
        return dx * dx + dz * dz < radius * radius && Math.abs(p.y - position.y - radius) < .4f + radius * .3f;
    }

    boolean isRidden() {
        return ridden;
    }

    boolean isPushed() {
        return pushed;
    }

    boolean isThrown() {
        return thrown;
    }

    boolean isGrounded() {
        return grounded;
    }

    /** What it lies on, or null while it flies. */
    CollisionMesh getGround() {
        return grounded ? ground : null;
    }

    State getState() {
        return state;
    }

    void setOwner(FrostImp owner) {
        this.owner = owner;
    }

    /** Nobody needs it any more. It stays for a moment, in case Jaime does. */
    void abandon() {
        owner = null;
        crumbles = 10;
    }

    FrostImp getOwner() {
        return owner;
    }

    float getRadius() {
        return radius;
    }

    void setRadius(float radius) {
        this.radius = radius;
    }

    Vector3f getPosition() {
        return position;
    }

    Vector3f getVelocity() {
        return velocity;
    }

    @Override
    public Vector3f getMiddle() {
        return position;
    }
}
