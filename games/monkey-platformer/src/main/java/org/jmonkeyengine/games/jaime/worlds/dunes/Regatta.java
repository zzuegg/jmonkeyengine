package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * The race of the sand glider against the sun: through all pairs of posts before it has set. Dunes that move push the
 * glider when it runs down their backs, and throw it into the air at the top.
 */
final class Regatta extends Entity {

    private static final ColorRGBA SAND = new ColorRGBA(1, .8f, .5f, .6f);
    private static final float DECK = .5f;
    private static final float LOOK_AHEAD = 24;
    private static final float CRUISE = 11;
    private static final float FASTEST = 24;
    private static final float GRAVITY = 17;
    private static final float WIDTH = 4.2f;                   // of a gate, from its middle

    private final DunesRules rules;
    private final SandSea sea;
    private final Vector3f home;
    private final float homeYaw;
    private final String group;
    private final float seconds;
    private final List<Vector3f> gates = new ArrayList<>();
    private final Vector3f position;
    private final Vector3f previous = new Vector3f();
    private float yaw;
    private float shownYaw;
    private float speed;
    private float rise;                                        // vertical speed
    private float lean;
    private boolean airborne;
    private boolean ridden;
    private boolean racing;
    private int next;
    private float raceTime;
    private float awayTime;
    private final CollisionMesh deck;
    private final Spatial sail;
    private final Geometry beacon;
    private final Quaternion q = new Quaternion();
    private final Quaternion shownTurn = new Quaternion();
    private float sailTurn;

    Regatta(DunesRules rules, Session session, Level.Marker m, SandSea sea) {
        this.rules = rules;
        this.sea = sea;
        home = m.position();
        homeYaw = m.yaw();
        yaw = shownYaw = homeYaw;
        group = m.text("group", "regatta");
        seconds = m.number("seconds", 60);
        position = home.clone();
        previous.set(home);
        List<Level.Marker> found = new ArrayList<>();
        for (Level.Marker g : session.getLevel().getMarkers()) {
            if (g.kind().equals("buoy")) {
                found.add(g);
            }
        }
        found.sort(Comparator.comparingDouble(g -> g.number("order", 0)));
        found.forEach(g -> gates.add(g.position()));
        session.getQuests().add(group, false);
        Node model = rules.getProps().load("Glider");
        sail = model.getChild("Sail");
        node.attachChild(model);
        Geometry plank = new Geometry("Deck", new Box(.62f, .1f, 1.5f));
        plank.setLocalTranslation(0, DECK - .1f, 0);
        plank.updateGeometricState();
        deck = CollisionMesh.of(plank, Matrix4f.IDENTITY);
        session.getLevel().getWorld().add(deck);
        deck.moveTo(position, turn(), 0);
        beacon = rules.getProps().pillar(1.1f, 16);
        session.getScene().attachChild(beacon);
        beacon.setCullHint(Spatial.CullHint.Always);
        node.setLocalTranslation(home);
    }

    private Quaternion turn() {
        return new Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y);
    }

    boolean isRidden() {
        return ridden;
    }

    /** For the script that plays the race. */
    Vector3f getNextGate() {
        return gates.get(Math.min(next, gates.size() - 1));
    }

    Vector3f getPosition() {
        return position;
    }

    float getYaw() {
        return yaw;
    }

    boolean isDone(Session session) {
        return session.getQuests().isComplete(group);
    }

    /** Before Jaime moves: the glider goes on, and he stays on its deck. */
    void sail(Session session, float dt) {
        previous.set(position);
        PlayerBody player = session.getPlayer();
        boolean on = player.isGrounded() && player.getGround() == deck && session.isPlaying();
        if (!ridden) {
            if (on) {
                board(session);
            } else if (position.distance(home) > 1 && (awayTime += dt) > 1.5f) {
                goHome(session);
            }
            if (!ridden) {
                deck.moveTo(position, turn(), 0);
                return;
            }
        }
        InputFrame in = session.getInput();
        float steer = in.moveX;
        boolean brake = in.moveY < -.5f;
        boolean hop = in.jump;
        boolean leaves = in.interact || in.crouch;
        in.clear();
        if (leaves && sea.depth(position.x, position.z) < 2 || !session.isPlaying()) {
            leave(session, true);
            return;
        }
        drive(session, steer, brake, hop, dt);
        race(session, dt);
        if (!ridden) {
            return;
        }
        deck.moveTo(position, turn(), dt);
        // he holds on to the mast, whatever the dunes do
        player.getPosition().set(position.x, position.y + DECK, position.z);
        player.getVelocity().set(0, 0, 0);
        // the stick steers the glider, so the camera has to look where it goes
        session.keepInView(position.add(FastMath.sin(yaw) * LOOK_AHEAD, 0, FastMath.cos(yaw) * LOOK_AHEAD));
    }

    private void board(Session session) {
        ridden = true;
        awayTime = 0;
        speed = 3;
        rise = 0;
        airborne = false;
        next = 0;
        racing = false;
        session.getSounds().play(Sounds.Id.VINE, position);
    }

    private void drive(Session session, float steer, boolean brake, boolean hop, float dt) {
        lean += (steer - lean) * Math.min(1, 6 * dt);
        yaw -= lean * (airborne ? .8f : 1.75f) * dt;
        float sin = FastMath.sin(yaw);
        float cos = FastMath.cos(yaw);
        if (!airborne) {
            Vector3f n = sea.normal(position.x, position.z);
            float downhill = (n.x * sin + n.z * cos) / n.y;
            speed += (GRAVITY * downhill + (CRUISE - speed) * (speed < CRUISE ? .9f : .16f) - Math.abs(lean) * speed * .10f) * dt;
            if (brake) {
                speed -= 14 * dt;
            }
        }
        speed = FastMath.clamp(speed, 1.5f, FASTEST);
        position.x += sin * speed * dt;
        position.z += cos * speed * dt;
        if (sea.depth(position.x, position.z) < 2.5f) {         // the shore turns it around, gently
            float inX = FastMath.sign(home.x - position.x);
            float inZ = position.z < home.z + 6 ? 1 : 0;
            Vector3f middle = rules.getSeaCenter();
            inX = middle.x - position.x;
            inZ += middle.z - position.z;
            float diff = FastMath.normalize(FastMath.atan2(inX, inZ) - yaw, -FastMath.PI, FastMath.PI);
            yaw += FastMath.clamp(diff, -2.6f * dt, 2.6f * dt);
            speed = Math.min(speed, 8);
        }
        float ground = sea.height(position.x, position.z);
        if (airborne) {
            rise -= GRAVITY * 1.25f * dt;
            position.y += rise * dt;
            if (position.y <= ground) {
                airborne = false;
                session.getSounds().play(Sounds.Id.LAND, position, .8f, .1f);
                session.getEffects().dust(position, 10, 1.8f, SAND);
            }
        }
        if (!airborne) {
            float up = (ground - previous.y) / dt;
            if (hop) {
                rise = Math.max(up, 0) + 6.5f;
                airborne = true;
                session.getSounds().play(Sounds.Id.JUMP, position);
            } else if (rise > 2.2f && up < rise - 1.1f) {     // the dune falls away faster than the glider
                airborne = true;
            } else {
                rise = up;
            }
            if (!airborne) {
                position.y = ground;
                if (session.random() < speed * dt * .9f) {
                    session.getEffects().dust(new Vector3f(position.x - sin * 1.6f, position.y + .1f, position.z - cos * 1.6f), 1, .5f + speed * .06f, SAND);
                }
            } else {
                position.y += rise * dt;
            }
        }
    }

    private void race(Session session, float dt) {
        if (isDone(session)) {
            if (position.distance(home) < 7 && previous.distance(home) >= 7) {
                leave(session, true);
            }
            return;
        }
        if (racing) {
            raceTime += dt;
            float t = raceTime / seconds;
            rules.getCourse(DunesRules.SUN).move(FastMath.interpolateLinear(t, .1f, 1));
            if (t >= 1) {
                session.getSounds().play(Sounds.Id.SLEEP, position);
                leave(session, false);
                return;
            }
        }
        Vector3f gate = gates.get(next);
        float dx = gate.x - position.x;
        float dz = gate.z - position.z;
        if (dx * dx + dz * dz > WIDTH * WIDTH) {
            return;
        }
        if (next == 0) {
            racing = true;
            raceTime = 0;
        }
        next++;
        session.getSounds().pitch(Sounds.Id.CHIME, position, (float) Math.pow(2, Math.min(next - 1, 12) / 12.0));
        session.getEffects().sparks(position.add(0, 1.2f, 0), 20, 4, Props.GOLD);
        if (next == gates.size()) {
            racing = false;
            session.getQuests().advance(group, 0);
        }
    }

    /** @param safely false if the sun was faster: glider and rider start again */
    private void leave(Session session, boolean safely) {
        ridden = false;
        racing = false;
        PlayerBody player = session.getPlayer();
        if (safely && !session.isPlaying()) {
            return;
        }
        goHome(session);
        player.place(home.add(FastMath.cos(homeYaw) * 2.6f, .6f, -FastMath.sin(homeYaw) * 2.6f), homeYaw);
        session.getEffects().dust(player.getPosition(), 14, 1.6f, SAND);
    }

    private void goHome(Session session) {
        session.getEffects().dust(position, 14, 1.6f, SAND);
        position.set(home);
        previous.set(home);
        yaw = shownYaw = homeYaw;
        awayTime = 0;
        next = 0;
        deck.moveTo(position, turn(), 0);
    }

    @Override
    public void step(Session session, float dt) {
        // it moves before Jaime does, see sail
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        Vector3f at = new Vector3f().interpolateLocal(previous, position, alpha);
        node.setLocalTranslation(at);
        shownYaw += FastMath.normalize(yaw - shownYaw, -FastMath.PI, FastMath.PI) * Math.min(1, 22 * tpf);
        Vector3f up = airborne || !ridden ? Vector3f.UNIT_Y : sea.normal(at.x, at.z);
        Vector3f ahead = new Vector3f(FastMath.sin(shownYaw), airborne ? FastMath.clamp(rise * .03f, -.3f, .3f) : 0, FastMath.cos(shownYaw));
        Vector3f left = up.cross(ahead).normalizeLocal();
        ahead = left.cross(up);
        q.fromAxes(left, up, ahead);
        q.multLocal(new Quaternion().fromAngleAxis(lean * .16f, Vector3f.UNIT_Z));
        shownTurn.slerp(q, 1 - (float) Math.exp(-9 * tpf));
        shownTurn.normalizeLocal();
        node.setLocalRotation(shownTurn);
        sailTurn += ((ridden ? .25f + lean * .5f : .5f * FastMath.sin(raceTime * .2f)) - sailTurn) * Math.min(1, 5 * tpf);
        sail.setLocalRotation(new Quaternion().fromAngleAxis(sailTurn * .5f, Vector3f.UNIT_Y));
        boolean guide = ridden && next < gates.size() && !isDone(session);
        beacon.setCullHint(guide ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        if (guide) {
            Vector3f g = gates.get(next);
            beacon.setLocalTranslation(g.x, sea.height(g.x, g.z) - 3, g.z);
            beacon.setLocalScale(1 + .08f * FastMath.sin(raceTime * 6), 1, 1 + .08f * FastMath.sin(raceTime * 6));
        }
    }
}
