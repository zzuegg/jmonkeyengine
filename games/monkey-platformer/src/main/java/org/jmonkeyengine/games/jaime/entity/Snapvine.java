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
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * The snapvine. Rooted to its place, it follows Jaime with its head, leans back, and bites where he stood. Then its
 * head lies on the ground for a moment, which is the time to hit it.
 */
public final class Snapvine extends Entity {

    private enum Mood { SWAY, WATCH, AIM, BITE, DAZED, BEATEN }

    private static final float SIGHT = 5.5f;
    private static final float REACH = 3;
    private static final int SEGMENTS = 7;

    private final Vector3f root;
    private final Vector3f head = new Vector3f();               // relative to the root
    private final Vector3f previous = new Vector3f();
    private final Vector3f goal = new Vector3f();
    private Mood mood = Mood.SWAY;
    private float moodTime;
    private float facing;
    private float time;
    private float jaw;
    private boolean bitten;
    private final Spatial bud;
    private final Spatial upper;
    private final Spatial lower;
    private final Spatial[] stem = new Spatial[SEGMENTS];

    public Snapvine(Session session, Level.Marker marker) {
        root = marker.position();
        facing = marker.yaw();
        Node model = (Node) session.getAssets().loadModel("Models/Creatures/Snapvine/Snapvine.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        bud = model.getChild("Head");
        upper = model.getChild("Upper");
        lower = model.getChild("Lower");
        Spatial piece = model.getChild("Stem");
        Node parent = piece.getParent();
        for (int i = 0; i < SEGMENTS; i++) {
            stem[i] = i == 0 ? piece : piece.clone();
            parent.attachChild(stem[i]);
        }
        node.setLocalTranslation(root);
        head.set(FastMath.sin(facing) * .5f, 1.3f, FastMath.cos(facing) * .5f);
        previous.set(head);
        time = session.random() * 9;
    }

    private void set(Mood next) {
        mood = next;
        moodTime = 0;
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        moodTime += dt;
        previous.set(head);
        PlayerBody player = session.getPlayer();
        Vector3f d = player.getPosition().subtract(root);
        float distance = FastMath.sqrt(d.x * d.x + d.z * d.z);
        // what he does too quietly it does not notice
        boolean seen = session.isPlaying() && distance < SIGHT && Math.abs(d.y) < 2.5f;
        float stiff = 9;
        switch (mood) {
            case SWAY -> {
                goal.set(FastMath.sin(facing) * .5f + .15f * FastMath.sin(time * 1.1f), 1.3f + .08f * FastMath.sin(time * 1.7f),
                        FastMath.cos(facing) * .5f + .15f * FastMath.cos(time * .9f));
                if (seen) {
                    set(Mood.WATCH);
                }
            }
            case WATCH -> {
                turn(d, 4, dt);
                goal.set(FastMath.sin(facing) * .75f, 1.35f + .12f * FastMath.sin(time * 6), FastMath.cos(facing) * .75f);
                if (!seen) {
                    set(Mood.SWAY);
                } else if (distance < REACH + .3f && moodTime > .5f) {
                    set(Mood.AIM);
                    session.getSounds().pitch(Sounds.Id.VINE, root, 1.4f);
                }
            }
            case AIM -> {
                if (moodTime < .3f) {
                    turn(d, 9, dt);                            // the last moment is too late to follow him
                }
                goal.set(FastMath.sin(facing) * -.7f, 1.55f, FastMath.cos(facing) * -.7f);
                if (moodTime > .55f) {
                    float reach = FastMath.clamp(distance, 1.1f, REACH);
                    goal.set(FastMath.sin(facing) * reach, FastMath.clamp(d.y, -.6f, 1.2f) + .28f, FastMath.cos(facing) * reach);
                    bitten = false;
                    set(Mood.BITE);
                }
            }
            case BITE -> {
                stiff = 26;
                if (!bitten && moodTime > .12f) {
                    bitten = true;
                    session.getSounds().pitch(Sounds.Id.BONK, root.add(head), 1.3f);
                    session.getEffects().dust(root.add(goal), 8, 1.2f, new ColorRGBA(.86f, .80f, .68f, .55f));
                }
                if (moodTime > .22f) {
                    set(Mood.DAZED);
                }
            }
            case DAZED -> {
                goal.y = Math.min(goal.y, .28f + .03f * FastMath.sin(time * 9));
                if (moodTime > 1.5f) {
                    set(Mood.WATCH);
                }
            }
            case BEATEN -> {
                goal.set(FastMath.sin(facing) * .5f, .1f, FastMath.cos(facing) * .5f);
                if (moodTime > .7f) {
                    session.getEffects().dust(root.add(0, .4f, 0), 12, 1.6f, new ColorRGBA(.5f, .8f, .3f, .8f));
                    session.dropMangoes(root.add(0, .6f, 0), 4);
                    remove();
                }
            }
        }
        head.interpolateLocal(goal, 1 - (float) Math.exp(-stiff * dt));
        if (mood != Mood.BEATEN && session.isPlaying()) {
            touch(session, player);
        }
    }

    private void turn(Vector3f d, float rate, float dt) {
        float diff = FastMath.normalize(FastMath.atan2(d.x, d.z) - facing, -FastMath.PI, FastMath.PI);
        facing += FastMath.clamp(diff, -rate * dt, rate * dt);
    }

    private void touch(Session session, PlayerBody player) {
        Vector3f p = player.getPosition();
        Vector3f h = root.add(head);
        float dx = p.x - h.x;
        float dz = p.z - h.z;
        float flat = FastMath.sqrt(dx * dx + dz * dz);
        float above = p.y - h.y;
        boolean open = mood == Mood.DAZED;
        if (flat < (player.isAttacking() ? 1.35f : .55f) && above > -1.2f && above < .6f) {
            if (open && (player.isAttacking() || player.getVelocity().y < -1 && above > 0)) {
                if (!player.isAttacking()) {
                    player.bounce(session.isJumpHeld());
                }
                hit(session, Vector3f.ZERO);
            } else if (mood == Mood.BITE && flat < .8f) {
                if (player.hurt(h)) {
                    set(Mood.DAZED);
                }
            }
        }
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (mood == Mood.BEATEN) {
            return false;
        }
        set(Mood.BEATEN);
        session.getSounds().play(Sounds.Id.BONK, root);
        session.getEffects().sparks(root.add(head), 12, 4, new ColorRGBA(.8f, 1, .4f, 1));
        return true;
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (mood != Mood.BEATEN && from.distance(root) < radius) {
            goal.set(FastMath.sin(facing) * 1.4f, .28f, FastMath.cos(facing) * 1.4f);
            set(Mood.DAZED);
        }
    }

    /** Where hitting it counts. */
    @Override
    public Vector3f getMiddle() {
        return root.add(head.x * .5f, Math.max(.4f, head.y * .5f), head.z * .5f);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        Vector3f h = new Vector3f().interpolateLocal(previous, head, alpha);
        // the stem leaves the ground upwards and reaches the head from behind
        float fx = FastMath.sin(facing);
        float fz = FastMath.cos(facing);
        Vector3f back = h.add(-fx * .5f, mood == Mood.BITE || mood == Mood.DAZED ? .55f : .05f, -fz * .5f);
        Vector3f low = new Vector3f(-fx * .25f, .8f, -fz * .25f);
        Vector3f from = new Vector3f();
        for (int i = 0; i < SEGMENTS; i++) {
            Vector3f to = curve(low, back, h, (i + 1f) / SEGMENTS);
            Vector3f way = to.subtract(from);
            float length = way.length();
            float thick = 1.15f - .45f * i / SEGMENTS;
            stem[i].setLocalTranslation(from);
            stem[i].setLocalRotation(new Quaternion().lookAt(way, Math.abs(way.y) > .9f * length ? Vector3f.UNIT_X : Vector3f.UNIT_Y));
            stem[i].setLocalScale(thick, thick, length * 1.12f);
            from = to;
        }
        bud.setLocalTranslation(h);
        float nod = switch (mood) {
            case AIM -> -.75f;
            case BITE -> .55f;
            case DAZED -> .25f;
            default -> .15f + .1f * FastMath.sin(time * 2);
        };
        bud.setLocalRotation(new Quaternion().fromAngles(nod, facing, mood == Mood.DAZED ? .12f * FastMath.sin(time * 9) : 0));
        float open = switch (mood) {
            case AIM -> .85f;
            case BITE -> moodTime < .1f ? .85f : 0;
            case WATCH -> .25f + .2f * Math.abs(FastMath.sin(time * 7));
            case DAZED -> .3f;
            default -> .06f;
        };
        jaw += (open - jaw) * Math.min(1, tpf * (mood == Mood.BITE ? 40 : 12));
        upper.setLocalRotation(new Quaternion().fromAngles(-jaw, 0, 0));
        lower.setLocalRotation(new Quaternion().fromAngles(jaw * .7f, 0, 0));
    }

    /** A cubic curve from the root to the head. */
    private static Vector3f curve(Vector3f a, Vector3f b, Vector3f c, float t) {
        float u = 1 - t;
        return a.mult(3 * u * u * t).addLocal(b.mult(3 * u * t * t)).addLocal(c.mult(t * t * t));
    }
}
