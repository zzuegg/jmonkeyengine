package org.jmonkeyengine.games.jaime.worlds.caldera;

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
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A metronome golem: a boulder of a head on a long neck that swings to the other side on every beat, always in line
 * with Jaime. A calm swing is short; a racing one reaches the ground and breaks what is in its way. Between two swings
 * the head can be stood on, on the fourth beat it is stone. A ground pound on the head makes him fall apart for a while.
 *
 * <p>Marker "golem": "group" of the seals that he can break.
 */
final class Golem extends Entity implements Beating {

    private static final float CALM_SWING = 34 * FastMath.DEG_TO_RAD;
    private static final float RACING_SWING = 77 * FastMath.DEG_TO_RAD;
    private static final float NECK = 4.6f;
    private static final float HIP = 1.35f;
    private static final float HEAD = .85f;
    private static final float SIGHT = 15;
    private static final float TURN = 1.5f;                    // radians per second
    private static final float SWING_SHARE = .45f;             // of a beat; the rest of it he rests
    private static final int REBUILD = 3 * Heart.BAR;

    private final Vector3f at;
    private final List<Seal> seals = new ArrayList<>();
    private final Node body;
    private final Spatial neck;
    private final CollisionMesh head;
    private final CollisionMesh hips;
    private final Vector3f headAt = new Vector3f();
    private float yaw;
    private float side = 1;
    private float from;
    private float to;
    private float angle;
    private float angleBefore;
    private float yawBefore;
    private boolean swinging;
    private boolean stone;
    private boolean struck;
    private int brokenUntil = -1;
    private float broken;
    private float brokenShown;

    Golem(Session session, Level.Marker marker) {
        at = marker.position().clone();
        body = (Node) session.getAssets().loadModel("Models/Caldera/Golem.gltf");
        Looks.dress(session.getAssets(), body);
        body.setShadowMode(ShadowMode.CastAndReceive);
        neck = body.getChild("Neck");
        node.attachChild(body);
        node.setLocalTranslation(at);
        hips = block(1.0f, 0, HIP + .3f);
        hips.moveTo(at, Quaternion.IDENTITY, 0);
        head = block(HEAD * .8f, -HEAD * .7f, HEAD * .95f);
        session.getLevel().getWorld().add(hips);
        session.getLevel().getWorld().add(head);
        from = to = angle = angleBefore = CALM_SWING;
        placeHead(0);
    }

    /** An eight-sided block around the up axis. */
    private static CollisionMesh block(float radius, float low, float high) {
        float[] t = new float[8 * 9 * 3];
        int k = 0;
        for (int i = 0; i < 8; i++) {
            float ax = radius * FastMath.sin(i * FastMath.QUARTER_PI);
            float az = radius * FastMath.cos(i * FastMath.QUARTER_PI);
            float bx = radius * FastMath.sin((i + 1) * FastMath.QUARTER_PI);
            float bz = radius * FastMath.cos((i + 1) * FastMath.QUARTER_PI);
            for (float v : new float[] {ax, low, az, bx, low, bz, bx, high, bz, ax, low, az, bx, high, bz, ax, high, az, 0, high, 0, ax, high, az, bx, high, bz}) {
                t[k++] = v;
            }
        }
        return new CollisionMesh(t);
    }

    void add(Seal seal) {
        seals.add(seal);
    }

    Vector3f getHead() {
        return headAt;
    }

    boolean isBroken() {
        return brokenUntil >= 0;
    }

    @Override
    public void beat(Session session, Heart heart) {
        int inBar = heart.getBeat() % Heart.BAR;
        stone = inBar == Heart.BAR - 1;
        if (heart.isBeat()) {
            if (brokenUntil >= 0 && heart.getBeat() >= brokenUntil) {
                brokenUntil = -1;
                head.setEnabled(true);
                session.getSounds().pitch(Sounds.Id.POUND_HIT, at, .8f);
            }
            if (!isBroken()) {
                from = angle;
                if (!stone) {
                    side = -side;
                    to = side * (heart.isRacing() ? RACING_SWING : CALM_SWING);
                    struck = false;
                }
            }
        }
        if (isBroken()) {
            return;
        }
        float t = Math.min(1, heart.getPhase() / SWING_SHARE);
        swinging = !stone && t < 1;
        angleBefore = angle;
        yawBefore = yaw;
        // speeds up on the way down and stops hard, like a hammer
        angle = stone ? to : from + (to - from) * t * t * (3 - 2 * t);
        if (!swinging && !stone) {
            face(session);
        }
        if (t >= 1 && !struck) {
            struck = true;
            strike(session, heart);
        }
        placeHead(Session.STEP);
    }

    /** Turns until his swing points at Jaime. Either end will do. */
    private void face(Session session) {
        Vector3f d = session.getPlayer().getPosition().subtract(at);
        if (d.x * d.x + d.z * d.z > SIGHT * SIGHT || Math.abs(d.y) > 7 || !session.isPlaying()) {
            return;
        }
        float diff = FastMath.normalize(FastMath.atan2(d.x, d.z) - yaw, -FastMath.HALF_PI, FastMath.HALF_PI);
        yaw += FastMath.clamp(diff, -TURN * Session.STEP, TURN * Session.STEP);
    }

    private void placeHead(float dt) {
        float out = NECK * FastMath.sin(angle);
        headAt.set(at.x + FastMath.sin(yaw) * out, at.y + HIP + NECK * FastMath.cos(angle), at.z + FastMath.cos(yaw) * out);
        head.moveTo(headAt, Quaternion.IDENTITY, dt);
    }

    private void strike(Session session, Heart heart) {
        boolean near = session.getPlayer().getPosition().distanceSquared(at) < 900;
        if (near) {
            session.getSounds().pitch(Sounds.Id.BONK, headAt, side > 0 ? .5f : .4f);
        }
        if (!heart.isRacing()) {
            return;
        }
        session.getEffects().dust(headAt.add(0, -.8f, 0), 8, 1.6f, new ColorRGBA(.6f, .5f, .3f, .7f));
        for (Seal seal : List.copyOf(seals)) {
            Vector3f p = seal.getPlace();
            if (FastMath.sqr(p.x - headAt.x) + FastMath.sqr(p.z - headAt.z) < 1.75f * 1.75f) {
                seals.remove(seal);
                seal.smash(session);
            }
        }
    }

    @Override
    public void step(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        if (isBroken() || !session.isPlaying()) {
            return;
        }
        Vector3f d = player.getPosition().add(0, .55f, 0).subtractLocal(headAt);
        if (swinging && d.length() < HEAD + .5f && !player.isSafe()) {
            player.hurt(headAt);
        } else if (!swinging && player.getMove() == Move.POUND_LAND && player.getGround() == head) {
            fallApart(session);
        }
    }

    private void fallApart(Session session) {
        Heart heart = ((CalderaRules) session.getRules()).getHeart();
        brokenUntil = heart.getBeat() + REBUILD;
        head.setEnabled(false);
        session.getPlayer().bounce(session.isJumpHeld());
        session.getSounds().pitch(Sounds.Id.POUND_HIT, headAt, .7f);
        session.getEffects().dust(headAt, 24, 3, new ColorRGBA(.6f, .5f, .3f, .8f));
        session.getEffects().sparks(headAt, 24, 5, new ColorRGBA(1, .6f, .1f, 1));
        session.dropMangoes(headAt, 4);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        Heart heart = ((CalderaRules) session.getRules()).getHeart();
        broken = isBroken() ? 1 : 0;
        brokenShown += (broken - brokenShown) * (1 - (float) Math.exp(-7 * tpf));
        float a = angleBefore + (angle - angleBefore) * alpha;
        float y = yawBefore + (yaw - yawBefore) * alpha;
        // it leans into the swing, and shivers before the next one
        float shiver = swinging || stone ? 0 : Math.max(0, heart.getPhase() * 2 - 1) * .02f * FastMath.sin(session.getTime() * 80);
        body.setLocalRotation(new Quaternion().fromAngles(0, y, 0));
        neck.setLocalRotation(new Quaternion().fromAngles(FastMath.interpolateLinear(brokenShown, a + shiver, side * 1.75f), 0, 0));
        neck.setLocalScale(1, FastMath.interpolateLinear(brokenShown, 1, .55f), 1);
        Looks.heat(body, isBroken() || stone ? 0 : .5f + 2.2f * heart.getSwell());
    }
}
