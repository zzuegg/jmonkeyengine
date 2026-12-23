package org.jmonkeyengine.games.jaime.player;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerListener.Event;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;
import org.jmonkeyengine.games.jaime.world.Hook;
import org.jmonkeyengine.games.jaime.world.Vine;
import org.jmonkeyengine.games.jaime.world.Water;

/**
 * How Jaime moves: a state machine over simple kinematics, stepped at a fixed rate. It knows nothing about
 * graphics, so it runs the same in the game and in tests.
 */
public final class PlayerBody {

    public static final float RUN_SPEED = 8;
    public static final int MAX_HEALTH = 4;

    private static final float GRAVITY = 32;
    private static final float MAX_FALL = 28;
    private static final float ACCELERATION = 30;
    private static final float FRICTION = 26;
    private static final float AIR_ACCELERATION = 17;
    private static final float TURN = 13;                       // radians per second at a walk
    private static final float COYOTE = .10f;
    private static final float BUFFER = .13f;
    private static final float CHAIN = .22f;                    // time after landing to continue a jump combination
    private static final float RADIUS = .28f;
    private static final float HEAD = .88f;                     // height of the upper collision sphere
    private static final float STEP = .22f;                     // free space below the lower sphere on the ground
    private static final float FLOOR = FastMath.cos(50 * FastMath.DEG_TO_RAD);
    private static final float SWIM_DEPTH = .72f;
    /** How high his middle is above his feet. It has to be in the water for him to float. */
    public static final float MIDDLE = .55f;
    private static final float FLOAT_DEPTH = .42f;
    private static final float FLOAT_SPEED = 5;
    /** Water that moves faster than this carries him along, and he can only steer. */
    public static final float STREAM = 7;
    private static final float GENTLE_GLOW = .4f;
    private static final float DRUM_COST = .25f;
    private static final float HOOK_COST = .06f;
    private static final float SWING_STRAIGHTENS = 2.5f;       // share of the sideways speed that is turned per second
    private static final float LEAP_SPEED = 6;
    private static final float LEAP_AIM = 50 * FastMath.DEG_TO_RAD;
    private static final float ROPE = 3.6f;
    private static final float FLAP_COST = .10f;
    private static final float GLIDE_COST = .015f;             // per second
    /** His size with the Acorn Copter, unless a world decides otherwise. */
    public static final float SMALL = .4f;
    private static final float TINY_TEMPO = .7f;               // how long a moment is for him when he is tinier than that
    private static final float TINY_WIND = 20;
    private static final float NUDGE = .45f;                   // how far growing may move him away from a wall
    private static final float HOVER_LIFT = .55f;
    private static final float COPTER_COST = .16f;             // per second
    private static final float BALLOON_COST = .14f;            // per second
    private static final float RUSH_COST = .40f;               // per second
    private static final float RUSH_SPEED = 15;
    private static final float FIX_COST = .15f;
    private static final float FIX_REACH = 2.4f;
    private static final float[] DRUM_HITS = {.25f, .45f, .60f};

    private static final CollisionWorld.ContactFilter WALLS = n -> n.y < FLOOR && n.y > -.35f;
    private static final CollisionWorld.ContactFilter CEILINGS = n -> n.y <= -.35f;
    private static final CollisionWorld.ContactFilter FLOORS = n -> n.y >= FLOOR;

    private final CollisionWorld world;
    private final List<Vine> vines;
    private final PlayerListener listener;
    private float seaLevel = Float.NEGATIVE_INFINITY;

    private final Vector3f position = new Vector3f();
    private final Vector3f velocity = new Vector3f();
    private final Vector3f groundNormal = new Vector3f(0, 1, 0);
    private final Vector3f wallNormal = new Vector3f();
    private float facing;
    private float celebrationYaw;
    private Move move = Move.FALL;
    private boolean shot;                           // out of a hat, see launch
    private float moveTime;
    private boolean grounded;
    private CollisionMesh ground;
    private float gravity = GRAVITY;

    private float airTime;
    private float landedTime = 9;
    private float jumpBuffer;
    private int chain;
    private boolean cutJump;
    private boolean airSpinUsed;
    private float wallTime = 9;
    private float controlLock;
    private Vine vine;
    private float vineDown;
    private float vineCooldown;
    private int health = MAX_HEALTH;
    private boolean gentle;
    private float safeTime;
    private boolean spared;

    private final Set<Ability> abilities = EnumSet.noneOf(Ability.class);
    private Ability ability;
    private float glow = 1;
    private float flySpeed;
    private float flyPitch;                                     // positive is up
    private float flyTurn;
    private float flyLift;
    private int drumHits;
    private boolean launched;
    private List<Hook> hooks = List.of();
    private Hook hook;
    private float rope;
    private float size = 1;
    private float smallSize = SMALL;
    // When he is tinier than usual, he lives in a world that is bigger for him: inside of a step, velocities are measured
    // in his own meters and moments. Everybody else sees them in those of the world. Both are 1 at the usual sizes.
    private float unit = 1;
    private float tempo = 1;
    private boolean stepping;
    private float hoverLift;
    private boolean hoverDone;
    private boolean rushing;                                    // stays true during jumps, so that he lands running
    private boolean onWall;
    private boolean onWater;
    private List<Vector3f> scraps = List.of();
    private boolean fixed;
    private final Vector3f wind = new Vector3f();
    private float hookRest;                                    // seconds until he can catch the hook again that he let go of
    private final Vector3f carrier = new Vector3f();            // the velocity of what carries him through the air
    private boolean carried;
    private float carryRest;                                    // just got out, so he is not caught at once again
    private List<Water> waters = List.of();
    private Water water;
    private final Vector3f heading = new Vector3f(0, 0, 1);     // where his nose points while he floats
    private final Vector3f flow = new Vector3f();
    private final Vector3f along = new Vector3f();
    private float dryTime;                                      // just leapt out, so he does not fall back in at once

    // the wanted direction in the world for this step
    private float wishX;
    private float wishZ;
    private float wish;

    private final CollisionWorld.Hit hit = new CollisionWorld.Hit();
    private final Vector3f tmp = new Vector3f();
    private final Vector3f center = new Vector3f();

    public PlayerBody(CollisionWorld world, List<Vine> vines, PlayerListener listener) {
        this.world = world;
        this.vines = vines;
        this.listener = listener;
    }

    /** Advances the simulation. The stick is relative to a camera that looks along the given yaw. */
    public void step(InputFrame in, float cameraYaw, float dt) {
        float glowBefore = glow;
        enter();
        move(in, cameraYaw, dt / tempo);
        leave();
        if (gentle && glow < glowBefore) {
            glow = glowBefore - (glowBefore - glow) * GENTLE_GLOW;
        }
    }

    /** From here on, velocities are his own. */
    private void enter() {
        stepping = true;
        velocity.multLocal(tempo / unit);
    }

    /** From here on, velocities are those of the world. */
    private void leave() {
        stepping = false;
        velocity.multLocal(unit / tempo);
    }

    private void setSize(float next) {
        if (!stepping) {
            velocity.multLocal(tempo / unit);
        }
        size = next;
        unit = next < SMALL ? next : 1;
        tempo = next < SMALL ? TINY_TEMPO : 1;
        if (!stepping) {
            velocity.multLocal(unit / tempo);
        }
    }

    /**
     * Sets how small the Acorn Copter makes him from now on. Below {@link #SMALL}, he also runs, jumps and falls as if
     * the world had grown around him.
     *
     * @param smallSize for example {@link #SMALL}; 1 if he can't shrink here. He keeps his size until he changes it.
     */
    public void setSmallSize(float smallSize) {
        this.smallSize = smallSize;
    }

    /** Makes him this small until he is placed somewhere or changes his size, for example to vanish into something. */
    public void shrinkTo(float share) {
        setSize(share);
    }

    /** True while he is so small that the world has grown around him. */
    public boolean isTiny() {
        return unit < 1;
    }

    private void move(InputFrame in, float cameraYaw, float dt) {
        moveTime += dt;
        landedTime += dt;
        wallTime += dt;
        jumpBuffer = in.jump ? BUFFER / tempo : jumpBuffer - dt;
        safeTime = Math.max(0, safeTime - dt);
        vineCooldown -= dt;
        dryTime -= dt;
        carryRest -= dt;
        controlLock -= dt;
        if (rushing && (!in.abilityHeld || glow <= 0)) {
            stopRushing();
        }
        if (grounded && move != Move.RUSH) {
            glow = Math.min(1, glow + .35f * dt);
        }
        float sin = FastMath.sin(cameraYaw);
        float cos = FastMath.cos(cameraYaw);
        // yaw 0 looks along +Z, where the player's right is -X
        wishX = in.moveY * sin - in.moveX * cos;
        wishZ = in.moveY * cos + in.moveX * sin;
        wish = Math.min(1, FastMath.sqrt(wishX * wishX + wishZ * wishZ));
        if (controlLock > 0) {
            wishX = wishZ = wish = 0;
        }

        if (grounded && ground != null) {
            Vector3f v = ground.getVelocity();
            position.addLocal(v.x * dt * tempo, v.y * dt * tempo, v.z * dt * tempo);
        }
        if (move == Move.CELEBRATE) {
            turnTo(celebrationYaw, 9, dt);
        }
        if (move == Move.SLEEP || move == Move.CELEBRATE) {
            velocity.x = velocity.z = 0;
            fall(dt);
        } else if (move == Move.CLIMB) {
            climb(in, dt);
            return;
        } else if (move == Move.SWIM) {
            boolean out = ability == Ability.STRIPE_RUSH || ability == Ability.NOSE_BALLOON;
            if (!in.ability || !out || !useAbility()) {
                swim(in, dt);
            }
        } else if (move == Move.FLOAT) {
            floating(in, dt);
        } else if (move == Move.DRUM) {
            drum(dt);
        } else if (move == Move.FIX) {
            fix(dt);
        } else if (move == Move.RUSH) {
            rush(in, dt);
        } else if (move == Move.BALLOON) {
            balloon(in, dt);
        } else if (carried && move != Move.HURT) {
            ride(in, dt);
        } else if (in.ability && useAbility()) {
            if (!grounded) {
                fall(dt);
            }
        } else if (grounded) {
            walk(in, dt);
        } else if (move == Move.WINGS) {
            glide(in, dt);
        } else if (move == Move.HOOKED) {
            swing(in, dt);
        } else {
            if (move == Move.WIND) {
                airTime = COYOTE;
                set(Move.FALL);                                // the end of the stream
            }
            fly(in, dt);
        }
        carried = false;
        hookRest = grounded ? 0 : hookRest - dt;
        applyWind(dt);
        if (move != Move.CLIMB) {
            advance(dt);
            if (move.isAirborne() || move == Move.WALL_SLIDE) {
                tryVine();
            }
        }
        if (move != Move.SWIM && position.y < seaLevel - SWIM_DEPTH * size && move != Move.SLEEP) {
            listener.onPlayer(Event.SPLASH, Math.min(1, -velocity.y / 14));
            leaveGround();
            velocity.y *= .35f;
            set(Move.SWIM);
        }
        if (move != Move.FLOAT && move != Move.SLEEP && move != Move.CELEBRATE && move != Move.CLIMB && dryTime <= 0) {
            dipInto(findWater());
        }
    }

    // --- on the ground ---------------------------------------------------------------------------------

    private void walk(InputFrame in, float dt) {
        float speed = horizontalSpeed();
        switch (move) {
            case POUND_LAND -> {
                brake(80, dt);
                if (jumpBuffer > 0 && moveTime > .05f) {
                    jump(Move.TRIPLE_JUMP, 15.2f, speed);
                } else if (moveTime > .38f) {
                    set(Move.GROUND);
                }
                return;
            }
            case SPIN -> {
                steer(RUN_SPEED * .75f, dt);
                if (moveTime > .42f) {
                    set(Move.GROUND);
                }
            }
            case SLIDE -> {
                brake(11, dt);
                if (jumpBuffer > 0) {
                    jump(Move.JUMP, 9.5f, Math.max(speed, 6));
                } else if (speed < 2.5f && moveTime > .25f) {
                    set(Move.GROUND);
                }
                return;
            }
            case SKID -> {
                brake(32, dt);
                if (jumpBuffer > 0) {
                    faceWish();
                    jump(Move.BACKFLIP, 16.4f, 3.5f);
                    return;
                }
                if (speed < 1 || wish < .2f || wishDot() > .2f) {
                    if (wish > .2f) {
                        faceWish();
                    }
                    set(Move.GROUND);
                }
                return;
            }
            default -> {
                if (in.crouchHeld) {
                    if (move != Move.CROUCH) {
                        set(Move.CROUCH);
                    }
                    if (jumpBuffer > 0) {
                        if (speed > 4) {
                            jump(Move.LONG_JUMP, 9.0f, Math.max(speed * 1.35f, 11.4f));
                        } else {
                            jump(Move.BACKFLIP, 16.4f, -2.6f);
                        }
                        return;
                    }
                    brake(12, dt);
                    turnToWish(TURN * .5f, dt);
                    return;
                }
                if (move != Move.GROUND) {
                    set(Move.GROUND);
                }
                if (speed > 5 && wish > .4f && wishDot() < -.45f) {
                    set(Move.SKID);
                    listener.onPlayer(Event.SKID, 1);
                    return;
                }
                steer(size < 1 && unit == 1 ? 5.4f : RUN_SPEED, dt);
            }
        }
        if (jumpBuffer > 0) {
            boolean chained = landedTime < CHAIN;
            if (chained && chain == 1) {
                chain = 2;
                jump(Move.DOUBLE_JUMP, 13.5f, speed);
            } else if (chained && chain == 2 && speed > RUN_SPEED * .7f) {
                chain = 0;
                jump(Move.TRIPLE_JUMP, 16.85f, speed);
            } else {
                chain = 1;
                jump(Move.JUMP, 11.9f + speed * .06f, speed);
            }
        } else if (in.attack) {
            if (speed > RUN_SPEED * .8f) {
                dive(speed);
            } else if (move != Move.SPIN) {
                set(Move.SPIN);
                listener.onPlayer(Event.SPIN, 1);
            }
        }
    }

    /** Runs towards the stick: the body turns, and the speed follows the way it faces. */
    private void steer(float top, float dt) {
        float speed = horizontalSpeed();
        if (wish < .08f) {
            brake(FRICTION, dt);
            return;
        }
        turnToWish(TURN * (1.35f - .55f * Math.min(1, speed / RUN_SPEED)), dt);
        float target = top * wish;
        // walking against a steep slope is slower
        float uphill = -(groundNormal.x * FastMath.sin(facing) + groundNormal.z * FastMath.cos(facing));
        target *= 1 - .35f * FastMath.clamp(uphill * 1.3f, -.25f, 1);
        speed = speed < target ? Math.min(target, speed + ACCELERATION * dt) : Math.max(target, speed - FRICTION * .6f * dt);
        velocity.x = FastMath.sin(facing) * speed;
        velocity.z = FastMath.cos(facing) * speed;
    }

    private void brake(float amount, float dt) {
        float speed = horizontalSpeed();
        float k = speed <= amount * dt ? 0 : 1 - amount * dt / speed;
        velocity.x *= k;
        velocity.z *= k;
    }

    // --- in the air ------------------------------------------------------------------------------------

    private void fly(InputFrame in, float dt) {
        airTime += dt;
        if (move == Move.COPTER) {
            hover(in, dt);
            return;
        }
        if (size < 1 && in.jumpHeld && velocity.y < 0 && glow > .02f && airTime > COYOTE && !hoverDone && move != Move.HURT
                && move != Move.POUND_START && move != Move.POUND_FALL) {
            set(Move.COPTER);
            return;
        }
        if (jumpBuffer > 0 && airTime < COYOTE / tempo && velocity.y <= 0 && move == Move.FALL) {
            chain = 1;
            jump(Move.JUMP, 11.9f, horizontalSpeed());
        } else if (jumpBuffer > 0 && wallTime < COYOTE && canWallJump()) {
            facing = FastMath.atan2(wallNormal.x, wallNormal.z);
            jump(Move.WALL_JUMP, 13.4f, 7.2f);
            controlLock = .16f;
            return;
        }
        if (launched && velocity.y < 7) {
            launched = false;
            if (abilities.contains(Ability.LANTERN_WINGS) && move == Move.TRIPLE_JUMP && grow()) {
                ability = Ability.LANTERN_WINGS;
                openWings();
                return;
            }
        }
        switch (move) {
            case POUND_START -> {
                velocity.set(0, moveTime < .12f ? 2.2f : 0, 0);
                if (moveTime > .36f) {
                    set(Move.POUND_FALL);
                    velocity.y = -MAX_FALL;
                }
                return;
            }
            case POUND_FALL -> {
                velocity.set(0, -MAX_FALL, 0);
                return;
            }
            case HURT -> {
                if (moveTime > .5f) {
                    set(Move.FALL);
                }
            }
            case AIR_SPIN -> {
                if (moveTime > .42f) {
                    set(Move.FALL);
                }
            }
            default -> {
            }
        }
        if (move != Move.HURT) {
            if (in.crouch && airTime > .06f && move != Move.DIVE) {
                set(Move.POUND_START);
                listener.onPlayer(Event.POUND, 1);
                return;
            }
            if (in.attack && move != Move.DIVE) {
                float forward = velocity.x * FastMath.sin(facing) + velocity.z * FastMath.cos(facing);
                if (forward > 5) {
                    dive(forward);
                } else if (!airSpinUsed) {
                    airSpinUsed = true;
                    set(Move.AIR_SPIN);
                    velocity.y = Math.max(velocity.y, 4.5f);
                    listener.onPlayer(Event.SPIN, 1);
                }
            }
            steerInAir(dt);
        }
        fall(dt);
        if (!in.jumpHeld && velocity.y > 5 && !cutJump && (move == Move.JUMP || move == Move.DOUBLE_JUMP)) {
            cutJump = true;                                   // short press, short jump
            velocity.y *= .5f;
        }
        if (move == Move.WALL_SLIDE) {
            velocity.y = Math.max(velocity.y, -3.2f);
            if (wallTime > .06f || wish > .3f && wishX * wallNormal.x + wishZ * wallNormal.z > .3f) {
                set(Move.FALL);
            }
        }
    }

    private void steerInAir(float dt) {
        boolean committed = move == Move.LONG_JUMP || move == Move.DIVE || move == Move.BACKFLIP || shot;
        float a = AIR_ACCELERATION * (committed ? .4f : 1) * dt;
        float before = horizontalSpeed();
        velocity.x += wishX * a;
        velocity.z += wishZ * a;
        float limit = Math.max(before, RUN_SPEED);            // steering never makes him faster than he was
        if (before > RUN_SPEED && !committed) {
            limit = Math.max(RUN_SPEED, before - 6 * dt);
        }
        float speed = horizontalSpeed();
        if (speed > limit) {
            velocity.x *= limit / speed;
            velocity.z *= limit / speed;
        }
        if (wish < .1f && !committed) {
            brake(4, dt);
        }
        if (!committed && move != Move.WALL_SLIDE && move != Move.WALL_JUMP) {
            turnToWish(5, dt);
        }
    }

    // --- abilities -------------------------------------------------------------------------------------

    /** Starts the ability of the mask he wears, if that is possible now. */
    private boolean useAbility() {
        if (ability == null) {
            return false;
        }
        switch (ability) {
            case LANTERN_WINGS -> {
                if (move != Move.TRIPLE_JUMP && move != Move.BACKFLIP && move != Move.WIND || glow < .1f) {
                    return false;
                }
                openWings();
                return true;
            }
            case CHEST_DRUM -> {
                if (!grounded || glow < DRUM_COST || move != Move.GROUND && move != Move.CROUCH && move != Move.SKID) {
                    return false;
                }
                glow -= DRUM_COST;
                drumHits = 0;
                set(Move.DRUM);
                return true;
            }
            case TAIL_HOOK -> {
                Hook next = findHook();
                if (next == null || glow < HOOK_COST) {
                    return false;
                }
                glow -= HOOK_COST;
                hook = next;
                boolean fromGround = grounded;
                leaveGround();
                chain = 0;
                airSpinUsed = false;
                rope = Math.max(ROPE, hands().distance(hook.position));
                velocity.y = fromGround ? 5 : Math.max(velocity.y, -9);
                set(Move.HOOKED);
                listener.onPlayer(Event.HOOK, 1);
                return true;
            }
            case ACORN_COPTER -> {
                if (move == Move.HURT) {
                    return false;
                }
                if (size == 1 && smallSize == 1) {
                    listener.onPlayer(Event.CANT_SHRINK, 1);
                } else if (size == 1) {
                    setSize(smallSize);
                    listener.onPlayer(Event.SHRINK, 1);
                } else {
                    grow();
                }
                return false;                                  // he changes size in the middle of what he does
            }
            case NOSE_BALLOON -> {
                if (glow < .12f || move == Move.HURT || move == Move.JET && moveTime < .3f) {
                    return false;
                }
                chain = 0;
                if (move == Move.SWIM) {
                    position.y = Math.max(position.y, seaLevel - SWIM_DEPTH + .05f);
                    velocity.y = 2.5f;
                } else {
                    velocity.y = grounded ? 1.5f : Math.max(velocity.y, -6);
                }
                leaveGround();
                set(Move.BALLOON);
                listener.onPlayer(Event.INFLATE, 1);
                return true;
            }
            case STRIPE_RUSH -> {
                if (glow < .1f || move == Move.HURT || move == Move.POUND_FALL || move == Move.POUND_START) {
                    return false;
                }
                rushing = true;
                faceWish();
                startRush();
                listener.onPlayer(Event.RUSH, 1);
                return true;
            }
            case QUICK_FIX -> {
                Vector3f scrap = findScrap();
                if (!grounded || scrap == null || glow < FIX_COST) {
                    return false;
                }
                glow -= FIX_COST;
                fixed = false;
                facing = FastMath.atan2(scrap.x - position.x, scrap.z - position.z);
                velocity.set(0, 0, 0);
                set(Move.FIX);
                return true;
            }
            default -> throw new AssertionError(ability);
        }
    }

    /** Where Quick Fix can build something. */
    public void setScraps(List<Vector3f> scraps) {
        this.scraps = scraps;
    }

    /** The scrap that Quick Fix would use now, or null. */
    public Vector3f findScrap() {
        Vector3f best = null;
        if (ability == Ability.QUICK_FIX) {
            for (Vector3f s : scraps) {
                if (s.distance(position) < (best == null ? FIX_REACH : best.distance(position))) {
                    best = s;
                }
            }
        }
        return best;
    }

    private void fix(float dt) {
        brake(60, dt);
        if (!fixed && moveTime > .5f) {
            fixed = true;
            listener.onPlayer(Event.FIX, 1);
        }
        if (moveTime > .7f) {
            set(Move.GROUND);
        }
    }

    /** Gets back to his own size if there is room for it. */
    private boolean grow() {
        if (size == 1) {
            return true;
        }
        if (!isRoom(position) && !(isTiny() && makeRoom())) {
            listener.onPlayer(Event.CANT_GROW, 1);
            return false;
        }
        setSize(1);
        if (move == Move.COPTER) {
            set(Move.FALL);
        }
        listener.onPlayer(Event.GROW, 1);
        return true;
    }

    private boolean isRoom(Vector3f at) {
        return !(isTiny() && world.sphere(center.set(at).addLocal(0, RADIUS + STEP, 0), RADIUS * .9f, WALLS, hit))
                && !world.sphere(center.set(at).addLocal(0, HEAD, 0), RADIUS * .9f, n -> true, hit)
                && !world.ray(center.set(at).addLocal(0, RADIUS * Math.min(size, SMALL), 0), Vector3f.UNIT_Y, HEAD + RADIUS, hit);
    }

    /** Looks for room a few steps away from the walls next to him, but never behind one of them. */
    private boolean makeRoom() {
        Vector3f at = position.clone();
        for (int i = 0; i < 8 && !isRoom(at); i++) {
            boolean moved = false;
            for (float height = RADIUS + STEP; height <= HEAD + .01f; height += (HEAD - RADIUS - STEP) / 2) {
                if (world.sphere(center.set(at).addLocal(0, height, 0), RADIUS, WALLS, hit)) {
                    float len = FastMath.sqrt(hit.normal.x * hit.normal.x + hit.normal.z * hit.normal.z);
                    float push = Math.min(hit.distance / Math.max(len, .5f) + .01f, RADIUS) / len;
                    at.addLocal(hit.normal.x * push, 0, hit.normal.z * push);
                    moved = true;
                }
            }
            if (!moved) {
                return false;
            }
        }
        Vector3f way = at.subtract(position);
        float length = way.length();
        if (length < 1e-4f || length > NUDGE || !isRoom(at)) {
            return false;
        }
        way.divideLocal(length);
        for (float height : new float[] {RADIUS * size, HEAD * size}) {
            if (world.ray(center.set(position).addLocal(0, height, 0), way, length, hit)) {
                return false;
            }
        }
        position.set(at);
        return true;
    }

    /** Hovers under the acorn cap: a short lift, and then a slow way down. */
    private void hover(InputFrame in, float dt) {
        glow = Math.max(0, glow - COPTER_COST * dt);
        if (!in.jumpHeld || glow <= 0 || in.crouch) {
            hoverDone = in.crouch;                             // crouching means down
            hoverLift = 0;
            set(Move.FALL);
            return;
        }
        hoverLift -= dt;                                       // only once in every jump
        float target = hoverLift > 0 ? 2.4f : -1.2f;
        velocity.y += (target - velocity.y) * Math.min(1, 7 * dt);
        steerInAir(dt);
    }

    /** Floats up with a nose full of air, for as long as the button is held; then it shoots him backwards. */
    private void balloon(InputFrame in, float dt) {
        glow -= BALLOON_COST * dt;
        if (glow <= 0 || !in.abilityHeld && moveTime > .25f) {
            glow = Math.max(0, glow);
            float force = Math.min(1, .45f + moveTime * .55f);
            set(Move.JET);
            airTime = COYOTE;
            airSpinUsed = false;
            controlLock = .35f;
            velocity.set(-FastMath.sin(facing) * 13 * force, 4.5f + 3.5f * force, -FastMath.cos(facing) * 13 * force);
            listener.onPlayer(Event.JET, force);
            return;
        }
        velocity.y += (2.5f - velocity.y) * Math.min(1, 4 * dt);
        velocity.x += (wishX * 3.4f - velocity.x) * Math.min(1, 3 * dt);
        velocity.z += (wishZ * 3.4f - velocity.z) * Math.min(1, 3 * dt);
        turnToWish(3.5f, dt);
    }

    private void startRush() {
        onWall = false;
        onWater = move == Move.SWIM;
        if (onWater) {
            position.y = seaLevel;
            velocity.y = 0;
        }
        set(Move.RUSH);
    }

    private void stopRushing() {
        rushing = false;
        glow = Math.max(0, glow);
        if (move == Move.RUSH) {
            airTime = 0;
            set(grounded ? Move.GROUND : Move.FALL);
        }
    }

    /** Runs very fast: over the ground, over water, and along walls that he meets at an angle. */
    private void rush(InputFrame in, float dt) {
        glow -= RUSH_COST * dt;
        float speed = Math.min(RUSH_SPEED, Math.max(horizontalSpeed(), 9) + 40 * dt);
        if (onWall) {
            // wallNormal follows the wall, also around bends
            if (world.ray(center.set(position).addLocal(0, .6f, 0), wallNormal.negate(), RADIUS + .45f, hit) && Math.abs(hit.normal.y) < .3f) {
                wallNormal.set(hit.normal.x, 0, hit.normal.z).normalizeLocal();
            } else {
                onWall = false;
            }
        }
        if (onWall) {
            float into = velocity.x * wallNormal.x + velocity.z * wallNormal.z;
            float tx = velocity.x - wallNormal.x * into;
            float tz = velocity.z - wallNormal.z * into;
            float t = Math.max(.01f, FastMath.sqrt(tx * tx + tz * tz));
            facing = FastMath.atan2(tx, tz);
            if (jumpBuffer > 0) {
                float vx = tx / t * 9 + wallNormal.x * 7.5f;
                float vz = tz / t * 9 + wallNormal.z * 7.5f;
                facing = FastMath.atan2(vx, vz);
                jump(Move.WALL_JUMP, 12, 0);
                velocity.x = vx;
                velocity.z = vz;
                controlLock = .2f;
                return;
            }
            velocity.set(tx / t * speed - wallNormal.x, Math.max(velocity.y - 7 * dt, -2.5f), tz / t * speed - wallNormal.z);
            return;
        }
        if (jumpBuffer > 0 && (grounded || onWater)) {
            jump(Move.JUMP, 11.9f, speed);
            return;
        }
        if (grounded && position.y < seaLevel) {
            leaveGround();                                     // from the beach onto the water
            position.y = seaLevel;
            velocity.y = 0;
            onWater = true;
        }
        turnToWish(grounded || onWater ? 3.6f : 1.5f, dt);
        velocity.x = FastMath.sin(facing) * speed;
        velocity.z = FastMath.cos(facing) * speed;
        if (!grounded) {
            velocity.y = Math.max(velocity.y - 20 * dt, -MAX_FALL);
            onWater = position.y + velocity.y * dt <= seaLevel && position.y > seaLevel - .5f;
            if (onWater) {
                position.y = seaLevel;
                velocity.y = 0;
            }
        }
    }

    /** Moves the air around him in a direction, at a speed. Call it in every step in which it blows. */
    public void blow(Vector3f direction, float speed) {
        if (speed > wind.length()) {
            wind.set(direction).multLocal(speed);
        }
    }

    /**
     * Carries him through the air with a velocity, as a stream does. Call it in every step in which he is in it. He
     * leaps out with a jump and drops out when he crouches; after the last call he flies on.
     */
    public void carry(Vector3f velocity) {
        if (canBeCarried()) {
            carrier.set(velocity);
            carried = true;
        }
    }

    /** True if something that carries him through the air could catch him now. */
    public boolean canBeCarried() {
        return move == Move.WIND || !grounded && carryRest <= 0 && switch (move) {
            case JUMP, DOUBLE_JUMP, TRIPLE_JUMP, BACKFLIP, LONG_JUMP, WALL_JUMP, DIVE, FALL, AIR_SPIN, COPTER, JET, WALL_SLIDE -> true;
            default -> false;
        };
    }

    private void ride(InputFrame in, float dt) {
        if (move != Move.WIND) {
            chain = 0;
            airSpinUsed = false;
            launched = false;
            rushing = false;
            set(Move.WIND);
        }
        if (in.ability && (ability == Ability.LANTERN_WINGS || ability == Ability.ACORN_COPTER) && useAbility()) {
            carryRest = .8f;
            return;
        }
        float own = tempo / unit;
        if (jumpBuffer > 0 || in.crouch) {
            boolean leap = jumpBuffer > 0;
            jumpBuffer = 0;
            carryRest = .45f;
            airTime = COYOTE;
            cutJump = true;
            set(leap ? Move.JUMP : Move.FALL);
            if (leap) {
                velocity.y = Math.max(velocity.y, 0) + 10;
                listener.onPlayer(Event.JUMP, 1);
            }
            return;
        }
        velocity.interpolateLocal(tmp.set(carrier).multLocal(own), Math.min(1, 12 * dt));
        if (horizontalSpeed() > 1) {
            turnTo(FastMath.atan2(velocity.x, velocity.z), 10, dt);
        }
    }

    private void applyWind(float dt) {
        float speed = wind.length();
        if (speed > .1f && move != Move.CLIMB && move != Move.FLOAT && move != Move.SLEEP && move != Move.CELEBRATE && move != Move.HOOKED) {
            wind.divideLocal(speed);
            if (isTiny()) {
                speed = Math.min(speed * tempo / unit, TINY_WIND);
            }
            float push = Math.max(0, speed - velocity.dot(wind)) * 6 * dt;
            if (move == Move.WINGS) {
                flyLift += wind.y * push;
                // from behind it makes him faster
                flySpeed += Math.max(0, wind.x * FastMath.sin(facing) + wind.z * FastMath.cos(facing)) * push;
            } else if (!grounded) {
                velocity.addLocal(wind.multLocal(push));
            } else if (wind.y > .5f && speed > 6) {
                leaveGround();
                set(size < 1 ? Move.COPTER : Move.FALL);
                velocity.y = 3;
            } else {
                velocity.x += wind.x * push * .4f;
                velocity.z += wind.z * push * .4f;
            }
        }
        wind.set(0, 0, 0);
    }

    /** Throws him with a velocity, as a spring does. */
    public void throwAt(Vector3f speed) {
        if (move == Move.SLEEP || move == Move.CELEBRATE) {
            return;
        }
        leaveGround();
        chain = 0;
        airSpinUsed = false;
        cutJump = true;
        airTime = COYOTE;
        velocity.set(speed);
        if (horizontalSpeed() > 3 * unit / tempo) {
            facing = FastMath.atan2(speed.x, speed.z);
            controlLock = .25f;
        }
        set(Move.DOUBLE_JUMP);
        listener.onPlayer(Event.BIG_JUMP, 1.5f);
    }

    /** Shoots him out like a ball from a cannon: until he does something else or lands, he keeps his way and hardly steers. */
    public void launch(Vector3f speed) {
        throwAt(speed);
        shot = move == Move.DOUBLE_JUMP;
    }

    /** 1, or less while the Acorn Copter makes him small. */
    public float getSize() {
        return size;
    }

    /** The direction away from the wall that he runs along, or null. */
    public Vector3f getRushWall() {
        return move == Move.RUSH && onWall ? wallNormal : null;
    }

    private Vector3f hands() {
        return position.add(0, 1.05f, 0);
    }

    public void setHooks(List<Hook> hooks) {
        this.hooks = hooks;
    }

    /** What he is hanging from, or null. */
    public Hook getHook() {
        return move == Move.HOOKED ? hook : null;
    }

    /** What the Tail Hook would catch now: the best one above him, in front of him and in sight. */
    public Hook findHook() {
        if (ability != Ability.TAIL_HOOK || move == Move.HOOKED || move == Move.SWIM || move == Move.FLOAT || move == Move.CLIMB || move == Move.HURT) {
            return null;
        }
        Hook best = null;
        float bestScore = Float.MAX_VALUE;
        Vector3f from = hands();
        for (Hook h : hooks) {
            Vector3f d = h.position.subtract(from);
            float distance = d.length();
            if (distance > h.reach || d.y < .8f || h == hook && hookRest > 0) {     // on to the next one
                continue;
            }
            float ahead = d.x * FastMath.sin(facing) + d.z * FastMath.cos(facing);
            if (ahead < -1) {
                continue;
            }
            float score = distance - ahead * .6f;
            if (score < bestScore && !world.ray(from, d.divideLocal(distance), distance - .4f, hit)) {
                best = h;
                bestScore = score;
            }
        }
        return best;
    }

    /** Swings on the rope; the stick adds speed, and jumping lets go with some extra height. */
    private void swing(InputFrame in, float dt) {
        // who presses the button again and again to catch a hook must not let go of it at once
        if (jumpBuffer > 0 && moveTime > .12f || in.crouch || in.ability && moveTime > .35f) {
            boolean leap = jumpBuffer > 0;
            jumpBuffer = 0;
            hookRest = 1;
            cutJump = true;
            airTime = COYOTE;
            set(leap ? Move.JUMP : Move.FALL);
            if (leap) {
                aimLeap();
                velocity.y = Math.max(velocity.y * .8f, 0) + 9.5f;
                listener.onPlayer(Event.JUMP, 1);
            }
            return;
        }
        rope = Math.max(ROPE, rope - 7 * dt);
        velocity.y -= 24 * dt;
        // pushing along with the swing helps much more than pushing against it, so that holding the stick builds up speed
        float along = wishX * velocity.x + wishZ * velocity.z;
        float push = along < -.5f ? 3 : velocity.length() < 11 ? 18 : 0;
        velocity.x += wishX * push * dt;
        velocity.z += wishZ * push * dt;
        velocity.multLocal(1 - .22f * dt);
        if (wish > .2f && velocity.x * wishX + velocity.z * wishZ > 0) {
            // a crooked swing becomes straight, or he would soon circle around the hook; it keeps its speed
            float speed = horizontalSpeed();
            float across = (velocity.x * wishZ - velocity.z * wishX) / (wish * wish) * Math.min(1, SWING_STRAIGHTENS * dt);
            velocity.x -= across * wishZ;
            velocity.z += across * wishX;
            float keep = speed / Math.max(horizontalSpeed(), .01f);
            velocity.x *= keep;
            velocity.z *= keep;
        }
        Vector3f out = hands().subtractLocal(hook.position);
        float length = out.length();
        if (length > rope) {
            out.divideLocal(length);
            float away = velocity.dot(out);
            // stops what stretches the rope, and pulls him back onto the circle within a few steps
            float back = Math.min((length - rope) / dt * .3f, 12);
            if (away > -back) {
                velocity.subtractLocal(out.multLocal(away + back));
            }
        }
        if (horizontalSpeed() > 1.5f) {
            turnTo(FastMath.atan2(velocity.x, velocity.z), wish > .2f ? 6 : 0, dt);
        }
    }

    /** Whoever lets go of a hook flies where the stick points, if he swings roughly that way. */
    private void aimLeap() {
        float speed = horizontalSpeed();
        if (wish < .2f || speed < .5f) {
            return;
        }
        float now = FastMath.atan2(velocity.x, velocity.z);
        float off = FastMath.normalize(FastMath.atan2(wishX, wishZ) - now, -FastMath.PI, FastMath.PI);
        if (Math.abs(off) < LEAP_AIM) {
            speed = Math.max(speed, LEAP_SPEED);               // letting go a little late must not only throw him up
            velocity.x = FastMath.sin(now + off) * speed;
            velocity.z = FastMath.cos(now + off) * speed;
        }
    }

    private void openWings() {
        float speed = velocity.length();
        flySpeed = Math.max(speed, 9);
        flyPitch = speed < .1f ? 0 : FastMath.asin(FastMath.clamp(velocity.y / speed, -.8f, .8f));
        flyTurn = 0;
        flyLift = 0;
        if (horizontalSpeed() > 1) {
            facing = FastMath.atan2(velocity.x, velocity.z);
        }
        set(Move.WINGS);
        listener.onPlayer(Event.WINGS_OPEN, 1);
    }

    /** Throws him up, with his wings open at the top if he has them. */
    public void launch(float up) {
        glow = 1;
        enter();
        float forward = Math.min(horizontalSpeed(), RUN_SPEED);
        jump(Move.TRIPLE_JUMP, up, forward);
        leave();
        launched = true;
    }

    /** Flight: height becomes speed and speed becomes height; only flapping adds to them, and costs glow. */
    private void glide(InputFrame in, float dt) {
        glow -= GLIDE_COST * dt;
        if (glow <= 0 || in.crouch || in.ability) {
            glow = Math.max(glow, 0);
            carryRest = in.crouch ? .7f : 0;                   // crouching means down, not into a stream
            set(Move.FALL);
            listener.onPlayer(Event.WINGS_CLOSE, 1);
            return;
        }
        float wanted = in.moveY > 0 ? -.09f - .92f * in.moveY : -.09f - .85f * in.moveY;
        if (flySpeed < 6) {
            wanted = Math.min(wanted, -.45f);                 // too slow to stay up
        }
        flyPitch += FastMath.clamp(wanted - flyPitch, -2.4f * dt, 2.4f * dt);
        flyTurn += (-in.moveX * 2.0f - flyTurn) * Math.min(1, 7 * dt);
        facing = FastMath.normalize(facing + flyTurn * dt, -FastMath.PI, FastMath.PI);
        if (in.jump && glow > FLAP_COST && moveTime > .15f) {
            glow -= FLAP_COST;
            jumpBuffer = 0;
            flySpeed += 2.5f;
            flyLift = 6.5f;
            listener.onPlayer(Event.FLAP, 1);
        }
        flyLift *= (float) Math.exp(-2.2f * dt);
        float up = FastMath.sin(flyPitch);
        flySpeed = Math.max(3, flySpeed + (-17 * up - .018f * flySpeed * flySpeed - .4f * Math.abs(flyTurn)) * dt);
        float along = FastMath.cos(flyPitch) * flySpeed;
        velocity.set(FastMath.sin(facing) * along, up * flySpeed + flyLift, FastMath.cos(facing) * along);
    }

    private void drum(float dt) {
        brake(60, dt);
        for (int i = drumHits; i < DRUM_HITS.length && moveTime >= DRUM_HITS[i]; i++) {
            drumHits++;
            listener.onPlayer(drumHits == DRUM_HITS.length ? Event.DRUM : Event.DRUM_HIT, 1);
        }
        if (moveTime > .8f) {
            set(Move.GROUND);
        }
    }

    public void learn(Ability learned) {
        abilities.add(learned);
        if (ability == null) {
            ability = learned;
        }
    }

    public Set<Ability> getAbilities() {
        return abilities;
    }

    /** Puts on another mask. Ignored for abilities that he has not learned. */
    public void wear(Ability next) {
        if (abilities.contains(next) && (next == Ability.ACORN_COPTER || grow())) {
            ability = next;
        }
    }

    /** The mask that he wears, or null. */
    public Ability getAbility() {
        return ability;
    }

    /** What abilities use up, from 0 to 1. */
    public float getGlow() {
        return glow;
    }

    public void addGlow(float amount) {
        glow = Math.min(1, glow + amount);
    }

    /** How far the nose points up while flying, in radians. */
    public float getFlyPitch() {
        return flyPitch;
    }

    /** How fast he turns while flying, in radians per second. */
    public float getFlyTurn() {
        return flyTurn;
    }

    private void fall(float dt) {
        float g = move == Move.LONG_JUMP ? 22 : gravity;
        velocity.y = Math.max(velocity.y - g * dt, -MAX_FALL);
    }

    private boolean canWallJump() {
        return move != Move.POUND_START && move != Move.POUND_FALL && move != Move.HURT && move != Move.DIVE && move != Move.WINGS
                && move != Move.HOOKED && move != Move.COPTER && move != Move.BALLOON && move != Move.JET && !rushing;
    }

    private void jump(Move kind, float up, float forward) {
        CollisionMesh from = ground;
        leaveGround();
        set(kind);
        jumpBuffer = 0;
        cutJump = false;
        velocity.y = up * (size < 1 && unit == 1 ? .8f : 1);
        velocity.x = FastMath.sin(facing) * forward;
        velocity.z = FastMath.cos(facing) * forward;
        if (from != null) {
            float own = tempo / unit;
            velocity.x += from.getVelocity().x * own;
            velocity.y += Math.max(0, from.getVelocity().y) * own;
            velocity.z += from.getVelocity().z * own;
        }
        airTime = COYOTE;
        listener.onPlayer(kind == Move.WALL_JUMP ? Event.WALL_JUMP : up > 13 ? Event.BIG_JUMP : Event.JUMP, up / 12);
    }

    private void dive(float speed) {
        leaveGround();
        set(Move.DIVE);
        velocity.y = 6.4f;
        float forward = FastMath.clamp(speed + 3, 10, 13);
        velocity.x = FastMath.sin(facing) * forward;
        velocity.z = FastMath.cos(facing) * forward;
        listener.onPlayer(Event.DIVE, 1);
    }

    private void leaveGround() {
        grounded = false;
        ground = null;
        airTime = 0;
        groundNormal.set(0, 1, 0);
    }

    // --- vines and water -------------------------------------------------------------------------------

    private void tryVine() {
        if (vineCooldown > 0 || move == Move.HURT || move == Move.POUND_FALL) {
            return;
        }
        for (Vine v : vines) {
            float down = v.top.y - position.y - unit;
            if (down < .4f || down > v.length + .1f) {
                continue;
            }
            v.point(down, tmp);
            float dx = tmp.x - position.x;
            float dz = tmp.z - position.z;
            if (dx * dx + dz * dz < .55f * .55f * unit * unit) {
                vine = v;
                vineDown = down;
                v.push(velocity.x * .55f * unit, velocity.z * .55f * unit, down);
                velocity.set(0, 0, 0);
                chain = 0;
                airSpinUsed = false;
                set(Move.CLIMB);
                listener.onPlayer(Event.GRAB_VINE, 1);
                return;
            }
        }
    }

    private void climb(InputFrame in, float dt) {
        float up = in.moveY;
        velocity.y = Math.abs(up) < .2f ? 0 : up * (up > 0 ? 3.4f : 5.5f);
        vineDown = FastMath.clamp(vineDown - velocity.y * dt * unit, .5f, vine.length);
        if (Math.abs(in.moveX) > .3f) {
            // sideways input swings the vine
            vine.push((wishX - 0) * 5.5f * dt * unit, wishZ * 5.5f * dt * unit, 1.5f);
            facing += -in.moveX * 1.6f * dt;
        }
        vine.point(vineDown, tmp);
        // he hangs just in front of the vine
        position.set(tmp.x - FastMath.sin(facing) * .17f * unit, tmp.y - unit, tmp.z - FastMath.cos(facing) * .17f * unit);
        if (jumpBuffer > 0) {
            if (wish > .3f) {
                faceWish();
            }
            vine.velocity(vineDown, tmp);
            float swingX = tmp.x;
            float swingZ = tmp.z;
            jump(Move.JUMP, 12.4f, wish > .3f ? 7 : 1.5f);
            velocity.x += swingX;
            velocity.z += swingZ;
            chain = 1;
            letGo();
        } else if (in.crouch) {
            leaveGround();
            velocity.set(0, 0, 0);
            letGo();
            set(Move.FALL);
        }
    }

    private void letGo() {
        vine = null;
        vineCooldown = .45f;
    }

    private void swim(InputFrame in, float dt) {
        float target = seaLevel - SWIM_DEPTH * size;
        velocity.y += ((target - position.y) / unit * 38 - velocity.y * 7) * dt;
        velocity.y = Math.max(velocity.y, -7);
        turnToWish(5, dt);
        float speed = horizontalSpeed();
        speed += FastMath.clamp(4.6f * wish - speed, -9 * dt, 12 * dt);
        velocity.x = FastMath.sin(facing) * speed;
        velocity.z = FastMath.cos(facing) * speed;
        if (jumpBuffer > 0 && position.y > target - .35f * unit) {
            chain = 0;
            jump(Move.JUMP, 12.2f, Math.max(speed, wish * 5));
        }
    }

    private Vector3f middle() {
        return center.set(position).addLocal(0, MIDDLE * size, 0);
    }

    private Water findWater() {
        Vector3f p = middle();
        for (Water w : waters) {
            if (w.contains(p)) {
                return w;
            }
        }
        return null;
    }

    private void dipInto(Water next) {
        if (next == null) {
            return;
        }
        water = next;
        float speed = velocity.length();
        leaveGround();
        rushing = false;
        chain = 0;
        airSpinUsed = false;
        velocity.multLocal(.45f);
        set(Move.FLOAT);
        Vector3f out = water.getOut(middle());
        heading.set(FastMath.sin(facing), 0, FastMath.cos(facing));
        straighten(heading, out);
        listener.onPlayer(Event.SPLASH, Math.min(1, speed / 14));
    }

    /** Makes a direction lie in the surface of the water; one that pointed straight in then points up. */
    private static void straighten(Vector3f direction, Vector3f out) {
        float d = direction.dot(out);
        direction.addLocal(out.x * -d, out.y * -d, out.z * -d);
        if (direction.lengthSquared() < .04f) {
            direction.set(0, 1, 0);
        }
        direction.normalizeLocal();
    }

    /** Swims in water that may hang: along its surface with the stick, and deeper while crouching. */
    private void floating(InputFrame in, float dt) {
        if (!water.contains(middle())) {
            Water next = findWater();
            if (next == null) {
                dryOff(Move.FALL);
                velocity.multLocal(.6f);
                fall(dt);
                return;
            }
            water = next;
        }
        middle();
        Vector3f out = water.getOut(center);
        water.getFlow(center, flow);
        if (water.isRushing()) {
            velocity.set(flow);
            straighten(heading, out);
            return;
        }
        boolean stream = flow.lengthSquared() > STREAM * STREAM;
        boolean wall = Math.abs(out.y) < .5f && !stream;
        if (stream) {
            // it takes him along, so left and right are across it, whatever way is up
            tmp.set(flow).normalizeLocal();
            tmp.cross(out, along).multLocal(in.moveX * 1.3f);
            along.addLocal(tmp.multLocal(in.moveY * .5f));
        } else if (wall) {
            // up is up, and right is right for somebody who looks at the wall
            along.set(out.z * in.moveX, in.moveY, -out.x * in.moveX);
        } else {
            along.set(wishX, 0, wishZ);
        }
        float effort = controlLock > 0 ? 0 : Math.min(1, along.length());
        if (stream) {
            heading.interpolateLocal(tmp.set(flow).addLocal(along.x * 4, along.y * 4, along.z * 4).normalizeLocal(), Math.min(1, 9 * dt));
            straighten(heading, out);
        } else if (effort > .1f) {
            heading.interpolateLocal(tmp.set(along).normalizeLocal(), Math.min(1, 9 * dt));
            straighten(heading, out);
        }
        if (!stream && jumpBuffer > 0 && moveTime > .15f && water.getDepth(center) < FLOAT_DEPTH + .5f) {
            leapOut(out, wall, effort);
            return;
        }
        float wanted = in.crouchHeld ? water.getThickness() - MIDDLE : Math.min(FLOAT_DEPTH, water.getThickness() / 2);
        float rise = FastMath.clamp((water.getDepth(center) - wanted) * 6, -5, 8);
        along.multLocal(FLOAT_SPEED);
        along.addLocal(out.x * rise, out.y * rise, out.z * rise).addLocal(flow);
        velocity.interpolateLocal(along, Math.min(1, 7 * dt));
        if (!wall && horizontalSpeed() > .5f) {
            facing = FastMath.atan2(heading.x, heading.z);
        } else if (wall) {
            facing = FastMath.atan2(-out.x, -out.z);
        }
        if (wall && in.moveY < -.5f && moveTime > .3f) {
            tmp.set(center).addLocal(0, -.45f, 0);
            if (!water.contains(tmp)) {                        // swims out at the lower edge
                dryOff(Move.FALL);
                velocity.set(out.x * 3, -1, out.z * 3);
                dryTime = .5f;
                return;
            }
        }
        // the skin of the water keeps him in
        middle().addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
        tmp.set(center);
        water.hold(center);
        velocity.addLocal((center.x - tmp.x) / dt, (center.y - tmp.y) / dt, (center.z - tmp.z) / dt);
    }

    private void leapOut(Vector3f out, boolean wall, float effort) {
        boolean overTheTop = false;
        if (wall) {
            // close to the upper edge he leaps up and over it, otherwise away from the wall
            tmp.set(center).addLocal(0, .7f, 0);
            overTheTop = along.y > .3f && !water.contains(tmp);
            Vector3f side = along.setY(0);
            float away = overTheTop ? 0 : 5.5f;
            velocity.set(out.x * away + side.x * 4, overTheTop ? 11.5f : 9.5f, out.z * away + side.z * 4);
            facing = overTheTop ? FastMath.atan2(-out.x, -out.z) : FastMath.atan2(velocity.x, velocity.z);
        } else {
            velocity.set(along.x * 5, out.y > 0 ? 12.2f : -3, along.z * 5);
            if (effort > .1f) {
                facing = FastMath.atan2(along.x, along.z);
            }
        }
        jumpBuffer = 0;
        cutJump = true;
        dryOff(out.y < -.5f ? Move.FALL : Move.JUMP);
        dryTime = overTheTop || !wall ? .35f : .25f;
        listener.onPlayer(Event.JUMP, 1);
    }

    private void dryOff(Move next) {
        water = null;
        leaveGround();
        airTime = COYOTE;
        set(next);
    }

    /** The hanging water he can swim in. */
    public void setWaters(List<Water> waters) {
        this.waters = waters;
    }

    /** The hanging water he is in, or null. */
    public Water getWater() {
        return move == Move.FLOAT ? water : null;
    }

    /** The direction out of the hanging water he is in, or null. */
    public Vector3f getWaterOut() {
        return move == Move.FLOAT ? water.getOut(middle()) : null;
    }

    /** True in water that carries him along. */
    public boolean isInStream() {
        return move == Move.FLOAT && !water.isRushing() && flow.lengthSquared() > STREAM * STREAM;
    }

    /** Where his nose points while he floats. */
    public Vector3f getHeading() {
        return heading;
    }

    // --- collision -------------------------------------------------------------------------------------

    private void advance(float dt) {
        float vx = velocity.x;
        float vz = velocity.z;
        int steps = Math.max(1, (int) Math.ceil(velocity.length() * dt * unit / (.13f * size)));
        float h = dt / steps;
        for (int i = 0; i < steps; i++) {
            position.addLocal(velocity.x * h * unit, grounded ? 0 : velocity.y * h * unit, velocity.z * h * unit);
            pushOut();
            findGround(h);
        }
        if (grounded && velocity.x * velocity.x + velocity.z * velocity.z < .25f * (vx * vx + vz * vz) && move == Move.SLIDE) {
            set(Move.GROUND);
        }
    }

    private void pushOut() {
        float low = (grounded ? RADIUS + STEP : RADIUS) * size;
        for (int i = 0; i < 4; i++) {
            boolean moved = pushFromWall(low) | pushFromWall(HEAD * size);
            if (world.sphere(center.set(position).addLocal(0, HEAD * size, 0), RADIUS * size, CEILINGS, hit)) {
                if (grounded) {
                    // a sloped ceiling pushes back instead of into the floor
                    float len = FastMath.sqrt(hit.normal.x * hit.normal.x + hit.normal.z * hit.normal.z);
                    if (len > .2f) {
                        position.addLocal(hit.normal.x / len * hit.distance, 0, hit.normal.z / len * hit.distance);
                        moved = true;
                    }
                } else {
                    position.addLocal(tmp.set(hit.normal).multLocal(hit.distance));
                    if (vineCooldown < .1f) {                  // jumping off a vine slides around the branch it hangs from
                        velocity.y = Math.min(velocity.y, 0);
                    }
                    moved = true;
                }
            }
            if (!moved) {
                return;
            }
        }
    }

    private boolean pushFromWall(float height) {
        if (!world.sphere(center.set(position).addLocal(0, height, 0), RADIUS * size, WALLS, hit) || hit.distance < 1e-4f) {
            return false;
        }
        Vector3f n = hit.normal;
        float len = FastMath.sqrt(n.x * n.x + n.z * n.z);
        float nx = n.x / len;
        float nz = n.z / len;
        // walls only push sideways, so that nobody is lifted by a steep slope while running into it
        float push = Math.min(hit.distance / Math.max(len, .5f), RADIUS * size);
        position.addLocal(nx * push, 0, nz * push);
        float into = velocity.x * nx + velocity.z * nz;
        if (into < 0) {
            velocity.x -= nx * into;
            velocity.z -= nz * into;
            if (move == Move.WINGS) {
                if (into < -.55f * flySpeed) {
                    velocity.set(nx * 4, 2, nz * 4);           // bonk
                    set(Move.FALL);
                    listener.onPlayer(Event.WINGS_CLOSE, 1);
                    return true;
                }
                flySpeed *= .97f;                              // scrapes along
                turnTo(FastMath.atan2(velocity.x, velocity.z), .1f, 1);
            } else if (rushing && (!grounded || into < -1.5f) && Math.abs(n.y) < .25f && into > -.86f * RUSH_SPEED && horizontalSpeed() > 4) {
                wallNormal.set(nx, 0, nz);                    // runs along it
                if (move != Move.RUSH || !onWall) {
                    leaveGround();
                    startRush();
                    onWall = true;
                    velocity.y = Math.max(velocity.y * .6f, 4.2f);
                }
            } else if (rushing && into < -.8f * RUSH_SPEED && move == Move.RUSH) {
                velocity.set(nx * 4, 4, nz * 4);               // bonk
                rushing = false;
                leaveGround();
                set(Move.FALL);
            } else if (!grounded && Math.abs(n.y) < .25f) {
                wallNormal.set(nx, 0, nz);
                if (canWallJump()) {
                    wallTime = 0;
                    boolean pressing = wish > .3f && (wishX * nx + wishZ * nz) < -.3f * wish;
                    if (pressing && velocity.y < 0 && move != Move.WALL_SLIDE && move != Move.SWIM && move != Move.FLOAT && height < HEAD * size) {
                        set(Move.WALL_SLIDE);
                    }
                }
                if (move == Move.WALL_SLIDE) {
                    facing = FastMath.atan2(nx, nz);
                } else if (move == Move.LONG_JUMP || move == Move.DIVE) {
                    velocity.x = nx * 2.5f;                    // bonk
                    velocity.z = nz * 2.5f;
                    set(Move.FALL);
                }
            }
        }
        return true;
    }

    private void findGround(float dt) {
        if (move == Move.FLOAT) {
            return;
        }
        if (move == Move.SWIM && position.y < seaLevel - SWIM_DEPTH * size + .1f && velocity.y < .5f) {
            // in the water the bottom only stops him from sinking further
            if (world.ray(center.set(position).addLocal(0, .6f * unit, 0), Vector3f.UNIT_Y.negate(), .6f * unit, hit)) {
                position.y += .6f * unit - hit.distance;
                if (seaLevel - position.y < (SWIM_DEPTH - .1f) * size && hit.normal.y > FLOOR) {
                    land();
                }
            }
            return;
        }
        if (!grounded && velocity.y > .01f && move != Move.WINGS) {
            return;
        }
        float above = .5f * size;
        float below = grounded ? .36f * size : (.02f + Math.max(0, -velocity.y) * dt) * unit;
        if (world.ray(center.set(position).addLocal(0, above, 0), DOWN, above + below, hit) && hit.normal.y >= FLOOR) {
            position.y += above - hit.distance;
            groundNormal.set(hit.normal);
            ground = hit.mesh;
            if (!grounded) {
                land();
            }
            return;
        }
        // nothing right below, but he may stand on an edge
        if (world.sphere(center.set(position).addLocal(0, RADIUS * size, 0), RADIUS * size + .02f * unit, FLOORS, hit)) {
            position.y += Math.max(0, hit.distance - .02f * unit) / hit.normal.y;
            groundNormal.set(0, 1, 0);
            ground = hit.mesh;
            if (!grounded) {
                land();
            }
        } else if (grounded) {
            leaveGround();
            velocity.y = 0;
            if (move == Move.RUSH) {
                velocity.y = 1;
            } else if (move != Move.SPIN && move != Move.SLEEP && move != Move.CELEBRATE) {
                set(Move.FALL);
            } else if (move == Move.SPIN) {
                set(Move.AIR_SPIN);
            }
        }
    }

    private static final Vector3f DOWN = new Vector3f(0, -1, 0);

    private void land() {
        float impact = -velocity.y;
        grounded = true;
        velocity.y = 0;
        landedTime = 0;
        airSpinUsed = false;
        hoverLift = HOVER_LIFT;
        hoverDone = false;
        launched = false;
        if (shot && horizontalSpeed() > RUN_SPEED) {              // or he slides off the other side of where he lands
            float share = RUN_SPEED / horizontalSpeed();
            velocity.x *= share;
            velocity.z *= share;
        }
        switch (move) {
            case WINGS -> {
                chain = 0;
                listener.onPlayer(Event.WINGS_CLOSE, 1);
                listener.onPlayer(impact > 14 ? Event.HARD_LAND : Event.LAND, Math.min(1, impact / 14));
                set(horizontalSpeed() > 10 ? Move.SLIDE : Move.GROUND);
            }
            case SLEEP, CELEBRATE -> {
            }
            case RUSH -> onWall = false;
            case POUND_FALL -> {
                set(Move.POUND_LAND);
                listener.onPlayer(Event.POUND_HIT, 1);
            }
            case DIVE -> {
                set(Move.SLIDE);
                listener.onPlayer(Event.LAND, 1);
            }
            default -> {
                if (move != Move.JUMP && move != Move.DOUBLE_JUMP) {
                    chain = 0;
                }
                set(Move.GROUND);
                if (rushing) {
                    startRush();
                }
                listener.onPlayer(impact > 20 ? Event.HARD_LAND : Event.LAND, Math.min(1, impact / 20));
            }
        }
    }

    // --- things that happen to him ---------------------------------------------------------------------

    /** Bounces off something he jumped on. Holding jump bounces higher. */
    public void bounce(boolean high) {
        if (move == Move.SLEEP || move == Move.CELEBRATE) {
            return;
        }
        leaveGround();
        set(Move.JUMP);
        chain = 1;
        cutJump = true;
        airTime = COYOTE;
        velocity.y = (high ? 14 : 9.5f) * unit / tempo;
        listener.onPlayer(Event.JUMP, 1);
    }

    /** Takes one part of his health and throws him back, unless he was hit a moment ago. */
    public boolean hurt(Vector3f from) {
        if (safeTime > 0 || spared || move == Move.SLEEP || move == Move.CELEBRATE) {
            return false;
        }
        if (!gentle) {
            health--;
        }
        safeTime = 1.8f;
        rushing = false;
        onWall = false;
        float dx = position.x - from.x;
        float dz = position.z - from.z;
        float len = Math.max(.01f, FastMath.sqrt(dx * dx + dz * dz));
        if (move == Move.CLIMB) {
            letGo();
        }
        leaveGround();
        velocity.set(dx / len * 6, 7.5f, dz / len * 6).multLocal(unit / tempo);
        facing = FastMath.atan2(-dx, -dz);
        if (health <= 0) {
            set(Move.SLEEP);
            listener.onPlayer(Event.SLEEP, 1);
        } else {
            set(Move.HURT);
            listener.onPlayer(Event.HURT, 1);
        }
        return true;
    }

    /** Hits cost no health then, and abilities need less glow. */
    public void setGentle(boolean gentle) {
        this.gentle = gentle;
    }

    public void heal(int parts) {
        health = Math.min(MAX_HEALTH, health + parts);
    }

    /** Holds up a lantern. @param yaw where to look, usually at the camera */
    public void celebrate(float yaw) {
        celebrationYaw = yaw;
        velocity.set(0, Math.min(0, velocity.y), 0);
        if (move == Move.CLIMB) {
            letGo();
        }
        set(Move.CELEBRATE);
    }

    public void release() {
        set(grounded ? Move.GROUND : Move.FALL);
    }

    /** While true, nothing can hurt him. Other than after a hit, he does not blink. */
    public void setSpared(boolean spared) {
        this.spared = spared;
    }

    /** Turns him a little towards a place while he stands. */
    public void turnTo(Vector3f place, float dt) {
        float diff = FastMath.normalize(FastMath.atan2(place.x - position.x, place.z - position.z) - facing, -FastMath.PI, FastMath.PI);
        facing = FastMath.normalize(facing + FastMath.clamp(diff, -6 * dt, 6 * dt), -FastMath.PI, FastMath.PI);
    }

    /** Puts him somewhere, at rest. */
    public void place(Vector3f where, float yaw) {
        position.set(where);
        velocity.set(0, 0, 0);
        facing = yaw;
        vine = null;
        leaveGround();
        airTime = 1;
        chain = 0;
        launched = false;
        rushing = false;
        carried = false;
        carryRest = 0;
        setSize(1);
        set(Move.FALL);
    }

    /** Keeps him in a seat that moves. Other than {@link #place}, this is no new fall, so he does not land again. */
    public void carry(Vector3f where, float yaw) {
        position.set(where);
        velocity.set(0, 0, 0);
        facing = yaw;
    }

    public void restore() {
        health = MAX_HEALTH;
        safeTime = 1;
    }

    // --- helpers and access ----------------------------------------------------------------------------

    private void set(Move next) {
        move = next;
        moveTime = 0;
        shot = false;
    }

    private float wishDot() {
        return wish < .01f ? 0 : (wishX * FastMath.sin(facing) + wishZ * FastMath.cos(facing)) / wish;
    }

    private void faceWish() {
        if (wish > .1f) {
            facing = FastMath.atan2(wishX, wishZ);
        }
    }

    private void turnToWish(float rate, float dt) {
        if (wish < .08f) {
            return;
        }
        turnTo(FastMath.atan2(wishX, wishZ), rate, dt);
    }

    private void turnTo(float yaw, float rate, float dt) {
        float diff = FastMath.normalize(yaw - facing, -FastMath.PI, FastMath.PI);
        facing = FastMath.normalize(facing + FastMath.clamp(diff, -rate * dt, rate * dt), -FastMath.PI, FastMath.PI);
    }

    public float horizontalSpeed() {
        return FastMath.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
    }

    /** True while his body itself is a weapon. */
    public boolean isAttacking() {
        return switch (move) {
            case SPIN, AIR_SPIN, RUSH, DIVE, SLIDE, POUND_FALL -> true;
            case POUND_LAND -> moveTime < .1f;
            default -> false;
        };
    }

    public void setSeaLevel(float seaLevel) {
        this.seaLevel = seaLevel;
    }

    public Vector3f getPosition() {
        return position;
    }

    public Vector3f getVelocity() {
        return velocity;
    }

    /** What a speed in the world feels like to him: the same, unless he is tiny. */
    public float toOwnSpeed(float speed) {
        return speed * tempo / unit;
    }

    public Vector3f getGroundNormal() {
        return groundNormal;
    }

    /** The direction he looks in; 0 is +Z. */
    public float getFacing() {
        return facing;
    }

    public Move getMove() {
        return move;
    }

    public float getMoveTime() {
        return moveTime;
    }

    public boolean isGrounded() {
        return grounded;
    }

    /** What he stands on, or null. */
    public CollisionMesh getGround() {
        return grounded ? ground : null;
    }

    public int getHealth() {
        return health;
    }

    public boolean isSafe() {
        return safeTime > 0;
    }

    public Vine getVine() {
        return vine;
    }
}
