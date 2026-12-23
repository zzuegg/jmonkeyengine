package org.jmonkeyengine.games.jaime.worlds.pinch;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Shell;
import org.jmonkeyengine.games.jaime.entity.Volley;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * The first boss, a crab as big as a hut who fights in four rounds.
 * <ol>
 * <li>He bowls shells and slams a claw that gets stuck in the sand. While it is stuck he can't block a shell.</li>
 * <li>He spins after Jaime, until he runs into a rock. Then Jaime can climb up and pound on the cracked shell.</li>
 * <li>He guards against everyone he sees, but not against someone tiny who tickles him from below.</li>
 * <li>Without his shell he is small and runs away. Now Jaime has the biggest shell of all to bowl.</li>
 * </ol>
 */
public final class BigPinch extends Entity {

    /** The quest that is done when he is beaten. */
    public static final String GROUP = "bigpinch";

    /** What he does at the moment. */
    enum Act { WAIT, STEP, BOWL, AIM, SLAM, STUCK, SPIN_UP, SPIN, DIZZY, CRACK, STAND, CROUCH, HOP, POP, FLEE, BEATEN }

    static final int ROUNDS = 4;
    /** Half the width of the shell. */
    static final float WIDE = 2.02f;
    static final float HIGH = 2.34f;
    /** The shell alone lies this much lower than on his back. */
    static final float RAISED = .7f;
    /** How high he holds his belly in the third round. */
    static final float BELLY = .78f;
    static final float AIM_TIME = 1;
    static final float SLAM_TIME = .3f;
    static final float SLAM_REACH = 2.8f;
    /** The claw hits the ground to the right of where he looks. */
    private static final float SLAM_ANGLE = .40f;
    private static final float SLAM_WIDE = 1.7f;
    /** From lifting the claw to the ground, as long as in the clip Slam. */
    private static final float SWING_TIME = .8f;
    private static final float CHASE_TIME = 3;
    private static final float HOP_TIME = .8f;
    private static final float HOP_HEIGHT = 2.6f;
    private static final float CROUCH_TIME = 1;
    private static final float CRAB_SPEED = 6.6f;               // Jaime runs 8
    private static final int TICKLES = 3;
    private static final int MOST_SHELLS = 5;
    private static final float HINT_TIME = 30;
    private static final ColorRGBA SAND = new ColorRGBA(.95f, .88f, .70f, .9f);
    private static final ColorRGBA STARS = new ColorRGBA(1, .85f, .4f, 1);
    private static final ColorRGBA WARNING = new ColorRGBA(1, .35f, .15f, 1);
    private static final String[] HINTS = {
        "His claws block every shell. Unless one of them is stuck in the sand...",
        "He can't steer when he spins. Those rocks look very hard.",
        "He sees everyone who is big. What about someone small, under his belly?",
        "Such a big empty shell. Whip it at him!"};

    private final Vector3f home;
    private final float homeYaw;
    private final float arena;
    private final List<Level.Marker> rocks = new ArrayList<>();
    private final List<Volley> volleys = new ArrayList<>();
    private final CollisionMesh dome = new CollisionMesh(dome(WIDE, HIGH, 0));
    /** Keeps the camera from looking under him, or into him, while he stands on his legs. */
    private final CollisionMesh skirt = new CollisionMesh(dome(WIDE + .2f, HIGH + BELLY, 0));
    private final PinchView view;

    private final Vector3f position;
    private final Vector3f previous;
    private final Vector3f velocity = new Vector3f();
    private final Vector3f target = new Vector3f();
    /** The empty shell in the last round. */
    private final Vector3f shell = new Vector3f();
    private final Vector3f shellBefore = new Vector3f();
    private final Vector3f shellVelocity = new Vector3f();
    private float yaw;
    private float previousYaw;
    private float walked;
    private Act act = Act.WAIT;
    private float time;
    private int round = 1;
    private int turn;                                           // counts what he did in this round
    private int tickles;
    private float swing = -1;                                   // time since he lifted the claw in the third round
    private float chased;                                       // how long he ran before he lifted the claw
    private int bounces;
    private boolean slept;
    private float unhurt;                                       // seconds without any progress
    private boolean whipped;

    BigPinch(Session session, Level.Marker marker) {
        home = marker.position().clone();
        homeYaw = yaw = previousYaw = marker.yaw();
        arena = marker.number("radius", 16);
        position = home.clone();
        previous = home.clone();
        for (Level.Marker m : session.getLevel().getMarkers()) {
            if (m.kind().equals("rock")) {
                rocks.add(m);
            }
        }
        session.getQuests().add(GROUP, false);
        dome.moveTo(position, Quaternion.IDENTITY, 0);
        session.getLevel().getWorld().add(dome);
        skirt.setSolid(false);
        session.getLevel().getWorld().add(skirt);
        view = new PinchView(session.getAssets(), session.getCamera(), node);
        node.setLocalTranslation(home);
    }

    /** A dome of rings, wound counterclockwise seen from outside. */
    private static float[] dome(float wide, float high, float low) {
        float[][] rings = {{0, low}, {wide, low}, {wide, low + .55f * (high - low)}, {.82f * wide, low + .82f * (high - low)},
            {.5f * wide, low + .98f * (high - low)}, {0, high}};
        int parts = 20;
        float[] out = new float[(rings.length - 2) * parts * 18];
        int at = 0;
        for (int r = 0; r + 1 < rings.length; r++) {
            for (int i = 0; i < parts; i++) {
                float a = FastMath.TWO_PI * i / parts;
                float b = FastMath.TWO_PI * (i + 1) / parts;
                float[][] c = {corner(rings[r], a), corner(rings[r], b), corner(rings[r + 1], b), corner(rings[r + 1], a)};
                // only one triangle at the poles
                int[] order = r == 0 ? new int[] {0, 2, 3} : r + 2 == rings.length ? new int[] {0, 1, 2} : new int[] {0, 1, 2, 0, 2, 3};
                for (int k : order) {
                    System.arraycopy(c[k], 0, out, at, 3);
                    at += 3;
                }
            }
        }
        return out;
    }

    private static float[] corner(float[] ring, float angle) {
        return new float[] {FastMath.sin(angle) * ring[0], ring[1], FastMath.cos(angle) * ring[0]};
    }

    /** True while he is out of his shell. */
    boolean isBare() {
        return act == Act.POP || act == Act.FLEE || act == Act.BEATEN || act == Act.WAIT && round == ROUNDS;
    }

    private void set(Act next) {
        act = next;
        time = 0;
    }

    // --- one step --------------------------------------------------------------------------------------

    @Override
    public void step(Session session, float dt) {
        previous.set(position);
        previousYaw = yaw;
        shellBefore.set(shell);
        time += dt;
        PlayerBody player = session.getPlayer();
        if (player.getMove() == Move.SLEEP) {
            slept = true;
        } else if (slept && session.isPlaying()) {
            startAgain(session);
        } else if (act != Act.WAIT && act != Act.BEATEN && flat(home, player.getPosition()) > arena + 4) {
            startAgain(session);                               // he left, by a fall or back to the torch
        }
        volleys.removeIf(v -> !v.step(session, position, 3));
        if (act != Act.WAIT && act != Act.BEATEN) {
            // someone tiny looks up at him, also from below
            session.keepInView(player.getSize() < 1 && !isBare() ? position.add(0, HIGH, 0) : position);
            unhurt += dt;
            if (unhurt > HINT_TIME) {
                unhurt = 0;
                session.hint(HINTS[round - 1]);
            }
        }
        switch (act) {
            case WAIT -> {
                if (session.isPlaying() && flat(home, player.getPosition()) < arena - 1.5f) {
                    session.getSounds().pitch(Sounds.Id.CRAB, position, .5f);
                    session.getEffects().ring(position, 5, SAND);
                    set(round == 3 ? Act.STAND : round == ROUNDS ? Act.FLEE : Act.STEP);
                }
            }
            case STEP -> {
                look(player.getPosition(), 3, dt);
                sidle(dt);
                if (time > 1.3f) {
                    chooseNext(player);
                }
            }
            case BOWL -> {
                look(player.getPosition(), 4, dt);
                if (time > .8f) {
                    bowl(session);
                    set(Act.STEP);
                }
            }
            case AIM -> aim(session, player, dt);
            case SLAM -> {
                if (time > SLAM_TIME) {
                    slam(session, player);
                }
            }
            case STUCK -> {
                if (time > 3.6f) {
                    session.getEffects().dust(target, 14, 2, SAND);
                    session.getSounds().pitch(Sounds.Id.BONK, target, .7f);
                    set(Act.STEP);
                }
            }
            case SPIN_UP -> {
                look(player.getPosition(), 4, dt);
                if (time > 1.1f) {
                    velocity.set(player.getPosition()).subtractLocal(position).setY(0).normalizeLocal().multLocal(12.5f);
                    bounces = 0;
                    session.getSounds().pitch(Sounds.Id.SPIN, position, .5f);
                    set(Act.SPIN);
                }
            }
            case SPIN -> spin(session, player, dt);
            case DIZZY -> dizzy(session, player);
            case CRACK -> {
                if (time > 1.6f) {
                    set(round == 3 ? Act.STAND : Act.STEP);
                }
            }
            case STAND -> stand(session, player, dt);
            case CROUCH -> {
                if (time > CROUCH_TIME) {
                    session.getSounds().pitch(Sounds.Id.BIG_JUMP, position, .6f);
                    set(Act.HOP);
                }
            }
            case HOP -> hop(session, player);
            case POP -> pop(session);
            case FLEE -> flee(session, player, dt);
            case BEATEN -> {
                position.y = Math.max(home.y, position.y - 9 * dt);
                rollShell(session, player, dt);
            }
        }
        keepShells(session);
        block(session);
        if (!isBare()) {
            shell.set(position);
        }
        moveDome(dt);
        touch(session, player);
    }

    private void chooseNext(PlayerBody player) {
        turn++;
        if (round == 1) {
            set(turn % 3 == 0 ? Act.AIM : Act.BOWL);
            chased = 0;
        } else {
            set(turn % 2 == 0 ? Act.SPIN_UP : Act.BOWL);
        }
        target.set(player.getPosition());
    }

    private void bowl(Session session) {
        long lying = session.getEntities().stream().filter(e -> e instanceof Shell s && flat(s.getPosition(), home) < arena).count();
        Shell ball = null;
        if (lying >= MOST_SHELLS) {
            for (Entity e : session.getEntities()) {            // takes the one that is farthest from Jaime
                if (e instanceof Shell s && !s.isHeld() && !s.isSliding() && (ball == null
                        || flat(s.getPosition(), session.getPlayer().getPosition()) > flat(ball.getPosition(), session.getPlayer().getPosition()))) {
                    ball = s;
                }
            }
        }
        Vector3f way = new Vector3f(FastMath.sin(yaw), 0, FastMath.cos(yaw));
        Vector3f at = position.add(way.x * (WIDE + .8f), .15f, way.z * (WIDE + .8f));
        if (ball == null) {
            ball = new Shell(session, at, false);
            session.add(ball);
        } else {
            ball.carry(at);
            ball.step(session, 0);                             // puts it there
        }
        volleys.add(new Volley(ball, way, round == 1 ? 11 : 13));
        session.getSounds().pitch(Sounds.Id.SPIN, position, .7f);
    }

    /** Rushes up to him sideways, and lifts the claw over the place where he is. */
    private void aim(Session session, PlayerBody player, float dt) {
        Vector3f p = player.getPosition();
        lookWithClaw(p, 5, dt);
        float distance = flat(position, p);
        if (distance > SLAM_REACH + .7f && time < .3f && chased < CHASE_TIME) {
            chased += dt;
            walk(p.subtract(position), 7, dt);
            time = Math.min(time, .2f);
        } else if (time < AIM_TIME * .7f) {
            placeClaw();
            if ((int) (time * 10) != (int) ((time - dt) * 10)) {
                session.getEffects().ring(target.add(0, .06f, 0), SLAM_WIDE, .25f, WARNING);
            }
        } else if (time > AIM_TIME) {
            set(Act.SLAM);
        }
    }

    private void lookWithClaw(Vector3f p, float rate, float dt) {
        float to = FastMath.atan2(p.x - position.x, p.z - position.z) + SLAM_ANGLE;
        turn(to, rate, dt);
    }

    private void placeClaw() {
        float a = yaw - SLAM_ANGLE;
        target.set(FastMath.sin(a), 0, FastMath.cos(a)).multLocal(SLAM_REACH).addLocal(position);
    }

    private void slam(Session session, PlayerBody player) {
        hitGround(session, player);
        set(Act.STUCK);
    }

    private void hitGround(Session session, PlayerBody player) {
        session.getSounds().pitch(Sounds.Id.POUND_HIT, target, .7f);
        session.getEffects().ring(target.add(0, .06f, 0), 4, SAND);
        session.getEffects().dust(target, 24, 3, SAND);
        Vector3f p = player.getPosition();
        if (flat(target, p) < SLAM_WIDE && p.y < home.y + 1) {
            player.hurt(position);
        }
    }

    private void spin(Session session, PlayerBody player, float dt) {
        yaw += 14 * dt;
        position.addLocal(velocity.x * dt, 0, velocity.z * dt);
        if (session.random(dt * 25)) {
            session.getEffects().dust(position, 2, 2, SAND);
        }
        for (Level.Marker rock : rocks) {
            if (flat(position, rock.position()) < WIDE + rock.number("radius", 1)) {
                session.getSounds().pitch(Sounds.Id.POUND_HIT, position, .8f);
                session.getEffects().sparks(position.add(0, 2, 0), 30, 6, STARS);
                yaw = FastMath.atan2(home.x - position.x, home.z - position.z);
                set(Act.DIZZY);
                return;
            }
        }
        Vector3f out = position.subtract(home).setY(0);
        if (out.length() > arena - WIDE && out.dot(velocity) > 0) {
            session.getSounds().pitch(Sounds.Id.BONK, position, .6f);
            if (++bounces > 3) {
                set(Act.STEP);
                return;
            }
            // half way back like a ball, and half way towards Jaime
            out.normalizeLocal();
            float speed = velocity.length();
            velocity.subtractLocal(out.mult(2 * velocity.dot(out))).normalizeLocal();
            Vector3f to = player.getPosition().subtract(position).setY(0).normalizeLocal();
            velocity.addLocal(to).normalizeLocal().multLocal(speed);
        }
    }

    /** Sits there and sees stars, long enough to climb up over the claw. */
    private void dizzy(Session session, PlayerBody player) {
        boolean onTop = player.getGround() == dome;
        if (onTop && player.getMove() == Move.POUND_LAND) {
            player.throwAt(player.getPosition().subtract(position).setY(0).addLocal(.01f, 0, .01f).normalizeLocal().multLocal(7).setY(9));
            crack(session);
        } else if (time > 6.5f) {
            set(Act.STEP);
        }
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (act == Act.DIZZY && session.getPlayer().getGround() == dome) {
            session.getPlayer().throwAt(from.subtract(position).setY(0).addLocal(.01f, 0, .01f).normalizeLocal().multLocal(7).setY(9));
            crack(session);
        }
    }

    /** Stands high on his legs, and hits everyone he sees. */
    private void stand(Session session, PlayerBody player, float dt) {
        Vector3f p = player.getPosition();
        boolean unseen = player.getSize() < 1;
        if (tickle(session, player)) {
            return;
        }
        if (unseen) {
            swing = -1;
            yaw += dt * .9f * FastMath.sin(time * 1.3f);        // where did he go?
            if (time > 7) {
                set(Act.CROUCH);
            }
            return;
        }
        if (swing >= 0) {
            swing += dt;
            if (swing < SWING_TIME * .6f) {
                lookWithClaw(p, 4, dt);
                placeClaw();
            }
            if (swing > SWING_TIME) {
                hitGround(session, player);
                swing = -1;
                time = 0;
            }
            return;
        }
        look(p, 5, dt);
        if (flat(position, p) < SLAM_REACH + 1.5f && session.isPlaying()) {
            if (time > .5f) {
                swing = 0;
            }
        } else {
            sidle(dt);
            if (time > 2.4f) {
                bowl(session);
                time = 0;
            }
        }
    }

    private boolean tickle(Session session, PlayerBody player) {
        Vector3f p = player.getPosition();
        if (player.getSize() == 1 || !player.isAttacking() || flat(position, p) > WIDE * .8f || p.y > home.y + BELLY) {
            return false;
        }
        tickles++;
        unhurt = 0;
        session.getSounds().pitch(Sounds.Id.CRAB, position, 1.3f + .3f * tickles);
        session.getEffects().sparks(p.add(0, .3f, 0), 12, 2, STARS);
        if (tickles < TICKLES) {
            set(Act.CROUCH);
        } else {
            nextRound(session);
            set(Act.POP);
        }
        return true;
    }

    /** Jumps, and comes down on whatever is below him. */
    private void hop(Session session, PlayerBody player) {
        float t = Math.min(1, time / HOP_TIME);
        position.y = home.y + 4 * HOP_HEIGHT * t * (1 - t);
        if (t == 1) {
            session.getSounds().pitch(Sounds.Id.POUND_HIT, position, .6f);
            session.getEffects().ring(position.add(0, .06f, 0), 5, SAND);
            session.getEffects().dust(position, 30, 4, SAND);
            if (flat(position, player.getPosition()) < WIDE + .3f && player.getPosition().y < home.y + BELLY) {
                player.hurt(position);
            }
            set(Act.STAND);
        }
    }

    /** Laughs so much that he falls out of his shell. */
    private void pop(Session session) {
        float t = Math.min(1, time / 1.2f);
        Vector3f way = home.subtract(position).setY(0);
        if (way.length() < 3) {
            way.set(FastMath.sin(yaw), 0, FastMath.cos(yaw));
        }
        if (time < .05f) {
            target.set(position).addLocal(way.normalizeLocal().multLocal(6)).setY(home.y);
            velocity.set(position);
            shell.set(position).setY(home.y);
        }
        position.interpolateLocal(velocity, target, t);
        position.y = home.y + 4 * 3 * t * (1 - t);
        if (t == 1) {
            session.getSounds().pitch(Sounds.Id.CRAB, position, 1.8f);
            set(Act.FLEE);
        }
    }

    /** Keeps away from Jaime, and from the wall. */
    private void flee(Session session, PlayerBody player, float dt) {
        rollShell(session, player, dt);
        Vector3f away = position.subtract(player.getPosition()).setY(0);
        float distance = away.length();
        if (distance < 9) {
            away.normalizeLocal();
            Vector3f out = position.subtract(home).setY(0);
            float edge = out.length() / (arena - 1);
            if (edge > .6f) {
                // along the wall, to the side that leads away
                out.normalizeLocal();
                Vector3f along = new Vector3f(out.z, 0, -out.x);
                if (along.dot(away) < 0) {
                    along.negateLocal();
                }
                away.multLocal(1 - edge).addLocal(along.multLocal(edge)).subtractLocal(out.multLocal(FastMath.sqr(edge) * .7f));
            }
            walk(away, CRAB_SPEED, dt);
            yaw = FastMath.atan2(away.x, away.z);
        } else {
            look(player.getPosition(), 6, dt);
        }
        float hit = WIDE + .5f;
        if (flat(shell, position) < hit) {
            if (shellVelocity.length() > 5) {
                beaten(session);
            } else {
                Vector3f d = position.subtract(shell).setY(0).normalizeLocal();
                position.set(shell.x + d.x * hit, position.y, shell.z + d.z * hit);
            }
        }
    }

    /** The empty shell slides like the small ones, and can be ridden like them. */
    private void rollShell(Session session, PlayerBody player, float dt) {
        float speed = shellVelocity.length();
        boolean ridden = player.isGrounded() && player.getGround() == dome;
        boolean whip = player.isAttacking() && player.getMove() != Move.POUND_FALL;
        if (whip && !whipped && !ridden && session.isPlaying() && flat(shell, player.getPosition()) < WIDE + 1.1f) {
            Vector3f way = shell.subtract(player.getPosition()).setY(0).normalizeLocal();
            Vector3f prey = position.subtract(shell).setY(0).normalizeLocal();
            if (act == Act.FLEE && way.dot(prey) > .75f) {
                way.set(prey);                                  // a little help for the aim
            }
            shellVelocity.set(way.multLocal(16));
            session.getSounds().pitch(Sounds.Id.BONK, shell, .6f);
            session.getEffects().dust(shell, 16, 3, SAND);
        } else if (whip && !whipped && ridden && speed < 3) {
            shellVelocity.set(FastMath.sin(player.getFacing()), 0, FastMath.cos(player.getFacing())).multLocal(10);
        }
        whipped = whip;
        if (ridden && speed > 1) {
            InputFrame in = session.getInput();
            float sin = FastMath.sin(session.getCameraYaw());
            float cos = FastMath.cos(session.getCameraYaw());
            shellVelocity.addLocal((in.moveY * sin - in.moveX * cos) * 14 * dt, 0, (in.moveY * cos + in.moveX * sin) * 14 * dt);
            if (shellVelocity.length() > 12) {
                shellVelocity.normalizeLocal().multLocal(12);
            }
        }
        shellVelocity.multLocal(Math.max(0, 1 - .35f * dt));
        if (shellVelocity.length() < 1) {
            shellVelocity.set(0, 0, 0);
        }
        shell.addLocal(shellVelocity.mult(dt));
        Vector3f out = shell.subtract(home).setY(0);
        bounceShell(session, out, arena - WIDE, -1);
        for (Level.Marker rock : rocks) {
            bounceShell(session, shell.subtract(rock.position()).setY(0), WIDE + rock.number("radius", 1), 1);
        }
    }

    /** @param side 1 to stay outside of a circle, -1 to stay inside */
    private void bounceShell(Session session, Vector3f from, float limit, int side) {
        float d = from.length();
        if (d < .01f || (d - limit) * side >= 0) {
            return;
        }
        from.divideLocal(d);
        shell.addLocal(from.mult(limit - d));
        float into = shellVelocity.dot(from) * side;
        if (into < 0) {
            shellVelocity.subtractLocal(from.mult(1.9f * into * side));
            if (into < -2) {
                session.getSounds().pitch(Sounds.Id.BONK, shell, .6f);
            }
        }
    }

    private void beaten(Session session) {
        round = ROUNDS + 1;
        set(Act.BEATEN);
        position.y = home.y + 2;
        shellVelocity.multLocal(.2f);
        shell.set(position).setY(home.y);                       // it lands on him, like a hat that is too big
        session.getSounds().pitch(Sounds.Id.BONK, position, .9f);
        session.getSounds().play(Sounds.Id.CHECKPOINT, position);
        session.getEffects().sparks(position.add(0, 1, 0), 60, 7, STARS);
        session.dropMangoes(position.add(0, 1.5f, 0), 20);
        session.getQuests().advance(GROUP, 1);
    }

    private void crack(Session session) {
        session.getSounds().pitch(Sounds.Id.POUND_HIT, position, 1.2f);
        session.getSounds().pitch(Sounds.Id.CRAB, position, .6f);
        session.getEffects().sparks(position.add(0, 2, 0), 50, 7, STARS);
        session.getEffects().ring(position, 6, SAND);
        session.dropMangoes(position.add(0, 2.5f, 0), 6);
        nextRound(session);
        set(Act.CRACK);
    }

    private void nextRound(Session session) {
        round++;
        turn = 0;
        tickles = 0;
        unhurt = 0;
        volleys.clear();
        session.getPlayer().heal(1);
    }

    /** Jaime woke up at the torch. The cracks stay, so that he goes on with the same round. */
    private void startAgain(Session session) {
        slept = false;
        turn = 0;
        tickles = 0;
        unhurt = 0;
        velocity.set(0, 0, 0);
        volleys.clear();
        if (act == Act.BEATEN) {
            return;
        }
        position.set(home);
        previous.set(home);
        yaw = previousYaw = homeYaw;
        if (round == ROUNDS) {
            shell.set(home);
            shellBefore.set(home);
            shellVelocity.set(0, 0, 0);
            position.addLocal(FastMath.sin(homeYaw) * -5, 0, FastMath.cos(homeYaw) * -5);
        }
        set(Act.WAIT);
    }

    // --- what touches him ------------------------------------------------------------------------------

    /** Nothing that slides leaves the arena, so that there is always something to bowl. */
    private void keepShells(Session session) {
        for (Entity e : session.getEntities()) {
            if (e instanceof Shell s && s.isSliding()) {
                Vector3f out = s.getPosition().subtract(home).setY(0);
                float distance = out.length();
                out.divideLocal(Math.max(.01f, distance));
                float speed = s.getVelocity().dot(out);
                if (distance > arena - .6f && distance < arena + 2 && speed > 0) {
                    s.getVelocity().subtractLocal(out.multLocal(1.8f * speed));
                    session.getSounds().play(Sounds.Id.BONK, s.getPosition(), .7f, .1f);
                }
            }
        }
    }

    /** Shells that slide against him. */
    private void block(Session session) {
        if (isBare() || act == Act.HOP) {
            return;
        }
        for (Entity e : session.getEntities()) {
            if (!(e instanceof Shell s) || !s.isSliding() || s.getPosition().y > home.y + 2) {
                continue;
            }
            Vector3f d = s.getPosition().subtract(position).setY(0);
            float distance = d.length();
            d.divideLocal(Math.max(.01f, distance));
            float into = -s.getVelocity().dot(d);
            if (distance > WIDE + .5f || into < 1) {
                continue;
            }
            if (act == Act.STUCK) {
                s.push(d, 6);
                crack(session);
                return;
            }
            Vector3f back = s.getVelocity().clone().setY(0).addLocal(d.mult(1.7f * into));
            float speed = back.length();
            s.push(back.divideLocal(Math.max(.01f, speed)), Math.min(speed, 6));
            session.getSounds().play(Sounds.Id.BONK, s.getPosition());
            session.getEffects().sparks(s.getPosition().add(0, .4f, 0), 8, 3, STARS);
        }
    }

    /** What happens to Jaime when he touches him. */
    private void touch(Session session, PlayerBody player) {
        if (!session.isPlaying()) {
            return;
        }
        Vector3f p = player.getPosition();
        float distance = flat(position, p);
        if (act == Act.SPIN && distance < WIDE + .35f && p.y < home.y + 2.6f) {
            player.hurt(position);
        } else if (act == Act.FLEE && distance < 1 && p.y < home.y + 1.2f) {
            // too slippery to be caught
            position.addLocal(position.subtract(p).setY(0).normalizeLocal().multLocal(.4f));
        }
    }

    /** He is as solid as a rock, except when that would push Jaime through the ground. */
    private void moveDome(float dt) {
        boolean high = act == Act.STAND || act == Act.CROUCH;
        dome.setEnabled(act != Act.SPIN && act != Act.HOP && act != Act.POP && !(act == Act.CRACK && time < .6f));
        // in the last round it is the empty shell
        float height = isBare() ? -RAISED : high ? BELLY : 0;
        dome.moveTo(shell.add(0, height, 0), Quaternion.IDENTITY, dt);
        dome.setHidingView(!high);
        skirt.setEnabled(high || act == Act.HOP);
        skirt.moveTo(new Vector3f(position.x, home.y, position.z), Quaternion.IDENTITY, dt);
    }

    // --- walking ---------------------------------------------------------------------------------------

    private void look(Vector3f p, float rate, float dt) {
        turn(FastMath.atan2(p.x - position.x, p.z - position.z), rate, dt);
    }

    private void turn(float to, float rate, float dt) {
        float diff = FastMath.normalize(to - yaw, -FastMath.PI, FastMath.PI);
        yaw += FastMath.clamp(diff, -rate * dt, rate * dt);
    }

    /** Walks sideways around the middle, and never far from it. */
    private void sidle(float dt) {
        float side = turn % 2 == 0 ? 1 : -1;
        Vector3f way = new Vector3f(FastMath.cos(yaw) * side, 0, -FastMath.sin(yaw) * side);
        way.addLocal(home.subtract(position).setY(0).multLocal(.25f));
        walk(way, 3.2f, dt);
    }

    private void walk(Vector3f way, float speed, float dt) {
        Vector3f v = way.clone().setY(0);
        if (v.length() < .01f) {
            return;
        }
        position.addLocal(v.normalizeLocal().multLocal(speed * dt));
        walked += speed * dt;
        float wide = act == Act.FLEE ? .8f : WIDE;
        for (Level.Marker rock : rocks) {
            Vector3f d = position.subtract(rock.position()).setY(0);
            float limit = wide + rock.number("radius", 1);
            if (d.length() < limit) {
                position.addLocal(d.normalize().multLocal(limit - d.length()));
            }
        }
        Vector3f out = position.subtract(home).setY(0);
        if (out.length() > arena - wide) {
            position.addLocal(out.normalize().multLocal(arena - wide - out.length()));
        }
    }

    private static float flat(Vector3f a, Vector3f b) {
        return FastMath.sqrt(FastMath.sqr(a.x - b.x) + FastMath.sqr(a.z - b.z));
    }

    // --- pictures and access ---------------------------------------------------------------------------

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(previous, position, alpha));
        float turned = previousYaw + FastMath.normalize(yaw - previousYaw, -FastMath.PI, FastMath.PI) * alpha;
        view.show(this, turned, walked, tpf);
        view.showShell(new Vector3f().interpolateLocal(shellBefore, shell, alpha).subtractLocal(node.getLocalTranslation()).subtractLocal(0, RAISED, 0));
    }

    Act getAct() {
        return act;
    }

    /** Time since he lifted the claw in the third round, or less than 0. */
    float getSwing() {
        return swing;
    }

    float getActTime() {
        return time;
    }

    /** From 1 to 4, and 5 when he is beaten. */
    public int getRound() {
        return round;
    }

    public Vector3f getPosition() {
        return position;
    }

    /** The empty shell in the last round, and before that his own place. */
    Vector3f getShell() {
        return shell;
    }

    Vector3f getTarget() {
        return target;
    }

    List<Level.Marker> getRocks() {
        return rocks;
    }

    float getYaw() {
        return yaw;
    }
}
