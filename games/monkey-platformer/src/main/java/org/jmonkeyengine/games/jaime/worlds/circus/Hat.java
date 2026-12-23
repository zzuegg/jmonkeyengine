package org.jmonkeyengine.games.jaime.worlds.circus;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Cylinder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A top hat as big as a hut. Whoever goes in comes out of its partner, just as fast, but in the direction of that hat.
 * So a deep fall into one hat is a wide flight out of another.
 */
public final class Hat extends Entity {

    /** How wide the opening is, from its middle, and how deep the hat. */
    static final float WIDE = 1.45f;
    static final float DEEP = 1.9f;
    private static final float WALL = .16f;
    private static final float BRIM = .75f;
    /** Nobody falls out of a hat slower than this. */
    private static final float SLOWEST = 9;
    private static final float TURN_TIME = .35f;
    /** Before a hat turns by itself, it shakes for so long. */
    private static final float WARNING = .7f;
    /** So long after the last fall through it, a hat that counts them starts again. */
    private static final float BACK = 1.6f;
    /** How far below the brim he disappears. */
    private static final float INSIDE = .15f;
    /** From so far, and at so much speed, it leads him to its middle. */
    private static final float REACH = 9;
    private static final float FAST = 7;
    private static final float CHEST = .7f;

    private static final ColorRGBA[] COLORS = {new ColorRGBA(.9f, .15f, .3f, 1), new ColorRGBA(.1f, .5f, .9f, 1), new ColorRGBA(1, .7f, .1f, 1), new ColorRGBA(.2f, .75f, .35f, 1)};

    private final String id;
    private final String to;
    private float yaw;
    private final float[] pitches;
    /** Seconds between turns, or 0 if it only turns when it is hit. */
    private final float every;
    /** After so many falls through it, it turns once and shoots him out at the speed he has collected, or 0. */
    private final int after;
    private int falls;
    private boolean open = true;
    private boolean there = true;
    private final Vector3f middle;
    private final Quaternion rotation = new Quaternion();
    private final Quaternion from = new Quaternion();
    private final Quaternion shown = new Quaternion();
    private final Vector3f out = new Vector3f();
    private final CollisionMesh body;
    private int pose;
    private float turning = 9;
    private float wait;
    private float struck = 9;
    private float pop = 9;

    /** The marker is the middle of the hat, which turns around it. */
    Hat(Session session, Level.Marker m) {
        this(session, m.text("id", ""), m.text("to", ""), m.position(), m.yaw(), angles(m.text("pitch", "0")), m.number("every", 0),
                (int) m.number("after", 0), (int) m.number("color", 0));
        wait += m.number("start", 0);
    }

    /** A hat that somebody else moves around with {@link #put}. */
    Hat(Session session, String id, String to, Vector3f middle, float yaw, int color) {
        this(session, id, to, middle, yaw, new float[] {0}, 0, 0, color);
    }

    private Hat(Session session, String id, String to, Vector3f middle, float yaw, float[] pitches, float every, int after, int color) {
        this.id = id;
        this.to = to;
        this.yaw = yaw;
        this.pitches = pitches;
        this.every = every;
        this.after = after;
        this.middle = middle.clone();
        wait = every;
        body = new CollisionMesh(walls());
        aim();
        from.set(rotation);
        shown.set(rotation);
        body.moveTo(middle, rotation, 0);
        session.getLevel().getWorld().add(body);
        node.attachChild(model(session.getAssets(), COLORS[color % COLORS.length]));
        node.setLocalTranslation(middle);
        node.setLocalRotation(rotation);
    }

    private static float[] angles(String degrees) {
        String[] parts = degrees.split(",");
        float[] angles = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            angles[i] = Float.parseFloat(parts[i].trim()) * FastMath.DEG_TO_RAD;
        }
        return angles;
    }

    /** Moves it at once. @param pitch in degrees, 0 opens upwards and 180 downwards */
    void put(Vector3f where, float yaw, float pitch) {
        middle.set(where);
        this.yaw = yaw;
        pitches[pose] = pitch * FastMath.DEG_TO_RAD;
        aim();
        from.set(rotation);
        turning = TURN_TIME;
    }

    /** Whether it leads anywhere now. */
    void setOpen(boolean open) {
        this.open = open;
    }

    /** Whether it is there at all. */
    void setThere(boolean there) {
        this.there = there;
        body.setEnabled(there);
        node.setCullHint(there ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
    }

    boolean isThere() {
        return there;
    }

    /** The tube, its bottom and the brim, which can be walked on when the hat stands. */
    private static float[] walls() {
        List<float[]> t = new ArrayList<>();
        int parts = 20;
        float bottom = -DEEP / 2;
        float top = DEEP / 2;
        float[][] profile = {{0, bottom}, {WIDE + WALL, bottom}, {WIDE + WALL, top - WALL}, {WIDE + BRIM, top - WALL}, {WIDE + BRIM, top}, {WIDE, top}, {WIDE, bottom + WALL}, {0, bottom + WALL}};
        for (int r = 0; r + 1 < profile.length; r++) {
            for (int i = 0; i < parts; i++) {
                float a = FastMath.TWO_PI * i / parts;
                float b = FastMath.TWO_PI * (i + 1) / parts;
                float[] p = corner(profile[r], a);
                float[] q = corner(profile[r], b);
                float[] s = corner(profile[r + 1], b);
                float[] u = corner(profile[r + 1], a);
                if (profile[r][0] > 0) {
                    t.add(p);
                    t.add(q);
                    t.add(s);
                }
                if (profile[r + 1][0] > 0) {
                    t.add(p);
                    t.add(s);
                    t.add(u);
                }
            }
        }
        float[] all = new float[t.size() * 3];
        for (int i = 0; i < t.size(); i++) {
            System.arraycopy(t.get(i), 0, all, i * 3, 3);
        }
        return all;
    }

    private static float[] corner(float[] ring, float angle) {
        return new float[] {FastMath.sin(angle) * ring[0], ring[1], FastMath.cos(angle) * ring[0]};
    }

    /** A stand-in until the hats have their art. */
    private static Node model(AssetManager assets, ColorRGBA color) {
        Node n = new Node("Hat");
        n.attachChild(ring(assets, WIDE + WALL, DEEP, 0, new ColorRGBA(.03f, .03f, .05f, 1)));
        n.attachChild(ring(assets, WIDE + WALL + .02f, .35f, DEEP / 2 - .45f, color));
        n.attachChild(ring(assets, WIDE + BRIM, WALL, DEEP / 2 - WALL / 2, new ColorRGBA(.03f, .03f, .05f, 1)));
        Geometry hole = ring(assets, WIDE, .02f, DEEP / 2 + .01f, color);
        hole.setMaterial(new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md"));
        hole.getMaterial().setColor("Color", color.mult(.5f));
        n.attachChild(hole);
        return n;
    }

    private static Geometry ring(AssetManager assets, float radius, float tall, float y, ColorRGBA color) {
        Geometry g = new Geometry("Ring", new Cylinder(2, 32, radius, tall, true));
        g.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_X));
        g.setLocalTranslation(0, y, 0);
        Material m = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
        m.setColor("BaseColor", color);
        m.setFloat("Metallic", 0);
        m.setFloat("Roughness", .5f);
        g.setMaterial(m);
        g.setShadowMode(ShadowMode.CastAndReceive);
        return g;
    }

    private void aim() {
        rotation.fromAngleAxis(yaw, Vector3f.UNIT_Y).multLocal(new Quaternion().fromAngleAxis(pitches[pose], Vector3f.UNIT_X));
        rotation.mult(Vector3f.UNIT_Y, out);
    }

    @Override
    public void step(Session session, float dt) {
        turning += dt;
        struck += dt;
        pop += dt;
        PlayerBody player = session.getPlayer();
        Vector3f chest = player.getPosition().add(0, CHEST * player.getSize(), 0);
        if (every > 0) {
            wait -= dt;
            if (wait <= 0) {
                wait += every;
                turn(session);
            }
        } else if (after > 0) {
            if (falls > 0 && pop > BACK) {                    // he left, or was shot out
                falls = 0;
                if (pose > 0) {
                    turn(session);
                }
            }
        } else if (pitches.length > 1 && struck > .5f && player.isAttacking() && chest.distance(middle) < WIDE + 1.4f) {
            struck = 0;
            turn(session);
        }
        float t = Math.min(1, turning / TURN_TIME);
        shown.set(from).nlerp(rotation, t * t * (3 - 2 * t));
        body.moveTo(middle, shown, dt);
        if (session.isPlaying() && t == 1 && open && there) {
            draw(player, chest, dt);
            swallow(session, player, chest);
        }
    }

    private void turn(Session session) {
        from.set(shown);
        pose = (pose + 1) % pitches.length;
        aim();
        turning = 0;
        session.getSounds().pitch(Sounds.Id.SPIN, middle, .8f);
    }

    /** Leads somebody who falls or flies towards the opening to its middle, so that a deep fall is no matter of luck. */
    private void draw(PlayerBody player, Vector3f chest, float dt) {
        Vector3f d = chest.subtract(middle);
        float along = d.dot(out);
        Vector3f side = d.subtract(out.mult(along));
        if (!player.isGrounded() && along > DEEP / 2 && along < DEEP / 2 + REACH && side.length() < WIDE * 2.2f && player.getVelocity().dot(out) < -FAST) {
            player.getPosition().subtractLocal(side.multLocal(Math.min(1, 4 * dt)));
        }
    }

    private void swallow(Session session, PlayerBody player, Vector3f chest) {
        Hat partner = ((CircusRules) session.getRules()).getHat(to);
        if (partner == null) {
            return;
        }
        Vector3f d = chest.subtract(middle);
        float along = d.dot(out) - DEEP / 2;
        float across = d.subtract(out.mult(d.dot(out))).length();
        float speed = -player.getVelocity().dot(out);
        if (along > -INSIDE || along < -DEEP || across > WIDE || speed < 0) {
            return;
        }
        partner.throwOut(session, player, Math.max(SLOWEST, speed));
        pop = 0;
        session.getEffects().sparks(getOpening(), 16, 4, STARS);
    }

    private static final ColorRGBA STARS = new ColorRGBA(1, .8f, .5f, 1);

    private void throwOut(Session session, PlayerBody player, float speed) {
        if (after > 0 && ++falls == after) {
            turn(session);
        }
        pop = 0;
        turning = TURN_TIME;                                  // it cannot hold him back until it has turned
        Vector3f feet = getOpening().addLocal(out.mult(.6f)).subtractLocal(0, CHEST * player.getSize(), 0);
        session.passThrough(feet, out.mult(speed), Math.abs(out.y) < .7f);
        session.getEffects().sparks(getOpening(), 24, 5, STARS);
        session.getSounds().pitch(Sounds.Id.RUSH, middle, 1.3f);
    }

    /** The middle of its opening. */
    Vector3f getOpening() {
        return out.mult(DEEP / 2).addLocal(middle);
    }

    /** Where it throws. */
    Vector3f getDirection() {
        return out;
    }

    String getId() {
        return id;
    }

    @Override
    public Vector3f getMiddle() {
        return middle;
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (every == 0 && after == 0 && pitches.length > 1 && turning > TURN_TIME) {
            turn(session);
            return true;
        }
        return false;
    }

    @Override
    public void drummed(Session session, Vector3f at, float radius) {
        if (at.distance(middle) < radius) {
            hit(session, Vector3f.ZERO);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float shake = every > 0 && wait < WARNING ? .05f * FastMath.sin(wait * 50) : 0;
        node.setLocalTranslation(middle);
        node.setLocalRotation(shown.mult(new Quaternion().fromAngleAxis(shake, Vector3f.UNIT_Z)));
        // it swallows and spits with its whole body
        float bulge = .18f * (float) Math.exp(-7 * pop) * FastMath.cos(pop * 22);
        node.setLocalScale(1 + bulge, 1 - bulge, 1 + bulge);
    }

    @Override
    public String toString() {
        return "Hat " + id + Arrays.toString(pitches);
    }
}
