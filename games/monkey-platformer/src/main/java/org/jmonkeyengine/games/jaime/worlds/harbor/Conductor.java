package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * The podium in the middle of the band. While Jaime stands on it, his stick is a baton: whoever he points at plays. The
 * band plays a phrase, he conducts it, and every phrase is longer than the last one. A jump ends it.
 */
final class Conductor extends Entity {

    static final int[] TUNE = {0, 1, 2, 1, 3, 2, 0};
    private static final int[] PHRASES = {3, 5, 7};
    private static final float BEAT = .46f;
    private static final float NEAR = .75f;
    private static final float PATIENCE = 7;

    private enum Turn { NOBODY, BAND, JAIME, FINALE }

    private final Vector3f at;
    private final String group;
    private final List<Musician> band;
    private Turn turn = Turn.NOBODY;
    private int phrase;
    private int note;
    private float time;
    private boolean pointing;
    private boolean done;

    Conductor(Session session, Level.Marker marker, List<Musician> band) {
        at = marker.position().clone();
        group = marker.text("group", "band");
        this.band = band;
        session.getQuests().add(group, false);
    }

    boolean isDone() {
        return done;
    }

    /** True while the band waits for his baton. */
    boolean isListening() {
        return turn == Turn.JAIME;
    }

    /** Whoever has to play next. */
    Musician getWanted() {
        return band.stream().filter(m -> m.getPlace() == TUNE[note]).findFirst().orElseThrow();
    }

    /** True until his stick was back in the middle. */
    boolean isPointing() {
        return pointing;
    }

    /** Before he moves: takes his stick while he stands here. */
    void conduct(Session session, boolean lit) {
        Vector3f p = session.getPlayer().getPosition();
        InputFrame in = session.getInput();
        boolean here = lit && session.isPlaying() && session.getPlayer().isGrounded() && Math.abs(p.y - at.y) < .5f
                && FastMath.sqr(p.x - at.x) + FastMath.sqr(p.z - at.z) < NEAR * NEAR;
        if (!here || in.jump) {
            if (turn != Turn.FINALE) {
                turn = Turn.NOBODY;
            }
            return;
        }
        if (turn == Turn.NOBODY && !done) {
            phrase = 0;
            begin(.9f);
        }
        if (turn == Turn.NOBODY) {
            return;
        }
        float length = FastMath.sqrt(in.moveX * in.moveX + in.moveY * in.moveY);
        if (length > .6f && !pointing) {
            pointing = true;
            if (turn == Turn.JAIME) {
                answer(session, pointedAt(session.getCameraYaw() - FastMath.atan2(in.moveX, in.moveY)));
            }
        } else if (length < .3f) {
            pointing = false;
        }
        in.moveX = in.moveY = 0;
        in.attack = in.crouch = in.crouchHeld = false;
    }

    /** The one whose direction is nearest to a heading. */
    private Musician pointedAt(float heading) {
        Musician best = null;
        float nearest = FastMath.PI;
        for (Musician m : band) {
            Vector3f to = m.getPosition().subtract(at);
            float off = Math.abs(FastMath.normalize(FastMath.atan2(to.x, to.z) - heading, -FastMath.PI, FastMath.PI));
            if (off <= nearest) {
                nearest = off;
                best = m;
            }
        }
        return best;
    }

    private void begin(float pause) {
        turn = Turn.BAND;
        note = 0;
        time = -pause;
    }

    private void answer(Session session, Musician who) {
        time = 0;
        who.play(session);
        if (who.getPlace() != TUNE[note]) {
            session.getSounds().play(Sounds.Id.BONK, at, .4f, .1f);
            band.forEach(Musician::laugh);
            begin(1.3f);
            return;
        }
        note++;
        if (note == PHRASES[phrase]) {
            phrase++;
            if (phrase == PHRASES.length) {
                turn = Turn.FINALE;
                note = 0;
                time = -.8f;
            } else {
                begin(1);
            }
        }
    }

    private void play(Session session, int place) {
        for (Musician m : band) {
            if (m.getPlace() == place) {
                m.play(session);
            }
        }
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        switch (turn) {
            case BAND -> {
                if (time >= BEAT) {
                    time -= BEAT;
                    play(session, TUNE[note++]);
                    if (note == PHRASES[phrase]) {
                        turn = Turn.JAIME;
                        note = 0;
                        time = 0;
                    }
                }
            }
            case JAIME -> {
                if (time > PATIENCE) {
                    begin(0);
                }
            }
            case FINALE -> {
                if (time >= BEAT * .6f) {
                    time -= BEAT * .6f;
                    if (note < TUNE.length) {
                        play(session, TUNE[note++]);
                    } else {
                        band.forEach(m -> m.cheer(3));
                        turn = Turn.NOBODY;
                        done = true;
                        session.getQuests().advance(group, 0);
                        session.getSounds().play(Sounds.Id.CHECKPOINT, at);
                    }
                }
            }
            default -> {
                // the band rests
            }
        }
    }
}
