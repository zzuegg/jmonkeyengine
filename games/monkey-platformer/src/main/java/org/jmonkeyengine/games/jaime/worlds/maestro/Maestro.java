package org.jmonkeyengine.games.jaime.worlds.maestro;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * The second boss, who duels with music. He conducts a phrase of eight beats: every note falls onto the stage and waits
 * there. In the next eight beats Jaime dances it back, with a jump, a pound or the Chest Drum at the place of each note
 * and on its beat. Right notes win the audience and light the lanterns of the arch. When all of them burn, the maestro
 * loses his temper and leaps after Jaime until he is out of step, and then he can be hit. Three times, and he bows.
 */
public final class Maestro extends Entity {

    /** The quest that is done when he is beaten. */
    public static final String GROUP = "maestro";

    /** What he does at the moment. */
    enum Act { WAIT, BOW, CALL, ANSWER, NOD, INHALE, HOWL, RAGE, LEAP, OFF_BEAT, HURT, RETURN, BEATEN }

    static final int ROUNDS = 3;
    /** Lanterns on the arch, which are the right notes that a round needs. */
    static final int LAMPS = 8;
    /** Beats of a phrase. */
    static final int PHRASE = 8;
    /** How far from its beat an answer may be. */
    static final int WINDOW = 11;
    /** An answer this long before its beat was meant for it, but came too early. */
    private static final int EARLY = 34;
    /** How close to the place of a note he has to be. */
    static final float REACH = 2.4f;
    /** Metres between two notes that are one beat apart. Jaime runs four. */
    private static final float STRIDE = 1.9f;
    /** Steps from the start of the clip Jump until he is off the ground, and until he lands. */
    private static final int LEAVES = 15;
    private static final int LANDS = 45;
    private static final float WAVE_SPEED = 8;
    private static final float WAVE_REACH = 8;
    private static final float LONGEST_LEAP = 7;
    private static final float[] SCALE = {1, 1.2f, 1.335f, 1.5f, 1.78f, 2};
    private static final ColorRGBA GOLD = new ColorRGBA(1, .8f, .35f, 1);
    private static final ColorRGBA ANGER = new ColorRGBA(1, .35f, .25f, .9f);
    private static final ColorRGBA DUST = new ColorRGBA(.75f, .68f, .62f, .8f);

    /** The phrases of each round. Each is easier to dance than it looks: the way to the next note is always short enough. */
    static final String[][] PHRASES = {
        {"J0 J4", "J0 J2 J4", "J0 J2 J4 J6", "J0 J3 J6", "J0 J2 J5"},
        {"J0 P4", "P1 J4 J6", "J0 P3 J6", "P1 P5", "J0 J2 P5"},
        {"D0 J4", "J0 D3 J6", "D0 P5", "J0 P3 D6", "D1 J4 P7"}};
    private static final String[] HINTS = {
        "Watch where his notes fall. Then jump there, each time a ring closes.",
        "The red notes want a ground pound. Jump a little before the ring closes.",
        "The blue ones want the Chest Drum. Start it when the ring closes."};

    private final Vector3f home;
    private final float homeYaw;
    private final Vector3f stage;
    private final float radius;
    private final Metronome metronome;
    private final MaestroView view;

    private final Vector3f position;
    private final Vector3f previous;
    private final Vector3f from = new Vector3f();
    private final Vector3f to = new Vector3f();
    private final Vector3f waveAt = new Vector3f();
    private float wave = -1;
    private float yaw;
    private float previousYaw;
    private Act act = Act.WAIT;
    private int since;                                          // the step in which the act started, on a beat
    private int next;                                           // the step in which it ends, on a beat
    private int round = 1;
    private int exchange;                                       // phrases of this round so far
    private int leaps;
    private int lamps;
    private List<Note> notes = List.of();
    private Move lastMove = Move.GROUND;
    private float lastMoveTime;
    private boolean slept;
    private boolean outdone;                                    // Jaime was louder than the howl

    Maestro(Session session, Level.Marker marker, Metronome metronome) {
        this.metronome = metronome;
        home = marker.position().clone();
        homeYaw = yaw = previousYaw = marker.yaw();
        position = home.clone();
        previous = home.clone();
        Level.Marker floor = session.getLevel().getMarkers().stream().filter(m -> m.kind().equals("stage")).findFirst().orElseThrow();
        stage = floor.position().clone();
        radius = floor.number("radius", 11);
        session.getQuests().add(GROUP, false);
        view = new MaestroView(session, this, node);
        node.setLocalTranslation(home);
    }

    private void set(Act next, int beats) {
        act = next;
        since = metronome.getStep();
        this.next = since + beats * Metronome.BEAT;
    }

    // --- one step --------------------------------------------------------------------------------------

    @Override
    public void step(Session session, float dt) {
        previous.set(position);
        previousYaw = yaw;
        PlayerBody player = session.getPlayer();
        if (player.getMove() == Move.SLEEP) {
            slept = true;
        } else if (slept && session.isPlaying() || isFighting() && flat(stage, player.getPosition()) > radius + 5) {
            startAgain();
        }
        Note.Kind played = listen(player);
        if (isFighting()) {
            session.keepInView(position.add(0, 1.4f, 0));
        }
        boolean over = metronome.getStep() >= next;
        switch (act) {
            case WAIT -> {
                if (session.isPlaying() && metronome.getStep() % Metronome.BEAT == 0 && flat(stage, player.getPosition()) < radius - 1.5f) {
                    set(Act.BOW, 0);
                    next = metronome.next(PHRASE, 4);
                }
            }
            case BOW, NOD -> {
                look(stage, 6, dt);
                if (over) {
                    call(session);
                }
            }
            case CALL -> {
                look(stage, 6, dt);
                sing(session);
                judge(session, player, played);                 // the first answer may come a little early
                if (over) {
                    set(Act.ANSWER, PHRASE);
                }
            }
            case ANSWER -> {
                judge(session, player, played);
                if (over && notes.stream().noneMatch(n -> n.result == Note.Result.OPEN)) {
                    finishPhrase(session);
                }
            }
            case INHALE -> {
                look(player.getPosition(), 6, dt);
                outdone |= played == Note.Kind.DRUM || played == Note.Kind.POUND;
                if (over) {
                    howl(session, player);
                }
            }
            case HOWL -> {
                if (over) {
                    set(Act.NOD, 0);
                    next = metronome.next(4, 1);
                }
            }
            case RAGE -> {
                look(player.getPosition(), 6, dt);
                if (over) {
                    leap(session, player);
                }
            }
            case LEAP -> fly(session, player, dt, over);
            case OFF_BEAT -> {
                if (isHit(player)) {
                    suffer(session, player);
                } else if (over) {
                    // he found the beat again, so the last lanterns have to be won once more
                    lamps = LAMPS - 3;
                    goHome(session);
                }
            }
            case HURT -> {
                if (over) {
                    if (round > ROUNDS) {
                        set(Act.BEATEN, 0);
                        session.getQuests().advance(GROUP, 0);
                    } else {
                        goHome(session);
                    }
                }
            }
            case RETURN -> {
                travel();
                look(home.add(FastMath.sin(homeYaw), 0, FastMath.cos(homeYaw)), 9, dt);
                if (over) {
                    position.set(home);
                    session.getSounds().pitch(Sounds.Id.LAND, position, .7f);
                    if (lamps == 0) {
                        session.hint(HINTS[round - 1]);
                    }
                    set(Act.NOD, 0);
                    next = metronome.next(4, 2);
                }
            }
            case BEATEN -> position.y = Math.max(stage.y, position.y - 9 * dt);
        }
        spread(session, player, dt);
        keepAway(player);
    }

    /** What Jaime started to do in this step, or null. */
    private Note.Kind listen(PlayerBody player) {
        Move move = player.getMove();
        boolean started = move != lastMove || player.getMoveTime() < lastMoveTime;
        Move before = lastMove;
        lastMove = move;
        lastMoveTime = player.getMoveTime();
        if (!started) {
            return null;
        }
        return switch (move) {
            case JUMP, DOUBLE_JUMP, TRIPLE_JUMP, BACKFLIP, LONG_JUMP, WALL_JUMP -> Note.Kind.JUMP;
            case POUND_START, POUND_LAND -> before == Move.POUND_LAND ? null : Note.Kind.POUND;
            case DRUM -> Note.Kind.DRUM;
            default -> null;
        };
    }

    // --- the duel --------------------------------------------------------------------------------------

    private void call(Session session) {
        String[] phrases = PHRASES[round - 1];
        notes = Note.phrase(phrases[exchange % phrases.length]);
        if (exchange == 0 && round == 1) {
            session.hint(HINTS[0]);
        }
        exchange++;
        set(Act.CALL, PHRASE);
        // the notes make a path over the stage that turns to one side
        float a = session.random() * FastMath.TWO_PI;
        float side = session.random(.5f) ? 1 : -1;
        Vector3f at = new Vector3f(FastMath.sin(a), 0, FastMath.cos(a)).multLocal(radius * .35f);
        float way = a + side * (1.7f + .5f * session.random());
        int before = 0;
        for (Note note : notes) {
            float far = (note.half - before) / 2f * STRIDE;
            for (int i = 0; i < 12; i++) {
                Vector3f there = at.add(FastMath.sin(way) * far, 0, FastMath.cos(way) * far);
                if (there.length() < radius * .68f) {
                    at = there;
                    break;
                }
                way += side * .5f;
            }
            way += side * .7f;
            before = note.half;
            note.place.set(stage).addLocal(at);
            note.due = next + note.half * Metronome.BEAT / 2;
        }
    }

    /** He sings each note half a phrase before Jaime has to answer it, and it falls onto the stage. */
    private void sing(Session session) {
        for (int i = 0; i < notes.size(); i++) {
            Note note = notes.get(i);
            if (metronome.getStep() == note.due - PHRASE * Metronome.BEAT) {
                session.getSounds().pitch(Sounds.Id.HOOT, position, SCALE[(i + exchange) % SCALE.length]);
                session.getEffects().ring(note.place, 1.6f, note.kind.color);
                session.getEffects().sparks(note.place.add(0, .4f, 0), 10, 2, note.kind.color);
            }
        }
    }

    private void judge(Session session, PlayerBody player, Note.Kind played) {
        for (int i = 0; i < notes.size(); i++) {
            Note note = notes.get(i);
            if (note.result != Note.Result.OPEN) {
                continue;
            }
            int late = metronome.getStep() - note.due;
            if (late > WINDOW) {
                note.result = Note.Result.WRONG;
            } else if (played == note.kind && late >= (act == Act.CALL ? -WINDOW : -EARLY) && flat(note.place, player.getPosition()) < REACH) {
                if (late < -WINDOW && note.kind == Note.Kind.POUND) {
                    return;                                     // it may still land on the beat
                }
                note.result = late >= -WINDOW ? Note.Result.RIGHT : Note.Result.WRONG;
            } else {
                return;                                         // the later notes have time
            }
            if (note.result == Note.Result.RIGHT) {
                lamps = Math.min(LAMPS, lamps + 1);
                player.addGlow(.3f);
                session.getSounds().pitch(Sounds.Id.CHIME, note.place, SCALE[(i + exchange) % SCALE.length]);
                session.getEffects().sparks(note.place.add(0, .6f, 0), 26, 5, note.kind.color);
                session.getEffects().ring(note.place, 3.2f, note.kind.color);
            } else {
                session.getSounds().pitch(Sounds.Id.BONK, note.place, .7f);
                session.getEffects().dust(note.place, 12, 1.5f, DUST);
            }
            return;
        }
    }

    private void finishPhrase(Session session) {
        long right = notes.stream().filter(n -> n.result == Note.Result.RIGHT).count();
        boolean perfect = right == notes.size();
        boolean bad = right * 2 < notes.size();
        if (perfect) {
            session.getPlayer().heal(1);
            session.getSounds().play(Sounds.Id.CHEER, stage);
        }
        notes = List.of();
        if (lamps == LAMPS) {
            session.getSounds().play(Sounds.Id.CHEER, stage);
            leaps = 0;
            set(Act.RAGE, 2);
        } else if (bad) {
            outdone = false;
            set(Act.INHALE, 2);
        } else {
            set(Act.NOD, 0);
            next = metronome.next(4, 2);
        }
    }

    /** Whoever answered badly is shouted down, unless he is louder. */
    private void howl(Session session, PlayerBody player) {
        set(Act.HOWL, 2);
        session.getSounds().play(Sounds.Id.HOWL, position);
        for (int i = 1; i <= 3; i++) {
            session.getEffects().ring(position.add(0, .5f * i, 0), 5 * i, .5f + .12f * i, ANGER);
        }
        if (outdone) {
            session.getEffects().ring(player.getPosition(), 7, GOLD);
        } else if (flat(stage, player.getPosition()) < radius) {
            lamps = Math.max(0, lamps - 1);
            player.hurt(position);
        }
    }

    // --- he loses his temper ---------------------------------------------------------------------------

    private void leap(Session session, PlayerBody player) {
        if (leaps > round) {
            set(Act.OFF_BEAT, 8);
            session.getSounds().pitch(Sounds.Id.HOOT, position, .6f);
            return;
        }
        leaps++;
        from.set(position);
        to.set(player.getPosition()).subtractLocal(position).setY(0);
        if (position.y < stage.y + 1 && to.length() > LONGEST_LEAP) {
            to.normalizeLocal().multLocal(LONGEST_LEAP);
        }
        to.addLocal(position).subtractLocal(stage).setY(0);
        if (to.length() > radius - 1) {
            to.normalizeLocal().multLocal(radius - 1);
        }
        to.addLocal(stage);
        set(Act.LEAP, 2);
    }

    private void fly(Session session, PlayerBody player, float dt, boolean over) {
        int at = metronome.getStep() - since;
        look(at < LANDS ? to : player.getPosition(), 8, dt);
        travel();
        if (at == LEAVES) {
            session.getSounds().pitch(Sounds.Id.BIG_JUMP, position, .6f);
        } else if (at < LANDS && at % 8 == 0) {
            session.getEffects().ring(to.add(0, .05f, 0), 1.7f, .25f, ANGER);
        } else if (at == LANDS) {
            session.getSounds().pitch(Sounds.Id.POUND_HIT, position, .7f);
            session.getEffects().dust(position, 24, 3, DUST);
            session.getEffects().ring(position, WAVE_REACH, WAVE_REACH / WAVE_SPEED, ANGER);
            waveAt.set(position);
            wave = .5f;
        }
        if (over) {
            leap(session, player);
        }
    }

    /** Moves him along the arc of the clip Jump. */
    private void travel() {
        float t = FastMath.clamp((metronome.getStep() - since - LEAVES) / (float) (LANDS - LEAVES), 0, 1);
        float high = Math.max(from.y, to.y) - FastMath.interpolateLinear(t, from.y, to.y) + 1.4f;
        position.interpolateLocal(from, to, t);
        position.y += high * 4 * t * (1 - t);
    }

    /** The ring that runs over the stage where he landed. It has to be jumped over. */
    private void spread(Session session, PlayerBody player, float dt) {
        if (wave < 0) {
            return;
        }
        wave += WAVE_SPEED * dt;
        Vector3f p = player.getPosition();
        if (session.isPlaying() && Math.abs(flat(waveAt, p) - wave) < .3f && p.y < waveAt.y + .3f) {
            player.hurt(waveAt);
        }
        if (wave > WAVE_REACH) {
            wave = -1;
        }
    }

    private boolean isHit(PlayerBody player) {
        Vector3f p = player.getPosition();
        boolean pounded = player.getMove() == Move.POUND_LAND && flat(position, p) < 2.6f;
        return pounded || player.isAttacking() && flat(position, p) < 1.7f && Math.abs(p.y - position.y) < 2.4f;
    }

    @Override
    public void drummed(Session session, Vector3f at, float reach) {
        if (act == Act.OFF_BEAT && flat(at, position) < reach * .7f) {
            suffer(session, session.getPlayer());
        }
    }

    private void suffer(Session session, PlayerBody player) {
        round++;
        lamps = 0;
        exchange = 0;
        session.getSounds().play(Sounds.Id.BONK, position);
        session.getSounds().pitch(Sounds.Id.HOOT, position, 1.6f);
        session.getSounds().play(Sounds.Id.CHEER, stage);
        session.getEffects().sparks(position.add(0, 1.6f, 0), 40, 7, GOLD);
        session.getEffects().ring(position, 5, GOLD);
        if (round > ROUNDS) {
            round = ROUNDS + 1;
            set(Act.HURT, 1);
        } else {
            set(Act.HURT, 2);
        }
    }

    private void goHome(Session session) {
        from.set(position);
        to.set(home);
        session.getSounds().pitch(Sounds.Id.BIG_JUMP, position, .6f);
        set(Act.RETURN, 2);
    }

    private void startAgain() {
        slept = false;
        if (act == Act.BEATEN) {
            return;
        }
        round = Math.min(round, ROUNDS);
        notes = List.of();
        lamps = 0;
        exchange = 0;
        wave = -1;
        position.set(home);
        previous.set(home);
        yaw = previousYaw = homeYaw;
        set(Act.WAIT, 0);
    }

    /** Nobody stands inside of him, or on his desk. */
    private void keepAway(PlayerBody player) {
        Vector3f d = player.getPosition().subtract(position);
        float height = d.y;
        d.y = 0;
        if (act != Act.BEATEN && act != Act.OFF_BEAT && act != Act.HURT && d.length() < .9f && Math.abs(height) < 2.4f && player.getMove() != Move.SLEEP) {
            d.addLocal(FastMath.sin(yaw) * .01f, 0, FastMath.cos(yaw) * .01f).normalizeLocal();
            player.throwAt(d.multLocal(7).setY(7));
        }
    }

    private void look(Vector3f p, float rate, float dt) {
        float diff = FastMath.normalize(FastMath.atan2(p.x - position.x, p.z - position.z) - yaw, -FastMath.PI, FastMath.PI);
        yaw += FastMath.clamp(diff, -rate * dt, rate * dt);
    }

    private static float flat(Vector3f a, Vector3f b) {
        return FastMath.sqrt(FastMath.sqr(a.x - b.x) + FastMath.sqr(a.z - b.z));
    }

    // --- what others see -------------------------------------------------------------------------------

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(FastMath.interpolateLinear(alpha, previous.x, position.x), FastMath.interpolateLinear(alpha, previous.y, position.y),
                FastMath.interpolateLinear(alpha, previous.z, position.z));
        float turned = FastMath.normalize(yaw - previousYaw, -FastMath.PI, FastMath.PI);
        view.show(session, previousYaw + turned * alpha, metronome.getStep() - 1 + alpha, tpf);
    }

    /** True from his first bow to the last blow. */
    boolean isFighting() {
        return act != Act.WAIT && act != Act.BEATEN;
    }

    Act getAct() {
        return act;
    }

    /** The step in which he started what he does now. */
    int getSince() {
        return since;
    }

    /** From 1 to 3, and 4 when he is beaten. */
    int getRound() {
        return round;
    }

    /** How many lanterns burn on the arch. */
    int getLamps() {
        return act == Act.BEATEN || round > ROUNDS ? LAMPS : lamps;
    }

    List<Note> getNotes() {
        return notes;
    }

    Vector3f getPosition() {
        return position;
    }

    Vector3f getHome() {
        return home;
    }

    float getHomeYaw() {
        return homeYaw;
    }

    Vector3f getStage() {
        return stage;
    }

    float getRadius() {
        return radius;
    }

    /** Where the ring on the stage started, and how wide it is, or a negative number. */
    Vector3f getWaveCenter() {
        return waveAt;
    }

    float getWave() {
        return wave;
    }

    Metronome getMetronome() {
        return metronome;
    }
}
