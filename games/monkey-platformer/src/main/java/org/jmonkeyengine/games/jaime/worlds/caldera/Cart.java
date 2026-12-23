package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * The mine cart. It rolls around the crater, the same way on every beat, and every jump is a note of a song. The rails
 * have a glowing sleeper and a gap wherever a note belongs. A hop lasts one beat, so one can play note after note.
 *
 * <p>Marker "cart": "song" has a 1 for every beat with a note, "need" says how many have to be played for the lantern
 * of the "group". The way is a part of a circle around the origin: "radius", "start" and "sweep" in radians, and height
 * "top" - "drop" * share ^ "bend". The art script lays the rails with the same formula.
 */
final class Cart extends Entity implements Beating {

    private static final int[] TUNE = {0, 4, 7, 12, 9, 7, 4, 7, 9, 12, 16, 14, 12, 14, 16, 19};
    private static final float EARLY = .30f;                   // of a beat
    private static final float HOP = 1.7f;

    private enum State { WAITING, READY, LEFT, ROLLING, EMPTY }

    private final String song;
    private final int need;
    private final String group;
    private final float radius;
    private final float start;
    private final float turn;
    private final float top;
    private final float drop;
    private final float bend;
    private final Spatial model;
    private final CollisionMesh floor;
    private final Vector3f now = new Vector3f();
    private final Vector3f before = new Vector3f();
    private State state = State.WAITING;
    private int startBeat;
    private float ride;                                        // beats since the start
    private float hopFrom = -9;
    private int notes;
    private int next;
    private float bump;
    private float bumped;
    private float yaw;
    private float yawBefore;

    Cart(Session session, Level.Marker marker) {
        song = marker.text("song", "0001");
        need = (int) marker.number("need", 1);
        group = marker.text("group", "cart");
        radius = marker.number("radius", 30);
        start = marker.number("start", 0);
        turn = marker.number("sweep", 3);
        top = marker.number("top", 5);
        drop = marker.number("drop", 0);
        bend = marker.number("bend", 1);
        session.getQuests().add(group, false);
        model = session.getAssets().loadModel("Models/Caldera/Cart.gltf");
        Looks.dress(session.getAssets(), (Node) model);
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        floor = new CollisionMesh(new float[] {-.7f, 0, -.9f, -.7f, 0, .9f, .7f, 0, .9f, -.7f, 0, -.9f, .7f, 0, .9f, .7f, 0, -.9f});
        session.getLevel().getWorld().add(floor);
        roll(0);
        before.set(now);
        yawBefore = yaw;
    }

    private void roll(float share) {
        float a = start - turn * share;
        now.set(radius * FastMath.sin(a), top - drop * FastMath.pow(share, bend) + .55f, radius * FastMath.cos(a));
        yaw = a - FastMath.HALF_PI * Math.signum(turn);
    }

    /** True on every beat that has a note, for scripts. */
    boolean isNoteDue() {
        int beat = Math.round(ride);
        return state == State.ROLLING && beat < song.length() && song.charAt(beat) == '1' && Math.abs(ride - beat) < .05f && beat >= next;
    }

    /** True once it rolled so many beats, or arrived. */
    boolean hasRolled(float beats) {
        return state == State.ROLLING && ride >= beats || state == State.EMPTY;
    }

    @Override
    public void beat(Session session, Heart heart) {
        PlayerBody player = session.getPlayer();
        InputFrame in = session.getInput();
        before.set(now);
        yawBefore = yaw;
        bump *= .9f;
        Vector3f d = player.getPosition().subtract(now);
        boolean inside = session.isPlaying() && d.y > -.15f && d.y < .8f && d.x * d.x + d.z * d.z < .95f * .95f && player.getVelocity().y <= .1f;
        switch (state) {
            case WAITING -> {
                if (inside) {
                    state = State.READY;
                    startBeat = (heart.getBeat() / Heart.BAR + 1) * Heart.BAR;
                    if (startBeat - heart.getBeat() < 2) {
                        startBeat += Heart.BAR;
                    }
                    session.getSounds().play(Sounds.Id.VINE, now);
                }
            }
            case READY -> {
                if (in.jump || !inside) {
                    state = State.LEFT;
                } else if (heart.getBeat() >= startBeat) {
                    state = State.ROLLING;
                    notes = 0;
                    next = 0;
                    bumped = -1;
                    hopFrom = -9;
                } else {
                    seat(player, in);
                }
            }
            case LEFT -> {
                if (d.x * d.x + d.z * d.z > 2 || player.isGrounded() && !inside) {
                    state = State.WAITING;
                }
            }
            case ROLLING -> {
                if (d.lengthSquared() > 4) {
                    state = State.EMPTY;                       // somebody took him away, for example back to the last torch
                } else {
                    roll(session, heart, player, in);
                }
            }
            case EMPTY -> {
                // the old one is gone; a new one waits at the start
                roll(0);
                before.set(now);
                yawBefore = yaw;
                if (player.getPosition().distanceSquared(now) > 4) {
                    state = State.WAITING;
                }
            }
            default -> throw new IllegalStateException();
        }
        floor.moveTo(now, new Quaternion().fromAngles(0, yaw, 0), 0);
    }

    private void roll(Session session, Heart heart, PlayerBody player, InputFrame in) {
        ride = heart.getBeat() - startBeat + heart.getPhase();
        if (!session.isPlaying()) {
            state = State.EMPTY;
            return;
        }
        if (ride >= song.length()) {
            end(session, player);
            return;
        }
        roll(ride / song.length());
        if (in.jump && ride - hopFrom > .85f) {
            hopFrom = ride;
            int beat = Math.round(ride);
            boolean right = Math.abs(ride - beat) < EARLY && beat < song.length() && song.charAt(beat) == '1' && beat >= next;
            if (right) {
                next = beat + 1;
                session.getSounds().pitch(Sounds.Id.CHIME, now, (float) Math.pow(2, TUNE[notes % TUNE.length] / 12.0) * .75f);
                session.getEffects().sparks(now, 14, 4, new ColorRGBA(1, .75f, .25f, 1));
                notes++;
            } else {
                session.getSounds().play(Sounds.Id.JUMP, now, .6f, .1f);
            }
        }
        float air = ride - hopFrom;
        boolean flying = air < 1;
        if (flying) {
            now.y += HOP * 4 * air * (1 - air);
        }
        int beat = (int) ride;
        float phase = ride - beat;
        if (song.charAt(beat) == '1' && phase > .32f && phase < .7f && !flying && bumped != beat) {
            bumped = beat;                                     // rumbles through the gap, without a note
            bump = 1;
            session.getSounds().play(Sounds.Id.BONK, now, .8f, .1f);
            session.getEffects().sparks(now, 10, 4, new ColorRGBA(1, .5f, .1f, 1));
        }
        seat(player, in);
        if (heart.isBeat() && song.charAt(beat) == '0') {
            session.getSounds().play(Sounds.Id.SKID, now, .3f, .02f);
        }
        if (!flying && session.random() < .2f) {
            session.getEffects().sparks(now.add(0, -.4f, 0), 1, 1.5f, new ColorRGBA(1, .6f, .2f, 1));
        }
    }

    /** He belongs to the cart now: nothing that he presses reaches him. */
    private void seat(PlayerBody player, InputFrame in) {
        in.clear();
        player.carry(now, yaw);
    }

    private void end(Session session, PlayerBody player) {
        state = State.EMPTY;
        bumped = -1;
        float speed = radius * turn / song.length() / (Heart.CALM * Session.STEP);
        player.throwAt(new Vector3f(FastMath.sin(yaw) * speed * .6f, 9, FastMath.cos(yaw) * speed * .6f));
        if (notes >= need) {
            session.getQuests().advance(group, 0);
        } else {
            session.getSounds().pitch(Sounds.Id.BONK, now, .6f);
        }
        session.getEffects().dust(now, 16, 2, new ColorRGBA(.5f, .42f, .35f, .8f));
    }

    @Override
    public void step(Session session, float dt) {
        // rolls with the heart, before Jaime moves
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(before, now, alpha));
        float shake = bump * .2f * FastMath.sin(session.getTime() * 45);
        float lean = state == State.ROLLING ? -.08f : 0;
        float shiver = state == State.READY ? .012f * FastMath.sin(session.getTime() * 60) : 0;
        node.setLocalRotation(new Quaternion().fromAngles(shiver, yaw, lean + shake));
    }
}
