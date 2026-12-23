package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.shape.Sphere;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Puppet;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A race against Dash, down the mountain on trays. Dash rushes on striped ice, and whoever holds the ability button there
 * rushes as well: that is how Jaime learns Stripe Rush. Snowballs roll across the way, and deep snow at its edge is slow.
 *
 * <p>Marker "tray" at the start: "way" is the line, "half" the width that can be used, "group" what the race is good for.
 */
final class TrayRace extends Entity {

    private enum State { WAITING, COUNTING, RACING, OVER }

    private static final float SPEED = 13.5f;                   // on plain ice
    private static final float RUSH = 21;
    private static final float DEEP = 8;                        // in the snow beside the ice
    private static final float DASH = 13.7f;
    private static final float DASH_RUSH = 19;
    private static final float COUNT = 3;
    private static final float STRIPE = 11;                     // how long a striped patch is
    private static final float STRIPE_WIDTH = 1.05f;            // half of it
    private static final float TRAYS = 1.65f;                   // how far apart they stay
    private static final float HOP = 7.6f;
    private static final float GRAVITY = 20;
    private static final float START = 5;
    private static final float BALL = .62f;
    private static final float LOST = 4;                        // so far from his tray he has left the race
    private static final float[][] STRIPES = {{26, -1.1f}, {58, 1.2f}, {92, -1.2f}, {124, .9f}, {160, -1}, {192, 1.2f}, {222, 0}};
    private static final float[] BALLS = {45, 78, 112, 146, 180, 211};

    /** Somebody on a tray. */
    private static final class Rider {
        private float s = START;
        private float side;
        private float speed;
        private float air;                                      // height above the ground
        private float lift;
        private float spin;                                     // seconds that he still tumbles
        private boolean rushing;
        private final Vector3f now = new Vector3f();
        private final Vector3f before = new Vector3f();
        private final Quaternion turn = new Quaternion();
        private final Quaternion turnBefore = new Quaternion();
        private float lean;
        private final Node tray = new Node("Tray");

        private void put(Session session, Slope slope) {
            before.set(now);
            turnBefore.set(turn);
            now.set(slope.place(session, s, side)).addLocal(0, air, 0);
            turn.slerp(turn, slope.turn(session, s, side), .25f);
        }

        private void settle(Session session, Slope slope) {
            now.set(slope.place(session, s, side));
            before.set(now);
            turn.set(slope.turn(session, s, side));
            turnBefore.set(turn);
        }
    }

    private final FrostRules rules;
    private final Slope slope;
    private final float half;
    private final String group;
    private final Rider me = new Rider();
    private final Rider dash = new Rider();
    private final Puppet puppet;
    private final List<Geometry> balls = new ArrayList<>();
    private State state = State.WAITING;
    private float time;
    private int count;
    private boolean won;
    private boolean ahead;
    private boolean told;
    private boolean seated;                                     // Jaime is on his tray
    private int hits;                                           // how often a ball has hit him in this race
    private boolean here;                                       // Jaime stands next to the trays
    private boolean rolled;                                     // Dash has not arrived yet

    TrayRace(Session session, FrostRules rules, Level.Marker m) {
        this.rules = rules;
        slope = new Slope(session, m.text("way", ""));
        half = m.number("half", 2.8f);
        group = m.text("group", "race");
        session.getQuests().add(group, false);
        puppet = new Puppet(session.getAssets(), session.getCamera(), "Dash");
        dash.tray.attachChild(tray(session.getAssets(), new ColorRGBA(.75f, .16f, .10f, 1)));
        me.tray.attachChild(tray(session.getAssets(), new ColorRGBA(.95f, .62f, .12f, 1)));
        puppet.getModel().setLocalTranslation(0, .10f, -.1f);
        dash.tray.attachChild(puppet.getModel());
        node.attachChild(dash.tray);
        node.attachChild(me.tray);
        for (float[] stripe : STRIPES) {
            node.attachChild(patch(session, stripe[0], stripe[1]));
        }
        for (int i = 0; i < BALLS.length; i++) {
            Geometry g = new Geometry("Rolling ball", new Sphere(20, 28, BALL));
            g.setMaterial(Snowball.material(session.getAssets()));
            g.setShadowMode(ShadowMode.CastAndReceive);
            balls.add(g);
            node.attachChild(g);
        }
        line(session);
    }

    /** Both at the start. */
    private void line(Session session) {
        for (Rider r : new Rider[] {me, dash}) {
            r.s = START;
            r.side = r == me ? -1.2f : 1.2f;
            r.speed = r.air = r.lift = r.spin = r.lean = 0;
            r.rushing = false;
            r.settle(session, slope);
        }
        puppet.play("Idle", .2f);
    }

    private static Node tray(AssetManager assets, ColorRGBA color) {
        Node n = Shapes.model(assets, "Tray");
        n.depthFirstTraversal(s -> {
            if (s instanceof Geometry g && "Frost/Paint".equals(g.getMaterial().getName())) {
                Material m = g.getMaterial().clone();
                m.setColor("BaseColor", color);
                g.setMaterial(m);
            }
        });
        return n;
    }

    /** A striped patch of ice that lies on the ground. */
    private Geometry patch(Session session, float from, float side) {
        int rows = 23;
        int columns = 5;
        float[] position = new float[rows * columns * 3];
        float[] at = new float[rows * columns * 2];
        int[] index = new int[(rows - 1) * (columns - 1) * 6];
        int k = 0;
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < columns; j++) {
                float u = 2f * j / (columns - 1) - 1;
                Vector3f p = slope.place(session, from + STRIPE * i / (rows - 1), side + u * STRIPE_WIDTH);
                int v = i * columns + j;
                position[v * 3] = p.x;
                position[v * 3 + 1] = p.y + .035f;
                position[v * 3 + 2] = p.z;
                at[v * 2] = u * .5f + .5f;
                at[v * 2 + 1] = STRIPE * i / (rows - 1);
                if (i > 0 && j > 0) {
                    int a = v - columns - 1;
                    for (int c : new int[] {a, a + 1, v, a, v, v - 1}) {
                        index[k++] = c;
                    }
                }
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, position);
        mesh.setBuffer(Type.TexCoord, 2, at);
        mesh.setBuffer(Type.Index, 3, index);
        mesh.updateBound();
        Geometry g = new Geometry("Stripes", mesh);
        Material m = new Material(session.getAssets(), "MatDefs/Frost/Stripes.j3md");
        m.setFloat("Length", STRIPE);
        g.setMaterial(m);
        g.setQueueBucket(com.jme3.renderer.queue.RenderQueue.Bucket.Transparent);
        g.setShadowMode(ShadowMode.Off);
        return g;
    }

    boolean isRunning() {
        return state == State.COUNTING || state == State.RACING;
    }

    /** True if he can start the race from where he stands. */
    boolean isOffered() {
        return here && !isRunning();
    }

    private static boolean onStripes(Rider r) {
        for (float[] stripe : STRIPES) {
            if (r.s > stripe[0] && r.s < stripe[0] + STRIPE && Math.abs(r.side - stripe[1]) < STRIPE_WIDTH + .25f && r.air < .1f) {
                return true;
            }
        }
        return false;
    }

    /** Where a ball that rolls to and fro is now, from -1 to 1. */
    private float ballSide(int i, float t) {
        return FastMath.sin(t * (1.15f + .1f * (i % 3)) + i * 1.9f);
    }

    /** Before Jaime moves. While he races, nothing that he presses reaches him directly. */
    void steer(Session session, float dt) {
        time += dt;
        PlayerBody player = session.getPlayer();
        InputFrame in = session.getInput();
        switch (state) {
            case WAITING, OVER -> {
                if (state == State.OVER) {
                    if (dash.s < slope.getLength() - 2) {
                        glide(session, dash, 9, dt);            // he comes down to the finish as well
                        rolled = true;
                    } else if (rolled) {
                        rolled = false;
                        puppet.play(won ? "Wave" : "Victory", .3f);
                    }
                    if (player.getPosition().distance(dash.now) > 45) {
                        state = State.WAITING;                  // nobody looks: he climbs up again
                        line(session);
                    }
                }
                here = state == State.WAITING ? player.getPosition().distance(dash.now) < 3.2f || player.getPosition().distance(me.now) < 2.2f
                        : player.getPosition().distance(dash.now) < 3.4f;
                if (here && player.isGrounded() && rules.getHeld() == null) {
                    session.offer(state == State.WAITING ? "Race Dash down the mountain" : "Race again", () -> start(session));
                }
                if (here && !told) {
                    told = true;
                    session.hint("Dash: Trays down to the sea? I never slow down, I only pause for snacks!");
                }
            }
            case COUNTING, RACING -> {
                if (!session.isPlaying() || seated && player.getPosition().distance(me.now) > LOST) {   // beaten, or back at a checkpoint
                    state = State.WAITING;
                    line(session);
                    return;
                }
                float wish = wish(session);
                boolean jump = in.jump;
                boolean rush = in.abilityHeld || in.ability;
                in.clear();
                in.crouchHeld = true;
                if (state == State.COUNTING) {
                    count(session);
                } else {
                    ride(session, wish, jump, rush, dt);
                }
                if (state != State.OVER) {
                    Vector3f w = slope.way(me.s);
                    player.place(me.now.add(0, .10f, 0), FastMath.atan2(w.x, w.z) + (me.spin > 0 ? me.spin * 9 : 0));
                    seated = true;
                    session.keepInView(slope.middle(Math.min(slope.getLength(), me.s + 16)).addLocal(0, -1.5f, 0));
                }
            }
            default -> throw new IllegalStateException();
        }
    }

    /** What the stick means here: from -1, left, to 1, right. */
    private float wish(Session session) {
        InputFrame in = session.getInput();
        float yaw = session.getCameraYaw();
        float x = in.moveY * FastMath.sin(yaw) - in.moveX * FastMath.cos(yaw);
        float z = in.moveY * FastMath.cos(yaw) + in.moveX * FastMath.sin(yaw);
        Vector3f w = slope.way(me.s);
        return FastMath.clamp((-x * w.z + z * w.x) * 1.2f, -1, 1);
    }

    void start(Session session) {
        line(session);
        state = State.COUNTING;
        time = 0;
        count = 0;
        won = false;
        seated = false;
        hits = 0;
        puppet.play("Crouch", .25f);
        session.hint("On the stripes, hold the ability button!");
    }

    private void count(Session session) {
        if (time > count && count < COUNT) {
            count++;
            session.getSounds().pitch(Sounds.Id.CHIME, me.now, .75f);
        }
        if (time >= COUNT) {
            state = State.RACING;
            session.getSounds().pitch(Sounds.Id.CHIME, me.now, 1.5f);
        }
    }

    private void ride(Session session, float wish, boolean jump, boolean rush, float dt) {
        // Jaime
        me.rushing = rush && me.spin <= 0 && (onStripes(me) || me.rushing && me.speed > SPEED + 3);
        me.lean += (wish - me.lean) * Math.min(1, 8 * dt);
        me.side += me.lean * 6.2f * dt + slope.bend(me.s) * me.speed * -.55f * dt;     // bends carry him to their outside
        me.side = FastMath.clamp(me.side, -half - .5f, half + .5f);
        boolean deep = Math.abs(me.side) > half - .25f && me.air <= 0;
        glide(session, me, me.rushing && onStripes(me) ? RUSH : deep ? DEEP : SPEED, dt);
        if (jump && me.air <= 0 && me.spin <= 0) {
            me.lift = HOP;
            session.getSounds().play(Sounds.Id.JUMP, me.now, .7f, .1f);
        }
        // Dash keeps to the stripes, slows a little when he is far in front, and never when he is behind
        float target = 0;
        for (float[] stripe : STRIPES) {
            if (dash.s < stripe[0] + STRIPE) {
                target = dash.s > stripe[0] - 14 ? stripe[1] : -stripe[1] * .3f;
                break;
            }
        }
        dash.side += FastMath.clamp(target - dash.side, -3 * dt, 3 * dt);
        dash.rushing = onStripes(dash);
        glide(session, dash, (dash.rushing ? DASH_RUSH : DASH) - FastMath.clamp((dash.s - me.s - 18) * .15f, 0, 3), dt);
        for (int i = 0; i < BALLS.length; i++) {
            if (Math.abs(BALLS[i] - me.s) < BALL + .45f && Math.abs(ballSide(i, time) * half * .8f - me.side) < BALL + .4f && me.air < BALL * 1.6f && me.spin <= 0) {
                me.spin = .7f;
                hits++;
                me.speed *= .45f;
                session.getSounds().play(Sounds.Id.BONK, me.now, .8f, .1f);
                session.getEffects().dust(me.now.add(0, .5f, 0), 16, 3, Snowball.POWDER);
            }
            if (BALLS[i] - dash.s < dash.speed * .3f && dash.air <= 0 && dash.s < BALLS[i]) {
                dash.lift = HOP;
            }
        }
        // the trays push each other aside
        float between = dash.side - me.side;
        float near = TRAYS - FastMath.sqrt(between * between + (dash.s - me.s) * (dash.s - me.s));
        if (near > 0 && Math.abs(me.air - dash.air) < .5f) {
            float push = Math.signum(between == 0 ? 1 : between) * Math.min(near, 5 * dt);
            me.side = FastMath.clamp(me.side - push * .5f, -half - .5f, half + .5f);
            dash.side += push;
        }
        boolean leads = me.s > dash.s;
        if (leads != ahead && me.s > 20) {
            ahead = leads;
            session.getSounds().pitch(Sounds.Id.MENU, me.now, leads ? 1.3f : .8f);
        }
        if (me.s >= slope.getLength() - 2 || dash.s >= slope.getLength() - 2 && me.s < dash.s - 22) {
            finish(session, me.s > dash.s);
        }
    }

    private void glide(Session session, Rider r, float wanted, float dt) {
        r.spin -= dt;
        float pull = wanted > r.speed ? wanted > SPEED + 2 ? 26 : 6.5f : 7;
        r.speed += FastMath.clamp(wanted - r.speed, -pull * dt, pull * dt);
        r.s = Math.min(slope.getLength() - 1.5f, r.s + r.speed * dt);
        if (r.lift != 0 || r.air > 0) {
            r.air += r.lift * dt;
            r.lift -= GRAVITY * dt;
            if (r.air <= 0) {
                r.air = r.lift = 0;
                session.getEffects().dust(r.now, 6, 1.6f, Snowball.POWDER);
            }
        }
        r.put(session, slope);
        if (r.air <= 0 && session.random(dt * (r.rushing ? 50 : 22))) {
            session.getEffects().dust(r.now.subtract(slope.way(r.s).mult(.6f)), 1, r.rushing ? 2.2f : 1.2f, Snowball.POWDER);
        }
    }

    private void finish(Session session, boolean first) {
        state = State.OVER;
        won = first;
        told = true;
        Vector3f w = slope.way(me.s);
        session.getPlayer().throwAt(new Vector3f(w.x * 5, 7, w.z * 5));
        rolled = true;
        if (first) {
            session.getQuests().advance(group, 0);
            if (!session.getPlayer().getAbilities().contains(Ability.STRIPE_RUSH)) {
                session.teach(Ability.STRIPE_RUSH);             // its explanation must stay on the screen
            } else {
                session.hint("Dash: You rush like one of us! Your stripes suit you.");
            }
        } else {
            session.hint("Dash: So close! Hold tight on the stripes, and hop over the snowballs. Once more?");
        }
    }

    boolean isWon() {
        return won;
    }

    int getHits() {
        return hits;
    }

    boolean isOver() {
        return state == State.OVER;
    }

    /**
     * What a player would do now, for scripts: a good one, one who is "slow" because he does not know the stripes, one who
     * steers at every ball to "hop" over it, or one who lets them "bump" him.
     */
    void play(Session session, InputFrame in, String style) {
        if (state == State.WAITING || state == State.OVER) {
            in.interact = true;
            return;
        }
        float target = 0;
        for (float[] stripe : STRIPES) {
            if (me.s < stripe[0] + STRIPE) {
                target = stripe[1];
                break;
            }
        }
        for (int i = 0; i < BALLS.length; i++) {
            float to = BALLS[i] - me.s;
            in.jump |= !style.equals("bump") && to > 0 && to < me.speed * .28f && to > me.speed * .15f;
            if ((style.equals("hop") || style.equals("bump")) && to > -BALL && to < 14) {
                target = ballSide(i, time) * half * .8f;
            }
        }
        Vector3f w = slope.way(me.s);
        float turn = FastMath.clamp((target - me.side) * 1.6f + slope.bend(me.s) * me.speed * .09f, -1, 1);
        float yaw = session.getCameraYaw();
        float x = -w.z * turn;
        float z = w.x * turn;
        in.moveY = x * FastMath.sin(yaw) + z * FastMath.cos(yaw);
        in.moveX = z * FastMath.sin(yaw) - x * FastMath.cos(yaw);
        in.abilityHeld = style.isEmpty();
    }

    @Override
    public void step(Session session, float dt) {
        if (!isRunning()) {
            dash.before.set(dash.now);
            dash.turnBefore.set(dash.turn);
            me.before.set(me.now);
            me.turnBefore.set(me.turn);
        } else if (state == State.COUNTING) {
            me.put(session, slope);
            dash.put(session, slope);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        for (Rider r : new Rider[] {me, dash}) {
            r.tray.setLocalTranslation(new Vector3f().interpolateLocal(r.before, r.now, alpha));
            Quaternion q = new Quaternion();
            q.slerp(r.turnBefore, r.turn, alpha);
            float spin = r.spin > 0 ? r.spin * 9 : 0;
            r.tray.setLocalRotation(q.multLocal(new Quaternion().fromAngles(-r.lift * .02f, spin, r.lean * .22f)));
        }
        if (isRunning()) {
            puppet.play(dash.rushing ? "Dive" : dash.air > 0 ? "Fall" : "Crouch", .15f);
        }
        for (int i = 0; i < balls.size(); i++) {
            Vector3f p = slope.place(session, BALLS[i], ballSide(i, time) * half * .8f);
            Geometry g = balls.get(i);
            g.setLocalTranslation(p.addLocal(0, BALL, 0));
            Vector3f w = slope.way(BALLS[i]);
            g.setLocalRotation(new Quaternion().fromAngleAxis(ballSide(i, time) * half * .8f / BALL, new Vector3f(w.x, 0, w.z).normalizeLocal()));
        }
    }
}
